# AGENTS.md — Lumina 字幕项目上下文记忆

> 最后更新：2026-12-23 · 版本：v1.3.0 · 维护者：总指挥 Agent（跨会话复用）

## 1. 项目概览

- **项目名**：Lumina 字幕（Lumina Captions）
- **包名**：`com.lumina.captions`（debug：`com.lumina.captions.debug`）
- **定位**：本地优先的 Android AI 视频字幕与翻译应用，支持（1）跨 App 实时内部音频字幕悬浮窗，（2）视频文件后台识别/翻译/编辑/导出，（3）**v1.2.0：按需下载的本地离线 ASR 模型（sherpa-onnx）**。
- **目标设备**：OPPO Find X8 Ultra（ColorOS 16 / Android 16 / 骁龙 8 至尊版）；`minSdk 26`、`targetSdk 36`、`compileSdk 36.1`。
- **架构**：单 `:app` 模块 + 清晰分包（Clean Architecture + MVVM）：
  `ui`（Compose/ViewModel）→ `domain`（模型/格式化）→ `data`（Room/DataStore/Keystore/Repository）→ `provider`（ASR/翻译适配器 + `AiGateway` + 本地模型管理/推理）→ `audio/realtime/video/overlay`（平台能力与流水线）。
- **依赖注入**：`di/AppContainer` 手工容器（无 Hilt）。导航：Navigation Compose 字符串路由。
- **核心依赖**：Kotlin 2.1.21、Compose BOM 2025.06.01、Material 3 1.3.2、Media3 1.8.0、Room 2.7.2（KSP）、DataStore 1.1.7、WorkManager 2.10.2、OkHttp 4.12.0、kotlinx.serialization 1.8.1、AGP 8.13.2、Gradle 8.13；**本地 ASR**：`app/libs/sherpa-onnx-2.0.4-arm64-x86_64.aar`（29.5 MB，Apache-2.0）+ `commons-compress:1.27.1`。
- **构建环境**：
  - JDK 21：`D:\andriod_studio\jbr`
  - Android SDK：`D:\andriod_sdk`（Platform `android-36.1`，Build-Tools 36.1.0/37.0.0，Platform-Tools 37.0.0）
  - 模拟器 AVD：`oppo_find_x8_ultra`（`emulator-5554`，image `android-37.2/google_apis_ps16k/x86_64`，`-no-window -gpu swiftshader_indirect -no-audio -no-snapshot-save`；竖屏 `settings put system user_rotation 1` + `accelerometer_rotation 0`；物理分辨率 1440×3168，uiautomator bounds 为物理坐标，截图显示约缩至 932×2048，需按 bounds 点击）
- **交付物**：`dist/lumina-captions-v1.3.0.apk`（release，46,445,782 bytes，versionCode 5，debug keystore 签名，v2 签名验证通过，SHA-256 `ec148f04f4ddca3c03397db456ca8843cacab9aa33539eb33adc9a8342d07da0`）；旧版 `v1.2.0`、`v1.1.0`、`v1.0.1` APK 保留。
- **设计语言（v1.1.0 起）**：极简黑白 Apple 风格；深色纯黑 `#000000` / 浅色纯白 `#FFFFFF`，中性分组灰（`#141416`/`#F5F5F7`、控件 `#1C1C1E`/`#F2F2F7`），单一系统蓝仅用于链接与选中强调，绿/橙/红仅作语义状态；无渐变/光晕/发光/渐变文字。

## 2. 需求清单（已实现）

### 实时字幕
- [x] AudioPlaybackCapture 内部音频采集（API 29+，MediaProjection 授权时序、`registerCallback`、停止回调）
- [x] 麦克风备选模式（用户主动切换）
- [x] `OnlineVadSegmenter`：自适应能量 VAD、预卷、临时片段、静音/最大长度切分、flush
- [x] `RealtimePipeline`：临时 ASR 可取消、最终队列有序处理、过期结果丢弃、上下文翻译、术语表/自定义提示词、延迟测量、临时 WAV 即用即删
- [x] v1.3.0：最终原文先发布，翻译完成后原地补译文（`publishFinalSource` / `publishFinalTranslation`，不重复计数/历史）；翻译失败保留原文并附错误
- [x] 前台服务 + 常驻通知（暂停/恢复/结束）+ 静音 8.5 s 诊断提示
- [x] 悬浮窗：极简黑白胶囊、拖动、宽度缩放、字号/不透明度/行数/主题（黑色/白色/透明/深灰）、锁定、点击穿透、悬浮球、暂停/恢复、模式切换、安全区适配

### 视频文件
- [x] SAF 导入 + 分享菜单（`ACTION_SEND`）+ 元数据/缩略图
- [x] MediaExtractor/MediaCodec 解码 → 16 kHz 单声道 PCM16 → 分段 WAV（10–60 s）
- [x] WorkManager + `dataSync` 前台服务：排队、进度、暂停、继续、取消、重试、重启恢复
- [x] 并行 ASR + 幂等分片检查点 + 逐批翻译检查点；单句重新识别/翻译、时间轴/文本编辑、搜索、Media3 预览
- [x] 导出 SRT/ASS/VTT/TXT/JSON × 原文/译文/双语
- [x] **v1.2.0**：翻译批次遇截断类错误自动二分重试（Claude / OpenAI 兼容 / Gemini 等）

### 多 Provider 与本地 ASR
- [x] ASR：**`local_sherpa`（v1.2.0，本地离线）**、`openai_asr`、`deepseek_asr`、`deepgram_asr`、`azure_fast_asr`、`google_v1_asr`、`aliyun_qwen_asr`、`mock_asr`
- [x] **本地模型目录（v1.2.0）**：SenseVoiceSmall int8（163 MB 下载/228.5 MB 占用，zh/en/ja/ko/yue，推荐）、Whisper Tiny int8（116 MB/98.8 MB，~99 语言）、Whisper Base int8（207 MB/153.2 MB，~99 语言）；官方 URL + SHA-256；APK 不打包权重
- [x] **本地模型管理**：AI 服务页 ASR 分段内下载/进度/解压/SHA-256 校验/使用/删除；OkHttp 下载 + Commons Compress `.tar.bz2` 白名单解压；`LocalModelPhase` 状态流
- [x] 翻译：`opencode_go_chat`、`openai_chat`、`gemini_chat`、`anthropic_chat`、`mock_translation`
- [x] **v1.3.0 翻译思考控制**：OpenCode Go/OpenAI 兼容 DeepSeek 默认发送 `thinking: {"type":"disabled"}`（编辑器「关闭思考模式（低延迟）」开关，显式可关）；网关拒绝 400 自动去掉重试；新增「OpenCode Go · DeepSeek 极速」模板（`deepseek-v4.1-flash-fast`）
- [x] 独立配置/激活/备用/模型列表/连接测试/自定义头/提示词/超时/并发/分段/重试/单价；用量/费用/月上限
- [x] 错误分类（401/402/403/429 限流 vs 配额/5xx/超时/网络/200 内嵌）、退避重试、Retry-After、**TRUNCATED（v1.2.0）**
- [x] Keystore AES-256-GCM 加密 Key；云端 HTTPS-only；错误脱敏

### UI/UX
- [x] 极简黑白设计系统（主题/组件/首页/导航/悬浮窗/启动图标/文案）
- [x] AI 服务页：ASR/翻译分段 + 供应商下拉 + 详情卡；ASR 分段含「本地语音识别模型」卡片
- [x] 高刷新率策略、减少动画、低功耗模式、触感反馈
- [x] 默认中文 + `values-en` 基础资源（完整国际化列为后续项）

### 未完成/未验证（诚实记录）
- [x] OpenCode Go 真实 API（v1.1.0 live + 40 模型 + 362 ms 连接 + 1,062 ms 翻译 + App 端到端）
- [x] DeepSeek ASR + 翻译真实 API（v1.0.1 live + App 端到端）
- [x] 本地 ASR 实测（v1.2.0 模拟器）：debug 下载安装 SenseVoiceSmall 与 Whisper Tiny 并识别 12.8 s 英文 WAV；release 下载安装 Whisper Tiny 并完成视频任务；重启保留模型/Provider 状态
- [x] **v1.3.0 翻译延迟优化实测**：OpenCode Go 直连 8 句批次探针（默认 `deepseek-v4.1-flash` 4.83/10.18 s、reasoning 143/242 tokens；关闭思考后 3.08/4.22 s、0 reasoning；`deepseek-v4.1-flash-fast` 关闭思考 1.46–3.96 s）+ 生产适配器 live（fast 6.86 s 冷启动 / 非 fast 2.57 s，8 条有效，417/160 tokens）；89→96 项离线单测
- [ ] **Claude 截断修复真实 API 复测**：仅 MockWebServer 单测（4 项）；未用真实 Claude Key 复测用户原 15:38 日语视频
- [ ] 本地模型真机性能（RTF/内存/发热/耗电）、Whisper Base 实测、真实日语/中文/嘈杂语音、连续 10 分钟实时字幕、真流式（X-ASR/Moonshine/Vosk）
- [ ] 实时字幕先原文后译文的真机/模拟器可视化复测；真机/直播音频端到端翻译延迟测量；GLM/Qwen/MiniMax 等其它模型 thinking 关闭兼容性
- [ ] 其他服务商（Groq/OpenAI/Deepgram/Azure/Google/阿里云/Gemini/Claude/Qwen/GLM/MiniMax/OpenRouter/SiliconFlow）有效 Key 实测；实时直播音频 + 真实 API 延迟
- [ ] ColorOS 16 / OPPO Find X8 Ultra 真机权限、后台保活、真实内部音频捕获与延迟
- [ ] 真实 30+ 分钟长视频、断网恢复、真实暂停/继续竞态
- [ ] SenseVoice 商用许可确认（FunASR Model License 1.1）；Wi-Fi-only/后台续传下载；完整英文 UI 国际化；字幕嵌入视频导出

## 3. 进度追踪

| 阶段 | 状态 | 说明 |
|---|---|---|
| Phase 0 调研与初始化 | ✅ 完成 | 环境、Git、兼容性与 API 文档、`docs/on_device_asr.md` |
| Phase 1 基础工程与 UI | ✅ 完成 | v1.1.0 极简黑白 UI、分段/下拉/详情卡 AI 服务页 |
| Phase 2 实时字幕 | ✅ 实现 + 模拟器部分验证 | 内部音频采集/授权/悬浮窗/静音诊断已验证；真实音频与真机待测；本地模型可用于实时路径但未测真实直播 |
| Phase 3 视频字幕 | ✅ 实现 + 模拟器验证 | 30 s MP4 全流程 + WAV 真实翻译/本地识别端到端；长视频待测 |
| Phase 4 完善优化 | ✅ 完成 | OpenCode Go、v1.2.0 本地 ASR 与 Claude 截断修复、**v1.3.0 翻译思考关闭/延迟优化与实时先原文后译文**；真机调优待续 |
| Phase 5 测试交付 | 🟡 部分完成 | **96 项离线单测** + OpenCode live 逐轮验证（含 v1.3.0 延迟优化）+ DeepSeek live 4 项；release v1.3.0 APK（46.4 MB）；19 张黑白截图；本地 ASR 模拟器 debug+release 验证；真机与其他服务商待条件 |

待办优先级：
1. **Claude 真实验证**：用真实 Claude Key 重试原 15:38 日语视频（应从检查点续跑，仅翻译未完成字幕；单批被自动拆分）。
2. 真机验收（OPPO Find X8 Ultra）：ColorOS 16 权限/后台保活/锁屏、真实内部音频、本地 ASR RTF/内存/发热、实时延迟。
3. 日语真实语音、Whisper Base、Whisper/SenseVoice 真机对比；其他 Provider 有效 Key 实测；30 分钟视频/断网/暂停竞态。
4. 可选打磨：Wi-Fi-only/后台下载与存储管理、真流式 ASR、完整英文国际化、字幕嵌入视频；商店发布前替换签名与确认 SenseVoice 许可。

## 4. 关键决策

1. **单模块分包**：降低构建/集成风险；本地 ASR 运行库以 AAR 本地文件引入。
2. **手工 DI（AppContainer）**：避免 Hilt/KSP 版本风险；`localModelManager` 与 `localSherpaAsrProvider` 在容器中单例。
3. **分片伪流式 ASR**：统一 HTTP/离线分片；本地模型沿用 VAD 分片整段解码，不引入真流式运行时接口。
4. **不使用 FFmpeg**：平台 MediaExtractor/MediaCodec；APK 因 sherpa-onnx 运行库增至 ~46 MB。
5. **演示模式内置默认激活**：无 Key 可体验全流程。
6. **悬浮窗原生 Canvas**：v1.1.0 极简纯色半透明 + 细边线；点击穿透不透明度 ≤0.8。
7. **WorkManager `dataSync` FGS**：manifest 合并 `SystemForegroundService` 并声明类型（否则 Android 14+ 崩溃）。
8. **DeepSeek ASR 独立接口**：`POST https://api.deepseek.com/v1/tools/asr`，multipart 仅 `file`，≤8 MiB/≤120 s，无时间戳。
9. **OpenCode Go 独立适配器**（v1.1.0）：`opencode_go_chat` 委托 OpenAI 兼容编解码，默认 `https://opencode.ai/inference/go/openai/v1`、`claude-haiku-5-5`、默认头 `User-Agent: Lumina-Captions/1.2` + `x-opencode-session: lumina-captions-translation`。
10. **UI 极简黑白**（v1.1.0）：只保留系统蓝强调与语义色，启动图标/启动页纯黑底白字幕线条。
11. **AI 服务页信息架构**（v1.1.0）：分段 + 下拉 + 详情卡；v1.2.0 在 ASR 分段追加本地模型卡片。
12. **本地 ASR 选型与打包**（v1.2.0）：sherpa-onnx 2.0.4 AAR 官方全 ABI 58 MB，裁剪为 arm64-v8a + x86_64（29.5 MB）并压缩打包（`useLegacyPackaging=true`），基础 APK 46.4 MB；权重不打包，3 模型可下载到私有目录；模型解压在应用内完成（Commons Compress + SHA-256），不上传任何音频。
13. **本地 Provider 免 Key/HTTPS**：`ProviderConfig.isLocal` / `requiresApiKey`；`hasKey` 为真；Gateway 跳过 Key/HTTPS/费用/月上限；Repository 校验跳过 HTTPS 并要求 model 在目录中；未安装模型禁止启用/测试；启用后删除模型被阻止。
14. **Claude 截断恢复策略**（v1.2.0）：默认 `max_tokens` 8192、配置范围 256–16384；`stop_reason=max_tokens` 递归二分 + 右半批上下文补全；单句再翻倍上限至 16384；最终失败给 `TRUNCATED`；`VideoProcessor` 对截断类错误再兜底二分批次。优先保证长视频任务可续跑而不是直接 FAILED。
15. **翻译思考模式策略（v1.3.0）**：请求体通过 `extra["disableThinking"]="true"` 加 `thinking: {"type":"disabled"}`；OpenCode Go/指向 OpenCode Go 的 OpenAI 兼容适配器的 DeepSeek 模型默认开启，其他模型默认不发送（Claude 对该字段返回 400）；400 时自动去掉 thinking 重试，保留 JSON/token/temperature 回退。优先用 OpenCode Go 的 `deepseek-v4.1-flash-fast` 或 `claude-haiku-5-5`。
16. **实时最终字幕两阶段发布（v1.3.0）**：先 `publishFinalSource` 显示原文（不等待翻译），翻译完成 `publishFinalTranslation` 原地更新 current/history；避免覆盖更新的临时字幕；`finalizedCount` 仅源发布时递增。
17. **Keystore 直连 AES-GCM**：`v1:iv:ciphertext` 存私有 SharedPreferences；备份排除应用数据。
18. **明文路径问题**：`android.overridePathCheck=true`；单测在 ASCII 路径副本运行（`D:\lumina_test_copy`）。

## 5. 问题记录

| 问题 | 状态 | 解决方案/说明 |
|---|---|---|
| OpenCode Go + DeepSeek 翻译延迟高（默认开启思考：8 句批次 4.8–10.2 s，reasoning 143–242 tokens） | ✅ v1.3.0 | DeepSeek 默认 `thinking: disabled`（0 reasoning），编辑器可关/开；推荐 `deepseek-v4.1-flash-fast`（1.5–4 s）或 `claude-haiku-5-5`（~1.5 s）；新增极速模板；400 自动回退 |
| 用户 15:38 日语视频翻译失败「Claude 响应被 max_tokens 截断，请减少批量或缩短上下文」 | ✅ 修复（待真实复测） | 默认 8192（可配至 16384）+ Anthropic 适配器递归拆分批次/单句翻倍 + VideoProcessor 通用截断二分重试；MockWebServer 4 项单测通过 |
| 本地模型 `OfflineRecognizer` 报 `tokens ... does not exist` / failed to create | ✅ | sherpa-onnx 2.0.4 的 `OfflineRecognizer(assetManager, config)` 非空会走 AssetManager 校验；传 `null`/省略 `assetManager` 才会走文件系统 `newFromFile`，改为 `OfflineRecognizer(config = config)` |
| 直接下载/解压 tar.bz2 需额外依赖 | ✅ | 添加 `commons-compress:1.27.1`，只按白名单提取 int8 必需文件与 LICENSE，避免把 fp32 权重/测试 wav 解出浪费空间 |
| SenseVoice `result.lang` 为 `<|en|>` 标签 | ✅ | 归一化去除 `<|`/`|>` 后映射为 `zh`/`en`/`ja`/`ko`/`yue`；未知保留 |
| 本地模型运行时导致 APK 增至 ~104 MB（default uncompressed native libs） | ✅ | `packaging.jniLibs.useLegacyPackaging = true` 压缩 native 库；并裁剪 AAR 至 arm64-v8a + x86_64；release 46.4 MB |
| 本地模型首次安装后启用/删除竞态 | ✅ | 模型未安装时禁用启用与测试；当前使用中模型禁止删除；下载/解压期间禁用其他模型下载按钮 |
| 模拟器曾因系统 UI 无响应弹框 | 环境 | 等待/点 Wait 后恢复；软件 GPU + 安装大包后短暂卡顿；非 App 崩溃 |
| 模拟器 uiautomator 偶尔报 `could not get idle state`/空根 | 环境 | 稍等重试或直接 screencap；截图显示坐标与物理坐标不同，点按用 uiautomator bounds |
| 非 ASCII 路径导致 AGP 拒绝构建 | ✅ | `gradle.properties` 添加 `android.overridePathCheck=true` |
| 单元测试 test worker 中文路径 `ClassNotFoundException` | ✅ 规避 | 复制到 ASCII 路径运行 |
| 悬浮窗文字左侧裁切 | ✅ | `StaticLayout` 画笔 `textAlign = LEFT` |
| 只读下拉字段点击不展开 | ✅ | 自定义 `GlassSelectField` |
| WorkManager 视频任务 Android 14+ 崩溃 | ✅ | manifest 合并 `SystemForegroundService` + `dataSync` 类型 |
| 保存 Provider 后列表不刷新 Key 状态 | ✅ | 先写 vault 再更新 Room，新建时补一次 update |
| 禁用状态文本框实心灰 | ✅ | `GlassTextField` 增加 `readOnly` |
| release `lintVitalRelease` 耗时 ~12h | ✅ v1.0.1 | 已设置 `lint { checkReleaseBuilds=false; abortOnError=false }`，release 约 2–3 分钟 |
| 首轮遗漏 DeepSeek ASR | ✅ v1.0.1 | 官方文档确认 `/v1/tools/asr` 后补齐并实测 |
| 模拟器 `adb input text` 长 Key 错乱 | 测试注意 | 4 字符一组、间隔 ~0.9s；uiautomator 校验长度；验证后 `pm clear` |

## 6. 会话快照

### 2026-12-23 · v1.3.0（本轮增量）

- **完成**：
  - 思考模式控制：`OpenAiCompatibleTranslator` `ChatOptions.disableThinking`；`OpenCodeGoTranslator.normalize` 对 DeepSeek 默认关闭；通用 `openai_chat` 指向 OpenCode Go + DeepSeek 同样默认关闭；`ProviderTemplates.KEY_DISABLE_THINKING`、新增「OpenCode Go · DeepSeek 极速」模板（`deepseek-v4.1-flash-fast` + jsonMode + disableThinking）；编辑器新增「关闭思考模式（低延迟）」开关与模型提示。
  - 实时字幕两阶段发布：`RealtimeStateBus.publishFinalSource/publishFinalTranslation`，`RealtimePipeline.processFinal` 先发原文再翻译原地更新；同语言仍一次发布。
  - 版本 `1.3.0 (5)`、About 更新、User-Agent `Lumina-Captions/1.3`。
  - 文档/状态更新；测试 89→96（OpenCodeGoTest 12、RealtimeStateBusTest 3）。
- **验证**：release v1.3.0 模拟器安装启动、翻译下拉 12 配置、新模板「OpenCode Go · DeepSeek 极速」编辑页开关默认开启（截图 16）；OpenCode Go 直连探针（模型元数据 41 个、DeepSeek 默认思考开启；thinking disabled 后 0 reasoning，fast 1.46–3.96 s，非 fast 3.08–4.22 s；Claude 默认 0 reasoning 且 thinking 字段 400）；生产适配器 live 8 句（fast 6.86 s 冷启动 / 非 fast 2.57 s，8 条有效，417/160）；96/96 离线单测；release v1.3.0 构建成功（46,445,782 B，`ec148f04…da0`，v2 签名通过）。本轮 release 模拟器验证了安装/启动与编辑页开关 UI（截图 16），未做实时界面可视化复测。
- **未验证**：真机/直播端到端翻译延迟；实时先原文后译文的界面可视化复测；GLM/Qwen/MiniMax thinking 兼容性；Claude 真实 Key 复测原视频；本地 ASR 真机性能；其它服务商 Key、30 min 视频。
- **下次入口**：真机安装 v1.3.0，用 OpenCode Go + `deepseek-v4.1-flash-fast` 实测直播延迟；如需进一步降低延迟，考虑流式翻译 SSE 或端侧翻译。

### 2026-12-23 · v1.2.0（历史）

- **本轮完成**：
  - 本地离线 ASR：`LocalAsrModels`（3 模型）、`LocalModelManager`（下载/校验/解压/状态/卸载）、`LocalSherpaAsrProvider`（SenseVoice/Whisper 推理与语言映射）、`AsrRegistry`/`AppContainer` 接入、`ProviderTemplates` 新增 3 个本地模板并在 `ensureSeeded` 幂等补齐旧库、`ProviderConfig.isLocal/requiresApiKey` 全链路兼容、`ProviderRepository`/`AiGateway`/`VideoProcessor`/`ProvidersViewModel`/`ProvidersScreen`/`HomeScreen` 适配。
  - AI 服务页本地模型卡片：下载进度条/解压/失败重试/使用此模型/使用中/删除；Provider 详情卡运行方式/模型/密钥状态显示本地信息，未安装禁用启用/测试；编辑器支持本地适配器与模型下拉（隐藏 Base URL/模型 ID/API Key/模型列表），模板选择支持本地模板。
  - Claude 截断修复：`AnthropicTranslator`（默认 8192、可配 256–16384、递归二分、单句翻倍至 16384、`TRUNCATED` 分类）、`ProviderErrors.kt` 的 `ErrorCategory.TRUNCATED`、`VideoProcessor.translateBatchAdaptive`（截断类错误二分重试 + 上下文）、Anthropic 编辑器最大 tokens 字段与模板 extra 8192。
  - 测试：新增 `AnthropicTruncationTest` 4、`LocalAsrCatalogTest` 4；全套 **89/89** 通过。
  - 版本 `1.2.0 (4)`；About 文本；OpenCodeGo UA `Lumina-Captions/1.2`。
- **验证结果**：
  - debug 模拟器：下载安装 SenseVoiceSmall（163 MB，SHA 校验通过，解压 239.5 MB）→ 本地识别 12.8 s WAV（`Hello, everyone. Welcome to Luminna captions...`）；下载安装 Whisper Tiny（116 MB）→ 识别（`Hello everyone! Welcome to Lumina Captions! Today we are testing Deep Seek Speech Recognition with a Real Audio clip!...`）；重启后模型与本地 Provider 保留；Demo 翻译输出带“（演示译文）”。
  - release v1.2.0 模拟器：下载/校验/解压 Whisper Tiny → 使用此模型 → 导入 WAV → 视频任务完成 → 编辑器准确显示英文字幕（截图 11–14）；`useLegacyPackaging` 下 native 库加载正常。
  - 清理：release/debug `pm clear`、删除 `/sdcard/Download/*.wav`、关闭模拟器。
- **构建交付**：`dist/lumina-captions-v1.2.0.apk` 46,442,582 bytes，SHA-256 `7ee663bd625ce7ee3ad4159a5b84da2d90da4e6eec64abd6a71f5044c507a120`，v2 签名校验通过；`app/libs/sherpa-onnx-2.0.4-arm64-x86_64.aar` 入库；`debug` APK 约 57 MB（压缩 libs）。
- **未完成**：Claude 真实 API 复测原视频；本地 ASR 真机 RTF/内存/功耗与日语/中文真实语音；Whisper Base 实测；真实直播音频/其他服务商 Key；真机 ColorOS 验收；30 min 视频等。
- **下次入口**：先读 `README.md`、`PROGRESS.md`、`docs/testing_report.md` 第 9/10 节、`docs/on_device_asr.md`；用实际 Claude Key 重试原视频；改代码后在 `D:/lumina_test_copy` 跑 96 项测试，`./gradlew :app:assembleRelease` 后更新 dist/README/本文件。
- **截图**：`screenshots/` 共 19 张（新增 11–15 本地 ASR 验证、16 v1.3.0 思考模式开关）。
