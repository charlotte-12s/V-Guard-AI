# 系统架构

> 脱敏摘编。描述的是逻辑架构，不等同于全部类图细节。

## 一句话结构

```text
MediaProjection 周期截帧
        ↓
NCNN + PP-OCR 提取屏幕文本（像素在内存短暂存在后释放）
        ↓
云端语义风控（主路径，OpenAI 兼容 HTTPS，仅传文本）
   或 端侧 MLC-LLM 降级（弱网 / 纯离线）
        ↓
风险等级 + 摘要 → 全屏 Overlay 熔断 / 日志展示
```

## 分层职责

| 层 | 职责 | 关键实现线索 |
|----|------|----------------|
| 感知 | 截帧、OCR、节拍与背压 | `ScreenCaptureService`、`VisionCore`、`native-lib.cpp` |
| 认知 | 语义研判、短提示模板、失败隔离 | 云端 API / MLC Engine |
| 阻断 | 可撤销全屏告警、日志 | `TYPE_APPLICATION_OVERLAY` |
| 交互 | 老人端 / 子女端入口、适老化 UI | Compose 界面 |

## 数据边界

- **默认：** 不上传截图像素。  
- **云端输入：** OCR 文本 + 必要参数。  
- **失败路径：** 推理/解析失败不触发告警、不写「危险」业务日志，避免误报洪泛。  
- **背压：** 上一轮 OCR/研判未完成则跳过本轮截帧，限制延迟上界。

## 运行形态

- 前台服务驻留，配合系统截屏授权。  
- 高危时拉起全屏遮罩，用户可一键解除。  
- 配置化：模型版本、提示词、门控阈值可迭代，便于审计与回滚。

## 与开源目录的对应

| 能力 | 仓库位置 |
|------|----------|
| 巡航与熔断 | `app/src/main/java/.../ScreenCaptureService.kt` |
| OCR JNI | `app/src/main/cpp/native-lib.cpp` |
| OCR 模型 | `app/src/main/assets/PP_OCR*` |
| 端侧 LLM 配置 | `app/src/main/assets/mlc-app-config.json` |
| 依赖补齐 | `scripts/setup-dependencies.md` |
