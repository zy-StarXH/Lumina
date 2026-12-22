# PROGRESS — Lumina 字幕

> 更新：2026-12-23 · 当前版本：v1.1.0

## 阶段总览

| 阶段 | 状态 | 完成度 | 说明 |
|---|---|---|---|
| Phase 0 技术调研与可行性验证 | ✅ 完成 | 100% | 环境确认；ColorOS/Android 16 与 AI API 调研文档；可编译工程骨架 |
| Phase 1 基础工程与 UI | ✅ 完成 | 100% | v1.1.0 极简黑白设计系统、全部页面与导航、AI 服务分段/下拉式配置、权限引导 |
| Phase 2 实时字幕 | 🟡 实现完成，部分验证 | 90% | 真实内部音频采集代码/授权/前台服务/黑白悬浮窗在模拟器验证；真实音频与真机待验 |
| Phase 3 视频字幕 | ✅ 实现 + 模拟器验证 | 95% | 30 s MP4 完整通过；v1.1.0 WAV 演示 ASR + OpenCode Go 真实翻译端到端；30 min 长视频待验 |
| Phase 4 完善与优化 | ✅ 完成 | 98% | 多 Provider（v1.1.0 加 OpenCode Go）、极简 UI 改版、端侧 ASR 调研；真机调优待续 |
| Phase 5 测试与交付 | 🟡 部分完成 | 90% | 81 项离线单测 + OpenCode Go live 1 项 + DeepSeek live 4 项；release v1.1.0 APK 构建/签名/泄漏检查；模拟器验证；13 张黑白截图；真机与其他服务商测试待条件 |

## Phase 0 — 调研与验证
- [x] 本机环境：JDK 21（`D:\andriod_studio\jbr`）、SDK `D:\andriod_sdk`（Android 16 API 36.1）、Gradle 8.13 wrapper、AVD `oppo_find_x8_ultra`
- [x] `docs/coloros_compatibility.md`：MediaProjection/AudioPlaybackCapture 时序、FGS 类型与限制、悬浮窗/点击穿透、ColorOS 后台设置、容器解码限制
- [x] `docs/api_providers.md`：ASR/翻译接口契约、baseURL、模型、错误码、JSON 兼容、密钥存储、2026-12 模型/端点核对（v1.1.0 补 OpenCode Go）
- [x] `docs/on_device_asr.md`（v1.1.0）：端侧 ASR 模型与运行时调研、延迟预算、打包/许可与接入建议
- [x] AGP 8.13.2 + compileSdk 36.1 + Kotlin 2.1.21 骨架编译通过

## Phase 1 — 基础工程与 UI
- [x] 工程配置：`settings.gradle.kts`、version catalog、release/debug 签名、manifest 权限与服务声明
- [x] Room：Provider / Usage / VideoTask / SubtitleCue 实体与 DAO
- [x] DataStore 设置仓库；Keystore `SecretVault`；`AppContainer`
- [x] 设计系统（v1.1.0 重写）：`LuminaTheme` 极简黑白（深黑/浅白、中性灰、系统蓝强调、语义色）；卡片/按钮/图标按钮/胶囊/输入框/下拉/对话框/进度条/波形全部去渐变去光晕
- [x] 页面：首页、实时字幕、视频翻译、字幕编辑、AI 服务、设置、权限与兼容性引导
- [x] AI 服务页重构：分段「语音识别/翻译」+ 供应商下拉栏 + 详情卡；不再需要长列表滚动
- [x] 底部中性胶囊导航、页面过渡、高刷新率策略、Reduce Motion/省电模式/触感开关
- [x] 启动页/自适应图标改纯黑底白字幕线条；移除紫粉蓝渐变

## Phase 2 — 实时字幕
- [x] `RealtimeCaptionService`（FGS `mediaProjection|microphone`；严格授权→startForeground→getMediaProjection→registerCallback 时序）
- [x] `RealtimeAudioCapture`（AudioPlaybackCapture / MIC；16 kHz 单声道 PCM16；权限/状态校验）
- [x] `OnlineVadSegmenter` + 9 项 JVM 单测
- [x] `RealtimePipeline` + `RealtimeStateBus`（临时/确认、上下文翻译、延迟、告警、致命错误停止）
- [x] 通知：常驻状态/暂停/结束；8.5 s 静音诊断
- [x] `SubtitleOverlayController` + `SubtitleOverlayView`（v1.1.0 黑白调色板/纯色半透明表面/细边线；拖动、宽度缩放、字号/不透明度/行数/主题、锁定、穿透、悬浮球、暂停/恢复、跨 App）
- [x] 模拟器验证：启动授权、黑白悬浮窗出现、拖动、暂停/恢复、悬浮球、停止清理；静音诊断；v1.1.0 截图 06/07/08
- [ ] 真机真实视频音频采集与真实 API 延迟实测（待用户真机）
- [ ] 端侧 ASR（sherpa-onnx + SenseVoice）集成（仅调研完成）

## Phase 3 — 视频字幕
- [x] `AudioExtractor`（MediaExtractor/MediaCodec → 16 kHz WAV 分片，进度回调）
- [x] `AudioChunkInspector`（重启恢复重建分片偏移）
- [x] `VideoProcessor`（提取 → 并行 ASR → 顺序上下文翻译 → 最终化；幂等提交；取消/暂停保护）
- [x] `VideoTaskWorker` + `TaskScheduler`（WorkManager 唯一任务、FGS 进度通知、重启恢复）
- [x] 30 s MP4 模拟器验证：导入、处理中进度、完成、App 重启后自动恢复、后台通知、SRT 导出文件有效
- [x] v1.1.0 端到端：导入 12.8 s WAV，演示 ASR + OpenCode Go 真实翻译，后台完成生成 2 条中文字幕（截图 10）
- [x] `AudioClipExtractor` + 单句重新识别/重新翻译
- [x] 编辑：搜索、展开编辑、时间轴校验、保存；Media3 播放器与字幕叠加同步
- [x] 导出：SRT/ASS/VTT/TXT/JSON × 原文/译文/双语（10 项单测 + 设备 SRT 导出实文件）
- [ ] 30 分钟以上长视频、断网恢复、暂停竞态、多任务并行实测

## Phase 4 — 多 Provider 与完善
- [x] ASR 适配器：OpenAI 兼容、DeepSeek（`/v1/tools/asr`）、Deepgram、Azure Fast、Google v1、阿里云 Qwen-ASR、Mock
- [x] 翻译适配器：OpenAI 兼容、**OpenCode Go（v1.1.0）**、Gemini、Anthropic、Mock
- [x] `AiGateway`：预算守卫、重试退避、备用切换、用量计费
- [x] 错误分类、Retry-After、200 内嵌错误、脱敏
- [x] 真实 Groq `/models` 401 错误路径测试通过
- [x] **v1.0.1 真实 API 实测**：DeepSeek ASR 12.8 s 英文语音 + `deepseek-flash` 翻译 + App 内端到端
- [x] **v1.1.0 OpenCode Go**：原生适配器/模板/8 项单测；临时 live 测试（40 模型、362 ms 连接、1,062 ms 翻译 2 句、术语表生效）；模拟器 release 内配置→测试→启用→视频翻译端到端
- [x] 20+ 模板卡、模板添加、模型列表、编辑/测试/启用/删除、备用选择、费用单价
- [ ] 其余云端适配器真实连通性验证（待 Key）

## Phase 5 — 测试交付
- [x] 离线 JVM 测试 **81/81** 通过（ASCII 路径副本）：`VadTest 9`、`SubtitleFormatterTest 10`、`DeepSeekAsrTest 10`、`ProviderParsingTest 16`、`TranslationParserTest 13`、`ProviderHttpTest 15`、`OpenCodeGoTest 8`
- [x] 临时 live 测试：OpenCode Go **1/1** 通过（v1.1.0，不提交、Key 走 `OPENCODE_API_KEY`）；DeepSeek **4/4** 通过（v1.0.1，不提交）
- [x] Release APK v1.1.0 构建（15,967,070 bytes，versionCode 3）；v2 签名验证通过；release DEX 无 `DebugInjectReceiver`；无真实 Key；构建约 1m45s
- [x] Release APK 模拟器安装、冷启动、首页/服务页/视频页/设置页/实时页、OpenCode Go 配置、视频翻译、悬浮窗验证
- [x] Keystore 存储与 DB 无明文校验（v1.0.0/v1.0.1）；测试后 `pm clear`
- [x] 截图 13 张（`screenshots/`，v1.1.0 黑白；含 OpenCode Go 真实验证 09/10）；文档 12 份（新增 `docs/on_device_asr.md`）
- [ ] 真机（OPPO Find X8 Ultra / ColorOS 16）验收测试
- [ ] 真实日语/中文语音与直播实时延迟验收
- [ ] 30 min 视频、断网、限流/额度耗尽真实场景验收

## 验收标准对照

| 验收项 | 状态 | 证据/说明 |
|---|---|---|
| 实时音频采集 | 🟡 流程已验，真实音频待真机 | MediaProjection 授权+AudioRecord 启动+静音诊断；`-no-audio` 无法验证真实媒体音频 |
| 实时语音识别（真实 API） | 🟡 文件链路已实测，直播未测 | DeepSeek ASR 真实识别英文 12.8 s 语音返回准确转写；实时直播链路未测 |
| 实时翻译（真实 API） | 🟡 文件链路已实测，直播未测 | DeepSeek 与 OpenCode Go 均完成真实翻译与 App 内文本任务验证；直播链路未测 |
| 悬浮窗跨应用/拖动/调整 | ✅ 模拟器 | v1.1.0 黑白胶囊附着/拖动/暂停/悬浮球/静音告警已验证；宽度缩放代码已实现未单独截图 |
| 视频导入与处理 | ✅ 模拟器 | 30 s MP4 全流程 + v1.1.0 WAV + OpenCode Go 真实翻译任务 |
| 30 min 长视频 / 真实日语视频 | ⛔ 未测 | 当前素材为 30 s MP4 与 12.8 s WAV；演示日语词库非真实日语语音 |
| 字幕编辑/单句重识别/重翻译 | ✅ 模拟器（演示 Provider） | 历史截图与流程验证 |
| 字幕导出 | ✅ 模拟器 | SRT 实文件已保存并拉回；其余格式由单测覆盖 |
| DeepSeek ASR + 翻译（真实 API） | ✅ 文件链路 + 模拟器 App 端到端 | v1.0.1 记录保留在 CHANGELOG |
| OpenCode Go 翻译（真实 API） | ✅ live 适配器 + 模拟器 App 端到端 | 40 模型；1,062 ms；App 内测试/启用/视频翻译；截图 09/10 |
| AI 服务下拉配置 | ✅ 模拟器 | 分段 + 下拉 + 详情卡；截图 02/02b/03/03b/03c |
| UI 极简黑白 | ✅ 模拟器 | 首页/导航/服务/视频/设置/实时/悬浮窗/启动图标；截图 01–08 |
| 端侧 ASR | 📄 仅调研 | `docs/on_device_asr.md`；推荐 sherpa-onnx + SenseVoiceSmall；未集成 |
| 隐私安全 | ✅ 模拟器 + 单测 | vault 密文、DB/WAL 无明文、HTTPS-only、脱敏单测；验证后清除数据 |
| APK 可构建安装 | ✅ | `dist/lumina-captions-v1.1.0.apk`（SHA-256 `d0c286ce…d3f9129`），v2 校验，模拟器安装运行 |

## 阻塞与所需条件
1. **端侧 ASR 集成决策**：需确认 SenseVoice FunASR 模型许可与分包策略（独立 offline flavor / dynamic feature），并取得 8 Elite 真机 RTF/PSS 数据后再实施 Phase A。
2. **真机测试**：需要 OPPO Find X8 Ultra（或同 ColorOS 16 设备）按 `docs/testing_report.md` 清单执行；实时直播延迟与后台保活只能在真机确认。
3. **其他真实 API**：OpenCode Go 与 DeepSeek 已实测；其余云端 Provider 仍需有效 Key。**对话中公开过的 Key 建议尽快轮换**；验证后已清除模拟器内应用数据与测试文件。
