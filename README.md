# Lumina 字幕（Lumina Captions）v1.1.0

一款本地优先的 Android AI 视频字幕与翻译应用：在不下载视频、不上传完整视频的前提下，通过 **系统内部音频采集 + 实时字幕悬浮窗** 或 **视频文件后台流水线**，完成语音识别、上下文翻译、字幕编辑与多格式导出。

- 应用名：**Lumina 字幕**
- 包名：`com.lumina.captions`（debug 构建为 `com.lumina.captions.debug`）
- 目标设备：OPPO Find X8 Ultra（ColorOS 16 / Android 16）；广泛兼容 Android 8.0+（API 26+）
- 技术栈：Kotlin 2.1 · Jetpack Compose（Material 3）· Coroutines/Flow · Room · DataStore · Android Keystore · OkHttp · Media3 ExoPlayer · WorkManager · MediaExtractor/MediaCodec · AudioPlaybackCapture
- 设计语言：**极简黑白**（参考 Apple 软件设计：深色纯黑 `#000000` / 浅色纯白 `#FFFFFF`、中性分组灰、单一系统蓝作为链接与选中强调，状态语义色仅用于成功/警告/错误；无渐变、无光晕、无发光边框）
- 默认语言：简体中文（`values/`），预留英文资源（`values-en/`）

> **直接安装**：[`dist/lumina-captions-v1.1.0.apk`](dist/lumina-captions-v1.1.0.apk)（15,967,070 bytes ≈ 15.97 MB，release 变体，APK Signature Scheme v2，本地交付使用 debug keystore 签名；商店发布请替换为私有 release keystore）。
> SHA-256：`d0c286ce8afc958a21fec09f25c4fe043964d1defdd7f5a87fe6c1aafd3f9129`

---

## 0. v1.1.0 变更亮点

- **全新极简黑白 UI**：移除霓虹渐变、Hero 光球、彩色光晕、玻璃拟态高光与渐变文字；改版首页、底部导航、全部卡片/按钮/输入/弹窗、悬浮字幕胶囊、启动页与自适应图标；同步更新所有文案。
- **AI 服务页重构为「分段 + 下拉」**：顶部分段控件切换「语音识别 / 翻译」，通过供应商下拉栏直接选择配置并查看详情卡；设置翻译 API 不再需要长距离滚动。编辑对话框保留全部模板与高级选项。
- **原生支持 OpenCode Go 翻译**：新增 `opencode_go_chat` 适配器、模板与连接/模型/翻译能力（默认 `claude-haiku-5-5`），真实 API 验证通过（详见第 2 节）。
- **端侧 ASR 调研报告**：[docs/on_device_asr.md](docs/on_device_asr.md) 系统对比 SenseVoiceSmall、Whisper、X-ASR、Moonshine、Zipformer、Vosk 等；推荐 Phase A 采用 `sherpa-onnx + SenseVoiceSmall int8` 作为可下载离线 Provider，并给出延迟预算、打包体积、许可与接入设计（**本版本仅调研，未集成运行时与模型**）。

---

## 1. 核心能力

### 模式一：实时字幕与翻译
- **内部音频采集**：`MediaProjection` + `AudioPlaybackCaptureConfiguration` + `AudioRecord`，优先捕获其他 App 的媒体/游戏音频；Android 10+ 每次会话由系统弹窗授权，Android 14+ 使用 `MediaProjectionConfig.createConfigForDefaultDisplay()` 请求整屏捕获配置。
- **麦克风备选**：对禁止捕获/DRM 的应用，由用户主动选择 `MICROPHONE` 模式；不做任何绕过。
- **VAD 动态分段**：自适应噪声门限、280 ms 预卷、静音 620 ms 收尾、最长 9.5 s 强制切分、1.7 s 临时片段；纯 Kotlin 实现并由 JVM 单测覆盖。
- **流式体验**：临时识别结果先显示，确认结果覆盖并平滑过渡；最终结果严格按顺序处理，过期临时结果自动丢弃。
- **上下文翻译**：携带最近 5 句原文/译文上下文、术语表与自定义指令。
- **静音诊断**：连续约 8.5 s 无有效能量时提示“目标应用可能禁止内部音频采集/受 DRM 保护/已静音”，可切换麦克风；不伪造字幕。
- **悬浮窗**：`TYPE_APPLICATION_OVERLAY` 极简黑白胶囊：拖动、宽度调整、字号/不透明度/最大行数/主题（黑色/白色/透明/深灰）、锁定、点击穿透、最小化为悬浮球、暂停/恢复、原文/译文/双语切换、安全区域与横竖屏适配。
- **前台服务**：常驻通知含实时状态、暂停/继续、结束按钮；应用切后台后继续运行。

### 模式二：视频文件字幕生成
- 系统文件选择器 / 分享菜单（`ACTION_SEND`，video/audio）导入；展示缩略图、时长、分辨率、大小。
- **本地音频提取**：`MediaExtractor` + `MediaCodec` 解码 → 混为 16 kHz 单声道 PCM16 → 按 10–60 秒（默认 25 秒）切片为 WAV；不上传原视频；临时音频完成后自动删除。
- **后台队列**：WorkManager + `dataSync` 前台服务，逐任务进度通知；支持暂停、继续、取消、失败重试、App 重启后自动恢复。
- **并行识别 + 断点续跑**：按服务配置的最大并发识别音频分片；每片字幕提交后再写检查点，重试/恢复幂等。
- **上下文翻译**：按 16 条一批携带前文语境翻译；已有译文不重复计费。
- **编辑与预览**：Media3 播放器同步高亮/叠加当前字幕；搜索；展开卡片编辑原文/译文/起止时间；单句**重新翻译**与**重新识别**（从原视频截取该句音频重新 ASR 并自动重译）。
- **导出**：SRT / ASS / WebVTT / TXT / JSON × 仅原文 / 仅译文 / 双语，共 15 种组合；通过系统文档选择器保存到用户指定位置。

### 多 AI 服务系统
- **ASR 适配器**：OpenAI 兼容（OpenAI Whisper / gpt-transcribe、Groq Whisper、硅基流动、自定义）、**DeepSeek ASR**（`POST /v1/tools/asr`，自动语言检测、≤120 秒 / 8 MiB、无时间戳按分片对齐）、Deepgram 预录制、Azure AI Speech Fast Transcription、Google Cloud Speech v1、阿里云百炼 `qwen3-asr-flash`（OpenAI 兼容 chat 输入音频）、离线演示 ASR。
- **翻译适配器**：**OpenCode Go**（`opencode_go_chat`，`https://opencode.ai/inference/go/openai/v1`，OpenAI 兼容网关，一个 Key 调用 Claude/GPT/GLM/DeepSeek 等）、OpenAI 兼容 Chat（DeepSeek、OpenAI、通义千问、智谱 GLM、MiniMax、OpenRouter、硅基流动、自定义）、Google Gemini 原生 `generateContent`、Anthropic Claude 原生 Messages、离线演示翻译。
- **独立配置与切换**：识别与翻译分别维护配置、激活项与备用服务；支持多条配置、保存/编辑/删除/测试连接/获取模型列表。AI 服务页使用「ASR/翻译分段 + 供应商下拉 + 详情卡」，一屏完成切换。
- **可配置项**：名称、适配器、Base URL、模型 ID、API Key、超时、最大并发、音频分段长度、重试次数、自定义请求头、提示词、API 版本、JSON 模式、tokens 参数名与上限、费用单价、备用模型。
- **弹性策略**：401/402/403/429/5xx/超时/网络错误分类；429 区分限流（退避重试、尊重 `Retry-After`）与配额耗尽（不重试）；5xx/超时/网络错误按配置指数退避；主服务失败后自动切换备用模型；HTTP 200 内嵌错误（OpenRouter、MiniMax `base_resp` 等）识别；OpenAI 兼容请求在 400 时自动降级 JSON 模式 / token 参数 / temperature。
- **用量与费用**：记录音频秒数/翻译 tokens/估算费用；支持每月消费上限，达到上限后阻止真实 AI 请求并明确提示；演示模式零费用且不受限。
- **离线演示模式**：首次安装默认激活两条内置演示服务（示例双语词库，不发起网络请求、零费用），用于无 Key 体验完整流程；所有真实服务模板默认未激活，需填写 API Key 后启用，界面明确标注“演示模式”。

### 隐私与安全
- API Key 使用 **Android Keystore 内不可导出的 AES-256-GCM 密钥** 加密，密文单独保存在应用私有 `SharedPreferences`（`v1:iv:ciphertext`）；Room、日志、系统备份均不含明文 Key。
- 所有真实 AI 服务强制 `https://`；屏蔽系统明文流量（`networkSecurityConfig` + `usesCleartextTraffic=false`）。
- 实时字幕临时 WAV 每次请求后立即删除；实时字幕历史仅保存在会话内存（最多 40 条）；视频任务临时音频完成后删除。
- 日志与错误信息展示前对疑似 Key/Token 进行脱敏；未引入任何日志拦截器打印请求头。
- UI 明确告知数据发往哪个服务商；权限引导逐项说明用途与降级策略。

---

## 2. 真实 API 验证（v1.1.0 新增：OpenCode Go）

使用用户提供的 OpenCode Go Key，仅通过环境变量/应用内 Keystore 使用，未写入源码、文档、日志或 APK；验证后已 `pm clear` 清除模拟器应用数据：

- **临时 live 测试（生产适配器 `OpenCodeGoTranslator`）**：`/models` 返回 **40 个模型**（含 `claude-haiku-5-5`、`gpt-6-luna`、`glm-5.3-flash` 等）；`testConnection` 耗时 **362 ms**；`claude-haiku-5-5` 翻译 2 句英文字幕（含术语表 `Lumina→流光字幕`）耗时 **1,062 ms**，usage `541 in / 80 out`，输出：
  - `大家好，欢迎来到流光字幕。`
  - `今天我们将用真实的字幕翻译来测试 OpenCode Go 网关。`
- **模拟器 release APK 内验证**：AI 服务 → 翻译分段 → OpenCode Go → 编辑填入 Key → 测试连接成功（返回 40 个模型）→ 保存并启用（密钥状态“已由 Keystore 加密保存”）；导入 12.8 s WAV，使用演示 ASR + OpenCode Go 翻译，后台任务完成并生成 2 条中文字幕（模拟器网络下 `testConnection` 约 7.4 s）。
- 截图：[`screenshots/03c_providers_opencode.png`](screenshots/03c_providers_opencode.png)、[`screenshots/09_opencode_active.png`](screenshots/09_opencode_active.png)、[`screenshots/10_opencode_translation_editor.png`](screenshots/10_opencode_translation_editor.png)。

> 此前 v1.0.1 已真实验证 DeepSeek ASR（`POST /v1/tools/asr`）+ `deepseek-flash` 翻译，结果保留在 [CHANGELOG.md](CHANGELOG.md)。**在对话中公开过的 DeepSeek 与 OpenCode Go Key 均建议尽快轮换。**

---

## 3. 页面截图（v1.1.0 极简黑白界面）

> 截图目录：[`screenshots/`](screenshots/)（13 张，1440×3168 原始分辨率）。除 `09` / `10` 为同一 v1.1.0 候选构建的真实 OpenCode Go 验证过程外，其余均来自最终 `dist/lumina-captions-v1.1.0.apk` 在 `oppo_find_x8_ultra` AVD（Android 16/17 模拟器，竖屏）上的实际运行。

| 首页 | AI 服务（ASR 分段 + 下拉） | ASR 供应商下拉 |
|---|---|---|
| ![首页](screenshots/01_home.png) | ![ASR](screenshots/02_providers_asr.png) | ![ASR 下拉](screenshots/02b_providers_asr_dropdown.png) |

| AI 服务（翻译分段） | 翻译供应商下拉（含 OpenCode Go） | 选中 OpenCode Go |
|---|---|---|
| ![翻译](screenshots/03_providers_translation.png) | ![翻译下拉](screenshots/03b_providers_translation_dropdown.png) | ![OpenCode Go](screenshots/03c_providers_opencode.png) |

| 视频翻译 | 实时字幕待机 | 实时运行 + 悬浮窗 |
|---|---|---|
| ![视频](screenshots/04_video.png) | ![实时](screenshots/06_realtime.png) | ![运行](screenshots/07_realtime_running.png) |

| 悬浮字幕胶囊 | 设置 | OpenCode Go 已启用 | OpenCode Go 真实翻译结果 |
|---|---|---|---|
| ![悬浮窗](screenshots/08_overlay.png) | ![设置](screenshots/05_settings.png) | ![启用](screenshots/09_opencode_active.png) | ![结果](screenshots/10_opencode_translation_editor.png) |

> `07_realtime_running.png` / `08_overlay.png` 中模拟器为 `-no-audio`，因此出现预期的静音诊断提示；悬浮窗由真实 `RealtimeCaptionService` 附着并由 `SubtitleOverlayView` 原生绘制。`10_opencode_translation_editor.png` 中原文来自内置演示 ASR 的日语示例词库，中文译文由真实 OpenCode Go 翻译生成。

---

## 4. 快速开始

1. 安装 `dist/lumina-captions-v1.1.0.apk`（允许安装未知来源应用）。
2. 首次打开按「权限与后台设置」授权：
   - **录音权限**：内部音频采集（Android 10+ 同样要求）与麦克风备选都需要；
   - **悬浮窗权限**：跨应用悬浮字幕；
   - **通知权限**：前台服务状态、暂停/结束入口、视频任务进度；
   - **电池优化 / 后台运行**：ColorOS 上按页面引导设置「允许后台运行、自启动、最近任务锁定」，避免锁屏后被冻结。
3. 无 API Key 时默认使用 **演示模式**：直接体验实时字幕（模拟器无声音输入时会提示静音）与视频字幕全流程。
4. 接入真实 AI：进入「AI 服务」→ 顶部切换「语音识别」或「翻译」→ 点击「添加」或在下拉栏选择已有配置 → 填入 API Key →「测试连接」→「保存并启用」。
   - **推荐 OpenCode Go 翻译**：翻译分段 → 添加/选择「OpenCode Go」→ 保持默认 Base URL `https://opencode.ai/inference/go/openai/v1`、模型 `claude-haiku-5-5` → 填入 `oc_sk_…` Key。
   - **推荐 DeepSeek ASR**：语音识别分段 →「DeepSeek ASR」模板 → Base URL `https://api.deepseek.com` → 填入 DeepSeek Key。
5. 更多配置与排障见 [docs/user_guide.md](docs/user_guide.md)、[docs/api_providers.md](docs/api_providers.md)。

---

## 5. 从源码构建

环境（本机已验证）：
- JDK 21：`D:\andriod_studio\jbr`（OpenJDK 21.0.10）
- Android SDK：`D:\andriod_sdk`（Platform `android-36.1`，Build-Tools 36.1.0，Platform-Tools 37.0.0）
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
# 输出：app/build/outputs/apk/release/app-release.apk → dist/lumina-captions-v1.1.0.apk
```

> **Windows 中文路径说明**：工程目录 `AI字幕` 含非 ASCII 字符。`gradle.properties` 已设置 `android.overridePathCheck=true`，编译/打包 APK 均正常；但 Gradle 的 `testDebugUnitTest` 测试工作进程在含中文的 classpath 下会 `ClassNotFoundException`。单元测试请在 ASCII 路径副本中运行（步骤见 [docs/testing_report.md](docs/testing_report.md)），源码无需修改。

---

## 6. 工程结构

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
│   ├── asr/                               # OpenAI 兼容、DeepSeek、Deepgram、Azure、Google、阿里云、Mock
│   └── translate/                         # OpenAI 兼容、OpenCode Go、Gemini、Anthropic、Mock、JSON 解析器
├── audio/                                # WAV、MonoResampler、AudioExtractor、AudioClipExtractor、OnlineVadSegmenter
├── realtime/                              # 实时状态总线、管线、AudioPlaybackCapture/麦克风、前台服务
├── overlay/                               # 悬浮窗控制器与原生 Canvas 黑白悬浮字幕视图
├── video/                                 # VideoProcessor、VideoTaskWorker、TaskScheduler
├── ui/                                    # 主题、极简组件、导航与各页面 ViewModel/Screen
└── util/                                  # 通知、视频元数据、格式化、导航/导入总线
app/src/debug/                              # 仅 debug 构建：测试用合成语音注入广播接收器（release 不包含）
app/src/test/                               # 81 项离线 JVM 单元测试（含 8 项 OpenCode Go 适配器测试）
docs/                                       # 架构、Provider、UI、兼容性、测试、用户指南、端侧 ASR 调研
```

---

## 7. 测试与已知限制（摘要）

- **JVM 单元测试**：**81 项离线测试全部通过**（VAD 9、字幕格式 10、DeepSeek ASR 10、Provider 解析/错误分类 16、翻译 JSON 解析 13、MockWebServer 适配器合约 15、OpenCode Go 8）。在 ASCII 路径副本 `D:/lumina_test_copy` 运行。
- **真实 API 验证**：
  - **OpenCode Go（v1.1.0）**：临时 live 测试 1/1 通过（40 个模型、`claude-haiku-5-5` 翻译 1.06 s、术语表生效）；release APK 内配置→测试连接→保存启用→视频任务翻译端到端通过。
  - **DeepSeek（v1.0.1）**：DeepSeek ASR 12.8 s 英文语音准确转写（`duration_ms=12800`）；`deepseek-flash` 中文翻译；release APK 内端到端通过（v1.0.1 记录保留）。
- **模拟器实测（Android 16/17 AVD，API 37.2）**：
  - v1.1.0 release 安装启动、极简黑白首页、AI 服务分段/下拉/详情卡、OpenCode Go 配置与启用、视频导入与后台任务、实时字幕授权与前台服务、悬浮窗黑白胶囊附着/拖动、静音诊断。
  - 验证后执行 `pm clear com.lumina.captions`，清除加密 Key 与测试数据。
- **未验证项（如实说明）**：
  - 未在 **OPPO Find X8 Ultra / ColorOS 16 真机**验证权限路径、后台保活、真实内部音频捕获与延迟。
  - 实时字幕使用真实 API 的直播音频延迟未测；实时字幕真实音频 + 真实 ASR/翻译端到端仍待真机。
  - 除 DeepSeek 与 OpenCode Go 外，其余服务商（OpenAI/Groq/Deepgram/Azure/Google/阿里云/Gemini/Claude/Qwen/GLM/MiniMax/OpenRouter/SiliconFlow）尚未用有效 Key 实测；适配器由单测/MockWebServer 覆盖。
  - 30 分钟以上长视频、断网恢复、真实暂停/继续竞态、真实日语/中文语音质量未测。
  - 端侧 ASR 仅完成调研（`sherpa-onnx + SenseVoiceSmall`），**尚未集成**；SenseVoice 为自定义 FunASR 模型许可，分发前需确认。
- 已知限制：内部音频采集受系统策略约束（禁止捕获应用、DRM、通话/通知音等无法采集）；MKV/MOV 可解码性取决于设备系统解码器；实时延迟受服务商与网络影响。

完整测试矩阵与证据见 [docs/testing_report.md](docs/testing_report.md)，后续计划见 [PROGRESS.md](PROGRESS.md)，端侧 ASR 方案见 [docs/on_device_asr.md](docs/on_device_asr.md)。

---

## 8. 文档索引

- [AGENTS.md](AGENTS.md) — 项目上下文记忆（架构决策、进度、已知问题、会话快照）
- [PROGRESS.md](PROGRESS.md) — 分阶段进度与待办
- [PROJECT_STATE.json](PROJECT_STATE.json) — 机器可读项目状态
- [CHANGELOG.md](CHANGELOG.md) — 版本记录
- [docs/architecture.md](docs/architecture.md) — 分层架构、数据流、状态机、检查点与安全设计
- [docs/api_providers.md](docs/api_providers.md) — 各 AI 服务接口契约、模板与适配器映射（含 OpenCode Go 2026-12-23 核对）
- [docs/ui_design.md](docs/ui_design.md) — 极简黑白设计系统、页面与交互规范
- [docs/on_device_asr.md](docs/on_device_asr.md) — 端侧 ASR 模型与运行时调研（SenseVoice / Whisper / sherpa-onnx 等）
- [docs/coloros_compatibility.md](docs/coloros_compatibility.md) — Android 16 / ColorOS 16 权限、音频采集与兼容性调研
- [docs/testing_report.md](docs/testing_report.md) — 测试方法、结果、证据与未验证项
- [docs/user_guide.md](docs/user_guide.md) — 安装、API 配置、ColorOS 权限、使用与故障排查教程

---

## 9. 隐私声明

Lumina 字幕不内置任何共享 API Key，也不收集遥测数据。所有网络请求仅发往用户自行配置的 AI 服务商（或内置于 debug 构建的离线演示词库）。视频与音频解码在本机完成，仅识别所需音频分片与翻译所需文本会发送给已启用的服务商。使用本软件时请遵守所在地法律及各平台服务条款。
