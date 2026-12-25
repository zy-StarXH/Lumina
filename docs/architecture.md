# 架构设计 — Lumina 字幕 v1.1.0

## 1. 总览

Lumina 采用**单 Gradle 模块（`:app`）+ Clean Architecture 分包 + MVVM**。选择单模块是为了在交付周期内降低构建/集成风险；包边界严格对应职责，后续可平滑拆分为多模块。

```text
┌──────────────────────────────── UI 层（Compose + ViewModel）──────────────────────────────┐
│ Home · Realtime · Video · Editor · Providers · Settings · Permissions                      │
│ 只依赖 domain 模型与 AppContainer 暴露的仓库/网关；不直接触碰 OkHttp、Room 实体、AudioRecord │
└───────────────┬───────────────────────────────┬───────────────────────────────────────────┘
                │                               │
┌───────────────▼──────────────┐   ┌────────────▼───────────────────────────────────────────┐
│ 平台编排层                    │   │ 领域 / 数据层                                           │
│ RealtimeCaptionService        │   │ domain: ProviderConfig / VideoTask / SubtitleCue / ...  │
│ RealtimePipeline              │   │ domain.subtitle: SubtitleFormatter（纯函数）            │
│ RealtimeAudioCapture          │   │ data.repo: Provider / Usage / Task 仓库                 │
│ OnlineVadSegmenter            │   │ data.db: Room (providers, usage_records, video_tasks,   │
│ SubtitleOverlayController/View│   │           subtitle_cues)                                │
│ VideoProcessor / TaskScheduler│   │ data.prefs: DataStore（AppSettings JSON）               │
│ VideoTaskWorker (WorkManager) │   │ data.security: SecretVault（Keystore AES-256-GCM）      │
│ AudioExtractor/ClipExtractor  │   └────────────┬───────────────────────────────────────────┘
└───────────────┬───────────────┘                │
                │                                │
┌───────────────▼────────────────────────────────▼───────────────────────────────────────────┐
│ AI Provider 层（provider/）                                                                 │
│ AiGateway：解析激活服务 → 预算守卫 → 重试/退避 → 备用切换 → 用量计费                          │
│ AsrRegistry: OpenAICompatible | DeepSeek | Deepgram | AzureFast | GoogleV1 | Aliyun | Mock│
│ TranslationRegistry: OpenAiCompatible | OpenCodeGo | Gemini | Anthropic | Mock              │
│ HttpSupport / ProviderErrors：OkHttp 取消感知 await、错误分类、脱敏、内嵌错误识别             │
└────────────────────────────────────────────────────────────────────────────────────────────┘
```

`di/AppContainer` 是唯一组装点：`AppDatabase`、`SettingsRepository`、`SecretVault`、`ProviderRepository`、`UsageRepository`、`TaskRepository`、`OkHttpClient`、`AsrRegistry`、`TranslationRegistry`、`AiGateway`、`TaskScheduler`、`VideoProcessor`，并在 `Application.onCreate` 启动 `bootstrap()`（种子数据、清理临时文件、恢复未完成任务）。

## 2. 实时字幕架构

### 2.1 授权与前台服务时序（Android 14+ 强制）

```text
Activity（可见）
  └─ 点击「开始」→ 检查 RECORD_AUDIO（内部采集同样需要）→ 请求权限
       └─ 允许 → MediaProjectionManager.createScreenCaptureIntent(
                    API 34+ 使用 MediaProjectionConfig.createConfigForDefaultDisplay())
            └─ 系统弹窗「Share entire screen」→ onActivityResult(RESULT_OK, data)
                 └─ ContextCompat.startForegroundService(ACTION_START + resultCode + data Intent)
                      └─ Service.onStartCommand
                           ├─ 1. ServiceCompat.startForeground(type = MEDIA_PROJECTION|MICROPHONE)
                           ├─ 2. getMediaProjection(resultCode, data)
                           ├─ 3. registerCallback(onStop = 停止采集并报错)
                           ├─ 4. AudioRecord.Builder.setAudioPlaybackCaptureConfig(...)
                           │       usages = MEDIA | GAME | UNKNOWN；16 kHz / mono / PCM16
                           └─ 5. startRecording → 捕获循环（Dispatchers.IO）
```

- 顺序错误（先 `getMediaProjection` 后 `startForeground`）会在 Android 14+ 抛 `SecurityException`；每个会话都必须重新授权，绝不复用授权结果。
- 纯音频采集**不创建 VirtualDisplay**，避免不必要的屏幕画面处理；`MediaProjection.Callback` 必须注册并在 `onStop` 停止 `AudioRecord`。
- 内部模式声明 `mediaProjection|microphone` 双 FGS 类型，使 UI 可见时切换麦克风/降级无需更改服务类型；麦克风模式只声明 `microphone`。
- 系统回调 `onStop`（用户点击状态栏停止共享、锁屏等）→ `handleFatalError` → 错误状态展示 3.2 s → 清理并 `stopSelf`。
- `START_NOT_STICKY`：进程被杀后不会在无用户授权的情况下自动恢复采集。

### 2.2 音频 → 字幕流水线

```text
AudioRecord.read(40 ms) ──► 静音监视（8.5 s，RMS + 可选反射 isClientSilenced）
        │
        ▼
OnlineVadSegmenter（20 ms 帧）
  ├─ 预卷 280 ms；2 帧超阈值起段（迟滞）
  ├─ 临时片段：每 1.7 s 整段累计缓冲（同一 segmentId，可被后续替换）
  ├─ 结束：静音 620 ms（至少 220 ms 真实语音帧）或时长 ≥ 9.5 s
  └─ flush()：停止/结束时的尾段
        │  SpeechChunk(segmentId,startMs,endMs,pcm,isFinal)
        ▼
RealtimePipeline（SupervisorJob + Dispatchers.Default）
  ├─ 临时路径：取消上一个 interimJob → 写临时 WAV → ASR → publishInterim(source)
  │             → 文本变化且距上次 ≥ 0.9 s 时翻译 → publishInterim(source+translation)
  ├─ 确认路径：有界 Channel(48, DROP_OLDEST) → 顺序消费
  │             → 写临时 WAV → ASR（带最近 3 句 prompt）→ 上下文翻译（最近 5 句+术语表）
  │             → publishFinal（每个 ASR 段一条；sequence = segmentId*1000+1+i）
  └─ 过期判定：segmentId ≤ latestFinalized 或 ≠ latestInterimRequested 的结果直接丢弃
        │
        ▼
RealtimeStateBus（StateFlow，进程级单例）
  ├─ Compose 实时页：state（过滤 20 Hz amplitude 字段）+ 独立 meterFlow（波形）
  ├─ 通知：仅订阅 status/paused/current/warnings/error 的去重流，避免按帧刷新
  └─ RealtimeCaptionService：转成 OverlayRenderState → SubtitleOverlayController → Canvas View
```

关键设计：
- **临时片段与确认结果共用 segmentId**，确认结果一旦开始处理，任何延迟返回的临时结果都会被丢弃，避免字幕回退/闪烁。
- **异步上下文**：`contextSources/contextTranslations` 只收录已确认句子，受锁保护，最多 5 句；临时翻译使用已确认上下文，保证连贯。
- **临时翻译节流**：源文本未变化或距上次不足 0.9 s 不重复调用，控制 API 成本；确认结果始终翻译。
- **错误分级**：AUTH / PAYMENT / FORBIDDEN / QUOTA / BUDGET / CONFIG 为致命错误，停止会话并展示；RATE_LIMIT / SERVER / TIMEOUT / NETWORK / INVALID_RESPONSE 由网关重试，仍失败则作为非致命告警，原文保留。
- **临时 WAV**：位于 `cacheDir/realtime_tmp`，每次请求 `finally` 删除，`stop()` 清理目录；**默认不保存实时音频**。
- **延迟口径**：`SystemClock.elapsedRealtime() - (sessionStartElapsed + chunk.endMs)`，包含尾部静音等待、ASR 与翻译耗时；只在有确认结果时显示，不虚报固定值。

### 2.3 状态机（`RealtimeStatus`）

```text
IDLE ──start──► STARTING ──采集+管线就绪──► RUNNING ⇄ PAUSED
                  │                            │
                  └──── 失败/投影停止/致命错误 ──► ERROR ──(3.2s)──► 停止前台服务
                                                 ▲
RUNNING/PAUSED ──用户结束──────────────────────────┘(IDLE)
```

暂停语义：保持 `AudioRecord` 打开但丢弃音频、重置 VAD、取消临时请求、确认队列暂停消费（在途确认完成后停住）；恢复后不会带入暂停期间的音频。服务状态由 `RealtimeCaptionService` 独占，UI 只发送命令 Intent。

## 3. 视频字幕架构

### 3.1 流水线与检查点

```text
TaskScheduler.enqueue(taskId) → WorkManager 唯一任务 "lumina_video_task_{id}"
        ▼
VideoTaskWorker（CoroutineWorker，ForegroundInfo dataSync + 进度通知）
        ▼
VideoProcessor.process(taskId)
  1. 解析 Provider：任务保存的 ID 仍有效则沿用，否则回退当前激活服务（并更新任务）
  2. 提取阶段（2%→14%）
       AudioExtractor: MediaExtractor → MediaCodec 解码 → MonoResampler(16 kHz 单声道 PCM16)
       → ChunkedWavSink 按 25 s 切 chunk_0000.wav...
       可复用判定：目录分片数 == task.chunkCount；否则清理音频/字幕并从头提取
  3. 识别阶段（14%→58%）
       pending = chunks - completedChunks
       Semaphore(asrConfig.maxConcurrency)，每片：
         gateway.transcribe(AsrRequest(segmentId=chunk.index)) → 字幕列表
         replaceChunkCues：删除 [chunk*1000, chunk*1000+999] 旧字幕并写入新字幕（先提交字幕）
         checkpoint：completedChunks += index，保存任务（后写检查点）
         保存前检查 DB 状态：若已 PAUSED/CANCELLED 则抛 CancellationException（不覆盖用户状态）
  4. 翻译阶段（58%→94%）
       待翻译 = 非 EDITED 且未 TRANSLATED/译文为空的字幕（按 startMs,index 排序）
       每 16 条一批；上下文取批前最多 5 条原文/已译译文；每批成功后逐条 updateCue
       显式 source==target 时直接复制原文，不调用 API
  5. 最终化（96%→100%）
       删除任务音频目录 → status=COMPLETED, stage=DONE, progress=1
```

- **幂等性**：ASR 以 `chunk.index` 为界替换字幕范围；翻译只处理未翻译/非手动编辑条目；重试从已完成检查点继续。
- **暂停/取消**：UI 调用 `scheduler.cancel(id)` + `updateTaskStatus(PAUSED/CANCELLED)`；Worker 取消后 `process()` 重新抛出 `CancellationException`，不会把状态写成 FAILED。取消时额外清理字幕与临时音频；暂停保留全部检查点。恢复/重试重新入队，Worker 检查 `PAUSED/CANCELLED` 防止在途响应覆盖状态。
- **重启恢复**：`AppContainer.bootstrap()` 查询 `QUEUED/RUNNING` 任务并重新入队（`REPLACE`）；WorkManager 自身也持久化队列。演示实测验证了进程重启后自动完成。
- **字幕索引**：chunk 内字幕使用 `chunkIndex*1000 + segmentIndex`，保证并行完成顺序不影响时间排序，删除/替换按范围幂等；因此 UI/导出不依赖索引连续性。

### 3.2 单句重新识别

`AudioClipExtractor` 复用 MediaExtractor/MediaCodec 从音频轨道起点解码并丢弃片段窗口前样本，只保留 `[startMs-150, endMs+150]` 到临时 WAV（与任务相同 16 kHz 单声道），随后 `gateway.transcribe`（附前 3 句上下文），按与原句时间重叠的 ASR 段组合新原文，再调用单句上下文翻译。失败时保留原文并给出明确提示。

## 4. AI Provider 层

### 4.1 抽象

```kotlin
interface AsrProvider {
  val adapterId: String
  suspend fun transcribe(config: ProviderConfig, request: AsrRequest): AsrResult
  suspend fun testConnection(config: ProviderConfig): ConnectionTestResult
  suspend fun listModels(config: ProviderConfig): List<String> = emptyList()
}
interface TranslationProvider {
  val adapterId: String
  suspend fun translate(config: ProviderConfig, request: TranslationRequest): TranslationResult
  suspend fun testConnection(config: ProviderConfig): ConnectionTestResult
  suspend fun listModels(config: ProviderConfig): List<String> = emptyList()
}
```

`ProviderConfig.adapter` 是持久化字符串，注册表映射到实现；上层只调用 `AiGateway`，切换 Provider 不影响流水线/UI。

### 4.2 适配器与兼容性降级

| 适配器 | 覆盖 | 关键行为 |
|---|---|---|
| `openai_asr` | OpenAI（Whisper / gpt-transcribe）、Groq、SiliconFlow、自定义 | multipart；`extra[responseFormat/timestampGranularities/minimalFields]`；400 自动降级：去掉可选字段→json→仅 file+model（+language） |
| `deepseek_asr` | DeepSeek `/v1/tools/asr` | multipart 仅 `file`（16-bit PCM WAV / Ogg Opus，≤8 MiB、≤120 s）；自动语言检测但不返回语言标签；无时间戳，单分片一条字幕（`0..duration_ms`）；Base URL 支持 `https://api.deepseek.com`、`.../v1`、完整路径规范化；测试连接发送 0.2 s 静音 WAV |
| `deepgram_asr` | Deepgram | 原始 WAV body + `Authorization: Token`；`utterances=true`，自动语言 `language=multi`；utterances→words→transcript 三级解析 |
| `azure_fast_asr` | Azure AI Speech | `transcriptions:transcribe?api-version=2025-10-15`，`definition.locales`（auto 为空=多语言模型），解析毫秒 offset/duration；测试用 0.2 s 静音样本鉴权 |
| `google_v1_asr` | Google Cloud Speech v1 | `x-goog-api-key` 头，LINEAR16/16 kHz，`enableWordTimeOffsets`，`resultEndTime` 顺序切片；不支持自动检测（明确报错） |
| `aliyun_qwen_asr` | 阿里云百炼 `qwen3-asr-flash` | OpenAI 兼容 chat + `input_audio` base64 data URI；单段 ≤10 MB/5 min，无时间戳按分片对齐 |
| `mock_asr` / `mock_translation` | 离线演示 | 确定性双语短句，240/220 ms 模拟延迟，无网络、零费用 |
| `openai_chat` | DeepSeek、OpenAI、Qwen、GLM、MiniMax、OpenRouter、SiliconFlow、自定义 | JSON Object 模式可配；400 降级：去 JSON 模式→`max_completion_tokens`→`max_tokens`→去 max_tokens→去 temperature；`finish_reason=length` 视为截断；识别 200 内嵌错误 |
| `opencode_go_chat`（v1.1.0） | OpenCode Go 推理网关 | 原生 `OpenCodeGoTranslator` 委托 `OpenAiCompatibleTranslator` 编解码；默认 Base `https://opencode.ai/inference/go/openai/v1` 并规范化 `/inference/go`、`/openai` 短路径；默认头 `User-Agent: Lumina-Captions/1.1`、`x-opencode-session: lumina-captions-translation`（用户自定义头可覆盖）；默认 `jsonMode=true` + 公共 400 回退；`/models` 与连接测试 |
| `gemini_chat` | Gemini 原生 | `systemInstruction` + `responseMimeType` + `responseJsonSchema` + `maxOutputTokens`；过滤 `thought:true`；MAX_TOKENS 截断报错；400 回退无 schema |
| `anthropic_chat` | Claude 原生 | `x-api-key` + `anthropic-version`（默认 `2026-10-21`，可配）；`output_config.format` JSON Schema；400 回退无结构化输出；401 回退 `Authorization: Bearer`；`stop_reason=max_tokens` 报错 |

### 4.3 网关弹性与计费

- **解析**：指定 providerId（任务/会话固定）或当前激活配置；校验 URL 为 HTTPS、Key 存在。
- **预算**：`settings.spendLimitEnabled` 时，非演示服务调用前检查 `UsageRepository.monthCostUsd()`，达上限抛 `BUDGET`（不重试/不降级）。
- **重试**：仅对 `RATE_LIMIT / SERVER / TIMEOUT / NETWORK / INVALID_RESPONSE`；次数 `config.maxRetries`（0–5）；延迟优先 `Retry-After`，否则 `800ms * 2^attempt + jitter`，上限 12 s。
- **备用**：主服务重试耗尽后，若 `backupProviderId` 指向同类型、配置有效且非自身，则对备用服务做完整重试；都失败时合并错误消息。
- **错误分类**：HTTP 状态 + 服务端 message 关键字 + 内嵌错误（OpenRouter `error` 对象、MiniMax `base_resp.status_code`、智谱/阿里错误码、余额/配额关键字）；401/402/403/429/5xx/超时等映射为中文可操作提示。错误展示前经 `redactSecrets` 去掉 Bearer/sk-/AIza/`api_key=` 等片段。
- **计费**：ASR 按请求音频秒数 × 配置 `audioCostPerMinute`；翻译按返回 token usage（缺失时由字符数估算）× 每百万输入/输出单价；每次调用写入 `usage_records`（演示模式成本强制 0）。限额月份按本地时区当月 1 日 00:00 起算。

## 5. 数据与存储

| 存储 | 内容 | 说明 |
|---|---|---|
| Room `lumina.db` v1 | `providers`、`usage_records`、`video_tasks`、`subtitle_cues` | `subtitle_cues` 外键级联删除；不存 API Key |
| DataStore `lumina_settings` | 单个 `app_settings_json`（`AppSettings`，含 `OverlayConfig`） | 版本化序列化；`ignoreUnknownKeys` 向后兼容 |
| SharedPreferences `lumina_secret_vault` | `provider_api_key_{id}` → `v1:iv:ciphertext` | AES-256-GCM，Keystore 别名 `lumina_vault_aes256_gcm`（不可导出，每次随机 IV） |
| `filesDir/tasks/{id}/audio/` | 提取的 WAV 分片 | 仅处理中任务保留；完成后/取消时删除 |
| `cacheDir/thumb_*.jpg` | 缩略图 | 删除任务/清理缓存时删除 |
| `cacheDir/realtime_tmp`、`editor_clip` | 实时/单句重识别临时 WAV | 即用即删；启动/清理时兜底 |
| 备份 | 全部排除（`allowBackup=false`、`dataExtractionRules` 排除所有域） | 避免把密文/偏好迁出设备 |

## 6. 并发与性能

- **线程**：UI 主线程仅 Compose 与 Service 编排；捕获循环 `Dispatchers.IO`；VAD 在捕获线程同步计算；Provider 网络使用 OkHttp 异步回调 + 协程挂起（取消时 `Call.cancel()`）；文件/解码/导出 `Dispatchers.IO`；Room 自带调度。
- **有界资源**：确认队列容量 48（满则丢最旧并告警）；ASR 并发信号量限制；音频逐块写入磁盘，不在内存加载整段视频；实时 VAD 段缓冲最大 ~10 s PCM（~320 KB）；字幕/历史有界（实时历史 40 条，UI 显示最近 12 条）。
- **避免主线程/重组浪费**：`RealtimeViewModel` 把 20 Hz 振幅拆到独立 `meterFlow`；通知只对意义变化去重；背景 `LiquidBackground` 为静态绘制，动态效果仅在局部（波形、按压、进度流光、悬浮球律动）。
- **省电/低动效**：`PerformanceMode.POWER_SAVER` 降低波形/律动帧率、关闭进度流光与高刷新率；`reduceMotion` 关闭缩放/淡入/律动；高刷新率在 `MainActivity` 通过 `preferredDisplayModeId` 选择最高模式，省电模式或系统省电时回退 60 Hz。
- **API 成本控制**：VAD 过滤静音；临时翻译节流；视频分片检查点与已翻译跳过；术语表/提示词仅在非空时加入；演示模式零费用且不受限额影响。

## 7. 安全与隐私边界

- 客户端 BYOK（用户自带 Key）意味着运行中的 App 必须解密 Key 才能发请求；已做到不落盘明文、不进日志/数据库/备份；无法防御已 Root 设备的运行时内存抓取（见 `docs/api_providers.md` 第 6 节）。
- 仅允许 HTTPS Base URL；自定义请求头禁止覆盖鉴权头（`Authorization`/`x-api-key`/`Ocp-Apim-Subscription-Key` 等由适配器管理）；OkHttp 未安装日志拦截器。
- 不读取屏幕画面（不创建 VirtualDisplay），仅捕获允许的媒体音频；对禁止捕获应用不绕过；明确展示数据流向与运行状态。
- 已知限制：平台/编码器兼容性、ColorOS 后台策略、DRM/opt-out 应用、Android 10 以下无内部采集等均在 UI/文档中说明。

## 8. 扩展点

- **新增 Provider**：实现 `AsrProvider`/`TranslationProvider` → 在 Registry 注册 → 在 `ProviderTemplates` 加模板 → 在管理页 adapter 列表加入。无需改流水线/UI。
- **实时 WebSocket 流式**：可在 `RealtimePipeline` 增加 `StreamingAsrSession` 分支，沿用 `SpeechChunk` 与 `RealtimeStateBus`；当前分片方案保留为所有服务的通用基线。
- **字幕烧录导出**：可在 `VideoProcessor` 完成后基于 Media3 Transformer 或平台 MediaMuxer 叠加 ASS 渲染，复用 `SubtitleFormatter` 与 Room 字幕。
- **国际化**：Compose 文案目前多为中文字面量；迁移至 `strings.xml` 后 `values-en` 即可覆盖。

## 9. v1.1.0 UI 与服务配置架构变更

- **主题/组件层**：`ui/theme/Theme.kt` 与 `ui/components/GlassComponents.kt` 保持原有公开 API（`GlassCard`/`GlassButton`/`GlassSelectField` 等）不变，内部改为极简黑白 token 与纯色表面；`LiquidBackground` 仅绘制纯黑/纯白矩形；`GlassBrushes` 返回中性色；首页、底部导航、悬浮窗 Canvas 调色板/绘制、启动图标与文案同步更新（详见 `docs/ui_design.md`）。
- **AI 服务页**：`ProvidersScreen` 以 `selectedKind`（ASR/TRANSLATION）与 `selectedId` 本地状态管理选中项；子组件 `ProviderDetailCard` 消费选中 `ProviderConfig`；编辑/删除弹窗与 `ProvidersViewModel` 未改变职责。打开“添加”与“编辑”仍走 `ProviderEditorDialog`，保存后列表 Flow 自动刷新，无新数据库字段。
- **悬浮窗**：`SubtitleOverlayView` 保留原有手势、控制按钮、安全区与控制器接口；仅替换 `palette()` 与 `onDraw`/`drawBall` 为纯色半透明填充 + 0.8dp 细边线，`OverlayConfig.accentHex` 默认值改为 `#FFFFFF` 且旧配置兼容（绘制忽略旧霓虹色）；`OverlayTheme` 枚举键不变，仅中文标签改为黑色/白色/透明/深灰。
- **OpenCode Go**：作为独立 `TranslationProvider` 注册于 `TranslationRegistry`，不改变 `AiGateway`、`ProviderConfig` 结构或数据库 schema；`ProviderTemplates` 新增一条翻译模板；编辑页对 `OPENCODE_GO_CHAT` 复用 JSON/`max_tokens` 高级设置。
- **端侧 ASR 规划**：详见 `docs/on_device_asr.md`；Phase A 将新增 `LocalSenseVoiceProvider`（`AsrProvider`）与可下载模型管理，并调整 `RealtimePipeline` 先发布本地 final 原文再异步补翻译；需要独立 offline flavor/dynamic feature 承载 sherpa-onnx AAR。

## 10. v1.2.0 本地 ASR 与翻译截断恢复

### 10.1 本地离线 ASR 子系统
- **依赖与打包**：`app/libs/sherpa-onnx-2.0.4-arm64-x86_64.aar`（官方 2.0.4 裁剪掉 armeabi-v7a/x86，保留 arm64-v8a + x86_64 的 ONNX Runtime 与 sherpa JNI，29.5 MB，Apache-2.0）；`packaging.jniLibs.useLegacyPackaging=true` 将 `.so` 压缩进 APK（release 约 46.4 MB，否则未压缩约 100 MB+）。Commons Compress 1.27.1 仅用于 tar.bz2 解包。
- **模型目录**：`domain/model/LocalAsrModels.kt` 定义 3 个可下载模型及其官方 URL、大小、SHA-256、必需文件白名单与许可；均为 int8 版本，避免解出 fp32 大权重。
- **生命周期**：`AppContainer.localModelManager`（appScope 单例）负责 `filesDir/local_asr_models/<id>` 的下载、SHA-256 校验、解压、状态流与卸载（使用中禁止删除；下载/解压期间禁止并发安装）；`states: StateFlow<Map<String, LocalModelState>>` 驱动 AI 服务页卡片。
- **Provider**：`LocalSherpaAsrProvider` 注册到 `AsrRegistry`（adapter `local_sherpa`）。使用 `Dispatchers.IO.limitedParallelism(1)` 串行调用原生 `OfflineRecognizer`；只缓存一个识别器（模型/语言变化时释放旧实例）；`OfflineRecognizer(config = config)` 必须省略 AssetManager 才从文件系统加载。SenseVoice 语言映射支持 `zh/en/ja/ko/yue/auto`，其余源语言报明确中文错误；Whisper 用 `Languages.whisperCode`（auto 为空即自动检测）。返回与分片等长的单段结果（与 DeepSeek ASR 对齐）。
- **配置层兼容**：`ProviderConfig.isLocal`（adapter == local_sherpa）、`requiresApiKey`（非演示且非本地）、`hasKey`（含本地）。`ProviderRepository` 跳过本地 HTTPS 校验/密钥检查，`ProviderTemplates` 新增 3 条本地模板且 `ensureSeeded` 对旧库幂等补齐；`AiGateway` 对本地跳过 Key/HTTPS/费用/月限额，并允许作为主/备服务；`VideoProcessor` 解析 Provider 时使用 `hasKey`。
- **UI**：`ProvidersScreen` ASR 分段渲染 `LocalModelsCard`（下载进度条、解压提示、失败重试、使用此模型/使用中/删除），本地 Provider 详情卡显示运行方式=本机离线推理、模型名、安装/密钥状态，未安装时禁用启用与测试；`ProviderEditorDialog` 支持选择本地适配器与模型（隐藏 Base URL/模型 ID/API Key/模型列表）。

### 10.2 翻译截断恢复（Claude 与其他 Provider）
- `AnthropicTranslator.translate` → `translateRecursive`：单次请求 `max_tokens` 取自 `extra["maxTokens"]`（默认 8192，限制到 256–16384）；捕获 `stop_reason=max_tokens`（`ErrorCategory.TRUNCATED`）后将 `request.items` 二分，右半批 `contextBefore/contextTranslations` 追加左半批原文/译文后递归翻译，合并 items 与 usage；单条仍截断且 `allowBoost` 时把上限翻倍（最高 16384，`allowBoost=false`）再试一次；仍失败抛出带当前上限的 `TRUNCATED` 提示。400 结构化输出/401 鉴权回退保持不变。
- `VideoProcessor.translateBatchAdaptive`：每次 gateway 翻译前构造 16 条批次请求；若抛 `ProviderException` 且可拆分（`TRUNCATED`，或 `INVALID_RESPONSE` 信息包含“截断/max_tokens/finish_reason=length/长度上限”）且批大小 >1，则二分并各自带入上下文递归重试；否则向上抛出并保留检查点。已翻译字幕仍按 `isTranslated()` 跳过。
- `ProviderErrors.kt` 新增 `ErrorCategory.TRUNCATED`；Anthropic 模板默认 `maxTokens=8192`，编辑对话框为 Anthropic 增加最大输出 tokens 字段。

## 11. v1.3.0 实时字幕两阶段发布与思考模式控制

### 11.1 实时最终字幕两阶段发布
- 旧行为：`RealtimePipeline.processFinal` 完成 ASR 后同步等待云端翻译，再一次性 `publishFinal(source+translation)`；翻译耗时（1–10 秒）期间最终字幕不显示。
- 新行为：
  - ASR 返回后立即计算 `latencyMs = elapsedRealtime - (audioStart + chunk.endMs)`，调用 `RealtimeStateBus.publishFinalSource(sequence, source, latencyMs)` 发布最终原文条目（`isFinal=true, translation=""`，加入 history，`finalizedCount+1`）。悬浮窗/预览在译文为空时按现有 `resolveDisplay` 显示原文 + “翻译中…”。
  - 随后执行 `translate(sources)`；完成后 `publishFinalTranslation(sequence, translation, translationError)` 原地更新 `current`（仅当当前仍是该 sequence 的 final，避免覆盖更新的临时字幕）以及 `history` 中相同 sequence 的条目。
  - 翻译失败/致命错误：原文条目保留，错误写入 `translationError`；非致命继续会话并给出 pipelineWarning，致命则抛给会话终止逻辑。
  - 同语言显式任务仍即时以 `publishFinal` 一次发布（source=translation）。`RealtimeStateBusTest` 3 项覆盖不重复历史/计数、迟到译文不覆盖新临时字幕、错误附加。
- 后续可优化：真流式 ASR/翻译 WebSocket（未实现）；当前仅改变发布时序，翻译仍为最终发布后的异步补全。

### 11.2 翻译思考模式控制
- `OpenAiCompatibleTranslator.ChatOptions` 增加 `disableThinking`；`ProviderConfig.extra["disableThinking"]=="true"` 时在 JSON body 添加 `thinking: {"type":"disabled"}`，且该选项作为首次尝试；HTTP 400 时后续尝试自动去掉 `thinking`（其它 JSON/token/temperature 回退顺序不变）。
- `OpenCodeGoTranslator.normalize` 对未显式配置的 `deepseek*` 模型默认 `disableThinking=true`，其他模型默认 false；通用 `openai_chat` 如果 baseUrl 指向 `opencode.ai/inference/go` 且模型为 DeepSeek 也默认开启。新增模板「OpenCode Go · DeepSeek 极速」（`deepseek-v4.1-flash-fast` + `disableThinking=true`）。
- 编辑器增加「关闭思考模式（低延迟）」ToggleRow（OpenCode Go 与 OpenAI 兼容翻译），保存显式值。未对所有第三方网关/模型默认开启，避免不支持 `thinking` 的网关每次产生一次 400 往返。

## 12. v1.4.0 内置播放器与实时低延迟/自动暂停

### 12.1 内置播放器
- **数据层**：`AppDatabase` version 2，`MIGRATION_1_2` 为 `video_tasks` 增加 `subtitleOffsetMs`（字幕偏移，ms，正数延后）与 `lastPositionMs`（记忆播放进度）；`TaskRepository` 新增 `updateLastPosition`、`updateSubtitleOffset`、`updateTaskUri`；`VideoTask` 领域模型同步字段。
- **页面与导航**：`ui/player/PlayerScreen.kt`（`PlayerScreen(viewModel, onBack, onOpenEditor)`）、`PlayerViewModel`（任务/字幕/偏移/字号/底色/暂停生成联动/源文件可读性预检与重绑）、`PlayerCueLookup`（有序 cues 二分查找 `[startMs + offsetMs, endMs + offsetMs)`，支持重叠句与乱序兜底）；非 Tab 路由 `player/{taskId}`；入口：首页最近任务（已完成）、视频卡「播放视频/边生成边播」、编辑器顶栏。
- **播放内核**：Media3 1.8.0 `ExoPlayer` + `PlayerView(useController=false)`（默认 SurfaceView 硬解、隐藏内置字幕视图）；纯黑页面自绘控制栏与字幕层，控制栏显示时字幕底部 padding 自动抬升；进度轮询 180ms（拖动 60ms），仅 `activeCue` 变化时字幕层重组；`Immersive` 管理 `systemBars` 隐藏/恢复、`FLAG_KEEP_SCREEN_ON` 与横竖屏 `requestedOrientation`，`BackHandler` 优先退出全屏。
- **未完成任务联动**：`PlayerViewModel.syncGenerationWithPlayback(isPlaying)` 在开关开启时暂停/恢复后台 WorkManager 任务（复用 `TaskScheduler.cancel` + `TaskStatus.PAUSED` + `enqueue` 检查点续跑）；`COMPLETED` 任务纯本地显示字幕，零模型调用。
- **失效重绑**：`openFileDescriptor` 预检；`rebindVideo` 调用 `VideoMetadata.takePersistablePermission` + `read` 后 `updateTaskUri`，保留字幕与任务 ID。
- **导出偏移**：`SubtitleFormatter.build(..., offsetMs)` 与 `visibleCues(..., offsetMs)` 统一平移所有格式时间戳；平移后 `end <= 0` 的句被过滤，`start` 钳制到 0；`EditorViewModel.writeExport` 传入任务偏移。

### 12.2 实时字幕低延迟流水线
- **VAD 与档位**：`RealtimeLatencyProfile`（LOW_LATENCY/BALANCED/ECONOMY）映射 `endSilenceMs/maxSegmentMs/interimIntervalMs/preRollMs`；`OnlineVadSegmenter` 参数可热更新（`applyProfile`），`reset(preserveClock=true)` 仅清未完成片段、保持 `frameIndex` 与 `nextSegmentId` 单调；Service 采集循环为每个 chunk 写入 `capturedEndElapsedMs`（`SystemClock.elapsedRealtime()`）。
- **并行流水线（`RealtimePipeline`）**：
  - ASR：final chunk 独立协程 + `Semaphore(2)`（`isLocalAsr=true` 时 1）；interim ASR 仍可取消（concurrency 1）；
  - MT：`Semaphore(2)` 独立于 ASR，`processFinal` 发出原文后调用翻译；第 N 句翻译期间第 N+1 句已可完成 ASR；
  - 上下文顺序：`contextOrderBuffer` 按 `segmentId` 顺序提交，直到更小 segmentId 不再在途；
  - 预翻译缓存：interim 原文立即上屏，独立 tracked job 预翻译（并发共享 `mtPermits`、同段 600ms 节流），结果写入按规范化文本索引的 LRU（32 条）；final 原文规范化命中时直接复用译文，跳过 final MT；
  - 取消语义：`sessionEpoch` 在暂停/停止/自动暂停时递增，`cancelTrackedJobs()` 取消全部在途协程（OkHttp 随协程取消断开）；发布前校验 epoch；重排缓冲/预翻译缓存/队列清空；
  - 延迟：`publishFinalSource` 用 `clock - anchorMs` 计算原文延迟（`anchorMs = capturedEndElapsedMs`）；`publishFinalTranslation` 写入 `translationLatencyMs` 并更新 `RealtimeUiState.translationLatencyMs` 与 `latencyMs`；`RealtimeStateBus` 历史按 sequence 排序合并去重。
  - 测试注入：构造器支持 `parentScope`、`clock`、`transcribeFn`、`translateFn`，生产默认委托 `AiGateway`。
- **外部暂停监测（`ExternalPlaybackMonitor.kt`）**：
  - `ExternalPauseStateMachine`（纯 Kotlin）：输入 `systemMediaPlaying: Boolean?`、`loudNow`、`enabled`、`manualPaused`；无活跃播放器 1.2s 且无响亮声音、或连续静音 1.5s → 进入 autoPaused；持续响亮 200ms 或活跃播放器恢复 → 退出 autoPaused；禁用/手动暂停时清空计时。
  - `SystemMediaPlaybackWatcher`：`AudioManager.registerAudioPlaybackCallback` + `getActivePlaybackConfigurations()`（公开 API 26+，AOSP 仅返回 `PLAYER_STATE_STARTED` 活跃播放器；按 `USAGE_MEDIA/GAME/UNKNOWN` 过滤），每 200ms 兜底刷新；不依赖隐藏 API 或反射。
  - Service 集成：`setExternalAutoPaused(true)` 调 `pipeline.setPaused(true)`、置 `autoPaused=true`、清 `captureWarning`、更新悬浮窗渲染（`OverlayRenderState.autoPaused` 显示「外部播放已暂停 / 恢复播放后自动继续字幕」）；恢复时重置 VAD 并清除 `autoPaused`；自动暂停时抑制 8.5s 静音 DRM 警告。
  - 麦克风模式：`internalAudioMode=false`，忽略系统播放器信号，仅静音触发。

### 12.3 夸克方案对照与物理边界
- 本地/网盘视频：播放器可访问完整音轨，可提前解码后续音频做 ASR/翻译并按时间轴显示（夸克内置 SenseVoice-Small INT8 端侧模型；Lumina 内置播放器复用 `VideoProcessor` 提前解码整条音轨，边播边生成、暂停即停）。
- 跨 App 实时采集：AudioPlaybackCapture 只能得到已渲染 PCM，未来音频尚不存在；Lumina 用更短端点切句 + 并行流水线 + 预翻译复用 + 暂停止损逼近延迟下限。

