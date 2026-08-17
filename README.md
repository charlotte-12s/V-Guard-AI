# V-Guard AI · 视界卫士

**面向老年用户的 Android 端侧「确认前」反诈助手。**

在手机本地完成屏幕感知与 OCR，结合云端语义风控（端侧大模型可降级），在高危转账 / 验证码 / 屏幕共享诱导等场景给出可解释提示，并支持可撤销的全屏熔断。

[项目概述](docs/overview.md) · [系统架构](docs/architecture.md) · [技术亮点](docs/tech-highlights.md) · [依赖准备](scripts/setup-dependencies.md)

---

## 为什么有价值

电诈已大量迁入社交 App 与仿冒界面；传统拦截多在「电话/短信」入口或资金已动之后。老年用户在短暂确认窗口里很难自行完成可靠研判，而整图上传云端又带来严重隐私顾虑。

视界卫士抓住三个产品点：

1. **确认前介入** — 风险提示尽量发生在点击确认之前  
2. **隐私友好** — 默认不上传截图像素，云端只收 OCR 文本  
3. **弱网可用** — 主路径走云端语义；断网可降级到端侧 MLC 推理  

更完整的痛点与用户故事见 [docs/overview.md](docs/overview.md)。

## 演示界面

| 身份选择 | 老人端主页 | 设置 / 巡航 |
|:---:|:---:|:---:|
| ![role](assets/screenshots/demo-01-role-select.jpg) | ![elder](assets/screenshots/demo-03-elder-home.jpg) | ![settings](assets/screenshots/demo-05-monitor.jpg) |

| 子女端 | 实时日志 | 登录 |
|:---:|:---:|:---:|
| ![guardian](assets/screenshots/demo-04-guardian-home.jpg) | ![logs](assets/screenshots/demo-06-alert.jpg) | ![login](assets/screenshots/demo-02-login.jpg) |

## 技术架构（摘要）

```text
截帧 (MediaProjection)
  → OCR (NCNN + PP-OCR)
  → 语义研判 (云端主路径 / MLC 端侧降级)
  → 全屏 Overlay 熔断 + 风险日志
```

| 层级 | 技术 |
|------|------|
| 应用 | Kotlin、Jetpack Compose、前台服务 |
| 感知 | MediaProjection、NCNN、PP-OCRv5 mobile |
| 认知 | 云端 OpenAI 兼容 API；可选 MLC-LLM + 量化小模型 |
| 阻断 | `TYPE_APPLICATION_OVERLAY` 可撤销全屏告警 |

细节见 [docs/architecture.md](docs/architecture.md) 与 [docs/tech-highlights.md](docs/tech-highlights.md)。

## 仓库里有什么 / 没有什么

**包含**

- 自研巡航、OCR JNI、熔断与适老化 UI 相关源码  
- PP-OCR ncnn 小模型与配置  
- 脱敏技术说明与 UI 演示截图  

**不包含（刻意）**

- 端侧 LLM 数百 MB 权重  
- 完整 ncnn / OpenCV Mobile 预编译树、TVM 运行时 `.so`  
- 任何 API Key、本机路径、学校与个人信息、比赛原始 PDF  

请按 [scripts/setup-dependencies.md](scripts/setup-dependencies.md) 在本地补齐依赖后再编译。

## 快速开始

1. 安装 Android Studio，复制 `local.properties.example` → `local.properties`，填写 `sdk.dir`。  
2. （可选）设置 `ZHIPU_API_KEY=...` 以启用云端语义研判。  
3. 按文档放置 ncnn、opencv-mobile、`mlc4j` 与 `libtvm4j_runtime_packed.so`。  
4. 用 Android Studio **打开本仓库根目录**，Sync 后编译 `app`。  

> 首次完整跑通端侧 LLM 需要按照 [MLC-LLM Android 文档](https://llm.mlc.ai/docs/deploy/android.html) 生成 `mlc4j`。仅验证 OCR + 云端研判时，仍需满足工程对 `mlc4j` 模块的链接要求（见 `settings.gradle`）。

## 安全与使用声明

- 本项目涉及屏幕捕获与悬浮窗等敏感能力，**仅供学习、研究与正当个人/家庭防护**。请遵守当地法律与应用商店政策。  
- 切勿提交真实密钥；若密钥曾写入过源码，请立即在服务商控制台轮换。  
- 开源版本已移除密钥硬编码，改为从 `local.properties` 注入 `BuildConfig.ZHIPU_API_KEY`。

## 许可

本仓库新增与修改代码以 [Apache License 2.0](LICENSE) 发布。第三方组件版权归原作者所有，见 [NOTICE](NOTICE)。

## 致谢

感谢 MLC-LLM、TVM、ncnn、opencv-mobile、PaddleOCR 等开源社区。本项目在其之上完成反诈场景的系统集成与工程化。
