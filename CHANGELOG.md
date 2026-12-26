# Changelog

All notable changes to Lumina 字幕 are documented here. Format follows Keep a Changelog; versions use SemVer.

## [1.4.1] — 2026-12-26

### Fixed（针对用户反馈的内置播放器 4 项难用问题）
- **长按视频两侧临时加速（松手恢复）**：原先手势层仅识别 `detectTapGestures`（单击/双击），不支持长按。现改为自定义 `awaitEachGesture` 统一手势状态机：按住视频任意一侧超过约 420ms 即临时以 `max(2.0, 当前倍速)` 播放，中央显示「2.0x 倍速中 · 松手恢复 1.0x」HUD 并触发触感反馈，松手立即恢复原倍速；长按期间屏幕不误触单击显隐或拖动跳转。
- **拖动调整播放进度**：
  - 新增**在视频画面上左右水平拖动**快进/快退（拖动窗口按时长自适应：≤30s 视频全片映射，长视频按 30–300s 窗口比例映射），屏幕中央实时显示目标时间与偏移秒数 HUD，松手后精确 `seekTo` 并同步时间码；
  - 修复进度条**拖不动**：原实现叠加了两个独立 `pointerInput`（`detectHorizontalDragGestures` + `detectTapGestures`）互相竞争手势事件，现合并为单一 `awaitEachGesture` 处理「按下即定位 + 连续移动 + 松手提交 seek」，热区高度增至 30dp、滑块 16dp。
- **倍速调节易用性**：
  - 原先倍速入口仅是顶栏小字下拉，不够直观。现改为**模态「播放倍速」弹窗**（0.5x / 0.75x / 1.0x / 1.25x / 1.5x / 2.0x / 2.5x / 3.0x 八档），弹窗内提示长按 2x 用法；
  - 顶栏和底栏都常驻显示当前倍速胶囊（如 `1.5x`），点击任意一处即可打开弹窗；当前选择蓝字高亮；倍速通过 `LaunchedEffect(player, effectiveSpeed)` 统一应用到 ExoPlayer（播放器重建也不会丢倍速）。
- **点击视频字幕上移遮挡画面**：原实现字幕底部 padding 在「控制栏隐藏 28dp / 显示 104–132dp」之间切换，每次点击字幕都会大幅上下跳动。现改为**固定锚点 `bottomPadding = 80.dp`**（配合底部控制栏压缩到两行紧凑布局：30dp 进度条 + 34dp 模式/倍速/样式/全屏行），字幕位置完全不受控制栏显隐影响，也不再被控制栏遮挡；字号/底色/画面比例收纳进独立「字幕与画面」弹窗（底栏 `Tune` 图标），减少底栏占用高度。

### Added（同步调研主流播放器加入的顺手交互）
- 参照西瓜/抖音（长按 2x）、B站/MX Player/VLC（水平拖动 seek + 两侧上下滑亮度/音量 + 双击 ±10s）：补充**左侧上下滑动调亮度、右侧上下滑动调音量**（带百分比 HUD，退出页面时恢复窗口原亮度），以及双击左/右半屏 ±10s 浮动提示胶囊；播放结束后点播放按钮自动从头重播；进度轮询与显示对 `durationMs` 统一钳制（修复模拟器上播放结束出现 `00:32 / 00:30`）。

### Verified
- 离线 JVM 单测 **116/116 通过**（无回归）。
- 模拟器（AVD `oppo_find_x8_ultra` debug 包）实测：
  - 长按左侧 → 中央弹出「2.0x 倍速中 / 松手恢复 1.0x」HUD，松手恢复 1.0x（截图 `32_player_longpress_boost_left.png`）；
  - 视频区水平拖动 → 中央时间预览 HUD（截图 `34_player_drag_seek_hud.png`），进度跳转经数据库 `lastPositionMs` 核实（拖动至约 19.6s）；
  - 进度条点击 40% → `lastPositionMs = 12266ms`；进度条 `motionevent` 拖动至 78% → `lastPositionMs = 23769ms`（精确生效）；
  - 底栏倍速胶囊 → 「播放倍速」弹窗（截图 `40_player_speed_dialog.png`）→ 选择 `1.5x` → 顶栏/底栏均显示 `1.5x`（截图 `41_player_speed_1_5x.png`）；
  - 字幕位置：控制栏隐藏与显示两张截图对比字幕 y 坐标完全一致，不再上移（截图 `31_player_v141_controls_subtitle_fixed.png`）；
  - 右侧上下滑动 → 「音量 51%」HUD 正常。
- 构建：release v1.4.1（versionCode 7），`dist/lumina-captions-v1.4.1.apk` 46,532,362 bytes，SHA-256 `3a83ee3d6073e9be12f17bda5220eca97baf45be9c05f5270c5b1ca64e24c37d`，v2 签名通过；按项目惯例上传 GitHub Release `v1.4.1`（仅附该 APK）。

### Not verified
- 真机触控采样率下的长按 2x 灵敏度（模拟器以合成 swipe/motionevent 验证）；左侧亮度滑动在真机上的感知亮度效果（模拟器合成验证音量 HUD，亮度代码路径相同）。

## [1.4.0] — 2026-12-26

### Added
- **内置字幕播放器（`ui/player/`）**：从首页最近任务、视频任务卡片「播放视频」/「边生成边播」或编辑器顶栏「播放视频」进入独立播放路由 `player/{taskId}`。Media3 ExoPlayer + `PlayerView(useController=false)`（SurfaceView 硬解、隐藏内置字幕轨）纯黑极简观影界面：自绘控制栏（返回/标题/倍速 0.5x–3.0x/偏移/编辑、中央快退 10s·播放暂停·快进 10s、底部进度条与时间/原文·译文·双语切换/字号四档/三档底色/填满·适应/全屏）；单击显隐控制栏、双击左右快进快退 10s、播放中 3.5s 自动隐藏；控制栏显示时字幕自动抬高避让；全屏沉浸（隐藏系统栏、`FLAG_KEEP_SCREEN_ON`、横屏视频自动切 `SENSOR_LANDSCAPE`、返回键先退全屏）。
- **字幕时间轴偏移**：播放器与编辑器弹窗支持 `±0.1s / ±0.5s / ±1.0s / 归零` 微调，保存到任务 `subtitleOffsetMs`（正数=字幕延后，负数=提前）；播放按偏移后的时间窗显示；`SubtitleFormatter.build(..., offsetMs)` 统一作用于 SRT/ASS/VTT/TXT/JSON 导出（平移后 `<=0` 的字幕过滤、起点钳制到 0）；编辑页导出弹窗与提示同步显示。
- **播放进度记忆与文件失效重绑**：暂停/退出时保存 `lastPositionMs`，再次打开自动续播；进入播放器前 `openFileDescriptor` 预检源文件可读性，失效时显示纯黑提示卡「重新选择视频文件」并通过 SAF `OpenDocument` 重新绑定原任务 Uri（保留全部字幕与编辑，不新建任务）。
- **未完成任务边生成边播**：播放器对非 `COMPLETED` 任务提供「暂停播放时暂停字幕生成（节省额度）」开关（默认开启）：暂停/退出播放即调用现有 `cancel + PAUSED` 停止后台 WorkManager 任务并保留检查点，继续播放自动 `resume`。
- **实时字幕低延迟（v1.4.0）**：
  - `RealtimeLatencyProfile` 三档：**极速**（尾静音 380ms、最长句 5.5s、临时片 1.2s、预卷 200ms，默认）、**均衡**（500ms/7s/1.5s/240ms）、**省额度**（620ms/9.5s/2.0s/280ms，旧参数）；实时页运行中切换即时生效（`OnlineVadSegmenter.applyProfile`）。
  - `RealtimePipeline` 改为 ASR 与翻译解耦并行：云端 ASR 并发 2（本地 sherpa 串行 1）、翻译并发 2，翻译不再阻塞下一句 ASR；按 `segmentId` 顺序提交上下文；临时识别结果后台预翻译并按规范化原文缓存（LRU 32），final 原文命中缓存直接复用译文、跳过第二次翻译请求。
  - 修复 `Vad.reset()` 将 `segmentId` 与 `frameIndex` 归零造成的暂停恢复后 `sequence` 冲突与延迟时钟漂移：新增 `reset(preserveClock=true)`/`resetSegment`，Service 统一使用单调保留；`SpeechChunk.capturedEndElapsedMs` 记录采集时刻，原文/译文延迟分别统计（`latencyMs` 与 `translationLatencyMs`，悬浮窗显示译文延迟）。
  - `sessionEpoch` + 在途任务追踪：手动暂停/停止/外部自动暂停时递增 epoch、取消全部在途 ASR/翻译请求（HTTP 经 OkHttp 取消）并清空排队 final、重排缓冲与预翻译缓存；本地不可中断的 native decode 完成后因 epoch 过期丢弃不上屏。
- **外部播放暂停自动停止请求（省额度）**：`ExternalPlaybackMonitor` + 纯 Kotlin `ExternalPauseStateMachine`；`AudioManager.getActivePlaybackConfigurations()` + `AudioPlaybackCallback` 过滤 `USAGE_MEDIA/GAME/UNKNOWN` 检测外部活跃播放器（暂停的播放器不在活跃列表中），结合 PCM 能量静音兜底：无活跃播放器 ≥1.2s 且无响亮声音，或连续静音 ≥1.5s，自动进入 `autoPaused` 并停止所有模型请求；检测到活跃播放器恢复或持续响亮声音 ≥200ms 自动恢复并重置 VAD（时钟/ID 单调）。实时页新增「外部暂停时自动停止请求（省额度）」开关（默认开启）、状态文案与悬浮窗「外部播放已暂停 · 恢复播放后自动继续字幕」；自动暂停时抑制 8.5s DRM 误报警告。麦克风模式仅使用静音触发。
- **数据库 v1→v2**：`video_tasks` 新增 `subtitleOffsetMs`、`lastPositionMs`（`MIGRATION_1_2` 显式 `ALTER TABLE`，保留全部既有任务/字幕/Provider/Key）；`app/schemas/.../2.json` 已生成。
- **夸克实时字幕调研（文档）**：本地/网盘视频 AI 字幕为「拿到完整音轨提前分段转写 + 翻译 + 时间轴渲染」（夸克客户端内置 `asr_sense_voice_codec.onnx` = SenseVoice-Small INT8 端侧模型，同源 sherpa-onnx SenseVoiceSmall）；跨 App 内部音频采集只能处理已播放出的声音，行业同传字幕延时约 2–3 秒。Lumina 内置播放器对未完成任务复用 `VideoProcessor` 提前解码音轨生成字幕、暂停即停，实时悬浮窗则采用边说边译并行与暂停止损。

### Changed
- 版本号 `1.3.0 (5)` → `1.4.0 (6)`；设置关于页更新。
- 实时 UI：新增延迟档位 chips、外部自动暂停开关、`autoPaused` 状态（「外部已暂停」/「外部播放已暂停 · 已停止请求」）、延迟徽标优先显示译文延迟。
- 视频任务卡：已完成主点击与主按钮改为播放视频，保留「编辑与导出」；处理中/暂停/排队任务新增「边生成边播」；首页最近任务点击已完成任务进入播放器。
- 编辑器：顶栏新增「播放视频」「字幕时间轴偏移」入口，预览字幕叠加应用任务偏移。
- 播放器验证中同步修复：错误提示卡与中央控制按钮重叠；Material3 `Slider` 在宽屏下 thumb 越界，改为自绘细轨道 + 蓝进度 + 白色圆形滑块（支持点击与水平拖动 seek）。
- APK：`dist/lumina-captions-v1.4.0.apk`，46,521,678 bytes，SHA-256 `0c3ae7deca6ecaf59727fa4bfd0e729cda18f30e0232838ec23fe101630fe596`，v2 签名通过。

### Verified
- **离线单测 116/116 通过**（ASCII 副本）：新增 `PlayerCueLookupTest` 6、`ExternalPauseStateMachineTest` 6、`RealtimePipelineTest` 4（并行 ASR/MT 与译文不错贴、预翻译缓存复用 MT 只调用一次、手动暂停取消在途并丢弃旧 epoch、非协作 native decode 结果丢弃）、`VadTest` +2（单调 reset、极速档切句/热更新）、`SubtitleFormatterTest` +2（正负偏移与钳制、默认 0 兼容）。
- **模拟器 release v1.4.0（AVD `oppo_find_x8_ultra`）**：
  - 升级迁移：安装 v1.3.0 写入任务/双语字幕 → `install -r` v1.4.0 → `PRAGMA user_version=2`、新列存在、3 条任务与 7 条字幕完整保留；首页与视频页正常展示。
  - 播放器：导入 `sample-30s.mp4` 走真实 SAF + 演示 ASR/翻译生成任务 3；首页/视频卡进入播放器，真实视频画面流畅、双语字幕叠加、控制栏自动隐藏/避让、切「译文」只显示译文、`+0.5s` 偏移写入数据库并显示 `偏移 +0.5s`、`lastPositionMs` 记忆（835ms → 重开从 00:01 继续）、全屏切横屏沉浸、失效文件任务（ID 2）显示提示卡且「重新选择视频文件」拉起系统 DocumentsUI。
  - 导出偏移：编辑器导出 SRT 文件核对时间码：原 80–12420ms → 导出 `00:00:00,580 --> 00:00:12,920`，3 条全部精确 +500ms。
  - 实时 debug：`-no-audio` 模拟器无外部播放器，启动内部采集约 1.5s 后自动进入「外部已暂停」并停止请求；期间广播注入 chunk 被忽略不上屏；关闭自动暂停开关 → 手动暂停/恢复 → 注入 chunk 正常产生「已确认」字幕。
  - 截图：`screenshots/04b_video_tasks_v140.png`、`21_player_controls_fixed.png`、`22_player_translation_mode.png`、`23_player_fullscreen_landscape.png`、`24_realtime_latency_controls.png`、`25_realtime_running_autopause.png`、`26_autopause_inject_ignored.png`、`27_realtime_after_resume_inject.png`、`28_editor_page.png`、`28_editor_export_dialog_offset.png`、`29_player_source_error.png`。

### Not verified
- 真机 OPPO Find X8 Ultra / ColorOS 16 实时音频端到端延迟实测、真实视频 App 暂停/恢复的自动暂停联动与自动恢复（模拟器 `-no-audio` 无法产生真实声音与真实播放器状态切换）；极速档实时延迟秒数为设计目标，未做真机测量。
- 播放器「未完成任务暂停播放即暂停生成」联动的端到端实测（演示任务完成过快）；长视频（30 min+）、4K/HDR、MKV/MOV 容器与后台/锁屏播放真机表现；真机竖屏设备退出全屏恢复方向（AVD 默认面板为横屏）。
- ASS/VTT/TXT/JSON 导出偏移仅单测覆盖（SRT 已模拟器实测）；实时 GLM/Qwen/MiniMax 等其他服务商 thinking 与延迟；Claude 真实 Key 复测原视频、本地 ASR 真机 RTF/内存/发热、其他服务商有效 Key 仍保留。

## [1.3.0] — 2026-12-23

### Added
- **翻译思考模式控制（OpenCode Go / OpenAI 兼容）**：`ProviderTemplates.KEY_DISABLE_THINKING = "disableThinking"`；`OpenAiCompatibleTranslator` 在启用时向请求体添加 `thinking: {"type":"disabled"}`，且把它作为首选尝试；若网关返回 HTTP 400（例如 Claude 不支持 `thinking`），自动去掉该字段后沿用原有 JSON 模式/token/temperature 降级链重试。`OpenCodeGoTranslator` 未显式配置时对 `deepseek*` 模型默认关闭思考，其它模型默认关闭；通用 `openai_chat` 指向 OpenCode Go 且模型为 DeepSeek 时同样默认关闭。
- **「关闭思考模式（低延迟）」编辑开关**：OpenCode Go 与 OpenAI 兼容翻译的高级/主编辑区新增 ToggleRow；保存显式选择；模型字段提示低延迟推荐（`deepseek-v4.1-flash-fast` 约 1–2 秒、`claude-haiku-5-5` 约 1.5 秒）。
- **OpenCode Go · DeepSeek 极速模板**：`deepseek-v4.1-flash-fast` + `jsonMode=true` + `disableThinking=true`，用于低延迟字幕翻译。
- **实时字幕先原文后译文**：`RealtimeStateBus.publishFinalSource` 立即发布最终原文；`publishFinalTranslation` 在翻译返回后原地更新当前与历史同 sequence 条目（不重复计数/历史）；`RealtimePipeline.processFinal` 采用该两阶段发布，翻译失败保留原文并附错误。
- **测试**：`OpenCodeGoTest` 8 → 12（DeepSeek 默认关闭思考且默认 JSON、Claude 默认不带 thinking、显式关闭生效、thinking 400 回退保留 JSON 模式）；新增 `RealtimeStateBusTest` 3；离线测试总数 **89 → 96**。

### Changed
- 版本号 `1.2.0 (4)` → `1.3.0 (5)`；设置关于页更新；OpenCode Go 默认 `User-Agent` 与本地模型下载 User-Agent 更新为 `Lumina-Captions/1.3`。
- APK：`dist/lumina-captions-v1.3.0.apk`，46,445,782 bytes，SHA-256 `ec148f04f4ddca3c03397db456ca8843cacab9aa33539eb33adc9a8342d07da0`，v2 签名通过。
- 文档更新：README（v1.3.0、2.4 节延迟实测表）、AGENTS、PROGRESS、PROJECT_STATE、CHANGELOG、docs/api_providers.md、docs/testing_report.md、docs/user_guide.md、docs/architecture.md、docs/ui_design.md。

### Verified
- **离线单测 96/96 通过**（ASCII 副本）：新增 OpenCodeGo 4 + RealtimeStateBus 3；此前 89 项保持通过。
- **OpenCode Go 实测（2026-12-23）**：`/models` 41 个模型；模型元数据 `deepseek-v4.1-flash` reasoning effort `low/high/max`、`deepseek-v4.1-flash-fast` 支持 toggle + `low/high/max`、`claude-haiku-5-5` 默认 0 reasoning。8 句批次直连探针：`deepseek-v4.1-flash` 默认 4.83/10.18 秒（reasoning 143/242 tokens）→ `thinking disabled` 3.08/4.22 秒（0 reasoning）；`deepseek-v4.1-flash-fast` + thinking disabled 1.46–3.96 秒（0 reasoning），`reasoning_effort: "none"` 1.62–1.79 秒；`enable_thinking:false` 被忽略；Claude 带 `thinking` 返回 400。
- **生产适配器 live（open 8 句，默认关闭思考）**：`deepseek-v4.1-flash-fast` 6.86 秒（冷启动）、`deepseek-v4.1-flash` 2.57 秒；8 条译文全部有效，usage 417/160，无 reasoning 输出。
- 构建：release v1.3.0 成功；APK v2 签名校验通过。

### Not verified
- 实时字幕先原文后译文的可视化/真机直播延迟未复测（仅 3 项状态总线单测）；翻译延迟 live 为直连/适配器单次少量采样，受网络波动影响，非严格基准。
- 其它模型（GLM/Qwen/MiniMax 等）的 thinking 关闭行为未逐一实测；通用 provider 若手动开启思考而网关拒绝，会先产生一次 400 再回退（额外一次来回）。
- 前版未验证项继续保留：真机 ColorOS 16/内部音频、Claude 真实 Key 复测原视频、本地 ASR 真机 RTF/Whisper Base/真实日语、其他 Provider Key、30 min 视频等。

## [1.2.0] — 2026-12-23

### Added
- **本地离线 ASR（3 个可选模型，按需下载/安装/使用）**：
  - 模型目录 `LocalAsrModels`：SenseVoiceSmall int8（2024-07-17，163 MB 下载/约 228.5 MB 占用，中/英/日/韩/粤，推荐，SHA-256 `7d1efa…f347e`）、Whisper Tiny int8（116 MB/约 98.8 MB，约 99 语言，SHA-256 `c46116…66b1`）、Whisper Base int8（207 MB/约 153.2 MB，约 99 语言，SHA-256 `911b20…f3de`）；均来自 k2-fsa/sherpa-onnx 官方 release，APK 不内置权重。
  - `LocalModelManager`：OkHttp 流式下载（进度回调）、SHA-256 校验、Commons Compress 解包 `.tar.bz2` 白名单提取（仅 int8 必需文件与 LICENSE）、缓存清理、安装/失败/重试/卸载（使用中禁止删除）；状态经 `StateFlow<Map<String, LocalModelState>>` 暴露。
  - `LocalSherpaAsrProvider`（`local_sherpa`）：sherpa-onnx 2.0.4 `OfflineRecognizer` 本机 CPU 推理；单线程串行解码、仅缓存一个识别器、SenseVoice 语言映射与不支持语言提示、Whisper whisperCode 映射（auto 为空自动检测）；整段分片对齐字幕；`testConnection` 校验安装并加载；不产生费用、不触发消费上限；无需 API Key / HTTPS。
  - AI 服务页「语音识别」分段新增本地模型卡片：下载进度（百分比/已下载 MB/总 MB）、解压状态、失败原因与重试、「使用此模型」/「使用中」/删除；本地 Provider 详情卡在模型未安装时禁用启用/测试并提示；升级安装自动补齐 3 条本地 Provider 模板（按 adapter+model 幂等）。
  - 依赖：`app/libs/sherpa-onnx-2.0.4-arm64-x86_64.aar`（官方 2.0.4 裁剪 arm64-v8a + x86_64，29.5 MB；Apache-2.0）与 `org.apache.commons:commons-compress:1.27.1`；`packaging.jniLibs.useLegacyPackaging=true` 压缩 native 库。
- **Claude `max_tokens` 截断自动恢复**：`AnthropicTranslator` 默认 `max_tokens` 4096 → 8192（高级设置可配 256–16384）；`stop_reason=max_tokens` 时自动二分字幕批次递归翻译（右半批继承左半批原文/译文上下文并合并 usage），单句仍截断时临时翻倍上限（最高 16384）再试，仍失败才抛 `ErrorCategory.TRUNCATED`。`VideoProcessor.translateBatchAdaptive` 对截断类错误（含 OpenAI 兼容 `finish_reason=length`、Gemini MAX_TOKENS 等）统一二分批次重试。编辑对话框为 Anthropic 增加「最大输出 tokens」字段，Anthropic 模板默认 `maxTokens=8192`。
- **测试**：`AnthropicTruncationTest` 4 项、`LocalAsrCatalogTest` 4 项；离线测试总数 81 → **89**。
- v1.2.0 新增 5 张截图（本地模型列表、下载进度、安装并启用、Whisper Tiny 识别结果、SenseVoiceSmall debug 识别结果），共 18 张。

### Changed
- 版本号 `1.1.0 (3)` → `1.2.0 (4)`；设置关于页同步更新；OpenCode Go 默认 `User-Agent` 更新为 `Lumina-Captions/1.2`。
- APK 体积约 16 MB → 46,442,582 bytes（~46.4 MB，release，v2 签名通过，SHA-256 `7ee663bd625ce7ee3ad4159a5b84da2d90da4e6eec64abd6a71f5044c507a120`），主要来自 sherpa-onnx 运行库（arm64-v8a + x86_64）。
- `ProviderConfig` 增加 `isLocal` / `requiresApiKey`，`hasKey` 对本地 Provider 为真；`ProviderRepository` 校验/激活/清理与 `AiGateway` 的 Key/HTTPS/备用/计费/预算判断均兼容本地 Provider。
- 文档更新：README、AGENTS、PROGRESS、PROJECT_STATE、docs/on_device_asr.md、docs/ui_design.md、docs/user_guide.md、docs/api_providers.md、docs/architecture.md、docs/testing_report.md。

### Verified
- **离线单测 89/89 通过**（ASCII 路径副本 `D:/lumina_test_copy`）：新增 `AnthropicTruncationTest 4`、`LocalAsrCatalogTest 4`；原有 81 项全部保持通过。
- **模拟器 debug**：实际下载安装 SenseVoiceSmall（163 MB）与 Whisper Tiny（116 MB）；两者均离线识别 12.8 s 英文 WAV：
  - Whisper Tiny：`Hello everyone! Welcome to Lumina Captions! Today we are testing Deep Seek Speech Recognition with a Real Audio clip! Please enjoy the video!`
  - SenseVoiceSmall：`Hello, everyone. Welcome to Luminna captions. Today, we are testing deepse speech recognition with a real audio clip. Please enjoy the video.`
  应用重启后模型与本地 Provider 状态保留；视频任务生成 1 条 `00:00.0 → 00:12.8` 字幕。
- **模拟器 release v1.2.0**：下载 Whisper Tiny → 进度/解压 → 内存 SHA-256 校验成功 → 安装并启用 → 导入 12.8 s WAV → 后台视频任务完成（翻译为演示 Provider）→ 编辑器显示准确英文字幕（截图 11–14）；压缩打包的原生库加载正常。
- 验证后已清除模拟器 release/debug 应用数据、删除推送的 WAV 并关闭模拟器。

### Not verified / limitations
- Claude 截断修复仅由 MockWebServer 单测覆盖，**未用真实 Anthropic Key 复测原 15:38 日语视频**；请在真机/真实 Key 下重试原失败任务（断点续跑仅重试未翻译字幕）。
- 本地 ASR 未在 OPPO Find X8 Ultra 真机测 RTF/内存/发热/耗电；Whisper Base 仅上架未实测；未测真实日语/中文/嘈杂音频、连续 10 分钟实时字幕；仍是「VAD 分片 + 整段离线解码」而非真流式。
- SenseVoice 权重为 FunASR Model License 1.1（自定义许可），商用分发前请确认；Whisper MIT、sherpa-onnx Apache-2.0。
- 模型下载需访问 GitHub Releases；未做 Wi-Fi-only/后台断点续传下载。

## [1.1.0] — 2026-12-23

### Added
- **OpenCode Go 翻译适配器（`opencode_go_chat`）**：原生支持 OpenCode Go 推理网关 `https://opencode.ai/inference/go/openai/v1`（OpenAI 兼容 `/chat/completions`、`/models`）；自动规范化 `.../inference/go`、`.../inference/go/openai`、`.../openai/v1` 等 Base URL；默认附加 `User-Agent: Lumina-Captions/1.1` 与稳定 `x-opencode-session: lumina-captions-translation`（可被自定义请求头覆盖）；默认启用 JSON Object 输出并复用 OpenAI 兼容的 400 自动降级链路。新增「OpenCode Go」翻译模板（默认 `claude-haiku-5-5`）。
- **`OpenCodeGoTest`**（8 项单元测试）：Base URL 规范化、原生请求头与响应解析、用户自定义头覆盖、JSON 模式 400 回退、`/models` 与连接测试、缺少 Key 本地拒绝、401 错误分类。
- **AI 服务页重构**：顶部分段控件切换「语音识别 / 翻译」，供应商下拉栏直接选择配置，下方展示选中配置的详情卡与操作（启用 / 测试 / 编辑 / 删除）；消除长列表滚动。保留原有编辑对话框、模板、高级配置与备用服务。
- **端侧 ASR 调研文档** `docs/on_device_asr.md`：对比 SenseVoiceSmall、Whisper、X-ASR、Moonshine、多语 Zipformer、Vosk、Dolphin、Qwen3-ASR 等；推荐 `sherpa-onnx 2.0.4 + SenseVoiceSmall int8 (2024-07-17)` 作为可下载离线 Provider，包含延迟预算、AAR/模型体积、许可与 `RealtimePipeline` 改造建议（本版本未集成运行时/模型）。
- v1.1.0 新增 13 张极简黑白界面截图（首页、AI 服务分段/下拉、OpenCode Go、视频、设置、实时、悬浮窗、真实验证结果）。

### Changed
- **UI 全面改为极简黑白 Apple 风格**：深色纯黑 `#000000` / 浅色纯白 `#FFFFFF`；卡片与输入等中性分组灰；移除全部渐变、光晕、光带、Hero 光球、渐变文字、玻璃高光与霓虹色；单一系统蓝（深 `#0A84FF` / 浅 `#007AFF`）仅用于链接和选中强调；成功/警告/错误仅作语义色。重写主题、组件、首页、底部导航与悬浮窗绘制，更新启动页/自适应图标为纯黑底白色字幕线条，更新过时“液态玻璃”文案。
- 悬浮窗主题标签改为「黑色 / 白色 / 透明 / 深灰」，`OverlayConfig.accentHex` 默认改为 `#FFFFFF`；旧配置仍兼容（调色板忽略旧霓虹色值）。
- 版本号 `1.0.1 (2)` → `1.1.0 (3)`；设置关于页同步更新。

### Verified
- **离线 JVM 单测**：**81 / 81 通过**（新增 `OpenCodeGoTest` 8 项；在 ASCII 路径副本运行）。
- **OpenCode Go 临时 live 测试（1/1，Key 仅走 `OPENCODE_API_KEY` 环境变量，不提交）**：`/models` 返回 40 个模型；`testConnection` 362 ms；`claude-haiku-5-5` 翻译 2 句英文（含上下文/术语表 `Lumina→流光字幕`）1,062 ms，usage 541/80 tokens。
- **模拟器 release APK 内验证**：配置 OpenCode Go → 测试连接（40 个模型）→ 保存并启用 → 导入 12.8 s WAV，演示 ASR + OpenCode Go 翻译后台任务完成并生成 2 条中文字幕；实时字幕授权、前台服务、黑白悬浮窗附着/拖动与静音诊断通过。验证后已强制停止并 `pm clear com.lumina.captions` 清除加密 Key 与测试数据。
- **构建**：release APK 15,967,070 bytes（`dist/lumina-captions-v1.1.0.apk`），v2 签名验证通过，`DebugInjectReceiver` 不在 release DEX 中；SHA-256 `d0c286ce8afc958a21fec09f25c4fe043964d1defdd7f5a87fe6c1aafd3f9129`。

### Not included / Not verified
- 端侧 ASR 仅调研，未集成 `sherpa-onnx`/SenseVoice（需决定独立 offline flavor 或 dynamic feature，以及 SenseVoice 许可确认）。
- 未进行实时字幕本地/真实音频延迟实测；MP3 等旧限制与真机 ColorOS 测试项同 1.0.1。

### Security note
- 验证用 OpenCode Go Key 与 DeepSeek Key 均仅通过环境变量/应用内 Android Keystore 使用，未写入源码、文档、日志或 APK；验证后已清除模拟器应用数据。**在对话中公开过的 Key 建议尽快轮换。**

## [1.0.1] — 2026-12-22

### Added
- **DeepSeek ASR 适配器（`deepseek_asr`）**：接入官方独立接口 `POST https://api.deepseek.com/v1/tools/asr`（multipart 仅 `file`；16-bit PCM WAV / Ogg Opus；≤8 MiB、≤120 秒；自动检测语言但不返回语言标签；无时间戳、非流式；返回 `{request_id, text, duration_ms}`）。Base URL 支持 `https://api.deepseek.com`、`.../v1` 或完整路径并自动规范化；发送前校验 120 秒/8 MiB 限制；静音/空文本返回空段；`testConnection` 使用 0.2 秒静音 WAV 探针；`listModels` 不适用（编辑界面隐藏获取模型按钮）。
- **「DeepSeek ASR」Provider 模板**（ASR 配置数 9 → 10，含离线演示），使用真实 Key 测试连接、保存并启用后可参与实时/视频任务。
- **`DeepSeekAsrTest`**（10 项单元测试）：URL 规范化、仅 `file` multipart 校验、响应解析/空文本/时长回退、超 120 秒与超 8 MiB 本地拒绝、静音探针与 401、429 限流 Retry-After、非 JSON 响应。
- 新增 v1.0.1 验证截图（`23_deepseek_asr_real_editor.png`、`23b_providers_asr_active.png`、`23c_providers_translation_active.png`；v1.1.0 改版时已由极简黑白截图替换，原图保留在 git 历史）。

### Changed
- 版本号 `1.0.0 (1)` → `1.0.1 (2)`；设置关于页同步更新。
- `app/build.gradle.kts` 设置 `lint { checkReleaseBuilds = false; abortOnError = false }`，避免 `lintVitalRelease` 在本机阻塞约 12 小时（v1.0.1 release 构建约 1m47s）；lint 留待 CI 独立执行。
- 文档更新：`README`、`docs/api_providers.md`（新增第 11 节 DeepSeek ASR 契约与实测）、`docs/user_guide.md`、`docs/architecture.md`、`docs/testing_report.md`、`PROGRESS.md`、`AGENTS.md`、`PROJECT_STATE.json`。

### Verified with real DeepSeek API (v1.0.1)
- 12.8 s 英文语音（系统 TTS 生成的 16 kHz mono WAV）经生产 `DeepSeekAsrProvider` 转写：`Hello everyone, welcome to Lumina Captions. Today we are testing DeepSeek speech recognition with a real audio clip. Please enjoy the video.`（`duration_ms=12800`；直连 HTTP 1.45 s，静音探针 459–807 ms）。
- `deepseek-flash` 经生产 `OpenAiCompatibleTranslator` 翻译该转写：`大家好，欢迎来到 Lumina Captions。今天我们用一段真实音频来测试 DeepSeek 的语音识别。请欣赏视频。`（usage in=325 / out=158）；术语表 `Lumina=流光字幕` 多句翻译生效（in=405 / out=244）。
- release v1.0.1 模拟器 App 端到端：配置 DeepSeek ASR + DeepSeek 翻译 → 导入语音 WAV → 后台约 6 s 生成 1 条英中双语字幕（`00:00.0 → 00:12.8`）。

### Security note
- 验证用 API Key 仅通过环境变量/应用内 Android Keystore 加密存储使用，未写入源码、文档、日志或 APK；验证后已 `pm clear` 清除模拟器内应用数据。**在对话中公开过的 Key 建议尽快轮换。**

## [1.0.0] — 2026-12-22

### Added
- **实时字幕**：MediaProjection + AudioPlaybackCapture 内部音频采集（Android 10+）、麦克风备选、自适应 VAD 分段、临时/确认字幕流水线、上下文翻译、术语表/自定义提示词、延迟测量、8.5 秒静音诊断。
- **液态玻璃悬浮窗**：拖动、宽度缩放、字号/不透明度/行数/主题、锁定、点击穿透、悬浮球、暂停/恢复、模式切换、安全区与横竖屏适配。
- **视频字幕**：SAF/分享导入、MediaExtractor/MediaCodec 本地音频提取与 16 kHz WAV 分段、WorkManager 后台队列与进度通知、暂停/继续/取消/断点续跑/重启恢复、并行 ASR、批量上下文翻译。
- **字幕编辑器**：Media3 播放器同步叠加预览、搜索、时间轴/原文/译文编辑、单句重新翻译、单句重新识别（原视频音频截取）。
- **多格式导出**：SRT / ASS / WebVTT / TXT / JSON × 仅原文 / 仅译文 / 双语。
- **Provider 体系**：OpenAI 兼容 ASR（OpenAI/Groq/硅基流动/自定义）、Deepgram、Azure Fast Transcription、Google Speech v1、阿里云百炼 Qwen-ASR；OpenAI 兼容 Chat（DeepSeek/OpenAI/通义千问/智谱/MiniMax/OpenRouter/硅基流动/自定义）、Gemini 原生、Anthropic Claude 原生；离线演示 Provider。
- **弹性与成本**：401/402/403/429/5xx 错误分类、限流退避与 Retry-After、备用 Provider 自动切换、用量/费用估算、每月消费上限、模型列表获取与连接测试。
- **安全**：Android Keystore AES-256-GCM 密钥库、HTTPS-only、自定义请求头校验、日志/错误脱敏、备份排除。
- **UI**：Liquid Glass 主题（深/浅/跟随系统）、首页/实时/视频/编辑/AI 服务/设置/权限引导、底部玻璃导航、按压光晕与弹性动效、进度流光、实时波形、高刷新率与低功耗/减少动画选项。
- **文档与测试**：63 项 JVM 单元测试；ColorOS/Android 16 与 AI API 调研文档；架构/UI/测试/用户指南；24 张模拟器实机截图；release APK。

### Changed
- 按 2026-12 官方文档更新 Provider 模板与适配器：Gemini `systemInstruction` + `responseJsonSchema`、Anthropic `anthropic-version: 2026-10-21` + `output_config` 回退/Bearer 回退、DeepSeek `deepseek-flash`、OpenAI `gpt-6-luna`（及 `gpt-transcribe` ASR 模板）、Gemini `gemini-3.5-flash-lite`、Claude `claude-haiku-5-5`、GLM `glm-5.3-flash`、MiniMax `api.minimax.cn/v1` + `MiniMax-M4-Highspeed`、Azure `2025-10-15`、Google `x-goog-api-key` 头、Deepgram `language=multi`。
- WorkManager 前台服务在 manifest 显式声明 `dataSync` 类型以兼容 Android 14+。

### Fixed
- 首页渐变标题使用离屏合成避免渲染为纯色块。
- 悬浮窗 StaticLayout 文本改为左对齐画笔以正确居中，修复左侧裁切。
- 只读下拉字段叠加透明点击层，修复下拉不展开。
- Provider 保存写库与密钥库顺序，修复保存后卡片不刷新 Key 状态。
- 编辑器忙碌状态改用只读输入框，避免灰色实心禁用样式。
- 视频任务取消/暂停后不再被在途网络任务的结果覆盖为 RUNNING。

### Known limitations / Not verified in 1.0.0
- 未在 ColorOS 16 真机与实际播放媒体上验证内部音频采集与后台保活。
- 未使用有效 API Key 验证真实 ASR/翻译质量；仅完成真实 Groq 端点 401 错误路径测试。
- 30 分钟以上长视频、断网恢复、暂停竞态与麦克风拾音尚未实测。
- release 交付 APK 使用 debug keystore 签名；上架前需替换。
- 完整英文 UI 国际化、实时 WebSocket 流式 ASR、字幕烧录进视频未包含在本版本。
