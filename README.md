# Lumina 字幕（Lumina Captions）v1.4.1

一款本地优先的 Android AI 视频字幕与翻译应用：在不下载视频、不上传完整视频的前提下，通过 **系统内部音频采集 + 实时字幕悬浮窗** 或 **视频文件后台流水线**，完成语音识别、上下文翻译、字幕编辑与多格式导出。

- 应用名：**Lumina 字幕**
- 包名：`com.lumina.captions`（debug 构建为 `com.lumina.captions.debug`）
- 目标设备：OPPO Find X8 Ultra（ColorOS 16 / Android 16）；广泛兼容 Android 8.0+（API 26+）
- 技术栈：Kotlin 2.1 · Jetpack Compose（Material 3）· Coroutines/Flow · Room · DataStore · Android Keystore · OkHttp · Media3 ExoPlayer · WorkManager · MediaExtractor/MediaCodec · AudioPlaybackCapture
- 本地 AI：**sherpa-onnx 端侧 ASR**（可选下载 SenseVoiceSmall / Whisper Tiny / Whisper Base int8 模型，离线识别）
- 设计语言：**极简黑白**（参考 Apple 软件设计：深色纯黑 `#000000` / 浅色纯白 `#FFFFFF`、中性分组灰、单一系统蓝作为链接与选中强调，状态语义色仅用于成功/警告/错误；无渐变、无光晕、无发光边框）
- 默认语言：简体中文（`values/`），预留英文资源（`values-en/`）

> **直接安装**：[Lumina 字幕 v1.4.1 Release APK](https://github.com/zy-StarXH/Lumina/releases/download/v1.4.1/lumina-captions-v1.4.1.apk)（46,532,362 bytes ≈ 46.5 MB，release 变体，APK Signature Scheme v2，本地交付使用 debug keystore 签名；商店发布请替换为私有 release keystore）。
> SHA-256：`0c3ae7deca6ecaf59727fa4bfd0e729cda18f30e0232838ec23fe101630fe596`
>
> 体积由 ~16 MB 增至 ~46 MB：内置 sherpa-onnx 2.0.4 原生运行库（arm64-v8a + x86_64，压缩打包），ASR 模型不打包在 APK 内，由用户按需下载。

---

## 0. v1.4.1 变更亮点（内置播放器交互修复）

- 参照西瓜/抖音、B站、MX Player、VLC 的手势规范重构内置播放器交互：
  - **长按视频左右两侧临时 2.0x 加速**，中央显示「倍速中 · 松手恢复」提示与震动反馈，松手立即恢复原倍速；
  - **在视频画面上左右水平拖动快进/快退**，带实时时间预览 HUD；**底部进度条点击和拖动已修好**（原先拖动/点击手势互相竞争导致拖不动）；
  - **倍速调节**：顶栏和底栏都常驻倍速胶囊按钮，点击弹出 0.5x–3.0x 八档「播放倍速」弹窗；
  - **字幕不再跳动遮挡画面**：字幕位置固定在画面底部（`bottomPadding=80.dp`），控制栏显示/隐藏时字幕纹丝不动；底栏压缩为两行，字号/底色/画面比例收纳进「字幕与画面」弹窗；
  - 顺手加入左侧上下滑调亮度、右侧上下滑调音量（带百分比提示）、双击左右 ±10s 提示；修复播放结束出现 `00:32/00:30` 的时间超界与播完重播问题。
- 单测 **116/116** 通过，模拟器实测长按 2x HUD、视频区拖动 seek、进度条点击/拖动跳转、1.5x 倍速切换与字幕固定位置（详见 [CHANGELOG.md](CHANGELOG.md) `[1.4.1]`）。

---

## 0. v1.4.0 变更亮点

- **内置字幕播放器**：从首页最近任务、视频任务卡「播放视频 / 边生成边播」或编辑器顶栏进入独立全屏播放页（Media3 ExoPlayer 硬解 + 自绘极简黑白控制栏）：倍速 0.5x–3.0x、快进/快退 10s（按钮与双击左右屏）、原文/译文/双语切换、字号四档、三档字幕底色、填满/适应、全屏沉浸横屏、控制栏自动隐藏且字幕自动避让、播放进度记忆续播。
- **字幕时间轴偏移与导出偏移**：播放器/编辑器可 ±0.1s / ±0.5s / ±1s 微调字幕整体提前或延后，保存到任务；导出 SRT/ASS/VTT/TXT/JSON 时自动应用偏移（模拟器实测 3 条字幕 +0.5s 精确生效）。源文件被移动/权限失效时，播放器提示「重新选择视频文件」并重绑原任务 Uri，字幕不丢失。
- **实时字幕低延迟**：新增「极速 / 均衡 / 省额度」分段档位（默认极速：尾静音 380ms、最长句 5.5s、临时片 1.2s，运行中即时生效）；`RealtimePipeline` 改为 ASR 与翻译并行解耦（翻译不再卡住下一句识别），临时识别后台预翻译缓存，final 命中直接复用译文跳过二次翻译；修复暂停恢复后 `segmentId` 归零/延迟时钟漂移。
- **外部播放暂停自动停止请求（省额度）**：结合系统 `AudioManager` 活跃播放器回调与 PCM 静音能量双通道，检测到外部视频暂停约 1.2–1.5s 后取消在途请求、清空排队并停止模型调用；恢复播放或声音自动继续；手动暂停/停止同样立即取消全部在途 ASR 与翻译请求。实时页新增开关（默认开启）。
- **夸克实时字幕原理调研**：夸克本地/网盘视频 AI 字幕是提前用完整音轨分段转写 + 翻译 + 按时间轴渲染（客户端内置 SenseVoice-Small INT8 模型）；跨 App 内部音频采集拿不到未播放的未来音频，行业同传字幕延时约 2–3s，只能靠并行与预翻译逼近。Lumina 播放器对未完成任务复用后台 `VideoProcessor` 提前解码生成字幕，并支持「暂停播放时暂停字幕生成」。
- **测试**：离线单测 **96 → 116** 项全部通过（新增 `PlayerCueLookupTest` 6、`ExternalPauseStateMachineTest` 6、`RealtimePipelineTest` 4、Vad +2、SubtitleFormatter +2）；模拟器验证 v1.3.0→v1.4.0 数据库迁移保留任务/字幕、播放器全流程、偏移导出、实时自动暂停与恢复（详见 [docs/testing_report.md](docs/testing_report.md) 第 12 节与 [CHANGELOG.md](CHANGELOG.md)）。

---

## 0. v1.3.0 变更亮点

- **翻译思考模式可关闭（大幅降低 OpenCode Go / DeepSeek 延迟）**：此前应用不发送任何 reasoning 参数，由模型/网关默认决定——实测 OpenCode Go 的 DeepSeek 默认开启思考（8 句字幕批次产生 143–242 个 reasoning tokens，耗时 4.8–10.2 秒）。v1.3.0 对 OpenCode Go 原生适配器及指向 OpenCode Go 的 OpenAI 兼容配置的 DeepSeek 模型，默认发送 `thinking: {"type": "disabled"}`；编辑对话框新增「关闭思考模式（低延迟）」开关（默认对 DeepSeek 开启，可手动关闭/开启）。网关若拒绝 `thinking` 字段（如 Claude）会在 400 时自动去掉该字段重试，不影响 JSON 模式与其它回退。新增「OpenCode Go · DeepSeek 极速」模板（`deepseek-v4.1-flash-fast` + 关闭思考）。
- **实时字幕最终结果先出原文、后补译文**：`RealtimePipeline` 在最终 ASR 完成后立即发布原文 final（`RealtimeStateBus.publishFinalSource`），翻译完成后原地更新同一条历史/当前字幕（`publishFinalTranslation`），不再让字幕显示被翻译请求阻塞；翻译失败仍保留原文并附带错误提示。
- 测试新增 `OpenCodeGoTest` 4 项（thinking 默认/显式关闭/400 回退/Claude 不带 thinking）与 `RealtimeStateBusTest` 3 项；离线测试 **89 → 96 项**。真实 OpenCode Go 8 句批次实测：`deepseek-v4.1-flash-fast` 关闭思考后直连 1.5–4.0 秒（冷启动一次 6.9 秒），`deepseek-v4.1-flash` 关闭思考后 2.6–4.3 秒，`reasoning_tokens=0`。

---

## 0.1 v1.2.0 变更亮点

- **本地离线 ASR（3 选 1 按需下载安装）**：AI 服务 → 语音识别下方新增「本地语音识别模型」卡片；可选 **SenseVoiceSmall（163 MB，中/英/日/韩/粤，推荐）**、**Whisper Tiny（116 MB，约 99 种语言）**、**Whisper Base（207 MB，约 99 种语言、更慢）**。下载后校验 SHA-256、解压 int8 模型到应用私有目录；点击「使用此模型」即可切换到 `local_sherpa` 本地 Provider（无需 API Key / Base URL / 网络，HTTPS 校验与密钥校验自动跳过），也可删除未占用模型。也可通过「添加/编辑」选择本地适配器与模型。
- **修复 Claude 视频翻译被 `max_tokens` 截断**：`AnthropicTranslator` 单次 `max_tokens` 默认由 4096 提升到 **8192**（高级设置可配 256–16384）；遇到 `stop_reason=max_tokens` 时自动将字幕批次二分递归重试（右半批自动带上左半批上下文/译文），单句仍截断时自动将上限翻倍至最多 16384 再试；`VideoProcessor` 增加通用批次自适应拆分（覆盖 OpenAI 兼容 `finish_reason=length`、Gemini MAX_TOKENS 等），长视频任务不再因单批译文过长整体失败。`ErrorCategory.TRUNCATED` 新增分类与 4 项单测。
- 本地模型下载/使用已用 release v1.2.0 在模拟器验证（Whisper Tiny 下载→SHA-256 校验→解压→启用→视频 WAV 识别生成字幕）；SenseVoiceSmall 与 Whisper Tiny 均完成真实音频转写验证（详见第 7 节）。

---

## 0.2 v1.1.0 变更亮点

- **全新极简黑白 UI**：移除霓虹渐变、Hero 光球、彩色光晕、玻璃拟态高光与渐变文字；改版首页、底部导航、全部卡片/按钮/输入/弹窗、悬浮字幕胶囊、启动页与自适应图标；同步更新所有文案。
- **AI 服务页重构为「分段 + 下拉」**：顶部分段控件切换「语音识别 / 翻译」，通过供应商下拉栏直接选择配置并查看详情卡；设置翻译 API 不再需要长距离滚动。编辑对话框保留全部模板与高级选项。
- **原生支持 OpenCode Go 翻译**：新增 `opencode_go_chat` 适配器、模板与连接/模型/翻译能力（默认 `claude-haiku-5-5`），真实 API 验证通过（详见第 2 节）。
- **端侧 ASR 调研报告**：[docs/on_device_asr.md](docs/on_device_asr.md) 系统对比 SenseVoiceSmall、Whisper、X-ASR、Moonshine、Zipformer、Vosk 等；推荐 Phase A 采用 `sherpa-onnx + SenseVoiceSmall int8` 作为可下载离线 Provider（v1.2.0 已按该方案落地 SenseVoiceSmall / Whisper Tiny / Whisper Base；真流式 Phase B 仍未实现）。

---

## 1. 核心能力

### 模式一：实时字幕与翻译
- **内部音频采集**：`MediaProjection` + `AudioPlaybackCaptureConfiguration` + `AudioRecord`，优先捕获其他 App 的媒体/游戏音频；Android 10+ 每次会话由系统弹窗授权，Android 14+ 使用 `MediaProjectionConfig.createConfigForDefaultDisplay()` 请求整屏捕获配置。
- **麦克风备选**：对禁止捕获/DRM 的应用，由用户主动选择 `MICROPHONE` 模式；不做任何绕过。
- **VAD 动态分段**：自适应噪声门限、280 ms 预卷、静音 620 ms 收尾、最长 9.5 s 强制切分、1.7 s 临时片段；纯 Kotlin 实现并由 JVM 单测覆盖。
- **流式体验**：临时识别结果先显示，确认结果覆盖并平滑过渡；最终结果严格按顺序处理，过期临时结果自动丢弃。
- **上下文翻译**：携带最近 5 句原文/译文上下文、术语表与自定义指令。
- **静音诊断**：连续约 8.5 s 无有效能量时提示“目标应用可能禁止内部音频采集/受 DRM 保护/已静音”，可切换麦克风；不伪造字幕。
- **低延迟与自动止损（v1.4.0）**：延迟档位 极速/均衡/省额度；ASR 与翻译并行、临时预翻译缓存复用、延迟分原文/译文统计；`ExternalPlaybackMonitor`（AudioManager 活跃播放器 + PCM 静音双通道）在外部视频暂停约 1.2–1.5s 后自动停止请求，恢复声音/播放自动继续；手动暂停/停止立即取消在途 ASR 与翻译并清空队列。
- **悬浮窗**：`TYPE_APPLICATION_OVERLAY` 极简黑白胶囊：拖动、宽度调整、字号/不透明度/最大行数/主题（黑色/白色/透明/深灰）、锁定、点击穿透、最小化为悬浮球、暂停/恢复、原文/译文/双语切换、安全区域与横竖屏适配。
- **前台服务**：常驻通知含实时状态、暂停/继续、结束按钮；应用切后台后继续运行。

### 模式二：视频文件字幕生成
- 系统文件选择器 / 分享菜单（`ACTION_SEND`，video/audio）导入；展示缩略图、时长、分辨率、大小。
- **本地音频提取**：`MediaExtractor` + `MediaCodec` 解码 → 混为 16 kHz 单声道 PCM16 → 按 10–60 秒（默认 25 秒）切片为 WAV；不上传原视频；临时音频完成后自动删除。
- **后台队列**：WorkManager + `dataSync` 前台服务，逐任务进度通知；支持暂停、继续、取消、失败重试、App 重启后自动恢复。
- **并行识别 + 断点续跑**：按服务配置的最大并发识别音频分片；每片字幕提交后再写检查点，重试/恢复幂等。
- **上下文翻译**：按 16 条一批携带前文语境翻译；已有译文不重复计费。
- **编辑与预览**：Media3 播放器同步高亮/叠加当前字幕；搜索；展开卡片编辑原文/译文/起止时间；单句**重新翻译**与**重新识别**（从原视频截取该句音频重新 ASR 并自动重译）。
- **内置播放器（v1.4.0）**：独立 `player/{taskId}` 纯黑观影页（`ui/player/PlayerScreen.kt`、`PlayerViewModel.kt`、`PlayerCueLookup.kt`）：Media3 ExoPlayer SurfaceView 硬解、自绘紧凑控制栏与固定锚点字幕层、**长按两侧临时 2x 加速**、视频区左右拖动 seek + 进度条拖动、倍速弹窗（0.5–3.0x）、左右上下滑亮度/音量、双击 ±10s、原文·译文·双语与字幕样式弹窗、全屏横屏沉浸、进度记忆续播；字幕偏移 `subtitleOffsetMs` 实时生效并随导出应用；失效源文件可重绑原任务；未完成任务可边生成边播且暂停即暂停后台生成。
- **导出**：SRT / ASS / WebVTT / TXT / JSON × 仅原文 / 仅译文 / 双语，共 15 种组合；通过系统文档选择器保存到用户指定位置。

### 本地离线语音识别（v1.2.0）
- **模型目录**（`domain/model/LocalAsrModels.kt`）：SenseVoiceSmall int8（2024-07-17，zh/en/ja/ko/yue，163 MB 下载/约 228.5 MB 占用，官方 SHA-256 校验，推荐）、Whisper Tiny int8（116 MB/约 98.8 MB）、Whisper Base int8（207 MB/约 153.2 MB）；均来自 k2-fsa/sherpa-onnx 官方发布，APK 不内置权重。
- **下载与安装**：OkHttp 流式下载（进度、断点失败可重试）→ SHA-256 校验 → Commons Compress 解包 `.tar.bz2` 白名单提取（仅所需 int8 文件与 LICENSE，跳过测试音频/fp32 权重/脚本）→ 重命名到 `files/local_asr_models/<id>/`；缓存归档完成后删除。解压后再次校验必需文件存在，失败会清理半成品并提示重试。
- **本地 Provider**：`local_sherpa`（`LocalSherpaAsrProvider`）单线程串行推理（`Dispatchers.IO.limitedParallelism(1)`），只缓存一个已加载识别器；SenseVoice 传语言标签（auto 为空），Whisper 用应用语言表的 whisperCode；单请求返回整段 `[0,durationMs]` 字幕段（与 DeepSeek ASR 相同的分片对齐策略）。本地模型缺失/未安装/语言不支持时给出明确中文错误；不产生费用与用量上限拦截。
- **AI 服务页**：ASR 分段新增本地模型卡片（下载进度条、已安装「使用此模型」/使用中、失败重试、删除）；本地 Provider 无需 Key/HTTPS，未安装模型时「启用/测试连接」禁用；升级安装自动补齐 3 条本地 Provider 模板（按 adapter+model 幂等）。
- **许可提示**：SenseVoice 权重适用 FunASR Model License 1.1（自定义许可，需保留名称与署名），Whisper 权重 MIT；sherpa-onnx 运行时 Apache-2.0。商用分发前请确认模型许可。

### 多 AI 服务系统
- **ASR 适配器**：**本地 sherpa-onnx（v1.2.0：SenseVoiceSmall / Whisper Tiny / Whisper Base，无需 Key）**、OpenAI 兼容（OpenAI Whisper / gpt-transcribe、Groq Whisper、硅基流动、自定义）、**DeepSeek ASR**（`POST /v1/tools/asr`，自动语言检测、≤120 秒 / 8 MiB、无时间戳按分片对齐）、Deepgram 预录制、Azure AI Speech Fast Transcription、Google Cloud Speech v1、阿里云百炼 `qwen3-asr-flash`（OpenAI 兼容 chat 输入音频）、离线演示 ASR。
- **翻译适配器**：**OpenCode Go**（`opencode_go_chat`，`https://opencode.ai/inference/go/openai/v1`，OpenAI 兼容网关，一个 Key 调用 Claude/GPT/GLM/DeepSeek 等；默认 `claude-haiku-5-5`）、OpenAI 兼容 Chat（DeepSeek、OpenAI、通义千问、智谱 GLM、MiniMax、OpenRouter、硅基流动、自定义）、Google Gemini 原生 `generateContent`、Anthropic Claude 原生 Messages、离线演示翻译。
- **独立配置与切换**：识别与翻译分别维护配置、激活项与备用服务；支持多条配置、保存/编辑/删除/测试连接/获取模型列表。AI 服务页使用「ASR/翻译分段 + 供应商下拉 + 详情卡」，一屏完成切换。
- **可配置项**：名称、适配器、Base URL、模型 ID、API Key、超时、最大并发、音频分段长度、重试次数、自定义请求头、提示词、API 版本、JSON 模式、tokens 参数名与上限、费用单价、备用模型。
- **弹性策略**：401/402/403/429/5xx/超时/网络错误分类；429 区分限流（退避重试、尊重 `Retry-After`）与配额耗尽（不重试）；5xx/超时/网络错误按配置指数退避；主服务失败后自动切换备用模型；HTTP 200 内嵌错误（OpenRouter、MiniMax `base_resp` 等）识别；OpenAI 兼容请求在 400 时自动降级 JSON 模式 / token 参数 / temperature；**Claude 输出截断自动拆分批次**（v1.2.0，默认 `max_tokens` 8192，高级设置可调 256–16384；`VideoProcessor` 对截断类错误同样二分重试）。
- **用量与费用**：记录音频秒数/翻译 tokens/估算费用；支持每月消费上限，达到上限后阻止真实 AI 请求并明确提示；演示模式零费用且不受限。
- **离线演示模式**：首次安装默认激活两条内置演示服务（示例双语词库，不发起网络请求、零费用），用于无 Key 体验完整流程；所有真实服务模板默认未激活，需填写 API Key 后启用，界面明确标注“演示模式”。

### 隐私与安全
- API Key 使用 **Android Keystore 内不可导出的 AES-256-GCM 密钥** 加密，密文单独保存在应用私有 `SharedPreferences`（`v1:iv:ciphertext`）；Room、日志、系统备份均不含明文 Key。
- 所有真实 AI 服务强制 `https://`；屏蔽系统明文流量（`networkSecurityConfig` + `usesCleartextTraffic=false`）。
- 实时字幕临时 WAV 每次请求后立即删除；实时字幕历史仅保存在会话内存（最多 40 条）；视频任务临时音频完成后删除；本地 ASR 模型仅在下载时访问官方发布页，下载后音频推理完全离线、不上传音频。
- 日志与错误信息展示前对疑似 Key/Token 进行脱敏；未引入任何日志拦截器打印请求头。
- UI 明确告知数据发往哪个服务商；权限引导逐项说明用途与降级策略。

---

## 2. 本地 ASR、Claude 修复与真实 API 验证

### 2.1 本地离线 ASR 验证（v1.2.0，模拟器 / 12.8 s 英文 TTS WAV）

- **下载/安装/SHA-256/解压**：release v1.2.0 在模拟器下载 `Whisper Tiny int8`（116 MB）→ 校验官方 SHA-256 → 解压得到 `tiny-encoder.int8.onnx`（12.9 MB）、`tiny-decoder.int8.onnx`（89.9 MB）、`tiny-tokens.txt` → 首次识别时加载原生运行库并完成推理。debug 构建同样下载安装 SenseVoiceSmall（163 MB，解压 239.5 MB），并在应用重启后保留模型与本地 Provider 状态。
- **识别结果（同一段 12.8 秒英文语音）**：
  - **Whisper Tiny（release）**：`Hello everyone! Welcome to Lumina Captions! Today we are testing Deep Seek Speech Recognition with a Real Audio clip! Please enjoy the video!`（时间轴 `00:00.0 → 00:12.8`）。
  - **SenseVoiceSmall（debug）**：`Hello, everyone. Welcome to Luminna captions. Today, we are testing deepse speech recognition with a real audio clip. Please enjoy the video.`（时间轴 `00:00.0 → 00:12.8`；`Lumina`/`DeepSeek` 拼写略差，整体可用）。
- 两种引擎在同一 x86_64 模拟器软件 CPU 上单次 12.8 s 解码（含首次模型加载）约 10 秒内完成视频任务；未在真机测 RTF/内存/功耗。测试后已清除模拟器 release/debug 应用数据与推送的 WAV。

### 2.2 Claude `max_tokens` 截断修复（v1.2.0）

- 问题：用户 15:38 日语视频（批次 16 条）在 Claude 翻译时失败，提示「Claude 响应被 max_tokens 截断，请减少批量或缩短上下文」；`AnthropicTranslator` 原固定 `max_tokens=4096` 且截断即抛出不可恢复错误，导致整个视频任务失败。
- 修复：默认 `max_tokens=8192`（高级设置 256–16384 可配）；`stop_reason=max_tokens` 时在适配器内自动二分批次（右半批继承前半批原文+译文上下文），单句仍截断则临时翻倍 `max_tokens`（上限 16384）重试；仍不足才报 `TRUNCATED`。`VideoProcessor.translateBatchAdaptive` 对 `TRUNCATED`/`INVALID_RESPONSE`（含“截断”“max_tokens”“finish_reason=length”“长度上限”）的批量同样自动二分重试，并保留 checkpoint 语义。
- 验证：`AnthropicTruncationTest` 4 项（MockWebServer）——批次截断拆分与 usage 合并、单句上限翻倍、配置上限读取与 16384 截断、最终截断错误分类；现有 85 项测试全部保持通过（本轮共 **89 项**）。未使用真实 Anthropic Key 复测（用户未提供），请真机/真实 Key 复测原视频任务。

### 2.3 OpenCode Go 与 DeepSeek 验证（v1.1.0 / v1.0.1 保留）

使用用户提供的 OpenCode Go Key，仅通过环境变量/应用内 Keystore 使用，未写入源码、文档、日志或 APK；验证后已 `pm clear` 清除模拟器应用数据：

- **临时 live 测试（生产适配器 `OpenCodeGoTranslator`）**：`/models` 返回 **40 个模型**（含 `claude-haiku-5-5`、`gpt-6-luna`、`glm-5.3-flash` 等）；`testConnection` 耗时 **362 ms**；`claude-haiku-5-5` 翻译 2 句英文字幕（含术语表 `Lumina→流光字幕`）耗时 **1,062 ms**，usage `541 in / 80 out`，输出：
  - `大家好，欢迎来到流光字幕。`
  - `今天我们将用真实的字幕翻译来测试 OpenCode Go 网关。`
- **模拟器 release APK 内验证**：AI 服务 → 翻译分段 → OpenCode Go → 编辑填入 Key → 测试连接成功（返回 40 个模型）→ 保存并启用（密钥状态“已由 Keystore 加密保存”）；导入 12.8 s WAV，使用演示 ASR + OpenCode Go 翻译，后台任务完成并生成 2 条中文字幕（模拟器网络下 `testConnection` 约 7.4 s）。
- 截图：[`screenshots/03c_providers_opencode.png`](screenshots/03c_providers_opencode.png)、[`screenshots/09_opencode_active.png`](screenshots/09_opencode_active.png)、[`screenshots/10_opencode_translation_editor.png`](screenshots/10_opencode_translation_editor.png)。

> 此前 v1.0.1 已真实验证 DeepSeek ASR（`POST /v1/tools/asr`）+ `deepseek-flash` 翻译，结果保留在 [CHANGELOG.md](CHANGELOG.md)。**在对话中公开过的 DeepSeek 与 OpenCode Go Key 均建议尽快轮换。**

---

### 2.4 OpenCode Go 思考模式与翻译延迟实测（v1.3.0）

**此前设置**：v1.2.0 及之前翻译请求只发送 `model`、`messages`、`temperature=0.2`、`stream=false`、`max_tokens`、`response_format`，**未发送任何 `reasoning_effort` / `thinking` 字段**；思考程度完全由 OpenCode Go/模型默认决定（`/models` 元数据：`deepseek-v4.1-flash` reasoning 支持 `effort: low/high/max`；`deepseek-v4.1-flash-fast` 额外 `toggle: true`；`claude-haiku-5-5` 默认不产生 reasoning tokens）。

2026-12-23 直连 OpenCode Go 探针（同一 8 句英译中 JSON 批次，`max_tokens=2048`）：

| 模型 / 请求参数 | 耗时 | reasoning_tokens | 输出内容 tokens |
|---|---|---|---|
| `deepseek-v4.1-flash` 默认（未传 reasoning 字段） | 4.83 s / 10.18 s | 143 / 242 | 307 / 406 |
| `deepseek-v4.1-flash` + `thinking: {"type":"disabled"}` | 3.08 s / 4.22 s | 0 | 164 |
| `deepseek-v4.1-flash` + `reasoning_effort: "none"` | 3.63 s / 4.26 s | 0 | 164 |
| `deepseek-v4.1-flash-fast` 默认 | 1.63 s / 1.61 s（另一轮 6.85 s 冷启动） | 180 / 0 | 339 / 160 |
| `deepseek-v4.1-flash-fast` + `thinking: {"type":"disabled"}` | 3.96 s（冷）/ 1.46 s | 0 | 164 |
| `deepseek-v4.1-flash-fast` + `reasoning_effort: "none"` | 1.79 s / 1.62 s | 0 | 164 |
| `deepseek-v4.1-flash-fast` + `enable_thinking: false` | 1.36 s / 1.42 s | 75 / 11（**被忽略**，仍思考） | 115 / 51 |
| `claude-haiku-5-5` 默认 / `reasoning_effort: low` | 1.48–1.65 s | 0 | 74 |
| `claude-haiku-5-5` + `thinking: {"type":"disabled"}` | HTTP 400（`thinking: cannot be represented by anthropic-messages`） | — | — |

生产适配器 live 验证（`OpenCodeGoTranslator`，默认 normalize 开启 `thinking: disabled`，8 句批次）：`deepseek-v4.1-flash-fast` 冷启动一次 6.86 s、`deepseek-v4.1-flash` 2.57 s；8 条译文全部有效，usage `417 in / 160 out`（无 reasoning 输出）。延迟受网络波动影响，以上为单次/少量采样，非严格基准。

**v1.3.0 实现**：
- `OpenAiCompatibleTranslator` 支持 `extra["disableThinking"]="true"`（请求体加 `thinking: {"type":"disabled"}`），并将它放在尝试序列首位；若该请求返回 HTTP 400，下一次尝试自动去掉 `thinking` 再走原有 JSON/token/temperature 降级链。
- `OpenCodeGoTranslator.normalize` 在配置未显式设置时，对 `deepseek*` 模型默认开启 `disableThinking`，其他模型默认关闭；通用 `openai_chat` 适配器指向 `opencode.ai/inference/go` 且模型为 DeepSeek 时同样默认关闭思考。
- 编辑对话框（OpenCode Go 及 OpenAI 兼容翻译）新增「关闭思考模式（低延迟）」开关；保存时记录显式选择。新增模板「OpenCode Go · DeepSeek 极速」（`deepseek-v4.1-flash-fast`）。
- 实时链路：`RealtimePipeline.processFinal` 先发布最终原文，再异步等待翻译并原地补全；`RealtimeStateBus.publishFinalSource` / `publishFinalTranslation` 不重复计数/不重复历史（3 项单测）。

**未验证**：未在真机/真实音频直播链路测量端到端字幕延迟；实时先原文后译文仅由状态总线单测覆盖，未做模拟器可视化复测；`claude-haiku-5-5` 未传 thinking（默认已不思考），其它模型（GLM/Qwen/MiniMax 等）的思考开关需按各自网关行为实测。

---

## 3. 页面截图（v1.3.0，沿用 v1.1/v1.2 黑白截图）

> 截图目录：[`screenshots/`](screenshots/)（19 张，1440×3168 原始分辨率）。`01–10` 来自 v1.1.0 发布包/同版本候选构建；`11–14` 来自 `dist/lumina-captions-v1.2.0.apk` 的本地 ASR 验证（v1.3.0 沿用）；`15` 来自 debug 构建的 SenseVoiceSmall 本地识别验证；`16` 来自 release v1.3.0 的 OpenCode Go 编辑对话框（关闭思考模式开关，默认开启）。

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

| 本地模型列表（v1.2.0） | 下载进度 | 安装并启用 | Whisper Tiny 识别结果 | SenseVoiceSmall 结果（debug） |
|---|---|---|---|---|
| ![本地模型](screenshots/11_local_models.png) | ![下载](screenshots/12_local_model_download.png) | ![已安装](screenshots/13_local_model_installed.png) | ![Whisper 结果](screenshots/14_local_asr_result.png) | ![SenseVoice 结果](screenshots/15_local_asr_sensevoice_debug.png) |

| OpenCode Go 关闭思考模式开关（v1.3.0） |
|---|
| ![思考模式开关](screenshots/16_opencode_thinking_toggle.png) |

> `07_realtime_running.png` / `08_overlay.png` 中模拟器为 `-no-audio`，因此出现预期的静音诊断提示；悬浮窗由真实 `RealtimeCaptionService` 附着并由 `SubtitleOverlayView` 原生绘制。`10_opencode_translation_editor.png` 中原文来自内置演示 ASR 的日语示例词库，中文译文由真实 OpenCode Go 翻译生成。

---

## 4. 快速开始

1. 从 [GitHub Releases](https://github.com/zy-StarXH/Lumina/releases/latest) 安装最新 APK（允许安装未知来源应用）。
2. 首次打开按「权限与后台设置」授权：
   - **录音权限**：内部音频采集（Android 10+ 同样要求）与麦克风备选都需要；
   - **悬浮窗权限**：跨应用悬浮字幕；
   - **通知权限**：前台服务状态、暂停/结束入口、视频任务进度；
   - **电池优化 / 后台运行**：ColorOS 上按页面引导设置「允许后台运行、自启动、最近任务锁定」，避免锁屏后被冻结。
3. 无 API Key 时默认使用 **演示模式**：直接体验实时字幕（模拟器无声音输入时会提示静音）与视频字幕全流程。
4. **无需 API Key 的离线识别（v1.2.0）**：进入「AI 服务」→ 保持「语音识别」分段 → 在「本地语音识别模型」卡片选择一个模型（推荐 SenseVoiceSmall 163 MB；也可选 Whisper Tiny/Base）→「下载并安装」→ 等待下载、SHA-256 校验与解压 → 点「使用此模型」。之后实时字幕与视频字幕的语音识别都在本机离线运行，翻译仍可搭配 OpenCode Go/DeepSeek 等云端服务。
5. 接入真实 AI：进入「AI 服务」→ 顶部切换「语音识别」或「翻译」→ 点击「添加」或在下拉栏选择已有配置 → 填入 API Key →「测试连接」→「保存并启用」。
   - **推荐 OpenCode Go 翻译**：翻译分段 → 添加/选择「OpenCode Go」→ 保持默认 Base URL `https://opencode.ai/inference/go/openai/v1`、模型 `claude-haiku-5-5` → 填入 `oc_sk_…` Key。
   - **推荐 DeepSeek ASR**：语音识别分段 →「DeepSeek ASR」模板 → Base URL `https://api.deepseek.com` → 填入 DeepSeek Key。
6. 更多配置与排障见 [docs/user_guide.md](docs/user_guide.md)、[docs/api_providers.md](docs/api_providers.md)。

---

## 5. 从源码构建

环境（本机已验证）：
- JDK 21：`D:\andriod_studio\jbr`（OpenJDK 21.0.10）
- Android SDK：`D:\andriod_sdk`（Platform `android-36.1`，Build-Tools 36.1.0，Platform-Tools 37.0.0）
- Gradle Wrapper 8.13；AGP 8.13.2；Kotlin 2.1.21；KSP 2.1.21-2.0.1；本地 ASR：`app/libs/sherpa-onnx-2.0.4-arm64-x86_64.aar`（29.5 MB，来自官方 2.0.4 AAR 裁剪至 arm64-v8a + x86_64）+ Apache Commons Compress 1.27.1
- 模拟器 AVD：`oppo_find_x8_ultra`

```bash
# Git Bash / PowerShell
export JAVA_HOME=/d/andriod_studio/jbr
export PATH="$JAVA_HOME/bin:$PATH"

# Debug APK
./gradlew :app:assembleDebug

# Release APK（本地交付签名使用 debug keystore；商店发布请替换签名配置）
./gradlew :app:assembleRelease
# 输出：app/build/outputs/apk/release/app-release.apk（约 46 MB；含本地 ASR 运行库，模型不打包）→ 复制到 dist/ 或发布为 GitHub Release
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
│   │   └── local/                         # LocalModelManager（下载/SHA-256/解压/卸载）与 LocalSherpaAsrProvider
│   └── translate/                         # OpenAI 兼容、OpenCode Go、Gemini、Anthropic、Mock、JSON 解析器
├── audio/                                # WAV、MonoResampler、AudioExtractor、AudioClipExtractor、OnlineVadSegmenter
├── realtime/                              # 实时状态总线、管线、AudioPlaybackCapture/麦克风、前台服务
├── overlay/                               # 悬浮窗控制器与原生 Canvas 黑白悬浮字幕视图
├── video/                                 # VideoProcessor、VideoTaskWorker、TaskScheduler
├── ui/                                    # 主题、极简组件、导航与各页面 ViewModel/Screen
└── util/                                  # 通知、视频元数据、格式化、导航/导入总线
app/src/debug/                              # 仅 debug 构建：测试用合成语音注入广播接收器（release 不包含）
app/libs/                                   # sherpa-onnx-2.0.4-arm64-x86_64.aar（本地 ASR 运行库，Apache-2.0）
app/src/test/                               # 96 项离线 JVM 单元测试（OpenCode Go 12、Claude 截断 4、本地模型目录 4、实时状态总线 3 等）
docs/                                       # 架构、Provider、UI、兼容性、测试、用户指南、端侧 ASR 调研
```

---

## 7. 测试与已知限制（摘要）

- **JVM 单元测试**：**116 项离线测试全部通过**（VAD 11、字幕格式 12、DeepSeek ASR 10、Provider 解析/错误分类 16、翻译 JSON 解析 13、MockWebServer 适配器合约 15、OpenCode Go 12、Claude 截断 4、本地模型目录 4、实时状态总线 3、播放器字幕查找 6、外部暂停状态机 6、实时流水线 4）。在 ASCII 路径副本 `D:/lumina_test_copy` 运行。
- **本地 ASR 验证（v1.2.0）**：debug 构建下载并安装 SenseVoiceSmall（163 MB）与 Whisper Tiny（116 MB），两者均对 12.8 s 英文 TTS WAV 完成离线识别并生成 1 条字幕；release v1.2.0 重新下载/校验/解压 Whisper Tiny 并完成端到端视频任务（截图 11–14）；SenseVoice 结果截图 15（debug）。未测 Whisper Base 推理、真机 RTF/内存/功耗、日语真实语音与实时连续会话。
- **真实 API 验证**：
  - **OpenCode Go 延迟优化（v1.3.0）**：直连探针 + 生产适配器 live 8 句批次验证，关闭思考后 `reasoning_tokens=0`（详见 2.4）。
  - **OpenCode Go（v1.1.0）**：临时 live 测试 1/1 通过（40 个模型、`claude-haiku-5-5` 翻译 1.06 s、术语表生效）；release APK 内配置→测试连接→保存启用→视频任务翻译端到端通过。
  - **DeepSeek（v1.0.1）**：DeepSeek ASR 12.8 s 英文语音准确转写（`duration_ms=12800`）；`deepseek-flash` 中文翻译；release APK 内端到端通过（v1.0.1 记录保留）。
- **模拟器实测（Android 16/17 AVD，API 37.2）**：
  - v1.1.0 release 安装启动、极简黑白首页、AI 服务分段/下拉/详情卡、OpenCode Go 配置与启用、视频导入与后台任务、实时字幕授权与前台服务、悬浮窗黑白胶囊附着/拖动、静音诊断。
  - 验证后执行 `pm clear com.lumina.captions`，清除加密 Key 与测试数据。
- **未验证项（如实说明）**：
  - 未在 **OPPO Find X8 Ultra / ColorOS 16 真机**验证权限路径、后台保活、真实内部音频捕获与延迟。
  - 实时字幕使用真实 API 的直播音频延迟未测；实时字幕真实音频 + 真实 ASR/翻译端到端仍待真机。
  - 除 DeepSeek 与 OpenCode Go 外，其余服务商（OpenAI/Groq/Deepgram/Azure/Google/阿里云/Gemini/Claude/Qwen/GLM/MiniMax/OpenRouter/SiliconFlow）尚未用有效 Key 实测；适配器由单测/MockWebServer 覆盖。Claude 截断修复由 MockWebServer 单测覆盖，未用真实 Claude Key 复测原视频。
  - 30 分钟以上长视频、断网恢复、真实暂停/继续竞态、真实日语/中文语音质量未测。
  - 翻译延迟优化（v1.3.0：关闭思考 + 实时先原文后译文）仅完成适配器直连 live 与单元测试；**未在真机/直播音频上做端到端延迟计时**，其它模型的思考关闭行为未逐一验证。
  - 本地 ASR 已集成 sherpa-onnx 2.0.4（arm64-v8a + x86_64）并验证 Whisper Tiny/SenseVoiceSmall（x86_64 模拟器）；**未在真机测 RTF/内存/发热**，Whisper Base 未实测，日语/中文真实语音未测，模型许可（SenseVoice FunASR 自定义许可）商用分发前需确认；真流式（WebSocket/X-ASR 等）仍未实现。
- 已知限制：内部音频采集受系统策略约束（禁止捕获应用、DRM、通话/通知音等无法采集）；MKV/MOV 可解码性取决于设备系统解码器；本地 ASR 延迟取决于手机 CPU/模型大小（当前按请求整段解码并沿用 VAD 分片，未实现真流式）；APK 因本地运行库增至 ~46 MB；SenseVoice 模型需 ~240 MB 存储。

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
