# Lumina 字幕：Android 端侧 ASR 方案调研

> 核对日期：2026-12-23 · 目标设备：OPPO Find X8 Ultra（Snapdragon 8 Elite / ColorOS 16 / Android 16，minSdk 26）
> 标记：✅ 官方文档、发布资产或源码可核对；⚠️ 本文推算，未在真机实测；❓ 资料缺失/待确认。

## 实施状态（2026-12-23，v1.2.0）

> 本文推荐的 **Phase A 已落地**。v1.2.0 集成 `sherpa-onnx 2.0.4`（AAR 裁剪为 arm64-v8a + x86_64，29.5 MB，Apache-2.0），新增可下载模型 **SenseVoiceSmall int8（推荐）**、**Whisper Tiny int8**、**Whisper Base int8**，由 `LocalModelManager` 下载、SHA-256 校验、解压到应用私有目录，`LocalSherpaAsrProvider` 单线程串行推理；AI 服务页可选择下载并启用。与原文建议的差异：为了单 APK 直接安装，运行时随包分发（APK ~46.4 MB）而非 dynamic feature；模型仍不打包；`RealtimePipeline` 先发布本地 final 再异步补翻译的时序改造**尚未实施**。已在模拟器用 12.8 s 英文 TTS WAV 验证 SenseVoiceSmall 与 Whisper Tiny（debug）及 Whisper Tiny（release）；真机 RTF/内存/功耗、日语真实语音、Whisper Base、真流式 Phase B 仍未验证。

## 0. 结论

- **Phase A 首选：sherpa-onnx + SenseVoiceSmall（2024-07-17 int8）作为可下载的离线 ASR Provider。** 它原生支持中/英/日/韩/粤，与当前 `AsrProvider(file wav)` 接口零改动对接；比 Whisper-Small 更快、日语/中文精度明显更好，且已有 Android JNI 与 Kotlin API。
- **SenseVoice 不是流式模型**，但能输出 token 级时间戳（60 ms 步进，源码确认）；沿用现有 VAD 每 1.7 s 的累积分片重解码，即可获得接近实时的字幕更新。延迟主要来自 VAD 间隔，而不是推理。
- **运行时体积是真问题**：官方 `sherpa-onnx-2.0.4.aar` 为 58.1 MB（4 ABI）；即使只取 arm64-v8a，压缩后 `.so` 仍有约 13.9 MB（未压缩约 37.2 MB）[1]。要保住 ~16 MB 的基础 APK，必须把运行时装进 **dynamic feature / 独立离线风味包**，或接受基础包增大约 14 MB 以上。
- **若需要真正流式（首字 <1 s）**：中文+英文可试 X-ASR 480 ms（Apache-2.0，134 MB 压缩包）；日语可试 Moonshine 官方 Android SDK（MIT，34M/123M 流式模型，日语 CER 17–20%）或 Vosk small-ja（48 MB，真流式）；但日语流式的精度都低于 SenseVoice，建议仅作“草稿流 + 句末 SenseVoice 校正”的两阶段方案。
- **当前最大阻塞**：SenseVoice 权重是自定义 FunASR 模型许可（须署名、保留模型名，需法务确认）；sherpa-onnx 官方 AAR 不在 Maven Central；日语真流式模型存在许可或精度取舍；云翻译仍会拖慢双语字幕最终显示。

## 1. 候选模型对比

| 模型 | 语言（ja/en/zh 等） | 流式 | 体积（官方数字） | 许可 | 精度要点 | 手机 ARM 延迟 / 内存 |
|---|---|---|---|---|---|---|
| **SenseVoiceSmall**（2024-07-17 / 2025-09-09） | zh、en、ja、ko、yue；自动 LID | 否（离线；VAD 分片模拟） | int8 解压 228 MB（压缩包 163 MB）；fp32 894 MB | FunASR 模型许可 1.1（自定义） | CV ja CER **11.96%** vs Whisper-S 19.51%；en WER 14.71% vs 14.85%；zh AISHELL-1 2.96% vs 10.04% [2] | RK3588 A76 4T int8 RTF **0.049**；A55 4T 0.175 [3]。8 Elite 估算 RTF 0.02–0.06 ⚠️；RSS 约 300–500 MB ⚠️ |
| **Whisper tiny/base/small**（whisper.cpp） | 99 语言，含 ja/en/zh | 否（30 s 窗口；VAD 分片） | ggml 磁盘 75 / 142 / 466 MiB；内存约 273 / 388 / 852 MB [6] | 代码 MIT；权重卡 Apache-2.0 | Whisper-S CV ja CER 19.51%；LibriSpeech clean 3.13%；小模型日语更弱 [2] | 官方 Android 示例只建议 tiny/base [6]。8 Elite 估算 RTF：tiny 0.05–0.15、base 0.15–0.35、small 0.4–0.9 ⚠️ |
| **X-ASR zh-en**（sherpa-onnx 导出，2026-06-05） | zh、en | 真流式（160/480/960/1920 ms 分块）；也支持离线 | 480 ms punct-int8 压缩包 134 MB；解压模型约 162 MB | Apache-2.0 | 公开技术报告“Coming Soon”；未见可复核 WER，需自测 | PC 1 线程 10 s 音频 RTF 0.036 [7]；8 Elite 估算 RTF 0.015–0.04，480 ms 分块端到端约 0.5–0.7 s ⚠️ |
| **多语流式 Zipformer**（PengChengStarling，sherpa-onnx 2025-02-10） | ar、en、id、ja、ru、th、vi、zh | 真流式（chunk-16-left-128） | int8 解压约 339 MB（压缩包 259 MB） | ❓ 仓库/模型卡未声明 license | ReazonSpeech ja CER **13.34%** vs Whisper-L-v3 16.3% [8] | 无手机实测；0.34 GB 权重，内存约 500–800 MB ⚠️ |
| **Moonshine v2**（官方 SDK；sherpa 亦有导出） | en、ja、zh、ko、es、de、ar、vi、uk、tl | 官方 SDK 真流式；sherpa 导出为“模拟流式” | 官方流式模型：ja Tiny 34M / Small 123M；sherpa ja 包 47.9 / 104.2 MB（解压 69 / 135 MB） | MIT（当前流式模型；旧的非英文非流式模型为非商用） | ja CER：Tiny 19.7%、Small 17.2%（FLEURS+ReazonSpeech，量化）；en LibriSpeech clean 2.17–4.83% [5] | 无公开 8 Elite RTF；34M/123M 预计轻量 ⚠️；官方 SDK AAR 24.5 MB |
| **NeMo / Nemotron**（经 sherpa-onnx） | 英 + 25 欧洲语言；ja 另有 0.6B 模型；无 zh | Nemotron 英语支持 80–1120 ms；ja 模型非流式 | int8 压缩包：Nemotron 464 MB；ja 489 MB | NVIDIA Open Model License / 逐模型核对 | Nemotron LibriSpeech clean WER 2.32%（1.12 s 帧）；ja 未见统一对比数据 | 0.6B 模型手机 CPU 偏重，估算 RTF 0.2–0.5、RSS 0.8–1.2 GB ⚠️ |
| **Vosk**（Kaldi small models） | en、ja、zh 等多语言 | 真流式（在线解码 API） | ja small 48 MB；en small 40 MB；zh small 42 MB；大模型 1–2 GB | Apache-2.0（小模型）；运行时 Apache-2.0 | 官方自报：ja CER 9.52%（CSJ）/17.07%（TED10k）；en WER 9.85%；zh 17–38% [9] | 小模型约需 300 MB RAM（官方）；8 Elite RTF 估算 0.05–0.15 ⚠️；中文精度差 |
| **Dolphin base（2025-04）** | 40 种东方语言（含 ja/zh/en） | sherpa 版本仅离线；上游 CN 方言有 streaming | 0.1B；int8 压缩包 80.7 MB | Apache-2.0 | 原论文有评测，但本次未找到与 SenseVoice 同集可比的手机端数据 | 无手机实测 ⚠️；可作为 SenseVoice 许可受阻时的替代评估 |
| **Qwen3-ASR-0.6B（2026-03）** | 30 种语言含 ja/en/zh；多汉语方言 | 离线（VAD 模拟） | int8 解压约 937 MB（encoder 174 + decoder 721 + frontend 42 MB） | Apache-2.0（HF 模型卡） | 面向高精度；本次未复核其日语 WER | 权重过大，不适合实时默认；可考虑以后做视频文件高精度模式 ⚠️ |

补充：**Fun-ASR-Nano-2512**（800M，zh/en/ja）int8 压缩包 842 MB，体积/内存不适合实时；**Paraformer** 在 sherpa-onnx 中主要为 zh/en（含少量 yue），当前流式压缩包约 1.0 GB，未见优于 X-ASR/SenseVoice 的移动端数据，不列首选；其许可随上游 FunASR 模型卡逐项核对 [12]。

### 1.1 SenseVoice 关键细节（决定集成方式）

- 架构是非自回归（非流式）[2]；sherpa-onnx 的“实时/流式麦克风”示例实际是 **Silero VAD + 离线重解码**，不是增量状态解码。2025-09-09 版是针对粤语微调的版本，**不支持标点、韩语不可靠**，故默认用 **2024-07-17 int8**（支持 `use_itn`/标点）[3]。
- **时间戳存在但是 token 级**：`OfflineRecognizerResult.timestamps` 是每个 token 的时间；sherpa 源码按 `10 ms × subsampling_factor(6) = 60 ms` 量化生成，跳过开头 4 个特殊 token；**没有词级/句级时间戳** [4]。字幕分段需自行按标点/最大时长合并 token，或整段返回一个 `AsrSegment(0, durationMs, text)`。
- 2024-07-17 模型指标（论文 Table 6/7，GPU 测试）：CV ja CER 11.96（Whisper-S 19.51）、en WER 14.71（14.85）、LibriSpeech clean 3.15（3.13）、AISHELL-1 2.96（10.04）；10 s 音频 RTF 0.007（Whisper-S 0.042），约快 5–7 倍 [2]。这些是论文/服务器数据，不代表手机耗时。
- 模型体积：`model.int8.onnx` 228 MB + `tokens.txt` 约 308 KB；压缩包 163,002,883 B，SHA-256 `7d1efa2138a65b0b488df37f8b89e3d91a60676e416f515b952358d83dfd347e` [1][3]。

## 2. Android 运行时选择

| 运行时 | Android 接入方式 | 结论 |
|---|---|---|
| **sherpa-onnx 2.0.4**（推荐） | 无官方 Maven Central 坐标；官方发布 `sherpa-onnx-2.0.4.aar`（58.1 MB，SHA-256 `1a0408dd0b315e20c2f7a340476c56e5581e923f44e0dc38e9f7750640905efc`）或按 `android/SherpaOnnxAar` 自建 AAR；`implementation(files("libs/sherpa-onnx-2.0.4.aar"))`。AAR 内置 `libsherpa-onnx-jni.so`，Kotlin 类 `com.k2fsa.sherpa.onnx.OfflineRecognizer`/`OnlineRecognizer`/`WaveReader`；minSdk 21，Apache-2.0 [1][14]。 | 一个运行时可覆盖 SenseVoice、Whisper、Moonshine、Zipformer、X-ASR、NeMo；优先选它。Maven Central 仅查到第三方 `com.bihe0832.android:lib-sherpa-onnx:6.25.21`（2025-06），非官方，不建议依赖。 |
| **Moonshine Voice 0.1.6** | Maven Central：`ai.moonshine:moonshine-voice:0.1.6`（AAR 24.5 MB，MIT）。`Transcriber.loadFromFiles(...)`、`addAudio(float[], sampleRate)`、`start()/startStream(id)`、`setUpdateInterval(...)`、`transcribeWithoutStreaming(...)` 均可用；Java 示例用 `MicTranscriber` [5][13]。 | 若日语真流式是硬需求，这是最干净的官方 SDK 路径；但需新写 streaming 适配层，且 AAR 会引入 appcompat/material/okhttp/work 依赖。 |
| **Vosk Android 0.3.75** | Maven Central：`com.alphacephei:vosk-android:0.3.75`（Apache-2.0；metadata 2025-12-08），含 JNA/JNI；模型解压到 assets/files，`Model`+`Recognizer` 在线流式 API [9]。 | 体积最小、真流式；适合做低延迟草稿或低端设备兜底；精度/标点弱于现代模型，先自测再启用。 |
| **whisper.cpp** | 无官方 AAR；仓库自带 `examples/whisper.android` NDK 工程，模型放 assets；MIT [6]。 | 集成成本高于 sherpa-onnx；模型大、非流式，不推荐作为实时主方案。`faster-whisper` 依赖 CTranslate2，不是 Android 首选。 |
| **ONNX Runtime Mobile 1.32.0** | `com.microsoft.onnxruntime:onnxruntime-android:1.32.0` [13]；只提供推理内核，需自行实现 fbank/CTC/解码。 | 除非已有模型导出流水线，否则直接用 sherpa-onnx 更省事。 |
| NPU（QNN / LiteRT） | sherpa-onnx 有 QNN 支持，但需要对应模型导出与 Hexagon 依赖；本次不改用。 | 仅在 CPU 实测不达标时作为 Phase C 优化；先做 int8 CPU 基线。 |

## 3. 实时字幕延迟预算（含估算）

现有管线事实：VAD interim 每 **1.7 s**（累积整段 PCM）；静音 **620 ms** 结束；最长段 **9.5 s**。interim 先发布原文，再做云翻译（翻译间隔 ≥900 ms）；final 的 `publishFinal` 目前会等翻译返回后才发布，因此 `latencyMs` 包含翻译时间 [项目源码]。

| 路径 | 首条原文出现 | 句末 final 原文 | 说明 |
|---|---|---|---|
| 现状：云端 ASR + 云翻译 ⚠️ | 1.7 s + 网络/上传/服务 0.8–3.0 s ≈ **2.5–5 s** | 0.62 s + 翻译 0.4–1.5 s + 云端 ASR ≈ **1.5–3 s** | 云 ASR 本身常 0.5–2 s；网络抖动和 TLS 重连是主要不确定性 |
| **Phase A：SenseVoice 本地**（标定估算） | 1.7 s + 推理 0.03–0.15 s ≈ **1.75–1.9 s**（原文立即可见） | 0.62 s + 推理（典型 4 s 句 0.1–0.25 s；9.5 s 上限 0.2–0.6 s）≈ **0.8–1.2 s** | 以 8 Elite RTF 0.02–0.06 估算，不含首次模型加载；翻译仍为云时，双语 final 仍受翻译延迟支配 |
| Phase B：X-ASR 480 ms 流式（zh/en） | 约 0.48 s 分块 + 推理/调度 0.05–0.1 s ≈ **0.55–0.7 s** | VAD 620 ms + 推理 ≈ **0.7–0.9 s** | 真正增量解码；只支持 zh/en；WER 需实测 |
| Phase B：Moonshine 流式 ja | 取决于 `updateInterval` 与设备，目标 **0.3–0.8 s** | 取决于端点和 SDK 内部延迟，目标 **0.6–1.0 s** | 官方无 Snapdragon RTF；精度 CER 17–20% 低于 SenseVoice 的 11.96%（不同数据集，不可直接等同） |

**SenseVoice 时间预算拆解（8 Elite 估算）**：官方 RK3588 A76 4 线程 RTF 0.049、1 线程 0.099 [3]；Oryon 2 代主频/单核性能明显更高，保守取 int8 4 线程 RTF 0.02–0.06。则：1.7 s 临时分片 ≈ 34–102 ms；9.5 s 最大分片 ≈ 190–570 ms；每请求还需要 WAV 写入/读取与调度约 20–50 ms。**若真机 RTF 超过 0.12，应先把 interim 间隔保持 ≥1.2 s，或升级到真流式方案。**

**关键提醒**：本地 ASR 只消除 ASR 段延迟，翻译仍是云端时，interim 原文可以很快出现，但 final 双语字幕仍会等待翻译。Phase A 建议在发布本地 final 原文后再异步补翻译（需改 `RealtimePipeline`）；否则用户感知提升会被翻译时间吃掉。

## 4. 接入建议（Lumina 现有架构）

### 4.1 打包、下载与许可

- **不把模型放进 APK/assets**。SenseVoice 模型压缩包 163 MB（解压约 228 MB），至少预留 ~350 MB 安装空间；用独立 `ModelManager` 下载到 `filesDir/models/sensevoice-2024-07-17/`，保存 `model.int8.onnx`、`tokens.txt`、`LICENSE` 与 manifest。
- **但仅隐藏模型还不够**：sherpa-onnx AAR 全 ABI 58.1 MB；删到 arm64-v8a 后压缩 `.so` 约 13.9 MB（未压缩约 37.2 MB）[1]。因此推荐：
  1. Play 渠道：`:offline-asr` dynamic feature，按需安装，基础 APK 保持 ~16 MB；或
  2. 国内侧载：独立 `offline` product flavor / 分包 APK，基础包仍只带云端 Provider。
- 下载源（官方、已核对大小/SHA-256）：
  `https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2024-07-17.tar.bz2`（163,002,883 B，SHA-256 见 §1.1）[1]。
  建议将解压后的 `model.int8.onnx`/`tokens.txt` 重新打包成自己的 HTTPS 镜像（同时校验文件 SHA-256），避免 Android 端 `.tar.bz2` 解压库（可用 commons-compress，但多一个依赖）。下载用 WorkManager + 通知/断点续传，仅在 Wi-Fi 默认下载，校验失败自动删除。
- `LICENSE`：sherpa-onnx 为 Apache-2.0（放 NOTICE）；SenseVoice 适用 **FunASR Model Open Source License 1.1**（非 Apache/MIT）：必须注明来源与作者、保留模型名；在“开源许可”页展示全文并随模型包附带 [4]。
- 模型版本：默认 2024-07-17 int8；不要用 2025-09-09 作为 ja/en/zh 默认（无标点、韩语不可靠）[3]。

### 4.2 Phase A：`LocalSenseVoiceProvider implements AsrProvider`

- 新增本地 Provider（例如 `adapterId = "local_sensevoice"`，不需要 API Key）；在 `AsrProvider` 注册表中与云端 Provider 并列。`transcribe(config, request)` 忽略 `config.apiKey/baseUrl` 与 `request.prompt`，只检查模型文件与 `languageCode`；`testConnection` 检查模型文件/SHA-256 并做一次短 WAV 试解码。
- **音频**：直接复用现有 `AsrRequest.audioFile`（已由管线写成 16 kHz 单声道 PCM16 WAV）。用 `WaveReader.readWave(path)` 得到 `FloatArray` + sampleRate；新建 `OfflineStream`，`acceptWaveform(samples, sampleRate)` → `recognizer.decode(stream)` → `recognizer.getResult(stream)` → 在 `finally` 调用 `stream.release()` [14]。
- **配置**：`OfflineSenseVoiceModelConfig(model = "<dir>/model.int8.onnx", language = 支持语言或空串自动检测, useInverseTextNormalization = true)`，`tokens = "<dir>/tokens.txt"`，`numThreads = 2..4`，`provider = "cpu"`。语言支持限制为 `zh/en/ja/ko/yue/auto`；其他语言只走云端。
- **结果映射**：`AsrSegment` 的 `startMs/endMs` 是分片内相对时间。为保证现有翻译粒度，实时分片建议整段返回一个 segment（`0..durationMs`，text 为 `result.text`）；离线/视频模式可按标点拆句，用 `result.timestamps` 定位句子起始并在下一句起点/时长处截断。`detectedLanguage = result.lang`，`durationMs = request.durationMs`。`result.timestamps` 仅 60 ms token 级，不要当词级对齐使用。
- **线程与生命周期**：native `decode` 同步阻塞且 **不能被 coroutine cancel 中断**。在 `Dispatchers.IO.limitedParallelism(1)` 或单线程 executor 中串行调用；不要用 `Dispatchers.Main`，也不要在新请求来临时重新创建 recognizer。Recognizer 单例懒加载（约 228 MB 权重，首次加载预计数百毫秒到 1 s 以上 ⚠️），在前台服务启动或用户启用离线 ASR 时预热；只在服务停止、切换模型或内存回收时 `release()`。每个 `OfflineStream` 独立创建并释放。
- **interim 取消语义**：现有 `interimJob.cancel()` 只能阻止后续协程步骤，已经开始 native decode 会跑完。用 `latestInterimRequested` 在 decode 返回后丢弃过期结果（现有 `isStaleInterim` 已做）；因单次 decode 很短（见 §3），不要并发 decode。
- **资源与降级**：`onTrimMemory`/低内存时若不在实时会话中释放 recognizer；OOM 或模型损坏捕获后转回云端；模型缺失时 UI 显示“离线模型未安装”，不要静默下载；离线模式（用户明确关闭联网）下缺模型应报错而不是偷偷上云。云端备用 Provider 仍由现有 `allowBackup=true` 路径接管。
- **线程/界面之外的改动**：`processInterim` 已先发布原文；`processFinal` 目前等翻译后才 `publishFinal`。将 final 改为“先发布原文 final，再更新译文”（新 sequence 或更新接口），否则双语 final 延迟不会改善。
- **验收标准**：真机 5 次 5–10 s 英/日音频，本地 ASR 平均 RTF ≤0.08、9.5 s 分片 decode ≤0.6 s；连续 10 分钟实时字幕无 `OfflineRecognizer` 泄漏/OOM；模型缺失、损坏、OOM 均自动回退且不中断会话；APK 体积符合上方分包策略。

### 4.3 Phase B：真流式（仅当 Phase A 的 1.7 s 节奏不够）

- 引入独立 `StreamingAsrSession`，直接接收 `FloatArray`/PCM（不经过临时 WAV），与 `AsrProvider` 文件接口分开；否则无法释放真流式优势。
- **zh/en**：优先试 X-ASR `480ms`（或 `160ms`）int8 + `OnlineRecognizer`（`sherpa-onnx`）；Apache-2.0、134 MB 压缩包；无公开 WER，需用 `testdata` 与真实内容先评估（尤其标点、代码切换中英文）。
- **ja**：两条候选并行 PoC：
  1. Moonshine 官方 SDK `ai.moonshine:moonshine-voice:0.1.6` + ja Tiny/Small 流式模型，MIT；`Transcriber.addAudio` 直接喂音频，`updateInterval` 可调；需确认 SDK 模型下载/缓存和 AAR 依赖对 16 MB 基础包的影响。
  2. Vosk `vosk-android:0.3.75` + `vosk-model-small-ja-0.22`（48 MB，Apache-2.0）；官方 CER 9.52%（CSJ）/17.07%（TED），可作为低延迟草稿。
  - **推荐体验**：流式草稿（Moonshine/Vosk）+ 句末 SenseVoiceSmall 重识别校正（两阶段）；只有实测证明草稿质量可接受才启用。多语流式 Zipformer 虽有 ja CER 13.34%，但许可未声明且 339 MB，先作为技术备选不进入商用构建 [8]。
- **日语流式降级**：若真流式 PoC 的 CER 比 SenseVoice 高 >5 个百分点，保留 Phase A 的 VAD 分块方案；把 interim 间隔从 1.7 s 调到 1.2–1.5 s 往往比换模型更划算。

### 4.4 Phase C（可选）

- 8 Elite NPU（QNN）导出/运行 SenseVoice 或其他 ONNX 模型；先做 CPU int8 基线，只有实测证明延迟或功耗是瓶颈再投入。
- 端侧翻译（当前未调研）：若最终目标是“双语字幕 <1 s”，翻译链路必须也本地化或改为流式增量翻译。

## 5. 阻塞与待确认

1. **SenseVoice 许可**：FunASR 自定义模型许可，允许免费使用/复制/修改/分享但须署名和保留模型名；分发前请法务确认（不是 Apache/MIT）。
2. **sherpa-onnx 分发**：无官方 Maven 坐标；需要把 AAR 作为本地依赖或自建仓库；官方 AAR 全 ABI 58.1 MB，需验证 `abiFilters`/自建 arm64 AAR 的实际 APK 增量。
3. **体积**：基础 APK 16 MB 与“开箱即用离线”不可兼得；必须选择 dynamic feature 或独立 offline flavor。
4. **真机数据缺失**：本文 8 Elite RTF/内存均为估算；需在 Find X8 Ultra 上用真实英/日/中音频跑至少 30 分钟与 9.5 s 极限片段。
5. **音质/口音域偏移**：SenseVoice 论文指标来自公开数据集；实际直播/视频（音乐、重叠说话、远场）需自测 CER/WER。
6. **日语真流式**：Moonshine/Vosk 精度低于 SenseVoice；多语 Zipformer 许可未明。没有“又小又准又流式”的现成答案，需两阶段方案或接受 1.2–1.7 s 分块。
7. **翻译延迟**：云翻译仍会让双语 final 等待；不修改 final 发布时序，端侧 ASR 的收益会被遮蔽。

## 6. 参考来源

[1] sherpa-onnx 仓库、v2.0.4 发布资产与 Android AAR 构建：https://github.com/k2-fsa/sherpa-onnx · https://github.com/k2-fsa/sherpa-onnx/releases/tag/v2.0.4 · https://github.com/k2-fsa/sherpa-onnx/tree/master/android/SherpaOnnxAar
[2] SenseVoice 论文（arXiv:2407.04051，Table 6/7）：https://arxiv.org/html/2407.04051v2
[3] sherpa-onnx SenseVoice 预训练模型文档（模型文件、int8 大小、RK3588 RTF、2025-09-09 说明）：https://k2-fsa.github.io/sherpa/onnx/sense-voice/pretrained.html
[4] SenseVoice 时间戳/结果转换源码与 FunASR 模型许可：https://github.com/k2-fsa/sherpa-onnx/blob/master/sherpa-onnx/csrc/offline-recognizer-sense-voice-impl.h · https://github.com/k2-fsa/sherpa-onnx/blob/master/sherpa-onnx/csrc/offline-sense-voice-model-meta-data.h · https://github.com/modelscope/FunASR/blob/main/MODEL_LICENSE · https://huggingface.co/FunAudioLLM/SenseVoiceSmall
[5] Moonshine 模型清单/精度、许可、Android 集成：https://moonshine-voice.readthedocs.io/en/latest/models/available-models/ · https://moonshine-voice.readthedocs.io/en/latest/models/accuracy/ · https://github.com/moonshine-ai/moonshine/blob/main/LICENSE · https://moonshine-voice.readthedocs.io/en/latest/quickstart/ · https://repo1.maven.org/maven2/ai/moonshine/moonshine-voice/maven-metadata.xml
[6] whisper.cpp 模型磁盘/内存与 Android 示例：https://github.com/ggml-org/whisper.cpp · https://github.com/ggml-org/whisper.cpp/blob/master/models/README.md · https://github.com/ggml-org/whisper.cpp/tree/master/examples/whisper.android · https://huggingface.co/openai/whisper-small
[7] X-ASR 模型卡与 sherpa-onnx 流式文档：https://github.com/Gilgamesh-J/X-ASR · https://k2-fsa.github.io/sherpa/onnx/x-asr/index.html
[8] PengChengStarling 多语流式模型说明与日语 CER：https://github.com/PCL-Voice/PengChengStarling · https://huggingface.co/csukuangfj/sherpa-onnx-streaming-zipformer-ar_en_id_ja_ru_th_vi_zh-2025-02-10
[9] Vosk 模型清单（大小、CER/WER、内存说明）与 Android Maven metadata：https://alphacephei.com/vosk/models · https://alphacephei.com/vosk/android · https://repo1.maven.org/maven2/com/alphacephei/vosk-android/maven-metadata.xml
[10] NVIDIA Nemotron/Nemotron streaming 与 sherpa-onnx NeMo 文档：https://huggingface.co/nvidia/nemotron-speech-streaming-en-0.6b · https://huggingface.co/nvidia/parakeet-tdt-0.6b-v3 · https://k2-fsa.github.io/sherpa/onnx/nemo/index.html
[11] Dolphin 项目与 sherpa-onnx 文档：https://github.com/DataoceanAI/Dolphin · https://k2-fsa.github.io/sherpa/onnx/Dolphin/index.html
[12] Qwen3-ASR、Fun-ASR-Nano 的 sherpa-onnx 导出文档与上游资料：https://k2-fsa.github.io/sherpa/onnx/qwen3-asr/index.html · https://huggingface.co/Qwen/Qwen3-ASR-0.6B · https://github.com/FunAudioLLM/Fun-ASR
[13] Moonshine Voice / ONNX Runtime / Vosk Android Maven 元数据：https://repo1.maven.org/maven2/ai/moonshine/moonshine-voice/maven-metadata.xml · https://repo1.maven.org/maven2/com/microsoft/onnxruntime/onnxruntime-android/maven-metadata.xml · https://repo1.maven.org/maven2/com/alphacephei/vosk-android/maven-metadata.xml
[14] sherpa-onnx Android Kotlin API 源码（OfflineRecognizer/OfflineStream/WaveReader）：https://github.com/k2-fsa/sherpa-onnx/tree/master/android/SherpaOnnxAar/sherpa_onnx/src/main/java/com/k2fsa/sherpa/onnx
