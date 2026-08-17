# 依赖与模型准备说明

本仓库为控制体积与隐私，**不包含**以下大文件，需在本地按下列步骤补齐后再编译。

## 1. Android SDK / NDK

- Android Studio Ladybug+（或兼容 AGP 的版本）
- `compileSdk 35`，NDK `26.1.10909125`（可按本机已装 NDK 调整 `app/build.gradle`）
- 复制 `local.properties.example` → `local.properties`，填写 `sdk.dir`

## 2. 云端语义风控 Key（可选）

在 `local.properties` 中设置：

```properties
ZHIPU_API_KEY=你的密钥
```

未配置时，巡航 OCR 仍可运行，但会跳过云端研判（见日志提示）。**切勿把真实 Key 提交到 Git。**

## 3. NCNN + OpenCV Mobile（OCR 原生依赖）

将官方预编译包解压到：

```text
app/src/main/cpp/ncnn-20260113-android-vulkan/
app/src/main/cpp/opencv-mobile-4.13.0-android/
```

目录名需与 `app/src/main/cpp/CMakeLists.txt` 中路径一致（若版本不同，请同步修改 CMake）。

参考：

- [ncnn](https://github.com/Tencent/ncnn)
- [opencv-mobile](https://github.com/nihui/opencv-mobile)

仓库已包含 PP-OCRv5 mobile 的 ncnn `param/bin`（`app/src/main/assets/`）。

## 4. MLC-LLM（端侧大模型运行时）

1. 按 [MLC-LLM Android 文档](https://llm.mlc.ai/docs/deploy/android.html) 安装 `mlc_llm` 并执行 `mlc_llm package`。
2. 将生成的 `mlc4j` 模块放到本仓库**同级目录**：`../mlc4j`（`settings.gradle` 已指向该路径）。
3. 将 `libtvm4j_runtime_packed.so` 放到：

```text
app/src/main/jniLibs/arm64-v8a/
```

4. 端侧权重（如 Qwen2.5-1.5B MLC 量化包）体积很大，请自行下载后放入设备或 `assets`（见 `mlc-app-config.json`）。**不要把数百 MB 权重推进公开 Git 历史。**

## 5. 编译

用 Android Studio 打开本仓库根目录，Sync Gradle 后编译 `app`。若缺少 `mlc4j`，Sync 会失败——请先完成第 4 步。
