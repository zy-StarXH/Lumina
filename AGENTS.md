# AGENTS.md — Lumina 字幕项目上下文记忆

> 最后更新：2026-12-22 · 版本：v1.0.0 · 维护者：总指挥 Agent（跨会话复用）

## 1. 项目概览

- **项目名**：Lumina 字幕（Lumina Captions）
- **包名**：`com.lumina.captions`（debug：`com.lumina.captions.debug`）
- **定位**：本地优先的 Android AI 视频字幕与翻译应用，支持（1）跨 App 实时内部音频字幕悬浮窗，（2）视频文件后台识别/翻译/编辑/导出。
- **目标设备**：OPPO Find X8 Ultra（ColorOS 16 / Android 16 / 骁龙 8 至尊版）；`minSdk 26`、`targetSdk 36`、`compileSdk 36.1`。
- **架构**：单 `:app` 模块 + 清晰分包（Clean Architecture + MVVM）：
  `ui`（Compose/ViewModel）→ `domain`（模型/格式化）→ `data`（Room/DataStore/Keystore/Repository）→ `provider`（ASR/翻译适配器 + `AiGateway`）→ `audio/realtime/video/overlay`（平台能力与流水线）。
- **依赖注入**：`di/AppContainer` 手工容器（无 Hilt，减少 KAPT/KSP 与构建风险）。导航：Navigation Compose 字符串路由。
- **核心依赖**：Kotlin 2.1.21、Compose BOM 2025.06.01、Material 3 1.3.2、Media3 1.8.0、Room 2.7.2（KSP）、DataStore 1.1.7、WorkManager 2.10.2、OkHttp 4.12.0、kotlinx.serialization 1.8.1、AGP 8.13.2、Gradle 8.13。
- **构建环境**：
  - JDK 21：`D:\andriod_studio\jbr`
  - Android SDK：`D:\andriod_sdk`（Platform `android-36.1`，Build-Tools 36.1.0/37.0.0，Platform-Tools 37.0.0）
  - 模拟器 AVD：`oppo_find_x8_ultra`（`emulator-5554`，image `android-37.2/google_apis_ps16k/x86_64`，需 `-no-window -gpu swiftshader_indirect -no-audio`；竖屏 `settings put system user_rotation 1` + `accelerometer_rotation 0`）
- **交付物**：`dist/lumina-captions-v1.0.0.apk`（release，15.98 MB，debug keystore 签名，v2 签名验证通过）。

## 2. 需求清单（已实现）

### 实时字幕
- [x] AudioPlaybackCapture 内部音频采集（API 29+，含 MediaProjection 授权时序、`registerCallback`、停止回调）
- [x] 麦克风备选模式（用户主动切换）
- [x] `OnlineVadSegmenter`：自适应能量 VAD、预卷、临时片段、静音/最大长度切分、flush
- [x] `RealtimePipeline`：临时 ASR 可取消、最终队列有序处理、过期结果丢弃、上下文翻译、术语表/自定义提示词、延迟测量、临时 WAV 即用即删
- [x] 临时/最终字幕平滑更新与去重（`sequence = segmentId*1000 + idx`）
- [x] 前台服务 + 常驻通知（暂停/恢复/结束）+ 静音 8.5 s 诊断提示
- [x] 悬浮窗：液态玻璃胶囊、拖动、右边缘/右下角宽度缩放、字号/不透明度/行数/主题、锁定、点击穿透、悬浮球、暂停/恢复、模式切换、安全区与横竖屏适配

### 视频文件
- [x] SAF 导入 + 分享菜单（`ACTION_SEND`）+ 元数据/缩略图
- [x] MediaExtractor/MediaCodec 解码 → 16 kHz 单声道 PCM16 → 分段 WAV（10–60 s 可配）
- [x] WorkManager + `dataSync` 前台服务：排队、进度通知、暂停、继续、取消、重试、重启恢复
- [x] 并行 ASR（按 Provider `maxConcurrency`）+ 幂等分片检查点 + 逐批翻译检查点
- [x] 单句重新识别（`AudioClipExtractor` 截取原视频片段）与单句重新翻译、时间轴/文本编辑、搜索
- [x] Media3 播放器同步预览 + 字幕叠加
- [x] 导出 SRT/ASS/VTT/TXT/JSON × 原文/译文/双语

### 多 Provider
- [x] ASR：`openai_asr`（OpenAI/Groq/硅基流动/自定义）、`deepgram_asr`、`azure_fast_asr`、`google_v1_asr`、`aliyun_qwen_asr`、`mock_asr`
- [x] 翻译：`openai_chat`（DeepSeek/OpenAI/Qwen/GLM/MiniMax/OpenRouter/SiliconFlow/自定义）、`gemini_chat`、`anthropic_chat`、`mock_translation`
- [x] 独立配置/激活/备用切换/模型列表/连接测试/自定义请求头/提示词/超时/并发/分段/重试/单价
- [x] 错误分类（401/402/403/429 限流 vs 配额/5xx/超时/网络/200 内嵌错误）、退避重试、Retry-After
- [x] 用量/费用估算、每月消费上限、月/累计统计
- [x] Keystore AES-256-GCM 加密 Key；HTTPS-only；错误脱敏

### UI/UX
- [x] Liquid Glass 设计系统（深浅主题、背景光晕、玻璃卡、渐变按钮、胶囊、按压光晕/弹性、页面过渡、进度流光、波形、字幕平滑过渡）
- [x] 首页/实时/视频/编辑/AI 服务/设置/权限引导；底部玻璃导航
- [x] 高刷新率策略、减少动画、低功耗模式、触感反馈
- [x] 默认中文 + `values-en` 基础资源（主要 UI 文案仍以中文硬编码于 Compose，完整国际化列为后续项）

### 未完成/未验证（诚实记录）
- [ ] 有效真实 API Key 下的真实 ASR/翻译端到端验证（无 Key；仅完成真实 Groq 401 网络测试）
- [ ] ColorOS 16 / OPPO Find X8 Ultra 真机权限路径、后台保活、真实内部音频捕获与延迟测试
- [ ] 真实 30 分钟以上长视频、断网恢复、真实暂停/继续时间窗测试
- [ ] 阿里云/Google/Azure/Deepgram/Anthropic/Gemini 等真实服务实测（合约与解析由单测/MockWebServer 覆盖）
- [ ] 实时 WebSocket/OpenAI Realtime 流式 ASR（当前为分片伪流式）；字幕嵌入视频导出（规划中）
- [ ] 完整英文 UI 国际化；超长视频（>2h）性能调优

## 3. 进度追踪

| 阶段 | 状态 | 说明 |
|---|---|---|
| Phase 0 调研与初始化 | ✅ 完成 | 环境确认、Git 初始化、`docs/coloros_compatibility.md`、`docs/api_providers.md`、可编译骨架 |
| Phase 1 基础工程与 UI | ✅ 完成 | 主题/组件/导航/所有页面/API 配置管理/权限引导 |
| Phase 2 实时字幕 | ✅ 实现 + 模拟器部分验证 | 内部音频采集启动、MediaProjection 授权、悬浮窗拖拽/暂停/悬浮球/跨 App；字幕文本链路用 debug 注入验证；真实音频/真机待测 |
| Phase 3 视频字幕 | ✅ 实现 + 模拟器验证 | 30 s MP4 导入→处理→重启恢复→编辑→单句重识别/重译→导出 SRT 全通过 |
| Phase 4 完善优化 | ✅ 完成 | 多 Provider、测试连接/模型列表、备用/限额/用量、视觉细节与异常处理 |
| Phase 5 测试交付 | 🟡 部分完成 | 63 单测通过、release APK 构建/安装/验证通过、截图 24 张；真机与真实 API 测试待用户提供条件 |

待办优先级：
1. 用户提供有效 API Key 后在真机/模拟器跑真实 ASR+翻译（至少 Groq Whisper + DeepSeek，日语/英语）。
2. ColorOS 16 真机验证权限路径、后台/锁屏保活、AudioPlaybackCapture 实际捕获（含禁止捕获 App 静音提示）。
3. 30 分钟以上视频与网络中断/恢复测试；按下暂停/继续的竞态验证；修正实际暴露的问题。
4. 打磨：完整英文资源、把中文硬编码迁移至 strings.xml；可选 Haze/背景模糊；实时 WebSocket 流式 ASR；字幕嵌入视频。
5. 商店发布前：替换 release 签名 keystore、隐私政策、上架合规检查。

## 4. 关键决策

1. **单模块分包而非多 Gradle 模块**：在交付周期内降低构建/集成风险，保持分层清晰；若后续扩展再拆 `:core/:data/:provider/:feature`。
2. **手工 DI（AppContainer）替代 Hilt**：减少 KSP 编译与版本兼容风险，构造集中且可审计。
3. **分片伪流式 ASR 而非 WebSocket Realtime**：各服务商统一走 HTTP 分片，VAD 临时片段提供近似实时体验；OpenAI Realtime 仅记录为后续项。
4. **不使用 FFmpeg**：依赖平台 MediaExtractor/MediaCodec，APK ~16 MB、无额外许可证负担；MKV/MOV/异常编码兼容性依赖设备解码器，已明确提示。
5. **演示模式内置并默认激活**：无 Key 可完整体验与自动化验证；界面/首页/提示条/Provider 卡片均显著标注“离线演示”，真实模板默认不激活。
6. **悬浮窗用原生 Canvas View 而非 ComposeView**：避免 Compose 生命周期宿主与持续重组开销；不强行做实时背景模糊，采用半透明渐变 + 高光 + 折射光带降级方案；点击穿透时限制不透明度至 0.8 以符合 Android 12+ 不可信触摸规则。
7. **WorkManager `dataSync` 前台服务**：必须在 manifest 显式合并 `androidx.work.impl.foreground.SystemForegroundService` 并声明 `foregroundServiceType="dataSync"`，否则 Android 14+ `setForeground` 抛 `IllegalArgumentException`（模拟器实测发现并已修复）。
8. **外部 API 版本按 2026-12 官方文档更新**（见 `docs/api_providers.md` 与 `ProviderTemplates.kt`）：Gemini `systemInstruction`/`responseJsonSchema`、Anthropic `anthropic-version: 2026-10-21` + `output_config`（400 回退，401 回退 Bearer）、Azure Fast Transcription `2025-10-15` 与 `cognitiveservices.azure.com`、Google `x-goog-api-key` 头、SiliconFlow 仅 `file+model` 模式、MiniMax `api.minimax.cn/v1` + `max_completion_tokens`、DeepSeek `https://api.deepseek.com` + `deepseek-flash` 等。
9. **Keystore 直连 AES-GCM**（不使用已废弃的 `EncryptedSharedPreferences`）：`v1:iv:ciphertext` 存私有 SharedPreferences；备份规则排除全部应用数据。
10. **明文路径问题处理**：工程目录 `AI字幕` 含非 ASCII；`android.overridePathCheck=true` 保证构建，单元测试在 ASCII 路径副本运行。`testDebugUnitTest` 直接在原路径会因 test worker classpath 编码报 `ClassNotFoundException`（非代码缺陷）。

## 5. 问题记录

| 问题 | 状态 | 解决方案/说明 |
|---|---|---|
| 非 ASCII 路径导致 AGP 拒绝构建 | ✅ | `gradle.properties` 添加 `android.overridePathCheck=true` |
| 单元测试 test worker `ClassNotFoundException`（中文路径 classpath） | ✅ 规避 | 复制到 ASCII 路径（如 `D:\lumina_test_copy`）运行；源码不修改；详见 testing_report |
| 首页渐变标题渲染为渐变色块 | ✅ | `drawWithContent` + `BlendMode.SrcIn` 需要 `CompositingStrategy.Offscreen` |
| 悬浮窗文字左侧被裁切 | ✅ | `StaticLayout` 使用的 `TextPaint.textAlign` 必须为 `LEFT`（不能为 CENTER） |
| 只读下拉字段点击不展开 | ✅ | OutlinedTextField 抢焦点；叠加透明可点击层统一打开 DropdownMenu |
| WorkManager 视频任务在 Android 14+ 崩溃 | ✅ | manifest 合并 `SystemForegroundService` + `foregroundServiceType="dataSync"` |
| 保存 Provider 后列表不刷新 Key 状态 | ✅ | 先写 vault 再更新 Room（新建时写入后再 update 一次触发二次失效），避免观察者抢在密文写入前读取 |
| 禁用状态文本框变实心灰（编辑器忙碌时） | ✅ | GlassTextField 增加 `readOnly`，忙碌时保持正常玻璃样式 |
| 模拟器无音频（`-no-audio`）下实时字幕无真实语音 | 环境限制 | 静音诊断按预期提示；用 debug-only 广播注入合成 chunk 验证 pipeline→悬浮窗文本 |
| 模拟器冷启动约 8–15 s（软件 GPU） | 环境限制 | 真机预期显著更快；未在本会话中 profiling 启动 |
| release `assembleRelease` 因 `lintVitalRelease` 耗时极长（本机约 12 h） | 待优化 | 已产出 APK；建议后续在 `app/build.gradle.kts` 增加 `lint { checkReleaseBuilds = false }` 或仅本地增量调试时跳过 lint，并在 CI 单独跑 lint |
| 提示词/翻译模板模型名可能随服务商演进 | 持续 | 全部字段可编辑；设置页可获取模型列表；见 api_providers.md“未验证/易变清单” |

## 6. 会话快照（2026-12-21 → 2026-12-22）

- **完成**：从空目录交付可安装 release APK；全部核心页面、Provider 层、实时服务/悬浮窗、视频后台流水线、编辑导出、权限引导、文档与截图落地。
- **验证**：63 项 JVM 单测通过；release APK v2 签名有效、`DebugInjectReceiver` 未泄漏；模拟器上 release 完整跑通视频导入→后台处理→重启恢复→编辑→单句重识别/重译→导出 SRT（`testdata/exported-sample-30s.zh.srt`）；debug 验证实时授权、前台服务、悬浮窗（拖动/暂停/悬浮球/跨应用）、demo pipeline 注入出字幕；Keystore 密文与 Room 无明文 Key 校验；设置清除全部 Key 后回到演示模式；真实 Groq 401 错误路径验证。
- **未完成**：有效真实 API Key 的端到端真实识别/翻译；ColorOS 16 真机验证；30 分钟长视频与断网/暂停竞态实测。
- **下次启动入口**：
  1. 查看 `PROGRESS.md`、`docs/testing_report.md`“未验证项”。
  2. 在 OPPO Find X8 Ultra 安装 `dist/lumina-captions-v1.0.0.apk`，按 `docs/user_guide.md` 配置权限与真实 API Key，跑真实测试并回填报告。
  3. 若需改代码后重建：修改 `app/` 后在 ASCII 副本同步并跑单测；若 `lintVitalRelease` 仍过慢，为 release 关闭 `checkReleaseBuilds` 再构建并重新复制 APK 到 `dist/`。
  4. 真机验证前建议先清理模拟器/测试数据：Settings → 清除全部 API Key（本机 release APK 数据为独立安装，未含测试假 Key；debug 包中保留了测试假 Key 仅用于验证，不随 release 分发）。
- **截图**：`screenshots/01…22`（见 README）；临时文件已清理；测试视频 `testdata/sample-30s.mp4` 与 DB 校验副本已在 `.gitignore` 排除。
