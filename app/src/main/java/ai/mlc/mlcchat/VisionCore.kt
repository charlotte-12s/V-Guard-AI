package ai.mlc.mlcchat

import android.content.res.AssetManager
import android.graphics.Bitmap

/**
 * 集成自 vguard_vision 的 OCR 核心类
 * 注意：JNI 函数名需与 C++ 中的 Java_ai_mlc_mlcchat_VisionCore_detectOCR 匹配
 */
class VisionCore {
    init {
        try {
            System.loadLibrary("vguard")
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    external fun detectOCR(bitmap: Bitmap, assetManager: AssetManager): String
}
