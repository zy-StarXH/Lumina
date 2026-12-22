# Lumina 字幕（Lumina Captions）v1.0.1

一款本地优先的 Android AI 视频字幕与翻译应用：在不下载视频、不上传完整视频的前提下，通过 **系统内部音频采集 + 实时字幕悬浮窗** 或 **视频文件后台流水线**，完成语音识别、上下文翻译、字幕编辑与多格式导出。

- 应用名：**Lumina 字幕**
- 包名：`com.lumina.captions`（debug 构建为 `com.lumina.captions.debug`）
- 目标设备：OPPO Find X8 Ultra（ColorOS 16 / Android 16）；广泛兼容 Android 8.0+（API 26+）
- 技术栈：Kotlin 2.1 · Jetpack Compose（Material 3）· Coroutines/Flow · Room · DataStore · Android Keystore · OkHttp · Media3 ExoPlayer · WorkManager · MediaExtractor/MediaCodec · AudioPlaybackCapture
- 设计语言：原创 **Liquid Glass** 液态玻璃体系（磨砂渐变、边缘高光、折射光带、大圆角、胶囊控件、按压光晕）
- 默认语言：简体中文（`values/`），预留英文资源（`values-en/`）

> **直接安装**：[`dist/lumina-captions-v1.0.1.apk`](dist/lumina-captions-v1.0.1.apk)（15.98 MB，release 变体，APK Signature Scheme v2，本地交付使用 debug keystore 签名；商店发布请替换为私有 release keystore）。
> SHA-256：`d9187f4ef8efbf81ab846198fe772aecdf8aa93e2147c8101c3e229a69a26bbe`

---

## 1. 核心能力

### 模式一：实时字幕与翻译
- **内部音频采集**：`MediaProjection` + `AudioPlaybackCaptureConfiguration` + `AudioRecord`，优先捕获其他 App 的媒体/游戏音频；Android 10+ 每次会话由系统弹窗授权，Android 14+ 使用 `MediaProjectionConfig.createConfigForDefaultDisplay()` 请求整屏捕获配置。
- **麦克风备选**：对禁止捕获/DRM 的应用，由用户主动选择 `MICROPHONE` 模式；不做任何绕过。
- **VAD 动态分段**：自适应噪声门限、280 ms 预卷、静音 620 ms 收尾、最长 9.5 s 强制切分、1.7 s 临时片段；纯 Kotlin 实现并由 JVM 单测覆盖。
- **流式体验**：临时识别结果先显示，确认结果覆盖并平滑过渡；最终结果严格按顺序处理，过期临时结果自动丢弃。
- **上下文翻译**：携带最近 5 句原文/译文上下文、术语表与自定义指令。
- **静音诊断**：连续约 8.5 s 无有效能量时提示“目标应用可能禁止内部音频采集/受 DRM 保护/已静音”，可切换麦克风；不伪造字幕。
- **悬浮窗**：`TYPE_APPLICATION_OVERLAY` 液态玻璃胶囊：拖动、宽度调整、字号/不透明度/最大行数/主题、锁定、点击穿透、最小化为悬浮球、暂停/恢复、原文/译文/双语切换、安全区域与横竖屏适配。
- **前台服务**：常驻通知含实时状态、暂停/继续、结束按钮；应用切后台后继续运行。

### 模式二：视频文件字幕生成
- 系统文件选择器 / 分享菜单（`ACTION_SEND`，video/audio）导入；展示缩略图、时长、分辨率、大小。
- **本地音频提取**：`MediaExtractor` + `MediaCodec` 解码 → 混为 16 kHz 单声道 PCM16 → 按 15–40 秒（默认 25 秒）切片为 WAV；不上传原视频；临时音频完成后自动删除。
- **后台队列**：WorkManager + `dataSync` 前台服务，逐任务进度通知；支持暂停、继续、取消、失败重试、App 重启后自动恢复。
- **并行识别 + 断点续跑**：按服务配置的最大并发识别音频分片；每片字幕提交后再写检查点，重试/恢复幂等。
- **上下文翻译**：按 16 条一批携带前文语境翻译；已有译文不重复计费。
- **编辑与预览**：Media3 播放器同步高亮/叠加当前字幕；搜索；展开卡片编辑原文/译文/起止时间；单句**重新翻译**与**重新识别**（从原视频截取该句音频重新 ASR 并自动重译）。
- **导出**：SRT / ASS / WebVTT / TXT / JSON × 仅原文 / 仅译文 / 双语，共 15 种组合；通过系统文档选择器保存到用户指定位置。

### 多 AI 服务系统
- **ASR 适配器**：OpenAI 兼容（OpenAI Whisper / gpt-transcribe、Groq Whisper、硅基流动、自定义）、**DeepSeek ASR**（`POST /v1/tools/asr`，自动语言检测、≤120 秒 / 8 MiB、无时间戳按分片对齐）、Deepgram 预录制、Azure AI Speech Fast Transcription、Google Cloud Speech v1、阿里云百炼 `qwen3-asr-flash`（OpenAI 兼容 chat 输入音频）、离线演示 ASR。
- **翻译适配器**：OpenAI 兼容 Chat（DeepSeek、OpenAI、通义千问、智谱 GLM、MiniMax、OpenRouter、硅基流动、自定义）、Google Gemini 原生 `generateContent`、Anthropic Claude 原生 Messages、离线演示翻译。
- **独立配置与切换**：识别与翻译分别维护配置、激活项与备用服务；支持多条配置、保存/编辑/删除/测试连接/获取模型列表。
- **可配置项**：名称、适配器、Base URL、模型 ID、API Key、超时、最大并发、音频分段长度、重试次数、自定义请求头、提示词、API 版本、JSON 模式、tokens 参数名与上限、费用单价、备用模型。
- **弹性策略**：401/402/403/429/5xx/超时/网络错误分类；429 区分限流（退避重试、尊重 `Retry-After`）与配额耗尽（不重试）；5xx/超时/网络错误按配置指数退避；主服务失败后自动切换备用模型；HTTP 200 内嵌错误（OpenRouter、MiniMax `base_resp` 等）识别。
- **用量与费用**：记录音频秒数/翻译 tokens/估算费用；支持每月消费上限，达到上限后阻止真实 AI 请求并明确提示；演示模式零费用且不受限。
- **离线演示模式**：首次安装默认激活两条内置演示服务（示例双语词库，不发起网络请求、零费用），用于无 Key 体验完整流程；所有真实服务模板默认未激活，需填写 API Key 后启用，界面明确标注“演示模式”。

### 隐私与安全
- API Key 使用 **Android Keystore 内不可导出的 AES-256-GCM 密钥** 加密，密文单独保存在应用私有 `SharedPreferences`（`v1:iv:ciphertext`）；Room、日志、系统备份均不含明文 Key。
- 所有真实 AI 服务强制 `https://`；屏蔽系统明文流量（`networkSecurityConfig` + `usesCleartextTraffic=false`）。
- 实时字幕临时 WAV 每次请求后立即删除；实时字幕历史仅保存在会话内存（最多 40 条）；视频任务临时音频完成后删除。
- 日志与错误信息展示前对疑似 Key/Token 进行脱敏；未引入任何日志拦截器打印请求头。
- UI 明确告知数据发往哪个服务商；权限引导逐项说明用途与降级策略。

---

## 2. 页面截图

> 截图目录：[`screenshots/`](screenshots/)（27 张）。除特别说明外，均来自发布版 APK 在 `oppo_find_x8_ultra` AVD（Android 16/17 模拟器，1440×3168 竖屏）上的实际运行；`23*` 三张为 v1.0.1 真实 DeepSeek API 验证截图。

| 首页 | 实时字幕（待机） | 系统授权 |
|---|---|---|
| ![首页](screenshots/01_home.png) | ![实时字幕](screenshots/03_realtime_ready.png) | ![授权](screenshots/03b_projection_consent.png) |

| 实时运行 + 悬浮窗 | 悬浮字幕（临时识别→确认） | 跨应用悬浮字幕 |
|---|---|---|
| ![运行](screenshots/04_realtime_running.png) | ![悬浮字幕](screenshots/06_overlay_subtitles.png) | ![跨应用](screenshots/07_overlay_cross_app.png) |

| 视频导入预览 | 后台处理中 | 队列完成 |
|---|---|---|
| ![导入](screenshots/08_video_import_preview.png) | ![处理中](screenshots/09_video_processing.png) | ![完成](screenshots/10_video_completed.png) |

| 字幕编辑与播放器 | 单句编辑 | 导出对话框 |
|---|---|---|
| ![编辑](screenshots/11_editor.png) | ![单句编辑](screenshots/12_editor_edit.png) | ![导出](screenshots/13_export_dialog.png) |

| AI 服务列表 | 服务配置编辑 | 权限与兼容性引导 |
|---|---|---|
| ![服务](screenshots/14_providers.png) | ![配置](screenshots/15_provider_editor.png) | ![权限](screenshots/21_permissions.png) |

| 设置（深色） | 悬浮窗样式 | 用量与费用 | 设置（浅色） |
|---|---|---|---|
| ![设置](screenshots/16_settings.png) | ![样式](screenshots/17_settings_overlay_style.png) | ![用量](screenshots/18_settings_usage.png) | ![浅色](screenshots/20_settings_light.png) |

更多截图：`05_realtime_silence_warning.png`（静音诊断）、`15b_provider_missing_key.png`（缺少 Key 提示）、`15c_provider_live_401.png`（真实 Groq 端点 401 错误处理）、`19_settings_privacy.png`（隐私与数据管理）、`22_permissions_device.png`（设备检查）、`23_deepseek_asr_real_editor.png`（真实 DeepSeek ASR+翻译结果）、`23b/23c`（DeepSeek ASR/翻译启用状态）。

> 说明：`06_overlay_subtitles.png` 与 `07_overlay_cross_app.png` 的演示字幕由 debug 构建的测试广播向实时流水线注入合成语音分片，经**真实** `RealtimePipeline → 演示 ASR/翻译网关 → 悬浮窗` 渲染；`20_settings_light.png` 取自 debug 构建。其余截图取自 release APK。详见 [docs/testing_report.md](docs/testing_report.md)。

---

### DeepSeek ASR + DeepSeek 翻译真实链路实测（v1.0.1）

使用真实 DeepSeek API Key 在模拟器 release APK 内完成：DeepSeek ASR（`POST /v1/tools/asr`）→ DeepSeek `deepseek-flash` 翻译。输入为 12.8 秒英文语音 WAV（系统 TTS 生成），输出：

- 原文：`Hello everyone, welcome to Lumina Captions. Today we are testing DeepSeek speech recognition with a real audio clip. Please enjoy the video.`
- 译文：`大家好，欢迎来到 Lumina Captions。今天我们正在用一段真实音频测试 DeepSeek 的语音识别功能。请欣赏视频。`
- 后台任务耗时约 6 秒（模拟器）；字幕时间轴 `00:00.0 → 00:12.8`（DeepSeek 返回 `duration_ms=12800`，无分段时间戳）。

| 真实 ASR + 翻译结果 | DeepSeek ASR 已启用 | DeepSeek 翻译已启用 |
|---|---|---|
| ![DeepSeek 实测](screenshots/23_deepseek_asr_real_editor.png) | ![ASR 启用](screenshots/23b_providers_asr_active.png) | ![翻译启用](screenshots/23c_providers_translation_active.png) |

> 验证细节与命令见 [docs/testing_report.md](docs/testing_report.md) 第 2.1 / 4.4 节；Key 仅通过环境变量/应用内 Keystore 加密存储使用，未写入源码、文档、日志或 APK，验证后已清除模拟器应用数据。**请轮换在对话中公开过的 Key。**

---

## 3. 快速开始

1. 安装 `dist/lumina-captions-v1.0.1.apk`（允许安装未知来源应用）。
2. 首次打开按「权限与兼容性引导」授权：
   - **录音权限**：内部音频采集（Android 10+ 同样要求）与麦克风备选都需要；
   - **悬浮窗权限**：跨应用悬浮字幕；
   - **通知权限**：前台服务状态、暂停/结束入口、视频任务进度；
   - **电池优化 / 后台运行**：ColorOS 上按页面引导设置「允许后台运行、自启动、最近任务锁定」，避免锁屏后被冻结。
3. 无 API Key 时默认使用 **演示模式**：直接体验实时字幕（emulator 无声音输入时会提示静音）与视频字幕全流程。
4. 接入真实 AI：进入「AI 服务」→ 选择预设模板或自定义 → 填写 API Key →「测试连接」→「保存并启用」。识别与翻译可分别启用（已实测：**DeepSeek ASR** 识别 + **DeepSeek** 翻译；亦可识别用 Groq/OpenAI/SiliconFlow 等、翻译用 DeepSeek）；建议为两者都配置一个**备用服务**。
5. 更详细的 API 配置教程与使用说明见 [docs/user_guide.md](docs/user_guide.md)、[docs/api_providers.md](docs/api_providers.md)。

---

## 4. 从源码构建

环境（本机已验证）：
- JDK 21：`D:\andriod_studio\jbr`（OpenJDK 21.0.10）
- Android SDK：`D:\andriod_sdk`（Platform `android-36.1` = Android 16 API 36.1，Build-Tools 36.1.0，Platform-Tools 37.0.0）
- Gradle Wrapper 8.13；AGP 8.13.2；Kotlin 2.1.21；KSP 2.1.21-2.0.1
- 模拟器 AVD：`oppo_find_x8_ultra`

```bash
# Git Bash / PowerShell
export JAVA_HOME=/d/andriod_studio/jbr
export PATH="$JAVA_HOME/bin:$PATH"

# Debug APK
./gradlew :app:assembleDebug

# Release APK（本地交付签名使用 debug keystore；商店发布请替换签名配置）
./gradlew :app:assembleRelease
# 输出：app/build/outputs/apk/release/app-release.apk → dist/lumina-captions-v1.0.1.apk
```

> **Windows 中文路径说明**：工程目录 `AI字幕` 含非 ASCII 字符。`gradle.properties` 已设置 `android.overridePathCheck=true`，编译/打包 APK 均正常；但 Gradle 的 `testDebugUnitTest` 测试工作进程在含中文的 classpath 下会 `ClassNotFoundException`。单元测试请在 ASCII 路径副本中运行（步骤见 [docs/testing_report.md](docs/testing_report.md)），源码无需修改。

---

## 5. 工程结构

```text
app/src/main/java/com/lumina/captions/
├── LuminaApp.kt / MainActivity.kt        # Application、Edge-to-Edge、分享/通知跳转、高刷新率策略
├── di/AppContainer.kt                    # 手工依赖注入容器（数据库、仓库、网关、调度器）
├── domain/model/                         # 领域模型、语言表、Provider 模板与协议常量
├── domain/subtitle/SubtitleFormatter.kt  # SRT/ASS/VTT/TXT/JSON 生成（纯 Kotlin，可单测）
├── data/db/                              # Room 实体、DAO、数据库
├── data/prefs/SettingsRepository.kt      # DataStore 设置（含悬浮窗与语言偏好）
├── data/security/SecretVault.kt          # Android Keystore AES-256-GCM 密钥库
├── data/repo/                            # Provider / Usage / Task 仓库
├── provider/                              # 错误分类、HTTP 适配、AiGateway（重试/降级/限额/用量）
│   ├── asr/                               # OpenAI 兼容、Deepgram、Azure、Google、阿里云、Mock
│   └── translate/                         # OpenAI 兼容、Gemini、Anthropic、Mock、JSON 解析器
├── audio/                                # WAV、MonoResampler、AudioExtractor、AudioClipExtractor、OnlineVadSegmenter
├── realtime/                              # 实时状态总线、管线、AudioPlaybackCapture/麦克风、前台服务
├── overlay/                               # 悬浮窗控制器与原生 Canvas 液态玻璃视图
├── video/                                 # VideoProcessor、VideoTaskWorker、TaskScheduler
├── ui/                                    # 主题、液态玻璃组件、导航与各页面 ViewModel/Screen
└── util/                                  # 通知、视频元数据、格式化、导航/导入总线
app/src/debug/                              # 仅 debug 构建：测试用合成语音注入广播接收器（release 不包含）
app/src/test/                               # 73 项离线 JVM 单元测试（含 10 项 DeepSeek ASR 适配器测试）
docs/                                       # 架构、Provider、UI、兼容性、测试、用户指南
```

---

## 6. 测试与已知限制（摘要）

- **JVM 单元测试**：**73 项离线测试全部通过**（VAD 9、字幕格式 10、DeepSeek ASR 适配器 10、Provider 解析/错误分类 16、翻译 JSON 解析 13、MockWebServer 适配器合约 15）。
- **真实 DeepSeek API 验证（4 项 live 测试 + App 端到端）**：DeepSeek ASR 识别 12.8 s 英文语音（返回准确转写，`duration_ms=12800`）；DeepSeek `deepseek-flash` 翻译（含上下文/术语表，输入 405 / 输出 244 tokens）；App 内配置 DeepSeek ASR + DeepSeek 翻译，导入语音 WAV 后台生成 1 条英文原文 + 中文译文，耗时约 6 s（模拟器）；无效 Groq Key 真实 401 错误映射通过。
- **模拟器实测（Android 16/17 AVD，API 37.2）**：
  - Release APK 安装启动、页面导航、分享/文件选择器导入、MediaProjection 授权、前台服务与通知、悬浮窗（拖动、暂停、悬浮球、跨应用显示）、视频任务后台处理/重启恢复、编辑器、导出 SRT 并通过系统保存、Keystore 加密与 DB 无机密校验均通过。
  - 真实 Groq 端点无效 Key 测试返回 401 并正确映射提示（`15c_provider_live_401.png`）。
  - **真实 DeepSeek 全链路**：App 内保存并启用 DeepSeek ASR（静音探针测试 807 ms）+ DeepSeek 翻译（模型列表 2 个，516 ms），导入英文语音 WAV（12.8 s）后台生成「Hello everyone, welcome to Lumina Captions…」→「大家好，欢迎来到 Lumina Captions。今天我们正在用一段真实音频测试 DeepSeek 的语音识别功能。请欣赏视频。」，见 `23_deepseek_asr_real_editor.png`、`23b_providers_asr_active.png`、`23c_providers_translation_active.png`。
  - 模拟器 `-no-audio` 下内部音频采集为静音，静音约 8.5 s 后正确给出降级提示；真实视频音频捕获未在真机验证。
- **未验证项（必须如实说明）**：
  - 除 DeepSeek（英文合成语音、ASR + 翻译、文件/后台链路）与真实 Groq 401 错误路径外，其余服务商（OpenAI/Groq ASR、Deepgram、Azure、Google、阿里云、Gemini、Anthropic、Qwen、GLM、MiniMax、OpenRouter、SiliconFlow）**尚未用有效 Key 实测**；其适配器已由单测/MockWebServer 覆盖。实时字幕使用真实 API 的直播音频延迟未测。
  - 未在 **OPPO Find X8 Ultra / ColorOS 16 真机**上验证权限路径、后台保活、实机音质与延迟；当前结论来自模拟器与官方文档。
  - 未完成真实 30 分钟以上长视频、网络中断恢复、真实暂停/继续竞态与麦克风拾音的真机测试。
- 已知限制：内部音频采集受系统策略约束（禁止捕获应用、DRM、通话/通知音等无法采集）；MKV/MOV 可解码性取决于设备系统解码器；实时延迟受服务商与网络影响，未虚报固定 1–3 秒指标。

完整测试矩阵与证据见 [docs/testing_report.md](docs/testing_report.md)，后续计划见 [PROGRESS.md](PROGRESS.md)。

---

## 7. 文档索引

- [AGENTS.md](AGENTS.md) — 项目上下文记忆（架构决策、进度、已知问题、会话快照）
- [PROGRESS.md](PROGRESS.md) — 分阶段进度与待办
- [PROJECT_STATE.json](PROJECT_STATE.json) — 机器可读项目状态
- [CHANGELOG.md](CHANGELOG.md) — 版本记录
- [docs/architecture.md](docs/architecture.md) — 分层架构、数据流、状态机、检查点与安全设计
- [docs/api_providers.md](docs/api_providers.md) — 各 AI 服务接口契约、模板与适配器映射（2026-12-21 官方文档核对）
- [docs/ui_design.md](docs/ui_design.md) — Liquid Glass 设计系统、页面与交互动效规范
- [docs/coloros_compatibility.md](docs/coloros_compatibility.md) — Android 16 / ColorOS 16 权限、音频采集与兼容性调研
- [docs/testing_report.md](docs/testing_report.md) — 测试方法、结果、证据与未验证项
- [docs/user_guide.md](docs/user_guide.md) — 安装、API 配置、ColorOS 权限、使用与故障排查教程

---

## 8. 隐私声明

Lumina 字幕不内置任何共享 API Key，也不收集遥测数据。所有网络请求仅发往用户自行配置的 AI 服务商（或内置于 debug 构建的离线演示词库）。视频与音频解码在本机完成，仅识别所需音频分片与翻译所需文本会发送给已启用的服务商。使用本软件时请遵守所在地法律及各平台服务条款。
