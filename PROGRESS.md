# PROGRESS — Lumina 字幕

> 更新：2026-12-22 · 当前版本：v1.0.1

## 阶段总览

| 阶段 | 状态 | 完成度 | 说明 |
|---|---|---|---|
| Phase 0 技术调研与可行性验证 | ✅ 完成 | 100% | 环境确认；ColorOS/Android 16 与 AI API 两份调研文档；可编译工程骨架 |
| Phase 1 基础工程与 UI | ✅ 完成 | 100% | Liquid Glass 设计系统、全部页面与导航、API 配置管理、权限引导 |
| Phase 2 实时字幕 | 🟡 实现完成，部分验证 | 90% | 真实内部音频采集代码/授权/前台服务/悬浮窗在模拟器验证；字幕流水线用演示 Provider + debug 合成输入验证；真实音频与真机待验 |
| Phase 3 视频字幕 | ✅ 实现 + 模拟器验证 | 95% | 30 s MP4 完整通过（含重启恢复、编辑、单句重处理、SRT 导出）；30 min 长视频待验 |
| Phase 4 完善与优化 | ✅ 完成 | 97% | Provider 扩展（v1.0.1 补入 DeepSeek ASR 并真实验证）、错误处理、用量/限额、动效与性能选项；真机调优待续 |
| Phase 5 测试与交付 | 🟡 部分完成 | 90% | 73 项离线单测 + 4 项真实 DeepSeek live 测试；release v1.0.1 APK 构建/签名/泄漏检查；模拟器真实 DeepSeek ASR+翻译端到端；27 张截图；真机与其他服务商测试待条件 |

## Phase 0 — 调研与验证
- [x] 本机环境：JDK 21（`D:\andriod_studio\jbr`）、SDK `D:\andriod_sdk`（Android 16 API 36.1）、Gradle 8.13 wrapper、AVD `oppo_find_x8_ultra`
- [x] `docs/coloros_compatibility.md`：MediaProjection/AudioPlaybackCapture 时序、FGS 类型与限制、悬浮窗/点击穿透、ColorOS 后台设置、容器解码限制
- [x] `docs/api_providers.md`：ASR/翻译接口契约、baseURL、模型、错误码、JSON 兼容、密钥存储、2026-12 模型/端点核对
- [x] AGP 8.13.2 + compileSdk 36.1 + Kotlin 2.1.21 骨架编译通过

## Phase 1 — 基础工程与 UI
- [x] 工程配置：`settings.gradle.kts`、version catalog、release/debug 签名、manifest 权限与服务声明
- [x] Room：Provider / Usage / VideoTask / SubtitleCue 实体与 DAO
- [x] DataStore 设置仓库；Keystore `SecretVault`；`AppContainer`
- [x] 设计系统：`LuminaTheme`（深/浅/系统）、液态玻璃卡片/按钮/图标按钮/胶囊/输入框/下拉/对话框/进度条/波形
- [x] 页面：首页、实时字幕、视频翻译、字幕编辑、AI 服务、设置、权限与兼容性引导
- [x] 底部玻璃导航、页面过渡、高刷新率策略、Reduce Motion/省电模式/触感开关

## Phase 2 — 实时字幕
- [x] `RealtimeCaptionService`（FGS `mediaProjection|microphone`；严格授权→startForeground→getMediaProjection→registerCallback 时序）
- [x] `RealtimeAudioCapture`（AudioPlaybackCapture / MIC；16 kHz 单声道 PCM16；权限/状态校验）
- [x] `OnlineVadSegmenter` + 9 项 JVM 单测
- [x] `RealtimePipeline` + `RealtimeStateBus`（临时/确认、上下文翻译、延迟、告警、致命错误停止）
- [x] 通知：常驻状态/暂停/结束；8.5 s 静音诊断
- [x] `SubtitleOverlayController` + `SubtitleOverlayView`：拖动、宽度缩放、字号/透明度/行数/主题、锁定、穿透、悬浮球、暂停/恢复、跨 App 显示
- [x] 模拟器验证：启动授权、悬浮窗出现、暂停/恢复同步、悬浮球、拖动、停止清理；debug 注入验证字幕从管线到悬浮窗/预览/历史渲染；跨 App（桌面）悬浮显示
- [ ] 真机真实视频音频采集与 1–3 s 延迟实测（待用户真机）
- [ ] 真实 ASR/翻译服务（待有效 API Key）

## Phase 3 — 视频字幕
- [x] `AudioExtractor`（MediaExtractor/MediaCodec → 16 kHz WAV 分片，进度回调）
- [x] `AudioChunkInspector`（重启恢复重建分片偏移）
- [x] `VideoProcessor`（提取 → 并行 ASR → 顺序上下文翻译 → 最终化；幂等提交；取消/暂停保护）
- [x] `VideoTaskWorker` + `TaskScheduler`（WorkManager 唯一任务、FGS 进度通知、重启恢复）
- [x] 30 s MP4 模拟器验证：导入、处理中进度、完成、App 重启后自动恢复、后台通知、SRT 导出文件有效
- [x] `AudioClipExtractor` + 单句重新识别/重新翻译（模拟器验证）
- [x] 编辑：搜索、展开编辑、时间轴校验、保存；Media3 播放器与字幕叠加同步
- [x] 导出：SRT/ASS/VTT/TXT/JSON × 原文/译文/双语（10 项单测 + 设备 SRT 导出实文件）
- [ ] 30 分钟以上长视频、断网恢复、暂停竞态、多任务并行实测
- [ ] 真实 Provider 文件翻译端到端（待 API Key）

## Phase 4 — 多 Provider 与完善
- [x] ASR 适配器：OpenAI 兼容（含 SiliconFlow 最小字段、gpt-transcribe JSON 模式、兼容性降级）、Deepgram、Azure Fast、Google v1、阿里云 Qwen-ASR、Mock
- [x] 翻译适配器：OpenAI 兼容（DeepSeek/OpenAI/Qwen/GLM/MiniMax/OpenRouter/SiliconFlow/自定义；JSON/非 JSON/token 参数降级）、Gemini、Anthropic、Mock
- [x] `AiGateway`：预算守卫、重试退避、备用切换、用量计费
- [x] 错误分类、Retry-After、200 内嵌错误、脱敏
- [x] 真实 Groq `/models` 401 网络测试通过（错误正确提示）
- [x] **v1.0.1**：新增 `deepseek_asr` 适配器（`POST /v1/tools/asr`，仅 file 字段，16-bit PCM WAV/Ogg Opus，≤8 MiB/≤120 s，无时间戳分片对齐，自动语言检测）与 DeepSeek ASR 模板
- [x] **v1.0.1 真实 API 实测**：DeepSeek ASR 识别 12.8 s 英文语音（准确转写，`duration_ms=12800`，直连 1.45 s）；DeepSeek `deepseek-flash` 翻译（含上下文/术语表）；App 内配置两服务、导入 WAV、后台 6 s 完成并显示英中双语字幕（截图 23/23b/23c）
- [x] 18+ 模板卡、模板添加、模型列表、编辑/测试/启用/删除、备用选择、费用单价
- [ ] 其余云端适配器真实连通性验证（待 API Key）

## Phase 5 — 测试交付
- [x] 离线 JVM 测试 **73/73** 通过（ASCII 路径副本运行）：`VadTest 9`、`SubtitleFormatterTest 10`、`DeepSeekAsrTest 10`、`ProviderParsingTest 16`、`TranslationParserTest 13`、`ProviderHttpTest 15`
- [x] 临时 live 测试 **4/4** 通过（不提交、Key 走环境变量）：DeepSeek ASR 生产适配器、DeepSeek ASR→翻译链路、多句术语表翻译、连接测试与模型列表
- [x] Release APK v1.0.1 构建（15,984,242 bytes，versionCode 2）；v2 签名验证通过；`DebugInjectReceiver` 不在 release manifest；v1.0.1 关闭 `lintVitalRelease` 后构建约 1m47s
- [x] Release APK 模拟器安装、冷启动、视频全流程、实时授权/悬浮窗、权限页/设置页/Provider 页验证
- [x] Keystore 存储与 DB 无明文校验；清除全部 Key 验证
- [x] 截图 27 张（`screenshots/`，新增 23/23b/23c DeepSeek 真实链路与启用状态）；文档 11 份
- [ ] 真机（OPPO Find X8 Ultra / ColorOS 16）验收测试
- [ ] 有真实 API Key 的识别与翻译验收测试（日语/英语）
- [ ] 30 min 视频、断网、限流/额度耗尽真实场景验收

## 验收标准对照（模拟器已验证 / 待真机与真实 Key）

| 验收项 | 状态 | 证据/说明 |
|---|---|---|
| 实时音频采集 | 🟡 流程已验，真实音频待真机 | MediaProjection 授权+AudioRecord 启动+静音诊断；`-no-audio` 无法验证真实媒体音频 |
| 实时语音识别（真实 API） | 🟡 文件链路已实测，直播未测 | DeepSeek ASR 真实识别英文 12.8 s 语音返回准确转写（`/v1/tools/asr`）；实时字幕的直播音频 + 真实 ASR 延迟未测 |
| 实时翻译（真实 API） | 🟡 文件链路已实测，直播未测 | DeepSeek `deepseek-flash` 真实翻译（含上下文与术语表，usage 已解析）；实时直播链路未测 |
| 悬浮窗跨应用/拖动/调整 | ✅ 模拟器 | 悬浮球/暂停/拖动/跨 App/文本渲染已验证；宽度缩放手势代码已实现未单独截图 |
| 视频导入与处理 | ✅ 模拟器 30 s MP4 | 缩略图/元数据/音频分段/并行 ASR/翻译/重启恢复 |
| 30 min 长视频 / 真实日语视频 | ⛔ 未测 | 当前测试素材为 30 s 1920×1080 MP4（无真实日语语音），仅验证流水线与演示 Provider |
| 字幕编辑/单句重识别/重翻译 | ✅ 模拟器（演示 Provider） | 截图 12；单句重识别走出原视频截取→ASR→翻译 |
| 字幕导出 | ✅ 模拟器 | SRT 实文件已保存并拉回（`testdata/exported-sample-30s.zh.srt`）；其余格式由单测覆盖 |
| DeepSeek ASR + 翻译（真实 API） | ✅ 真实 API + 模拟器 App 端到端 | 生产适配器 live 测试 + v1.0.1 release App 导入 WAV 后台生成英中双语（`23_deepseek_asr_real_editor.png`）；日语/中文真实语音与实时链路未测 |
| API 独立切换 / 备用 / Key 加密 | ✅ 模拟器 + 单测 | Groq 保存→加密→重启解密→启用切换→清除回落演示；备用逻辑由网关实现（未跨真实服务实测） |
| UI 液态玻璃 | ✅ 模拟器 | 深浅主题与 27 张截图 |
| 隐私安全 | ✅ 模拟器 + 单测 | vault 密文、DB/WAL 无明文、HTTPS-only、脱敏单测 |
| APK 可构建安装 | ✅ | `dist/lumina-captions-v1.0.1.apk`（SHA-256 `d9187f4e…26bbe`），v2 校验，模拟器安装启动并用真实 DeepSeek 完成任务 |

## 阻塞与所需条件
1. **其他真实 API 测试**：DeepSeek ASR + 翻译已用用户提供的 Key 实测（英文 12.8 s 语音 + 后台任务）；Groq/OpenAI/Deepgram/Azure/Google/阿里云/Gemini/Claude/Qwen/GLM/MiniMax/OpenRouter/SiliconFlow 仍需有效 Key 验证；实时字幕的真实音频直播链路未测。**用户在对话中公开的 DeepSeek Key 建议尽快轮换**（验证后已清除模拟器应用数据，未写入仓库/日志/APK）。
2. **真机测试**：需要 OPPO Find X8 Ultra（或同 ColorOS 16 设备）开启 USB 调试或手动按 `docs/testing_report.md` 清单执行。
3. 上述条件未满足前，不声称真实识别/翻译、真机后台保活、真实内部音频捕获已通过。
