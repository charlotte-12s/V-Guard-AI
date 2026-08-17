package ai.mlc.mlcchat

import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

class ScreenCaptureService : Service() {

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private val handler = Handler(Looper.getMainLooper())
    private var isCapturing = false
    private val visionCore = VisionCore()
    
    private lateinit var windowManager: WindowManager
    private var overlayView: View? = null
    
    // 专门用于网络请求的协程作用域
    private val serviceScope = CoroutineScope(Dispatchers.IO + Job())
    // 专门用于处理图片和 OCR 识别的单线程池（彻底告别主线程 ANR）
    private val processingExecutor = Executors.newSingleThreadExecutor()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val resultCode = intent?.getIntExtra("RESULT_CODE", Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        val resultData = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra("RESULT_DATA", Intent::class.java)
        } else {
            intent?.getParcelableExtra<Intent>("RESULT_DATA")
        }

        if (resultCode != Activity.RESULT_OK || resultData == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        startForegroundService()

        val projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjection = projectionManager.getMediaProjection(resultCode, resultData)
        
        mediaProjection?.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                stopCapture()
            }
        }, handler)

        startScreenCapture()

        return START_STICKY
    }

    private fun startForegroundService() {
        val channelId = "screen_capture_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "Anti-Scam Monitor", NotificationManager.IMPORTANCE_LOW)
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }

        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("反诈扫描运行中")
            .setContentText("正在实时监控屏幕安全...")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(1, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(1, notification)
        }
    }

    private fun startScreenCapture() {
        val metrics = resources.displayMetrics
        val width = metrics.widthPixels
        val height = metrics.heightPixels
        val density = metrics.densityDpi

        imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        virtualDisplay = mediaProjection?.createVirtualDisplay(
            "ScreenCapture", width, height, density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, imageReader?.surface, null, null
        )

        isCapturing = true
        handler.post(captureRunnable)
    }

    private val captureRunnable = object : Runnable {
        override fun run() {
            if (!isCapturing) return
            // 将重体力活（图片处理+OCR）全部扔给后台单线程，主线程只负责倒计时
            processingExecutor.execute {
                processCurrentScreen()
            }
            handler.postDelayed(this, 3000) // 每 3 秒截屏一次
        }
    }

    private fun processCurrentScreen() {
        val image = imageReader?.acquireLatestImage() ?: return
        
        var cleanedBitmap: Bitmap? = null
        try {
            val planes = image.planes
            val buffer = planes[0].buffer
            val pixelStride = planes[0].pixelStride
            val rowStride = planes[0].rowStride
            val width = image.width
            val height = image.height

            val bitmap = Bitmap.createBitmap(rowStride / pixelStride, height, Bitmap.Config.ARGB_8888)
            bitmap.copyPixelsFromBuffer(buffer)
            cleanedBitmap = Bitmap.createBitmap(bitmap, 0, 0, width, height)
            bitmap.recycle()
        } catch (e: Exception) {
            Log.e("AntiScam", "Error creating bitmap", e)
        } finally {
            image.close() // 尽早释放缓冲，防止底层队列堵死
        }

        if (cleanedBitmap != null) {
            try {
                // 1. 调用底层的 NCNN 视觉引擎提取屏幕文字
                val ocrResult = visionCore.detectOCR(cleanedBitmap, assets)
                Log.d("AntiScam", "OCR Result: $ocrResult")

                // 2. 只有屏幕上有字，且不是占位符时，才去打扰大模型
                if (ocrResult.isNotBlank() && ocrResult != "OCR Results Placeholder") {
                    analyzeTextForScam(ocrResult)
                }
            } catch (e: Exception) {
                Log.e("AntiScam", "Error processing OCR", e)
            } finally {
                cleanedBitmap.recycle()
            }
        }
    }

    private fun analyzeTextForScam(text: String) {
        // 使用协程在 IO 线程发起网络请求，绝对不卡顿
        serviceScope.launch(Dispatchers.IO) {
            try {
                val apiKey = BuildConfig.ZHIPU_API_KEY.trim()
                if (apiKey.isEmpty()) {
                    Log.w("API_SCAM_CHECK", "未配置 ZHIPU_API_KEY，跳过云端语义研判。请在 local.properties 中设置。")
                    return@launch
                }

                // 智谱 OpenAI 兼容接口（仅上传 OCR 文本，不上传截图像素）
                val apiUrl = "https://open.bigmodel.cn/api/paas/v4/chat/completions"
                val url = URL(apiUrl)
                val connection = url.openConnection() as HttpURLConnection

                connection.requestMethod = "POST"
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.setRequestProperty("Authorization", "Bearer $apiKey")
                connection.doOutput = true
                connection.connectTimeout = 3000
                connection.readTimeout = 3000

                val safeText = text.replace("\"", "\\\"").replace("\n", "  ")
                
                // 构建发送给智谱的 JSON 提示词
                val jsonInputString = """
                    {
                        "model": "glm-4-flash", 
                        "messages": [
                            {
                                "role": "system",
                                "content": "你是一个手机底层的反诈风控引擎。判断以下屏幕文字是否处于诈骗场景（如：诱导开启屏幕共享、索要验证码、假冒公检法转账等）。只要包含高危诈骗特征，必须且只能输出YES；如果是正常聊天或无风险，输出NO。严禁输出任何多余废话。"
                            },
                            {
                                "role": "user",
                                "content": "$safeText"
                            }
                        ],
                        "temperature": 0.1
                    }
                """.trimIndent()

                connection.outputStream.use { os ->
                    val input = jsonInputString.toByteArray(Charsets.UTF_8)
                    os.write(input, 0, input.size)
                }

                val responseCode = connection.responseCode
                if (responseCode == HttpURLConnection.HTTP_OK) {
                    val response = connection.inputStream.bufferedReader().use { it.readText() }
                    val jsonObject = JSONObject(response)
                    val choices = jsonObject.optJSONArray("choices")
                    
                    if (choices != null && choices.length() > 0) {
                        val messageObj = choices.getJSONObject(0).optJSONObject("message")
                        val content = messageObj?.optString("content", "") ?: ""
                        
                        val isDanger = content.contains("YES", ignoreCase = true) || content.contains("诈骗") || content.contains("风险")
                        Log.d("API_SCAM_CHECK", "智谱大模型风控判定: $content, 危险: $isDanger")

                        // 新增这行，把结果传给前台 UI 显示！
                        AppViewModel.instance?.addLog("扫描: ${safeText.take(15)}...", !isDanger)
                        
                        // 如果智谱返回了 YES 或者相关危险词汇，切回主线程进行 L3 级物理熔断！
                        if (isDanger) {
                            withContext(Dispatchers.Main) {
                                showScamOverlay("AI 识别到屏幕共享或诈骗操作")
                            }
                        }
                    }
                } else {
                    val errorMsg = connection.errorStream?.bufferedReader()?.use { it.readText() }
                    Log.e("API_SCAM_CHECK", "网络请求失败，Code: ${responseCode}, 详情: $errorMsg")
                }
            } catch (e: Exception) {
                Log.e("API_SCAM_CHECK", "调用大模型接口异常: ${e.message}")
            }
        }
    }

    private fun showScamOverlay(detectedText: String) {
        if (overlayView != null) return // 已经弹出了就不重复弹

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT, // 强行全屏遮挡
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )

        params.gravity = Gravity.CENTER

        val view = FrameLayout(this).apply {
            setBackgroundColor(0xEEFF0000.toInt()) // 极其醒目的深红色遮罩
            setPadding(40, 40, 40, 40)
        }
        
        val textView = TextView(this).apply {
            text = "🛑 极度危险！\n\n系统检测到您当前可能正在遭遇电信诈骗（如屏幕共享、诱导转账）。\n为保护您的资金安全，系统已强制熔断！\n\n判定依据：$detectedText"
            setTextColor(android.graphics.Color.WHITE)
            textSize = 22f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 50)
        }
        
        val closeButton = Button(this).apply {
            text = "我已确认安全，解除锁定"
            setBackgroundColor(android.graphics.Color.DKGRAY)
            setTextColor(android.graphics.Color.WHITE)
            setOnClickListener {
                hideScamOverlay()
            }
        }
        
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            addView(textView)
            addView(closeButton)
        }
        
        view.addView(layout)
        overlayView = view

        try {
            windowManager.addView(overlayView, params)
        } catch (e: Exception) {
            Log.e("AntiScam", "Failed to add overlay", e)
        }
    }

    private fun hideScamOverlay() {
        overlayView?.let {
            windowManager.removeView(it)
            overlayView = null
        }
    }

    private fun stopCapture() {
        isCapturing = false
        handler.removeCallbacks(captureRunnable)
        virtualDisplay?.release()
        virtualDisplay = null
        imageReader?.close()
        imageReader = null
        mediaProjection?.stop()
        mediaProjection = null
        hideScamOverlay()
    }

    override fun onDestroy() {
        stopCapture()
        super.onDestroy()
    }
}