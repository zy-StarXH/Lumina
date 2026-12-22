# AGENTS.md — Lumina 字幕项目上下文记忆

> 最后更新：2026-12-23 · 版本：v1.1.0 · 维护者：总指挥 Agent（跨会话复用）

## 1. 项目概览

- **项目名**：Lumina 字幕（Lumina Captions）
- **包名**：`com.lumina.captions`（debug：`com.lumina.captions.debug`）
- **定位**：本地优先的 Android AI 视频字幕与翻译应用，支持（1）跨 App 实时内部音频字幕悬浮窗，（2）视频文件后台识别/翻译/编辑/导出。
- **目标设备**：OPPO Find X8 Ultra（ColorOS 16 / Android 16 / 骁龙 8 至尊版）；`minSdk 26`、`targetSdk 36`、`compileSdk 36.1`。
- **架构**：单 `:app` 模块 + 清晰分包（Clean Architecture + MVVM）：
  `ui`（Compose/ViewModel）→ `domain`（模型/格式化）→ `data`（Room/DataStore/Keystore/Repository）→ `provider`（ASR/翻译适配器 + `AiGateway`）→ `audio/realtime/video/overlay`（平台能力与流水线）。
- **依赖注入**：`di/AppContainer` 手工容器（无 Hilt）。导航：Navigation Compose 字符串路由。
- **核心依赖**：Kotlin 2.1.21、Compose BOM 2025.06.01、Material 3 1.3.2、Media3 1.8.0、Room 2.7.2（KSP）、DataStore 1.1.7、WorkManager 2.10.2、OkHttp 4.12.0、kotlinx.serialization 1.8.1、AGP 8.13.2、Gradle 8.13。
- **构建环境**：
  - JDK 21：`D:\andriod_studio\jbr`
  - Android SDK：`D:\andriod_sdk`（Platform `android-36.1`，Build-Tools 36.1.0/37.0.0，Platform-Tools 37.0.0）
  - 模拟器 AVD：`oppo_find_x8_ultra`（`emulator-5554`，image `android-37.2/google_apis_ps16k/x86_64`，`-no-window -gpu swiftshader_indirect -no-audio -no-snapshot-save`；竖屏 `settings put system user_rotation 1` + `accelerometer_rotation 0`；截图物理分辨率 1440×3168，uiautomator bounds 为物理坐标，约为截图显示坐标 ×1.545）
- **交付物**：`dist/lumina-captions-v1.1.0.apk`（release，15,967,070 bytes，versionCode 3，debug keystore 签名，v2 签名验证通过，SHA-256 `d0c286ce8afc958a21fec09f25c4fe043964d1defdd7f5a87fe6c1aafd3f9129`）；旧版 `dist/lumina-captions-v1.0.1.apk` 保留。
- **设计语言（v1.1.0 起）**：极简黑白 Apple 风格；深色纯黑 `#000000` / 浅色纯白 `#FFFFFF`，中性分组灰（`#141416`/`#F5F5F7`、控件 `#1C1C1E`/`#F2F2F7`），单一系统蓝（深 `#0A84FF`/浅 `#007AFF`）仅用于链接与选中强调，绿/橙/红仅作语义状态；无渐变/光晕/发光/渐变文字。

## 2. 需求清单（已实现）

### 实时字幕
- [x] AudioPlaybackCapture 内部音频采集（API 29+，MediaProjection 授权时序、`registerCallback`、停止回调）
- [x] 麦克风备选模式（用户主动切换）
- [x] `OnlineVadSegmenter`：自适应能量 VAD、预卷、临时片段、静音/最大长度切分、flush
- [x] `RealtimePipeline`：临时 ASR 可取消、最终队列有序处理、过期结果丢弃、上下文翻译、术语表/自定义提示词、延迟测量、临时 WAV 即用即删
- [x] 临时/最终字幕平滑更新与去重（`sequence = segmentId*1000 + idx`）
- [x] 前台服务 + 常驻通知（暂停/恢复/结束）+ 静音 8.5 s 诊断提示
- [x] 悬浮窗：极简黑白胶囊、拖动、右边缘/右下角宽度缩放、字号/不透明度/行数/主题（黑色/白色/透明/深灰）、锁定、点击穿透、悬浮球、暂停/恢复、模式切换、安全区与横竖屏适配

### 视频文件
- [x] SAF 导入 + 分享菜单（`ACTION_SEND`）+ 元数据/缩略图
- [x] MediaExtractor/MediaCodec 解码 → 16 kHz 单声道 PCM16 → 分段 WAV（10–60 s 可配）
- [x] WorkManager + `dataSync` 前台服务：排队、进度通知、暂停、继续、取消、重试、重启恢复
- [x] 并行 ASR（按 Provider `maxConcurrency`）+ 幂等分片检查点 + 逐批翻译检查点
- [x] 单句重新识别（`AudioClipExtractor` 截取原视频片段）与单句重新翻译、时间轴/文本编辑、搜索
- [x] Media3 播放器同步预览 + 字幕叠加
- [x] 导出 SRT/ASS/VTT/TXT/JSON × 原文/译文/双语

### 多 Provider
- [x] ASR：`openai_asr`（OpenAI/Groq/硅基流动/自定义）、`deepseek_asr`（`POST /v1/tools/asr`）、`deepgram_asr`、`azure_fast_asr`、`google_v1_asr`、`aliyun_qwen_asr`、`mock_asr`
- [x] 翻译：`opencode_go_chat`（v1.1.0 新增，OpenCode Go 原生网关）、`openai_chat`（DeepSeek/OpenAI/Qwen/GLM/MiniMax/OpenRouter/SiliconFlow/自定义）、`gemini_chat`、`anthropic_chat`、`mock_translation`
- [x] 独立配置/激活/备用切换/模型列表/连接测试/自定义请求头/提示词/超时/并发/分段/重试/单价
- [x] 错误分类（401/402/403/429 限流 vs 配额/5xx/超时/网络/200 内嵌错误）、退避重试、Retry-After
- [x] 用量/费用估算、每月消费上限、月/累计统计
- [x] Keystore AES-256-GCM 加密 Key；HTTPS-only；错误脱敏

### UI/UX（v1.1.0 改版）
- [x] 极简黑白设计系统（主题/组件/首页/导航/悬浮窗/启动图标/文案）
- [x] 首页/实时/视频/编辑/AI 服务/设置/权限引导；底部中性胶囊导航
- [x] AI 服务页：「语音识别/翻译」分段切换 + 供应商下拉栏 + 当前配置详情卡（启用/测试/编辑/删除），无需长滚动
- [x] 高刷新率策略、减少动画、低功耗模式、触感反馈
- [x] 默认中文 + `values-en` 基础资源（主要 UI 文案仍以中文硬编码，完整国际化列为后续项）

### 端侧 ASR 调研（v1.1.0，仅文档未集成）
- [x] `docs/on_device_asr.md`：候选模型与 Android 运行时对比、延迟预算、打包策略、许可、接入设计、阻塞与参考来源
- [x] 推荐 Phase A：`sherpa-onnx 2.0.4 + SenseVoiceSmall int8 (2024-07-17)` 可下载离线 Provider；AAR 需独立 offline flavor/dynamic feature；SenseVoice 为 FunASR 自定义模型许可；`RealtimePipeline` final 应先发布原文再异步补翻译

### 未完成/未验证（诚实记录）
- [x] DeepSeek ASR + DeepSeek 翻译真实 API 验证（v1.0.1）：英文 12.8 s 语音 → 准确英文转写 → 自然中文译文；App 内后台任务端到端通过
- [x] OpenCode Go 翻译真实 API 验证（v1.1.0）：live 适配器测试（40 模型、362 ms 连接测试、1,062 ms 翻译 2 句含术语表、541/80 tokens）+ 模拟器 release 内配置/测试/启用/视频任务翻译端到端（演示 ASR 日语源 → 中文译文）；Key 仅环境变量/Keystore，验证后 `pm clear`
- [ ] 端侧 ASR 集成实现（sherpa-onnx AAR + SenseVoice 模型下载/管理/LocalSenseVoiceProvider + final 发布时序改造）；需先确认许可与分包方案
- [ ] 其他服务商（Groq/OpenAI/Deepgram/Azure/Google/阿里云/Gemini/Claude/Qwen/GLM/MiniMax/OpenRouter/SiliconFlow）有效 Key 的真实识别/翻译验证；实时字幕直播音频 + 真实 API 延迟未测
- [ ] 日语/中文真实语音识别质量验证（当前 live 样本为英文 TTS WAV / 演示词库）；真实日语实时 ASR 未测
- [ ] ColorOS 16 / OPPO Find X8 Ultra 真机权限路径、后台保活、真实内部音频捕获与延迟测试
- [ ] 真实 30 分钟以上长视频、断网恢复、真实暂停/继续时间窗测试
- [ ] 实时 WebSocket/OpenAI Realtime 流式 ASR（当前为分片伪流式）；字幕嵌入视频导出（规划中）
- [ ] 完整英文 UI 国际化；超长视频（>2h）性能调优

## 3. 进度追踪

| 阶段 | 状态 | 说明 |
|---|---|---|
| Phase 0 调研与初始化 | ✅ 完成 | 环境确认、Git 初始化、兼容性与 API 文档、可编译骨架 |
| Phase 1 基础工程与 UI | ✅ 完成 | v1.1.0 重构极简黑白主题/组件/全部页面/AI 服务下拉式配置 |
| Phase 2 实时字幕 | ✅ 实现 + 模拟器部分验证 | 内部音频采集启动、MediaProjection 授权、黑白悬浮窗附着/拖动/暂停/悬浮球/静音诊断；字幕文本链路用 debug 注入验证；真实音频/真机待测 |
| Phase 3 视频字幕 | ✅ 实现 + 模拟器验证 | 30 s MP4 全流程 + v1.1.0 WAV 演示 ASR + OpenCode Go 翻译端到端；长视频待测 |
| Phase 4 完善优化 | ✅ 完成 | 多 Provider（v1.1.0 加 OpenCode Go）、UI 改版、调用/限额/用量；端侧 ASR 调研完成待集成 |
| Phase 5 测试交付 | 🟡 部分完成 | 81 项离线单测 + OpenCode Go live 1 项 + DeepSeek live 4 项通过；release v1.1.0 APK、13 张黑白截图、模拟器验证；真机与其他服务商待条件 |

待办优先级：
1. 端侧 ASR Phase A：确认 SenseVoice 许可与分包方案（独立 offline flavor 或 dynamic feature），集成 sherpa-onnx 2.0.4 + `LocalSenseVoiceProvider`，改造 `RealtimePipeline` final 发布时序，并在真机测 RTF/内存/延迟。
2. 真机验收：OPPO Find X8 Ultra 安装 v1.1.0，验证 ColorOS 16 权限/后台保活/锁屏、真实内部音频捕获、OpenCode Go/DeepSeek 真实翻译、实时延迟测量。
3. 其他 Provider 有效 Key 实测；日语/中文真实语音；30 分钟长视频、断网恢复、暂停/继续竞态。
4. 打磨：完整英文资源迁移至 strings.xml；可选端侧翻译或其他降延迟优化；字幕嵌入视频。
5. 商店发布前：替换 release 签名 keystore、隐私政策、上架合规检查。

## 4. 关键决策

1. **单模块分包而非多 Gradle 模块**：降低构建/集成风险，保持分层清晰；若扩展离线 ASR 再拆 flavor/dynamic feature。
2. **手工 DI（AppContainer）替代 Hilt**：减少 KSP 编译与版本兼容风险。
3. **分片伪流式 ASR 而非 WebSocket Realtime**：统一 HTTP 分片；端侧 ASR 调研建议 Phase A 沿用 VAD 1.7 s 重解码，Phase B 再考虑真流式（X-ASR/Moonshine/Vosk）。
4. **不使用 FFmpeg**：依赖平台 MediaExtractor/MediaCodec，APK ~16 MB；兼容性取决于设备解码器。
5. **演示模式内置并默认激活**：无 Key 可完整体验与自动化验证；界面显著标注“离线演示”，真实模板默认不激活。
6. **悬浮窗用原生 Canvas View 而非 ComposeView**：v1.1.0 放弃玻璃高光/渐变/光晕，改为极简纯色半透明表面 + 细边线；保留点击穿透不透明度 ≤0.8 规则。
7. **WorkManager `dataSync` 前台服务**：manifest 显式合并 `androidx.work.impl.foreground.SystemForegroundService` 并声明 `foregroundServiceType="dataSync"`，兼容 Android 14+。
8. **DeepSeek ASR 为独立接口**：`POST https://api.deepseek.com/v1/tools/asr`，multipart 仅 `file`，无 model/language，自动语言检测不返回语言标签，无时间戳按分片对齐，≤8 MiB/≤120 s，非流式；不要套用 OpenAI `/audio/transcriptions`。
9. **OpenCode Go 作为独立翻译适配器**（v1.1.0）：`opencode_go_chat` 委托 `OpenAiCompatibleTranslator` 编解码；Base URL 默认 `https://opencode.ai/inference/go/openai/v1`，兼容更短根路径自动补全；默认附加 `User-Agent: Lumina-Captions/1.1` 与 `x-opencode-session: lumina-captions-translation`，用户自定义头可覆盖；默认 `claude-haiku-5-5`（实测最快且无 reasoning）；401/400 处理复用公共降级链路。
10. **UI 风格决策**（v1.1.0）：用户明确要求移除“杀马特”渐变，保持极简纯白纯黑、参考 Apple 软件；设计 token 只保留系统蓝强调与语义绿/橙/红；启动图标/启动页也改纯黑底白字幕线条。
11. **AI 服务页信息架构**：把“长列表选配置”改为“分段（ASR/翻译）+ 下拉选择 + 详情卡”，避免配置翻译 API 时滚动很久；新增仍走原有编辑对话框，减少状态分叉。
12. **端侧 ASR 不直接塞进主 APK**（调研结论）：sherpa-onnx AAR 全 ABI 58 MB，arm64 裁剪压缩仍约 13.9 MB；SenseVoice int8 模型压缩包 163 MB（解压约 228 MB），且权重为自定义 FunASR 许可；应独立 flavor/dynamic feature + 应用内下载，而不是 assets 打包。
13. **Keystore 直连 AES-GCM**：`v1:iv:ciphertext` 存私有 SharedPreferences；备份规则排除全部应用数据。
14. **明文路径问题**：`android.overridePathCheck=true`；单测在 ASCII 路径副本运行（如 `D:\lumina_test_copy`）；`testDebugUnitTest` 直接在中文路径会 `ClassNotFoundException`（非代码缺陷）。

## 5. 问题记录

| 问题 | 状态 | 解决方案/说明 |
|---|---|---|
| 非 ASCII 路径导致 AGP 拒绝构建 | ✅ | `gradle.properties` 添加 `android.overridePathCheck=true` |
| 单元测试 test worker `ClassNotFoundException`（中文路径 classpath） | ✅ 规避 | 复制到 ASCII 路径运行；源码不修改 |
| 首页渐变标题渲染为渐变色块 | ✅ 已移除 | v1.1.0 取消渐变文字/光球，改为纯白/纯黑排版 |
| 悬浮窗文字左侧被裁切 | ✅ | `StaticLayout` 的 `TextPaint.textAlign` 必须为 `LEFT` |
| 只读下拉字段点击不展开 | ✅ | 自定义 `GlassSelectField`（非 OutlinedTextField） |
| WorkManager 视频任务在 Android 14+ 崩溃 | ✅ | manifest 合并 `SystemForegroundService` + `dataSync` |
| 保存 Provider 后列表不刷新 Key 状态 | ✅ | 先写 vault 再更新 Room，新建时再 update 一次触发二次失效 |
| 禁用状态文本框变实心灰 | ✅ | `GlassTextField` 增加 `readOnly` |
| 模拟器无音频（`-no-audio`）下实时字幕无真实语音 | 环境限制 | 静音诊断按预期提示；真实音频/真机待测；悬浮窗黑白绘制已实测附着/拖动 |
| 模拟器冷启动约 8–15 s（软件 GPU） | 环境限制 | 真机预期更快；未做启动 profiling |
| release `assembleRelease` 因 `lintVitalRelease` 耗时极长 | ✅ v1.0.1 修复 | `lint { checkReleaseBuilds = false; abortOnError = false }`，release 构建约 1m45s；lint 留 CI |
| 首轮遗漏 DeepSeek ASR | ✅ v1.0.1 修复 | 官方文档确认 `/v1/tools/asr` 后新增适配器 + 单测 + 真实 Key 验证 |
| 模拟器 `adb input text` 快速输入长 API Key 字符错乱 | 测试注意 | 分 4 字符一组、每组间隔 ~0.9 s 输入；或真机粘贴；uiautomator 校验长度 |
| 模拟器截图坐标与显示缩放不一致导致点错（v1.1.0 验证） | 测试注意 | uiautomator `bounds` 为物理 1440×3168 坐标；截图在 UI 中按显示宽度缩放，点击前以 bounds 为准 |
| OpenCode Go 模拟器 `testConnection` 约 7.4 s vs JVM 直连 362 ms | 环境差异 | 模拟器软件网络栈慢；不影响功能；真机再测延迟 |
| `oc_sk_` 字样出现在 DEX | 预期 | 来源为适配器 KDoc 注释 `oc_sk_...` 与提示文案 `oc_sk_…`，非真实 Key；验证后已扫描仓库无真实 Key |
| 提示词/翻译模板模型名可能随服务商演进 | 持续 | 全部字段可编辑；设置页可获取模型列表；见 api_providers.md“未验证/易变清单” |

## 6. 会话快照（2026-12-23，v1.1.0）

- **本轮完成**：
  - UI 极简黑白重构：`Theme.kt`、`GlassComponents.kt`、`HomeScreen.kt`、`LuminaNavHost.kt` 底部栏、`SubtitleOverlayView.kt` 调色板/绘制（纯色半透明 + 细边线，移除渐变/径向高光/折射光带/光晕）、`OverlayStyleControls.kt` 文案、启动图标/启动页纯黑白、`VideoScreen.kt` 导入卡移除紫粉渐变、设置/权限页过时“液态玻璃”文案。
  - `ProvidersScreen.kt` 重构为分段（语音识别/翻译）+ `GlassSelectField` 供应商下拉 + `ProviderDetailCard`（接口地址/模型/密钥状态/测试结果/启用/测试/编辑/删除），演示配置隐藏“测试连接”；编辑对话框保留全部模板/高级设置，翻译适配器选项增加 OpenCode Go，JSON 模式/最大 tokens 同时适用于 `OPENCODE_GO_CHAT`。
  - OpenCode Go 原生支持：`Adapters.OPENCODE_GO_CHAT`、`OpenCodeGoTranslator`、`TranslationRegistry` 注册、`ProviderTemplates` 新增「OpenCode Go」模板（默认 `claude-haiku-5-5`、`https://opencode.ai/inference/go/openai/v1`、`jsonMode=true`）；`OpenCodeGoTest` 8 项单测。
  - 端侧 ASR 调研：子 Agent 写入 `docs/on_device_asr.md`（129 行，2026-12-23 核对），已审阅并纳入文档索引。
  - 版本 `1.1.0 (3)`，设置关于页更新；`OpenCodeGoTranslator.USER_AGENT = Lumina-Captions/1.1`。
- **验证结果**：
  - 离线单测 **81/81** 通过（`D:/lumina_test_copy`）：Vad 9、SubtitleFormatter 10、DeepSeekAsr 10、ProviderParsing 16、TranslationParser 13、ProviderHttp 15、OpenCodeGo 8。
  - OpenCode Go 临时 live 测试（1/1，Key 环境变量 `OPENCODE_API_KEY`，测试文件已删除不入库）：40 模型、testConnection 362 ms、翻译 1,062 ms、usage 541/80、`Lumina→流光字幕` 生效。
  - release `dist/lumina-captions-v1.1.0.apk`：15,967,070 bytes，SHA-256 `d0c286ce8afc958a21fec09f25c4fe043964d1defdd7f5a87fe6c1aafd3f9129`，v2 签名通过，release DEX 无 `DebugInjectReceiver`。
  - 模拟器 release 验证：首页/服务分段/下拉/详情卡、OpenCode Go 编辑填入 Key→测试连接 40 模型→保存并启用、导入 WAV + 演示 ASR + OpenCode Go 翻译后台任务成功生成 2 条中文字幕（截图 09/10）；实时字幕授权→前台服务→黑白悬浮窗附着/拖动/静音提示（截图 06/07/08）。
  - 清理：验证后强制停止 App 并 `pm clear com.lumina.captions` 清除加密 Key/任务数据；移除 `/sdcard/Download/lumina_en.wav`；关闭模拟器；删除 `/d/lumina_test_copy`（待做）。
- **未完成**：见第 2 节“未完成/未验证”；端侧 ASR 仅调研未实现；真机、直播真实音频、其他 Provider 有效 Key、30 min 视频等仍待条件。
- **下次启动入口**：
  1. 先读 `PROGRESS.md`、`docs/on_device_asr.md`、`docs/testing_report.md` 的未验证清单；确认是否立项端侧 ASR Phase A（许可/分包）。
  2. 真机安装 `dist/lumina-captions-v1.1.0.apk`，配置自己的 OpenCode Go/DeepSeek Key，测试实时字幕直播音频与真实延迟并回填报告。
  3. 改代码后：同步到 ASCII 路径副本跑单测（现 81 项）；release `./gradlew :app:assembleRelease`（约 1m45s）；APK 输出复制到 `dist/lumina-captions-v<version>.apk`，更新 README/PROJECT_STATE 中 SHA-256 与本文件。
- **截图**：`screenshots/` 共 13 张（v1.1.0 极简黑白；旧 v1.0.1 霓虹截图已移除，保留于 git 历史）。
