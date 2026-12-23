# AI 字幕 App — API Provider 工程参考（Phase 0）

> 调研日期：**2026-12-21**。来源：各厂商官方文档（见文末）；模型名、价格和接口版本变动很快，**所有 `model` 必须允许用户编辑**，并在“测试连接/刷新模型”时优先调用模型列表接口。
> 标记：✅ 已核对官方文档；⚠️ 未实测、文档未明示或处于迁移期，接入前需抓包验证；❌ 不支持/不建议。状态矩阵是 **Phase 1 实现范围**，不代表现有代码已全部符合本参考。

## 1. 支持矩阵

### 1.1 Speech-to-Text（STT）

| Provider | 适配器 / 协议 | 状态 | 建议默认模型 | 关键限制与备注 |
|---|---|---|---|---|
| OpenAI Audio Transcriptions | `openai_asr`（OpenAI multipart） | 完整实现 | `whisper-1`（需要时间戳）；`gpt-transcribe`（仅文本） | 25 MB/文件；`verbose_json` + `timestamp_granularities` 仅 `whisper-1`；legacy 模型 2027-02-26 停用 |
| Groq Whisper | `openai_asr` | 完整实现 | `whisper-large-v3-turbo` / `whisper-large-v3` | 免费 25 MB、Dev 100 MB；最短计费 10 s；支持 `verbose_json` 与词/段级时间戳 |
| DeepSeek Speech to Text | `deepseek_asr`（`POST /v1/tools/asr`） | 完整实现（v1.0.1，已实测） | 无模型字段 | 单文件 ≤8 MiB、≤120 秒；16-bit PCM WAV / Ogg Opus；自动检测语言但不返回语言标签；无时间戳、非流式；仅 multipart `file` 字段 |
| SiliconFlow ASR | `openai_asr` | 完整实现（仅文本） | `FunAudioLLM/SenseVoiceSmall` | 官方仅文档化 `file` + `model`，响应只有 `text`；无时间戳/语言字段；大小与格式限制未文档化 ⚠️ |
| Deepgram Pre-recorded | `deepgram_asr` | 完整实现 | `nova-3` | 2 GB/文件；Nova 处理超时 10 min；支持 utterances、词级时间戳、diarization；时间戳为秒（float） |
| Azure Speech Fast Transcription | `azure_fast_asr` | 完整实现（推荐 Azure 方案） | 无模型字段，用 `locales` | `<5 h`、`<500 MB`；phrase/word 偏移单位为 **毫秒**；`api-version=2025-10-15` 才支持 `phraseList` |
| Azure Speech short audio REST | 不单独实现 | 不支持（备用） | — | 仅 ≤60 s；输入仅 16 kHz mono PCM WAV 或 OGG Opus；`Offset`/`Duration` 为 100 ns ticks；只有整段文本，无词级时间戳 |
| Google Cloud STT v1 `speech:recognize` | `google_v1_asr` | 完整实现 | `latest_long` | 同步接口约 60 s、本地请求 10 MB；响应时间戳为 `"1.250s"` 字符串；自动语言检测不支持 |
| OpenAI Realtime transcription | `openai_realtime`（模板） | 仅模板/后续 | `gpt-live-transcribe` | WebSocket，24 kHz PCM16；无词级时间戳；MVP 用分片 HTTP 即可 |
| Aliyun DashScope Qwen-ASR | `aliyun_qwen_asr` | 完整实现（`qwen3-asr-flash`，无时间戳；真实调用未测） | `qwen3-asr-flash` | 走 OpenAI 兼容 chat/completions + `input_audio` data URI，无时间戳；≤10 MB / ≤5 min；`qwen-audio-3.1-asr-flash` 原生接口未实现 |

### 1.2 Translation / Chat

| Provider | 适配器 / 协议 | 状态 | 建议默认模型（可编辑） | JSON 模式 |
|---|---|---|---|---|
| **OpenCode Go** | `opencode_go_chat` | 完整实现（v1.1.0，已实测） | `claude-haiku-5-5`（实测 1.06 s，无 reasoning） | OpenAI 兼容网关；默认 `json_object`，400 自动回退；`/models` 返回 40 个模型；Key `oc_sk_…` |
| OpenAI | `openai_chat` | 完整实现 | `gpt-6-luna`（低价）、`gpt-6.2-sol` | `json_object` 或 `json_schema`；`json_object` 需消息中明确要求 JSON |
| DeepSeek | `openai_chat` | 完整实现 | `deepseek-flash`、`deepseek-v4-pro` | `json_object`；提示词必须含 `json` 并给示例；可能返回空白内容 |
| 通义千问 / DashScope 兼容模式 | `openai_chat` | 完整实现 | `qwen-plus`、`qwen4-max` | `json_object`；消息必须含 `JSON`；思考模式/JSON Schema 有额外约束 |
| 智谱 GLM | `openai_chat` | 完整实现 | `glm-5.4`、`glm-5.3-flash` | `json_object` 仅 GLM-5.3 系列及以上文档化 |
| MiniMax | `openai_chat` | 完整实现（复用协议；JSON 需回退） | `MiniMax-M4`、`MiniMax-M3.1-Flash` | ⚠️ OpenAI 兼容文档未列出 `response_format`；用提示词 JSON + 解析回退，或 tool calling |
| OpenRouter | `openai_chat` | 完整实现 | 注册表 ID，如 `google/gemini-3.5-flash-lite`、`anthropic/claude-sonnet-5-5` | 支持 `json_object`/`json_schema`，但取决于上游模型/供应商 ⚠️ |
| SiliconFlow Chat | `openai_chat` | 完整实现 | `deepseek-ai/DeepSeek-V4-Flash`、`Qwen/Qwen3.6-27B`、`zai-org/GLM-5.1` | `json_object` 支持多数语言模型；R1/V3、VL 例外（中英文文档略有差异）⚠️ |
| Google Gemini | `gemini_chat` | 完整实现 | `gemini-helium`、`gemini-3.5-flash-lite`、`gemini-3.8-flash` | `generationConfig.responseMimeType=application/json`，可加 `responseJsonSchema` |
| Anthropic Claude | `anthropic_chat` | 完整实现 | `claude-haiku-5-5`、`claude-sonnet-5-5`、`claude-opus-5-5` | 无 `response_format`；用 `output_config.format`（JSON Schema）或提示词约束 |

## 2. STT 接口契约

### 2.1 OpenAI Audio Transcriptions
- `POST https://api.openai.com/v1/audio/transcriptions`；`Authorization: Bearer <key>`；`Content-Type: multipart/form-data`。
- 表单字段：`file`（必填）、`model`（必填）、`language`（ISO-639-1，单数；不要与 `languages` 同用）、`prompt`、`response_format`、`temperature`（0–1，默认 0）、`timestamp_granularities[]`（`word`/`segment`，默认 `["segment"]`，**必须配合 `verbose_json`**）、`chunking_strategy`（`auto` 或 `{type:"server_vad",prefix_padding_ms,silence_duration_ms,threshold}`）、`languages[]`/`keywords[]`（`gpt-transcribe`）、`include[]=logprobs`、`stream`、`known_speaker_names[]`/`known_speaker_references[]`（≤4 个，参考音频 2–10 s）。
- 模型（2026-12 文档）：`gpt-transcribe` 为推荐模型，当前参考页只列 `json` 为支持格式，**不提供词/段时间戳**；`whisper-1`、`gpt-4o-transcribe`、`gpt-4o-mini-transcribe`、`gpt-4o-transcribe-diarize` 为 legacy，官方标注 **2027-02-26 停用**。`whisper-1` 支持 `json`/`text`/`srt`/`verbose_json`/`vtt`；`gpt-4o-transcribe-diarize` 支持 `json`/`text`/`diarized_json`。
- 大小/格式：单文件 25 MB；`flac, mp3, mp4, mpeg, mpga, m4a, ogg, wav, webm`。建议文件名带正确扩展名并匹配 MIME。
- `verbose_json` 响应（字幕制作需要的形状）：`duration`、`language`、`text`、`segments[]`（`id,start,end,text,avg_logprob,compression_ratio,no_speech_prob,seek,temperature,tokens`）、`words[]`（`word,start,end`）、`usage`。示例：
```json
{"text":"大家好，欢迎收看。","language":"zh","duration":2.4,
 "segments":[{"id":0,"start":0.0,"end":2.4,"text":"大家好，欢迎收看。"}],
 "words":[{"word":"大家","start":0.0,"end":0.5},{"word":"好","start":0.5,"end":0.7}],
 "usage":{"type":"duration","seconds":2.4}}
```
- ⚠️ 现有模板用 `whisper-1` 可得到 `verbose_json`，但该模型是 legacy；若用户改成 `gpt-transcribe`，必须把 `extra["responseFormat"]` 设为 `json`，否则 `verbose_json` 会被拒。

### 2.2 Groq Whisper
- `POST https://api.groq.com/openai/v1/audio/transcriptions`；`Authorization: Bearer <key>`；OpenAI 兼容 multipart。
- 模型：`whisper-large-v3-turbo`（多语言转写，不支持翻译，$0.04/小时）、`whisper-large-v3`（转写+翻译，$0.11/小时）。翻译端点 `/openai/v1/audio/translations` 仅输出英文，字幕翻译不应使用它。
- 字段：`file` 或 `url`（`url` 支持远程 URL/Base64URL）、`model`、`language`（ISO-639-1）、`prompt`（≤224 tokens）、`response_format`（`json` 默认 / `verbose_json` / `text`）、`temperature`（0–1，默认 0）、`timestamp_granularities[]`（`word`/`segment`，需 `verbose_json`）。
- 限制：最大文件免费 25 MB / Dev 100 MB；最短 0.01 s；**计费最少按 10 s**；只处理第一条音轨；服务端下采样到 16 kHz mono；格式同 OpenAI 九种。`verbose_json` 的 `segments[]`/`words[]` 形状与 OpenAI Whisper 类似。
- ⚠️ 现有适配器把 `prompt` 截到 900 字符，对 Groq 的 224 token 上限可能过长；建议按 provider 限制到约 200–300 字符。

### 2.3 SiliconFlow Audio Transcriptions
- `POST https://api.siliconflow.cn/v1/audio/transcriptions`（国际站文档写 `https://api.siliconflow.com/v1`；两域名均存在，需按账号区域实测 ⚠️）；`Authorization: Bearer <key>`；multipart。
- 官方 OpenAPI 仅定义 `file`（binary，必填）和 `model`（必填，枚举：`FunAudioLLM/SenseVoiceSmall`、`TeleAI/TeleSpeechASR`）。**不要发送 `verbose_json`/`timestamp_granularities`/`language`/`prompt`**：文档未列出这些字段，且 OpenAI 兼容网关可能直接 400（现有适配器已有降级到 `json` 的逻辑，但仍应把模板 `responseFormat=json`、`timestampGranularities=false`）。
- 响应：`{"text":"..."}`，仅此字段；无 segments/words/language。文件大小与支持格式官方页面未说明 ⚠️（示例为 `.mp3`），建议默认只发 16 kHz mono WAV，单段 20–25 s，并在客户端限制 ≤20–25 MB。现有适配器仍会附带 `response_format=json`、`temperature=0`，官方 schema 未列出这些字段；需实测网关是忽略未知字段还是返回 400，若 400 请对 SiliconFlow 只发 `file`+`model`。
- 错误体：OpenAPI 标为纯字符串，FAQ 示例为 `{"code":20012,"message":"...","data":null}`；两种都要兼容。

### 2.4 Deepgram Pre-recorded `/v1/listen`
- `POST https://api.deepgram.com/v1/listen`；头：`Authorization: Token <API_KEY>`；本地上传时 `Content-Type: audio/wav` 且 body 为原始音频字节；远程 URL 用 `Content-Type: application/json` + `{"url":"https://..."}`。
- 推荐 query：`model=nova-3`、`language=zh-CN`（多语言自动可用 `language=multi`，Nova-3 支持）、`smart_format=true`、`punctuate=true`、`utterances=true`、`diarize_model=latest`（或 `v2`；**`diarize=true` 已弃用**，且不能与 `diarize_model` 同时发送）。
- 限制：单文件 ≤2 GB；Nova/Base/Enhanced 处理超时 10 min（Whisper 20 min，超时 504）；Nova 并发 100；支持 100+ 格式（MP3/MP4/WAV/FLAC/OGG/Opus/WebM/M4A 等）。
- 响应路径：`results.channels[0].alternatives[0].transcript`、`.confidence`、`.words[]`（`word,start,end,confidence,punctuated_word,speaker,speaker_confidence`，`speaker` 仅在开启 diarization 时出现）；`results.utterances[]`（`id,start,end,confidence,channel,transcript,words[],speaker?`）；`metadata.duration`（秒）、`metadata.request_id`、`metadata.diarize_info`（开启 diarization 时）。示例：
```json
{"metadata":{"duration":2.4,"request_id":"..."},
 "results":{"channels":[{"alternatives":[{"transcript":"大家好。","confidence":0.99,
   "words":[{"word":"大家","start":0.08,"end":0.42,"confidence":0.99,"punctuated_word":"大家"}]}]}],
  "utterances":[{"start":0.08,"end":1.6,"confidence":0.99,"channel":0,"transcript":"大家好。","speaker":0,
   "words":[{"word":"大家","start":0.08,"end":0.42,"confidence":0.99}]}]}}
```
- 现有适配器用 `detect_language=true` 处理 `auto`；当前文档推荐 `language=multi`（Nova-3 多语言）。保留 `detect_language` 前需实测，建议改为 `multi` 并验证中文结果 ⚠️。现有 `AsrSegment` 无 speaker 字段，若暂不做说话人分离，不要发送 `diarize_model`。

### 2.5 Azure Speech Fast Transcription（20–30 s WAV 分片的首选 Azure 方案）
- `POST https://{resource-name}.cognitiveservices.azure.com/speechtotext/transcriptions:transcribe?api-version=2025-10-15`；头：`Ocp-Apim-Subscription-Key: <key>`（或 `Authorization: Bearer <Entra token>`）；`Content-Type: multipart/form-data`。
- 表单：`audio`（文件二进制）与 `definition`（JSON 字符串）。`definition` 示例：
```json
{"locales":["zh-CN"],"profanityFilterMode":"None","channels":[0],
 "diarization":{"enabled":false,"maxSpeakers":2},
 "phraseList":{"phrases":["Lumina","字幕"]}}
```
- `definition` 字段：`locales`（单元素=指定语言；多元素=语言识别候选；**`[]` 或省略=多语言模型自动识别**，支持 `zh-CN,en-US,ja-JP,ko-KR,de-DE,es-ES,fr-FR,it-IT,pt-BR` 等 15 个 locale）；`profanityFilterMode`（`None`/`Masked` 默认/`Removed`/`Tags`）；`channels`（0 起始索引，默认合并为 mono，最多 2 声道；stereo + diarization 时不可设 `[0,1]`）；`diarization`（`{enabled:true,maxSpeakers:2..35}`，仅 mono；phrase/word 带 `speaker`）；`phraseList`（**需 api-version 2025-10-15**，`{phrases:[...]}`，可选 `biasingWeight` 0–2）。也可用 `audioUrl` 替代 `audio` 表单字段（公网 URL）。
- 限制：音频 `<5 小时`、文件 `<500 MB`；格式：WAV/MP3/OPUS-OGG/FLAC/WMA/AAC/ALAW/MULAW/AMR/WebM/SPEEX。Fast Transcription 无“model”参数，默认 Azure Transcribe；适合 20–30 s 分片，**无需强制重采样到 16 kHz mono**。
- 响应（**偏移/时长单位是毫秒，不是 ticks**）：`durationMilliseconds`、`combinedPhrases[{text,channel}]`、`phrases[{channel,speaker?,offsetMilliseconds,durationMilliseconds,text,locale,confidence,words[{text,offsetMilliseconds,durationMilliseconds}]}]`。示例：
```json
{"durationMilliseconds":2400,"combinedPhrases":[{"text":"大家好。","channel":0}],
 "phrases":[{"channel":0,"offsetMilliseconds":80,"durationMilliseconds":900,"text":"大家好。","locale":"zh-CN","confidence":0.95,
   "words":[{"text":"大家","offsetMilliseconds":80,"durationMilliseconds":420},{"text":"好","offsetMilliseconds":500,"durationMilliseconds":480}]}]}
```
- 429 按限流退避。⚠️ 现有模板 `baseUrl=https://eastasia.api.cognitive.microsoft.com` 与官方 fast transcription 的 `https://{resource}.cognitiveservices.azure.com` 不一致；请改为资源自定义域名（或确认区域端点确实可用）。现有适配器 `api-version=2024-11-15` 可用但不支持 `phraseList`；建议升级到 `2025-10-15`。`auto` 时现有代码传候选列表（语言识别，只返回一个主 locale）；如需自动多语言请传 `locales:[]` 并确认模型输出稳定性。

### 2.6 Azure short audio REST（不推荐用于分片；仅作对比/降级）
- `POST https://{resource}.cognitiveservices.azure.com/stt/speech/recognition/conversation/cognitiveservices/v1?language=zh-CN&format=simple|detailed`；头：`Ocp-Apim-Subscription-Key`、`Content-Type: audio/wav; codecs=audio/pcm; samplerate=16000`（或 `audio/ogg; codecs=opus`）。
- 限制：直传音频 ≤60 s（发音评估 ≤30 s）；仅 16 kHz mono PCM WAV 或 OGG Opus；只有最终结果。响应 simple：`{"RecognitionStatus":"Success","DisplayText":"...","Offset":"1236645672289","Duration":"1236645672289"}`，**Offset/Duration 单位为 100 ns ticks，毫秒 = ticks / 10000**；detailed 额外有 `NBest[{Confidence,Display,Lexical,ITN,MaskedITN}]`。`RecognitionStatus` 还可能是 `NoMatch`、`InitialSilenceTimeout`、`BabbleTimeout`、`Error`。
- **结论**：20–30 s WAV 分片优先用 Fast Transcription：单位是 ms、直接给 phrase/word 时间戳、格式和采样率限制少；除非必须最小化请求体且已固定 16 kHz mono WAV，否则不为短音频 REST 单独写适配器。

### 2.7 Google Cloud Speech-to-Text v1 `speech:recognize`
- `POST https://speech.googleapis.com/v1/speech:recognize`；认证：推荐 `x-goog-api-key: <API_KEY>` 头（Google API Key 通用用法）；也支持 `Authorization: Bearer <OAuth token>`。`?key=` 查询参数可用但会暴露在 URL/日志中，不建议 ⚠️。Speech 的认证页主要展示 OAuth/service account，API Key 用法需在目标项目实测并限制 Key 的 API 范围。
- 请求 JSON：
```json
{"config":{"encoding":"LINEAR16","sampleRateHertz":16000,"languageCode":"zh-CN",
  "enableAutomaticPunctuation":true,"enableWordTimeOffsets":true,"model":"latest_long","audioChannelCount":1},
 "audio":{"content":"<base64 of WAV bytes>"}}
```
- 字段说明：`encoding` 枚举含 `LINEAR16`、`FLAC`、`MULAW`、`AMR`、`AMR_WB`、`OGG_OPUS`、`SPEEX_WITH_HEADER_BYTE`、`WEBM_OPUS`、`ALAW`；MP3 仅 v1p1beta1（beta）。`sampleRateHertz` 有效 8–48 kHz，16 kHz 最佳；WAV/FLAC 可省略（由头识别），若声明则必须与文件头一致，否则 `INVALID_ARGUMENT`；其他编码必填。`languageCode` 为 BCP-47，简体中文用 `zh-CN`（如后端要求可用 `cmn-Hans-CN`，需实测 ⚠️）；`enableAutomaticPunctuation` 仅部分语言支持；`model`：`latest_long`（媒体/对话）、`latest_short`（短句）、`command_and_search`、`phone_call`、`video`、`default`、`medical_*`；`enableWordTimeOffsets=true` 才返回词级时间；`maxAlternatives` 0–30；`audioChannelCount` 仅 LINEAR16/OGG_OPUS/FLAC 支持 1–8。
- 限制：同步识别约 **60 s** 音频，本地请求 **10 MB**（base64 会膨胀约 33%）；超过 1 分钟需用 `longrunningrecognize` + Cloud Storage URI（约 480 min）；900 请求/分钟；每请求多声道分别计费。
- 响应：`results[]`（`alternatives[0].transcript`、`.confidence`、`.words[{word,startTime,endTime,confidence}]`、`resultEndTime`、`languageCode`）、`totalBilledTime`、`requestId`、`usingLegacyModels`。`startTime/endTime/resultEndTime` 是 protobuf Duration JSON 字符串，如 `"1.250s"`。`transcript` 可能带前导空格，合并结果时注意拼接；`confidence` 仅顶级/最终候选可能返回。示例：
```json
{"results":[{"alternatives":[{"transcript":"大家好。","confidence":0.98,
   "words":[{"word":"大家","startTime":"0.080s","endTime":"0.500s","confidence":0.98}]}],
   "resultEndTime":"1.600s","languageCode":"zh-CN"}],"totalBilledTime":"2.400s","requestId":"..."}
```
- 现有适配器没有传 `enableWordTimeOffsets`，而是按 `resultEndTime` 生成段；若需要词级时间戳或更细的 cue，请开启并解析 `words[]`。另外把 `?key=` 改为 `x-goog-api-key` 头，避免密钥进入 URL。`auto` 不支持，必须在 UI 让用户明确选源语言（现有代码已拒绝 auto，符合实际）。

### 2.8 OpenAI Realtime transcription（仅记录，MVP 不做）
- WebSocket：`wss://api.openai.com/v1/realtime?intent=transcription`（**不要在 URL 带 `model`**，否则建立 conversation session）；`Authorization: Bearer <key>`；可选 `OpenAI-Safety-Identifier`。
- `session.update`：`{"type":"session.update","session":{"type":"transcription","audio":{"input":{"format":{"type":"audio/pcm","rate":24000},"transcription":{"model":"gpt-live-transcribe"},"turn_detection":null}}}}`。`gpt-live-transcribe` 不支持 server VAD，需客户端 VAD 后手动 `{"type":"input_audio_buffer.commit"}`；`gpt-transcribe` 可在 commit 后转写并返回检测语言。
- 音频：24 kHz mono PCM16，base64 后发 `{"type":"input_audio_buffer.append","audio":"<base64>"}`；事件：`conversation.item.input_audio_transcription.delta`（`item_id,content_index,delta`）与 `.completed`（`item_id,content_index,transcript`，`gpt-transcribe` 多 `languages:[{code}]`）；失败事件 `.failed`。事件可能乱序，用 `item_id` 匹配。
- 限制：无词级时间戳、无说话人；模型名和事件形状仍可能变 ⚠️。如后续做“实时字幕”，先用分片 HTTP 跑通精度与成本，再评估 WebSocket。

### 2.9 阿里云 DashScope / 智能语音（评估结论：模板，不做 MVP 适配器）
- **存在实用的 API Key 同步 HTTP API**（不是 OpenAI 音频 multipart 兼容）：
  1. `qwen-audio-3.1-asr-flash`（DashScope 原生同步）：`POST https://{WorkspaceId}.cn-beijing.maas.aliyuncs.com/api/v1/services/aigc/multimodal-generation/generation`（新加坡用 `ap-southeast-1`），`Authorization: Bearer $DASHSCOPE_API_KEY`；JSON：`input.messages[{role:"user",content:[{type:"input_audio",input_audio:{data:"data:audio/wav;base64,..."}}]}]`，`parameters` 含 `format:"wav"`、`sample_rate:"16000"`、可选 `language_hints:["zh"]`、`speaker_diarization_enabled`；限制 ≤2 GB、≤5 分钟；响应 `output.text`、`output.sentence.{begin_time,end_time,text,words[{begin_time,end_time,text,punctuation}]}`（毫秒），开启 diarization 时 `output.sentences[]` 含 `speaker_id`。
  2. `qwen3-asr-flash`（OpenAI 兼容 chat/completions）：`POST {workspace}/compatible-mode/v1/chat/completions`，同样 Bearer；消息 `content:[{type:"input_audio",input_audio:{data:"data:audio/wav;base64,..."}}]`，`asr_options` 可设 `enable_itn`；限制 ≤10 MB、≤5 分钟；响应 `choices[0].message.content` 与 `annotations[]`（`language`/`emotion`）；**不返回时间戳**；音频按 25 tokens/秒计费。旧版 `dashscope.aliyuncs.com` 兼容域名仍可用，但新文档要求 `{WorkspaceId}` 域名，且 Key 绑定区域。
- 结论：若产品要支持阿里云，优先把 `qwen-audio-3.1-asr-flash` 做成独立 `aliyun_qwen_asr` 适配器（处理 JSON + Data URI 和其响应）；否则只在 UI 模板里放“阿里云 DashScope”提示即可。它**不能**复用 OpenAI multipart 适配器，也不能沿用 `api.siliconflow` 式 `file` 上传假设。传统的阿里云智能语音 NLS 通常需要 AccessKey + AppKey + 临时 Token（不是单一 API Key），不适合“一个 API Key + 一个 HTTP 请求”的 BYOK 模型，明确不做（本次未展开验证 NLS 现行文档 ⚠️）。

## 3. Translation / Chat 接口契约

### 3.1 OpenAI 兼容族（OpenAI、DeepSeek、Qwen、GLM、MiniMax、OpenRouter、SiliconFlow）
- 统一请求：`POST {baseUrl}/chat/completions`；`Authorization: Bearer <key>`；`Content-Type: application/json`；`messages` 为 `system` + `user`（或 `developer`，OpenAI 新模型）。
```json
{"model":"<model>","messages":[{"role":"system","content":"Return ONLY JSON..."},{"role":"user","content":"..."}],
 "temperature":0.2,"max_tokens":1024,"response_format":{"type":"json_object"}}
```
- 统一响应解析：`choices[0].message.content`（字符串；少数为 content parts 数组，现有解析已兼容）；`finish_reason`（`stop`/`length`/`content_filter`/`tool_calls`）；`usage.prompt_tokens`/`completion_tokens`/`total_tokens`。**不要读取或拼接 `reasoning_content`**（DeepSeek/Qwen/GLM/MiniMax 的思考内容可能同字段返回）。若 `finish_reason=="length"` 或 `content` 为空：判为截断/无效响应，重试或拆分批次。
- 各 provider 的 base URL、模型与 JSON 细节：

| Provider | Base URL | 认证 | 当前模型示例（2026-12） | JSON 模式要点 |
|---|---|---|---|---|
| OpenAI | `https://api.openai.com/v1` | Bearer | `gpt-6-luna`、`gpt-5.4-mini`、`gpt-6.2-sol`、`gpt-5.4-nano` | `response_format:{"type":"json_object"}` 需 prompt 明确要求 JSON；优先 `json_schema` + `strict:true`（JSON Schema 子集）。新模型可能用 `developer` role；`max_tokens` 可能需改用 `max_completion_tokens` ⚠️ |
| DeepSeek | `https://api.deepseek.com`（`/v1` 旧基址仍常见） | Bearer | `deepseek-flash`（V4.1-Flash）、`deepseek-v4-pro` | `json_object`；system/user 必须包含单词 `json` 并给 JSON 示例；务必设置 `max_tokens`；若返回内容空白，可能是非 JSON 被替换为空格，需重试/改 prompt |
| Qwen / DashScope | 北京旧：`https://dashscope.aliyuncs.com/compatible-mode/v1`；新加坡旧：`https://dashscope-intl.aliyuncs.com/compatible-mode/v1`；新：`https://{WorkspaceId}.{cn-beijing\|ap-southeast-1\|us-east-1\|ap-northeast-1}.maas.aliyuncs.com/compatible-mode/v1` | Bearer（Key 绑定区域） | `qwen-plus`、`qwen4-max`、`qwen3.7-plus`、`qwen-turbo`（示例） | `json_object` 支持文档列出的模型；消息必须含 `JSON`，否则报 `'messages' must contain the word 'json'...`；思考模型默认深度思考，结构化输出无需 `enable_thinking`；需要固定结构时用 JSON Schema 模式；`qwen-long` 不支持 `enable_search` |
| 智谱 GLM | `https://open.bigmodel.cn/api/paas/v4` | Bearer | `glm-5.4`、`glm-5.3`、`glm-5.3-flash`、`glm-5.2`、`glm-5` | `response_format:{"type":"json_object"}` 仅 **GLM-5.3 系列及以上**支持；旧模型用提示词 JSON。`thinking:{type:"enabled"/"disabled"}` 从 GLM-4.5+ 起支持，但文档注明 **GLM-5.4 / GLM-5.3 / GLM-5.3-FLASH 仅允许开启**（强度用 `reasoning_effort`）；要可关闭思考的翻译模型需选旧型号或实测 |
| MiniMax | `https://api.minimax.cn/v1`（旧 `api.minimax.chat/v1` 文档已迁移） | Bearer | `MiniMax-M4`、`MiniMax-M4-Highspeed`、`MiniMax-M3.1-Flash`、`MiniMax-M3`、`DeepSeek-Flash` | ⚠️ OpenAI 兼容文档**未列出** `response_format`；用提示词要求 JSON（可加示例）+ 现有 `TranslationParser` 兜底；`max_tokens` 已弃用，改用 `max_completion_tokens`；`thinking:{type:"disabled"}` 可考虑 |
| OpenRouter | `https://openrouter.ai/api/v1` | Bearer | 注册表 ID；文档示例：`openai/gpt-6.2-astra-pro`、`openai/gpt-5.4-nano`、`google/gemini-3.5-flash-lite`、`anthropic/claude-3.5-sonnet`（实际从 `/api/v1/models` 取） | `json_object`/`json_schema` 在协议层支持，但实际取决于所选模型/provider；建议系统提示仍要求 JSON。可选头 `HTTP-Referer`、`X-Title`；402 表示余额不足 |
| SiliconFlow | `https://api.siliconflow.cn/v1`（国际站 `https://api.siliconflow.com/v1`） | Bearer | `deepseek-ai/DeepSeek-V4-Flash`、`deepseek-ai/DeepSeek-V4-Pro`、`Qwen/Qwen3.6-27B`、`zai-org/GLM-5.1`、`openai/gpt-oss-120b` | `json_object` 支持多数语言模型（除 DeepSeek R1/V3；VL 模型中文文档称不支持）；`max_tokens` 设为足够大防止截断；可能返回不完整 JSON，需解析失败重试 |

- 现有 `OpenAiCompatibleTranslator` 只发 `response_format`，**没有发 `max_tokens`**；建议把 `config.extra["maxTokens"]` 或 `config.maxTokens` 传入（DeepSeek/GLM/SiliconFlow 都建议显式限制输出长度；MiniMax 改用 `max_completion_tokens`）。Qwen 的 `enable_thinking:false` 如通过 `extra_body` 传给 OpenAI SDK，在裸 HTTP 中即顶层字段 `enable_thinking:false`；但并非所有模型都支持，需按模型配置 ⚠️。
- 翻译 JSON 约定（现有 `TranslationPrompt` 已符合）：system 明示 `Return valid JSON... {"translations":[{"id":<cue id>,"text":"..."}]}`，user 传 `cues` 数组；这同时满足 DeepSeek 和 Qwen 对消息含 `json`/`JSON` 的要求。保持 `temperature≈0.2`、关闭流式、按 cue 数量分批（建议 10–20 条/批），避免输出被截断。

### 3.2 Google Gemini `generateContent`
- `POST https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent`；认证头 `x-goog-api-key: <API_KEY>`（Gemini 文档推荐；不要用 `?key=`）。
- 请求 JSON（REST 字段为 lowerCamelCase）：
```json
{"systemInstruction":{"parts":[{"text":"Return ONLY JSON..."}]},
 "contents":[{"role":"user","parts":[{"text":"..."}]}],
 "generationConfig":{"responseMimeType":"application/json","responseJsonSchema":{"type":"object","properties":{"translations":{"type":"array","items":{"type":"object","properties":{"id":{"type":"integer"},"text":{"type":"string"}},"required":["id","text"]}}},"required":["translations"]},"maxOutputTokens":2048}}
```
- 响应：`candidates[0].content.parts[].text`（可能多段，过滤 `thought:true` 后拼接）；`candidates[0].finishReason`（`STOP`/`MAX_TOKENS`/`SAFETY` 等）；`promptFeedback.blockReason`（无候选时优先看它）；`usageMetadata.promptTokenCount`/`candidatesTokenCount`/`totalTokenCount`。`responseMimeType:"application/json"` 只保证 JSON 文本，不保证字段；固定结构请加 `responseJsonSchema`（文档明确建议用 `responseJsonSchema` 而不是旧的 `responseSchema`；当前参考页示例混用了 snake_case，实际 REST 推荐 camelCase ⚠️）。
- 模型（2026-12）：`gemini-helium`（新项目推荐、高性价比）、`gemini-3.5-flash-lite`（最快/最便宜 3.5）、`gemini-3.8-flash`（stable）、`gemini-3.1-pro-preview`、`gemini-3-flash-preview`。注意 `gemini-2.5-flash` 已标记 deprecated 并路由到 `gemini-3.5-flash-lite`。温度/topP 在 Gemini 3.6 Flash 及更新模型上被静默忽略。
- ⚠️ 迁移提示：Google 当前文档同时推广新的 **Interactions API**（`POST https://generativelanguage.googleapis.com/v1beta/interactions`，`Api-Revision: 2026-05-20`，`response_format:{type:"text",mime_type:"application/json",schema:{...}}`）；`generateContent` 仍可用且本适配器已实现，但长期要关注切换。现有 `GeminiTranslator` 使用 `system_instruction`（snake_case）；protobuf JSON 通常接受原字段名，但为与文档一致建议改 `systemInstruction`。现有代码只发 `responseMimeType`，未发 schema/`maxOutputTokens`。

### 3.3 Anthropic Messages API
- `POST https://api.anthropic.com/v1/messages`。
- 头：`x-api-key: <key>`、`anthropic-version: 2026-10-21`（当前文档示例值）、`content-type: application/json`。**⚠️ 文档不一致**：最新的 API 概览/Getting Started 把 `Authorization: Bearer <token>` 写成首选、`x-api-key` 称为 legacy fallback，而 Messages 示例仍用 `x-api-key`；两者当前都可尝试，建议 `x-api-key` + `anthropic-version` 保持兼容，并把版本做成可配置；若收到 401 再切 Bearer。
- 请求：`model`、`max_tokens`（**必填**）、`system`（顶层字符串或 text block 数组）、`messages:[{role:"user",content:"..."}]`，可选 `temperature`、`output_config.format`（结构化输出：`{"format":{"type":"json_schema","schema":{...}}}`，当前无需 beta header；旧 `output_format` + `structured-outputs-2025-11-13` 已弃用）。示例：
```json
{"model":"claude-haiku-5-5","max_tokens":2048,"system":"Return ONLY JSON...",
 "messages":[{"role":"user","content":"..."}],
 "output_config":{"format":{"type":"json_schema","schema":{"type":"object","properties":{"translations":{"type":"array","items":{"type":"object","properties":{"id":{"type":"integer"},"text":{"type":"string"}},"required":["id","text"]}}},"required":["translations"]}}}}
```
- 响应：`content[]` 数组，取 `type=="text"` 的 `text` 拼接；`stop_reason`（`end_turn` 正常，`max_tokens` 截断，`refusal` 等）；`usage.input_tokens`/`output_tokens`；`id` 形如 `msg_...`。**只在 `stop_reason=="end_turn"` 时认为 JSON 完整**；结构化输出不兼容 citations 和 message prefilling。
- 模型：`claude-haiku-5-5`、`claude-sonnet-5-5`、`claude-opus-5-5`（旧 `claude-opus-4-5` 已标记 deprecated，EOL 2027-01-22）。现有模板 `claude-3-5-haiku-latest` 已过时，应更新；现有 `ANTHROPIC_VERSION="2023-06-01"` 是旧版值，需实测是否仍被接受，建议改为 `2026-10-21` 或可配置 ⚠️。

### 3.4 模型列表接口（用于“测试连接/刷新模型”）

| Provider | Endpoint | 认证 | 响应解析 |
|---|---|---|---|
| OpenAI | `GET https://api.openai.com/v1/models` | Bearer | `{object:"list", data:[{id,...}]}` |
| DeepSeek | `GET https://api.deepseek.com/models` | Bearer | `{object:"list", data:[{id,...}]}` |
| Qwen / DashScope | `GET {baseUrl}/models` | Bearer | 探测返回 401（路由存在）；官方兼容文档未明确列出 ⚠️，失败时回退到内置模板 |
| 智谱 GLM | `GET https://open.bigmodel.cn/api/paas/v4/models` | Bearer | 探测返回 401（路由存在）；文档未明确列出 ⚠️ |
| MiniMax | `GET https://api.minimax.cn/v1/models` | Bearer | `{object:"list", data:[{id,object,created,owned_by}]}`（官方已文档化） |
| OpenRouter | `GET https://openrouter.ai/api/v1/models` | 无需鉴权（可选 Bearer） | `{data:[{id,name,pricing:{prompt,completion,...}}]}`；`/api/v1/models/user` 需鉴权 |
| SiliconFlow | `GET https://api.siliconflow.cn/v1/models?type=text&sub_type=chat` | Bearer | `{object:"list", data:[{id,...}]}`；ASR 可用 `type=audio&sub_type=speech-to-text` |
| Gemini | `GET https://generativelanguage.googleapis.com/v1beta/models?pageSize=1000` | `x-goog-api-key` | `{models:[{name:"models/...",supportedGenerationMethods:[...]}]}`；无 Key 返回 403（路由存在）⚠️ |
| Anthropic | `GET https://api.anthropic.com/v1/models?limit=100` | `x-api-key` 或 Bearer + `anthropic-version` | `{data:[{id,display_name,type:"model",max_input_tokens,max_tokens,...}],has_more,first_id,last_id}` |
| Deepgram | `GET https://api.deepgram.com/v1/models` | 可匿名（带 `Token` 亦可） | `{stt:[{name,canonical_name,languages,version,batch,streaming,...}]}`；不是 `{data}` 形状，现有适配器已按 `stt` 解析 |

## 4. 错误码与重试策略

| HTTP / 错误 | 含义 | App 处理（对应现有 `ErrorCategory`） |
|---|---|---|
| 400 / 404 / 413 / 422 | 参数错误、模型/路径不存在、文件过大、语义错误 | 不自动重试；`BAD_REQUEST`；展示服务端 `message` 并提示检查模型、baseUrl、分段大小 |
| 401 | Key 缺失/无效/过期、区域不匹配（DashScope Key 跨区） | 不重试；`AUTH`；引导重新填写 Key，检查 baseUrl 区域 |
| 402 | 余额不足/需付费（DeepSeek、OpenRouter、Deepgram；Anthropic `billing_error`） | 不重试；`PAYMENT`；提示充值/换 Key |
| 403 | 无模型权限、区域限制、未实名（SiliconFlow 等）、guardrail | 不重试；`FORBIDDEN`；显示原因；SiliconFlow 提示实名/权限 ⚠️ |
| 429 | 限流或配额耗尽（OpenAI 区分 `rate_limit_error` 与 `insufficient_quota`；Zhipu `1113` 余额不足也用 429） | 限流：`RATE_LIMIT`，指数退避 + jitter，尊重 `Retry-After`（OpenAI/OpenRouter；OpenRouter 503 亦可能带），最多 2–3 次；配额/余额：`QUOTA`，不循环重试 |
| 500 / 502 / 503 / 504 | 服务端错误/过载/网关超时 | `SERVER`；退避重试 2–3 次；OpenAI 尊重 `Retry-After-Ms`、`x-should-retry:false`；Groq 500/502/503 不计费；Deepgram 10 min 超时会 504，此时应缩小分片重试 |
| 200 但 body 含 error | OpenRouter 等可能 200 + error body / SSE error | 解析 body：若 `error` 非空按对应类别处理，不要盲目当成功 |

- 常见错误 envelope：
  - OpenAI 兼容：`{"error":{"message","type","param","code"}}`（Groq 通常只有 `message`/`type`；OpenRouter 额外有 `error.code` 和 `error.metadata`）。
  - SiliconFlow：`{"code":20012,"message":"...","data":null}`（也有纯字符串错误）。
  - 智谱：`{"error":{"code":"1001","message":"..."}}`；`1000/1001` 鉴权失败，`1113` 余额不足（429）。
  - MiniMax：响应内 `base_resp.status_code`（`0` 成功；`1004` 鉴权、`1008` 余额不足、`1002` 限流、`1013/1033` 内部错误）；HTTP 状态映射未在文档中统一 ⚠️，需同时检查 `base_resp`。
  - Gemini：经典 REST 为 `{"error":{"code":429,"message":"...","status":"RESOURCE_EXHAUSTED"}}`；新 Interactions 文档为 `error.code` 字符串 snake_case（`rate_limit_exceeded`、`authentication` 等）⚠️；现有 `extractApiErrorMessage` 能拿到 `error.message`，但分类主要靠 HTTP 状态。
  - Anthropic：`{"type":"error","error":{"type":"rate_limit_error","message":"..."},"request_id":"req_..."}`；状态含 400/401/403/404/413/429/500/529 等。
  - Deepgram：`{"err_code":"INVALID_AUTH","err_msg":"...","request_id":"..."}`（部分端点用 `{category,message,details,request_id}`）。
  - Azure：通常 `{code,message}`；以 HTTP 状态 + `message` 展示即可。
- 重试注意：STT 请求可能已计费后超时，重试前尽量用 chunk 级幂等键/去重；翻译按批次重试时避免重复扣费（记录 `usage`）。现有 `classifyHttpError` 已覆盖 400/401/402/403/404/408/413/429/5xx；建议补充对 200-body error、502/529、`Retry-After` 为 HTTP-date 的解析。

## 5. 成本与用量备注（2026-12-21 官方页面；价格会变，仅作预算参考）

- **OpenAI STT**：`gpt-transcribe` $0.0045/min；`whisper-1` $0.006/min；`gpt-4o-transcribe` $0.006/min；`gpt-4o-mini-transcribe` $0.003/min；`gpt-live-transcribe`/`gpt-realtime-whisper` $0.017/min。
- **Groq**：`whisper-large-v3-turbo` $0.04/小时（≈$0.00067/min），`whisper-large-v3` $0.11/小时；最短计费 10 s。
- **Deepgram**：Nova-3 预录制 $0.0043/min（mono）/ $0.0052/min（multilingual）；diarization 与 smart formatting 预录制已包含；新账户 $200 额度。
- **Google STT v1**：每月 60 分钟免费；超出后 $0.016/min（允许数据日志）或 $0.024/min（不允许）；按秒向上取整；多声道按声道累计计费；空响应也计费，服务端错误不计费。
- **Azure Speech**：按音频小时、秒级计费；官方价格页抓取时具体单价为占位符（`$-`），需以 Azure 门户/计价页为准；F0 免费层实时转写 5 小时/月，batch 不含。
- **Anthropic**：Haiku 5.5 $0.10/$0.50、Sonnet 5.5 $2/$10、Opus 5.5 $4/$20（每百万输入/输出 token；Haiku >100k 提示词价格更高）。
- **OpenAI Chat**：`gpt-6-luna` $0.10/$0.50、`gpt-5.4-mini` $0.75/$4.50、`gpt-6.2-sol` $2/$10（每百万 token）——短翻译提示用低价档足够。
- **DeepSeek**：`deepseek-flash` 输入 $0.15/$0.30（cache miss，低峰/高峰）、输出 $0.6/$1.2；`deepseek-v4-pro` 输入 $0.66/$1.32、输出 $1.98/$3.96；低峰为高峰半价（UTC 工作日 01–04、06–10 为高峰）。
- 未核对具体单价：Qwen/DashScope、智谱、MiniMax、OpenRouter、SiliconFlow Chat、Gemini（页面超时 ⚠️）；这些按 token 计费，需在各自控制台/定价页确认，并利用返回的 `usage` 记入 `UsageRecord`（现有 `usage` 解析已覆盖 OpenAI/Gemini/Anthropic 字段；SiliconFlow/GLM/MiniMax 的 `usage` 字段兼容但需实测）。

## 6. API Key 存储安全（Android Keystore AES/GCM，简要）

- 现有 `SecretVault` 方向正确：AES-256-GCM 密钥生成于 `AndroidKeyStore`（不可导出），`PURPOSE_ENCRYPT|PURPOSE_DECRYPT`、`BLOCK_MODE_GCM`、`ENCRYPTION_PADDING_NONE`、`setKeySize(256)`、`setRandomizedEncryptionRequired(true)`；每次加密由 `Cipher` 生成随机 12 字节 IV，密文与 IV 一起以 `v1:base64(iv):base64(ciphertext)` 存入私有 `SharedPreferences`，Room/日志/备份中不出现明文；`KeyPermanentlyInvalidatedException` 时清理并让用户重填。
- 补充建议：将 `lumina_secret_vault` 明确排除在 Auto Backup/Device Transfer 之外（密钥不跨设备迁移时密文无意义）；避免 `Log` 或崩溃上报携带 `Authorization`/`x-api-key`；可选绑定 AAD（如 provider id）防止密文被跨条目替换；如需生物识别解锁，用 `setUserAuthenticationParameters`，但注意会改变可用性。`EncryptedSharedPreferences` 在 `androidx.security:security-crypto 1.1.0` 已标记 deprecated，不建议新代码引入；现有直接 Keystore + 加密 blob 更可控。
- **BYOK 的边界**：客户端持有用户自己的 Provider Key 时，运行中的 App 必然能解密并发送它；Root/调试/内存抓取无法完全防御。不要把**平台自己的**主 Key 硬编码进 APK；若未来做商业化统一计费，应改为自家后端代理 + 短期令牌，而不是在客户端放共享 Key。Google 官方也明确建议生产环境不要客户端直连暴露 Key。

## 7. Implementation Adapter Mapping（给 App Coder）

### 7.1 配置映射
现有 `ProviderConfig`（`kind`, `adapter`, `baseUrl`, `model`, `apiKey`, `timeoutSeconds`, `maxConcurrency`, `customHeaders`, `prompt`, `audioSegmentSeconds`, `maxRetries`, `extra`）足够表达下表中的差异；**`apiKey` 实际值由 `SecretVault` 存取，不要复制到 Room/日志**。约定 `extra`：
- `responseFormat`：`verbose_json`/`json`（OpenAI 兼容 ASR）；`timestampGranularities`：`true`/`false`，仅当 `responseFormat=verbose_json` 时发 `timestamp_granularities[]=segment`（现有代码只发 segment；要词级需扩展 `word,segment` 解析）。
- `jsonMode`：`true`/`false`（OpenAI 兼容翻译是否发 `response_format:{"type":"json_object"}`）；`maxTokens`、`maxTokensParam`（`max_tokens` 或 `max_completion_tokens`）；`apiVersion`（Azure）；`region`（Azure）；`workspaceId`（阿里云，若实现）。
- 所有时间统一成 App 的 `AsrSegment(startMs,endMs,text)`，并在合并分片时加上分片起点 `chunkStartMs`；provider 内返回的是**分片内相对时间**。若 provider 不返回时间戳，生成单一 `[0,chunkDurationMs]` 段并标注“按分片兜底”。

### 7.2 现有适配器对照与必改项

| 适配器 | 覆盖 Provider | 现有实现要点 | 必须/建议修改（按本调研） |
|---|---|---|---|
| `OpenAiCompatibleAsrProvider` (`openai_asr`) | OpenAI、Groq、SiliconFlow、自定义兼容 | multipart `file,model,response_format,temperature,language,prompt,timestamp_granularities[]`；`verbose_json` 解析 `segments[]`，否则 `text` 整段；`extra` 控制格式/时间戳 | OpenAI 模板保留 `whisper-1` 才可用 `verbose_json`；若允许 `gpt-transcribe`，模板/校验应强制 `responseFormat=json`。SiliconFlow 不传额外字段，响应只有 `text`，整段兜底。Groq `prompt` 截断到 ≤224 tokens。`temperature=0` 对 Groq/OpenAI 均可。 |
| `DeepgramAsrProvider` (`deepgram_asr`) | Deepgram | `/v1/listen?model&smart_format&punctuate&utterances`；auto 用 `detect_language=true`；Token 头；raw WAV body；解析 `results.utterances[]`→`words[]`→transcript | auto 建议改 `language=multi`（Nova-3）并测试；`detect_language` 文档未在本次页面确认。不要同时发 `diarize=true`/`diarize_model`；要说话人分离时加 `diarize_model=latest` 并扩展 `AsrSegment`/`SubtitleCue` 携带 speaker（当前模型无字段）。 |
| `AzureFastAsrProvider` (`azure_fast_asr`) | Azure 快速转录 | `/speechtotext/transcriptions:transcribe?api-version=2024-11-15`；`Ocp-Apim-Subscription-Key`；multipart `definition`+`audio`；`channels:[0]`；解析 `phrases[].offsetMilliseconds` | 模板 `baseUrl` 改为 `https://<resource>.cognitiveservices.azure.com`（当前 `eastasia.api.cognitive.microsoft.com` 需核实）；升 `api-version` 到 `2025-10-15`（支持 `phraseList`）；`auto` 可设 `locales:[]` 走多语言（当前 4 个候选=语言识别）；如需 `diarization`，加参数并解析 `speaker`。 |
| `GoogleV1AsrProvider` (`google_v1_asr`) | Google Speech v1 | JSON `config`+base64 `audio.content`；`?key=` 查询参数；解析 `results[].resultEndTime` 生成段，无词级时间 | **改用 `x-goog-api-key` 头**，避免 Key 进 URL；加 `enableWordTimeOffsets:true` 并解析 `words[].startTime/endTime`（需要更细 cue 时）；模板说明改“≤60 s”（当前 25 s 分片安全）；确认 API Key 在目标项目对 Speech API 生效。 |
| `GeminiTranslator` (`gemini_chat`) | Gemini 原生 | `system_instruction`、`contents`、`generationConfig.responseMimeType`；`x-goog-api-key`；解析 `candidates[0].content.parts[]`、`usageMetadata` | 字段名按文档改 `systemInstruction`；加 `responseJsonSchema`（或至少 `responseMimeType`）+ `maxOutputTokens`；模型模板 `gemini-2.5-flash` 已 deprecated，改 `gemini-helium`/`gemini-3.5-flash-lite`。 |
| `AnthropicTranslator` (`anthropic_chat`) | Anthropic 原生 | `max_tokens=4096`、`system` 顶层、`messages`；`x-api-key` + `anthropic-version=2023-06-01`；解析 `content[].text`、`stop_reason`、`usage` | 模板模型改 `claude-haiku-5-5` 等；`anthropic-version` 改 `2026-10-21`（或可配置并实测）；考虑加 `output_config.format` 结构化输出；401 时回退 `Authorization: Bearer`；核对 `max_tokens=4096` 是否足够（不足会导致 `stop_reason=max_tokens`）。 |
| `OpenAiCompatibleTranslator` (`openai_chat`) | OpenAI、DeepSeek、Qwen、GLM、MiniMax、OpenRouter、SiliconFlow、自定义 | `temperature=0.2`、`stream=false`、可选 `response_format:json_object`；无 `max_tokens`；解析 `choices[0].message.content`；400 时降级关闭 JSON mode | 增加 `max_tokens`/`max_completion_tokens` 配置；更新模板：DeepSeek `deepseek-flash`、OpenAI `gpt-6-luna`、Qwen 保持 `qwen-plus` 但新项目可用工作区域名、GLM `glm-5.4`/`glm-5.3-flash` 且 `jsonMode=true`、MiniMax `https://api.minimax.cn/v1` + `MiniMax-M4` 且 `jsonMode=false`、OpenRouter/SiliconFlow 更新模型 ID。`extractApiErrorMessage` 需兼容 MiniMax `base_resp` 与 SiliconFlow 顶层 `message`。 |
| `MockAsrProvider`/`MockTranslationProvider` | 离线演示 | 内置演示，无需 Key | 保持不变；真实 Key 配置未完成时自动回退演示需在 UI 明示，统计/预算不要把演示算作真实消费。 |
| 未实现：`aliyun_qwen_asr`、`openai_realtime` | 阿里云、OpenAI 实时 | — | 仅在 Phase 2 需要时新增；不要把阿里云塞进 `openai_asr`（请求形状不同）。 |

### 7.3 新 Provider 接入流程（统一）
1. 在 `ProviderTemplates` 增加/修正模板（baseUrl、model、adapter、timeout、audioSegmentSeconds、extra）；模型只作默认值，用户可编辑。
2. `testConnection`：优先 `GET {baseUrl}/models`（按上表认证），返回 404/403 时给“服务可达但无法列模型”的提示；Azure 用短静音样本验证（现有实现），Google 用真实 API Key 校验。
3. `transcribe`：按 adapter 构造请求，统一返回 `AsrResult(segments, detectedLanguage, durationMs)`；异常由 `bodyOrThrow()` → `classifyHttpError()` 分类；429/5xx 由网关按 `retryable` 重试并尊重 `Retry-After`。
4. `translate`：统一 `TranslationRequest`→`TranslationResult(items, usage)`；JSON 解析失败按 `INVALID_RESPONSE` 重试一次（降低 batch 或关闭 JSON mode）；不要信任模型返回的 id 顺序，必须按 `expectedIds` 对齐（现有 `TranslationParser` 已做）。
5. 记录 `UsageRecord`：ASR 用音频秒数 + `audioCostPerMinute`；翻译用 `usage` token + `inputCostPerMillion`/`outputCostPerMillion`；供应商未返回 usage 时用现有估算并标注估算。

## 8. 未验证 / 易变清单（上线前逐项实测）

- **模型名与价格**：所有表内模型 ID/单价均为 2026-12-21 抓取结果；OpenAI、Gemini、Anthropic、DeepSeek、Qwen、GLM、MiniMax 等迭代很快，长期应以 `/models` 和用户自定义 `model` 为准。OpenAI Whisper/GPT-4o transcribe legacy 标注 **2027-02-26 停用**，需在此之前确认替代时间戳方案（Groq/Deepgram/Azure/Google）。
- **OpenAI `gpt-transcribe` 无时间戳**：它只保证 `json`，字幕对齐需继续用 `whisper-1`（legacy）或切其他 provider；不要把 `timestamp_granularities` 当作通用能力。
- **Gemini**：`generateContent` 仍可用，但官方同时在推 Interactions API；`responseSchema` vs `responseJsonSchema`、`systemInstruction` 的字段命名在文档中不完全一致；`temperature` 在新模型被忽略。上线前用真实 Key 做一次 `generateContent` 抓包。
- **Google Speech API Key**：Google 通用 API Key 文档说明 `x-goog-api-key` 可用，但 Speech 认证页只展示 OAuth；需确认项目已启用 Speech-to-Text API、Key 限制允许该 API、计费已开启；`zh-CN` vs `cmn-Hans-CN` 需实测。
- **Azure**：Fast Transcription 的资源端点、`api-version`、`phraseList`/`diarization` 可用性依区域/资源类型而异；价格页单价为占位符，实际费用看门户；短音频 REST 的 ticks 单位与 16 kHz mono 限制不要混用。
- **阿里云**：Qwen-ASR 同步接口需 `{WorkspaceId}` 域名与区域匹配的 API Key；`qwen3-asr-flash` 无时间戳、限 10 MB/5 min；`qwen-audio-3.1-asr-flash` 返回句/词时间戳但请求体是 JSON Data URI；`language_hints` 等参数需按模型确认。官方也在快速更新模型名，模板需可编辑。
- **SiliconFlow**：ASR 的大小/格式限制、`.cn` 与 `.com` 站点差异、错误体形状（字符串 vs `{code,message,data}`）文档不完整；Chat JSON 支持范围中英文文档不一致（R1/V3/VL）。
- **MiniMax**：OpenAI 兼容接口未文档化 `response_format`，不能假设 `json_object` 可用；错误码主要看 `base_resp.status_code`，HTTP 状态映射不清晰；旧域名 `api.minimax.chat` 与模型 `MiniMax-Text-01` 应替换。
- **智谱**：`response_format=json_object` 仅 GLM-5.3 系列及以上；`/models` 路由存在但未在官方文档明确；`baseUrl` 请勿误加 `/chat/completions`。
- **Deepgram**：`diarize=true` 已弃用，改用 `diarize_model`；`language=multi` 与 `detect_language=true` 的关系需实测；Whisper 模型不支持 diarization；当前 `AsrSegment` 无 speaker 字段。
- **OpenRouter**：`response_format` 取决于上游模型/provider；错误可能以 200 + error body 返回；模型 ID 与价格从 `/api/v1/models` 获取。
- **Anthropic 认证**：文档同时出现 `x-api-key` 与 `Authorization: Bearer`（后者被称为首选，前者为 legacy fallback）；`anthropic-version` 当前示例 `2026-10-21`，旧 `2023-06-01` 是否仍全量兼容需实测。

## 9. 参考来源（官方文档，2026-12-21 访问）

- OpenAI：<https://developers.openai.com/api/reference/resources/audio/subresources/transcriptions/methods/create>、<https://developers.openai.com/docs/guides/speech-to-text>、<https://developers.openai.com/api/reference/resources/chat/subresources/completions/methods/create>、<https://developers.openai.com/docs/guides/realtime-transcription>、<https://developers.openai.com/api/docs/pricing>
- Groq：<https://console.groq.com/docs/speech-to-text>、<https://console.groq.com/docs/errors>
- SiliconFlow：<https://docs.siliconflow.com/en/api-reference/audio/create-audio-transcriptions.md>、<https://docs.siliconflow.com/en/api-reference/chat-completions/chat-completions.md>、<https://docs.siliconflow.com/en/userguide/guides/json-mode.md>
- Deepgram：<https://developers.deepgram.com/docs/pre-recorded-audio>、<https://developers.deepgram.com/reference/listen-file>、<https://developers.deepgram.com/docs/diarization>、<https://developers.deepgram.com/docs/errors>
- Azure：<https://learn.microsoft.com/en-us/azure/ai-services/speech-service/fast-transcription-create>、<https://learn.microsoft.com/en-us/azure/ai-services/speech-service/rest-speech-to-text-short>
- Google Speech：<https://docs.cloud.google.com/speech-to-text/docs/reference/rest/v1/speech/recognize>、<https://docs.cloud.google.com/speech-to-text/docs/reference/rest/v1/RecognitionConfig>、<https://docs.cloud.google.com/speech-to-text/quotas>、<https://cloud.google.com/speech-to-text/pricing>
- Google Gemini：<https://aistudio.google.com/api-reference/generate-content>、<https://aistudio.google.com/docs/models>、<https://aistudio.google.com/docs/api-key>、<https://aistudio.google.com/docs/structured-output>
- Anthropic：<https://platform.claude.com/docs/en/api/messages>、<https://platform.claude.com/docs/en/api/overview>、<https://platform.claude.com/docs/en/api/errors>、<https://platform.claude.com/docs/en/build-with-claude/structured-outputs>、<https://platform.claude.com/docs/en/about-claude/pricing>
- DeepSeek：<https://api-docs.deepseek.com/guides/json_mode>、<https://api-docs.deepseek.com/quick_start/pricing>、<https://api-docs.deepseek.com/quick_start/error_codes>
- 通义千问 / 阿里云：<https://help.aliyun.com/zh/model-studio/compatibility-of-openai-with-dashscope>、<https://help.aliyun.com/zh/model-studio/json-mode>、<https://help.aliyun.com/zh/model-studio/non-realtime-speech-recognition-user-guide>、<https://help.aliyun.com/zh/model-studio/qwen-asr-api-reference>、<https://help.aliyun.com/zh/model-studio/qwen-audio-asr-http-api>
- 智谱 GLM：<https://docs.bigmodel.cn/cn/guide/develop/openai/introduction>、<https://docs.bigmodel.cn/api-reference/模型-api/对话补全.md>、<https://docs.bigmodel.cn/cn/guide/capabilities/struct-output>
- MiniMax：<https://platform.minimax.cn/docs/api-reference/text-chat-openai.md>、<https://platform.minimax.cn/docs/api-reference/models/openai/list-models.md>
- OpenRouter：<https://openrouter.ai/docs/api-reference/overview>、<https://openrouter.ai/docs/api-reference/list-available-models>、<https://openrouter.ai/docs/api-reference/errors>
- Android：<https://developer.android.com/privacy-and-security/keystore>、<https://developer.android.com/reference/androidx/security/crypto/EncryptedSharedPreferences>

---

## 10. v1.0.0 实现落地备注（2026-12-22）

> 第 1–9 节为 Phase 0 调研原文（其中“现有适配器”指调研时的中间代码）。最终交付代码已按该调研完成以下落地，若与上文不一致，以本节与源码为准。

### 10.1 已实现适配器与模板
- **ASR**：`openai_asr`（Groq `whisper-large-v3-turbo`、OpenAI `whisper-1`、OpenAI `gpt-transcribe`（json 模板）、硅基流动 `FunAudioLLM/SenseVoiceSmall`（`minimalFields=true`，仅 file+model）、自定义）、`deepseek_asr`（v1.0.1 新增，`POST /v1/tools/asr`，multipart 仅 `file`；详见第 11 节）、`deepgram_asr`（`nova-3`，`language=multi` 自动）、`azure_fast_asr`（`api-version=2025-10-15`，`locales:[]` 自动，模板 Base URL 占位 `https://YOUR-RESOURCE.cognitiveservices.azure.com`）、`google_v1_asr`（`x-goog-api-key` 请求头、`enableWordTimeOffsets`、`latest_long`）、`aliyun_qwen_asr`（`qwen3-asr-flash`，OpenAI 兼容 chat + `input_audio` data URI）、`mock_asr`。
- **翻译**：`opencode_go_chat`（v1.1.0 新增，OpenCode Go 网关 `https://opencode.ai/inference/go/openai/v1`，默认 `claude-haiku-5-5`，详见第 12 节）、`openai_chat`（DeepSeek `deepseek-flash` + `https://api.deepseek.com`；OpenAI `gpt-6-luna` + `max_completion_tokens`；Qwen `qwen-plus`；智谱 `glm-5.3-flash` + json；MiniMax `https://api.minimax.cn/v1` + `MiniMax-M4-Highspeed` + 非 JSON + `max_completion_tokens`；OpenRouter `google/gemini-3.5-flash-lite`；硅基流动 `deepseek-ai/DeepSeek-V4-Flash`；自定义）、`gemini_chat`（`gemini-3.5-flash-lite`，`systemInstruction` + `responseJsonSchema`）、`anthropic_chat`（`claude-haiku-5-5`，`anthropic-version: 2026-10-21` 可配，`output_config.format` 结构化输出，400 回退无结构化、401 回退 Bearer）、`mock_translation`。
- **检索/解析细节**：`ProviderErrors.kt` 实现 401/402/403/404/408/413/429/5xx 分类、429 限流与配额区分（含中文“余额/额度”与数值码 1113）、Retry-After 秒数与 HTTP-date、MiniMax `base_resp` 与 OpenRouter 200 内嵌错误、数值码 5xx 归类、密钥脱敏。
- **高兼容性回退**：OpenAI 兼容 ASR 对 400 自动降级到 `response_format=json`→仅 `file+model(+language)`；OpenAI 兼容翻译对 400 依次降级 `jsonMode=false`→`max_tokens`→去 temperature→去 max tokens；Gemini 对 400 去 schema；Anthropic 如 10.2 所述。

### 10.2 需真实 Key 复核的易变项（v1.0.0 时点；v1.0.1 已补测 DeepSeek ASR 与翻译见第 11 节；v1.1.0 已补测 OpenCode Go 翻译见第 12 节）
- 所有云服务的真实识别/翻译质量、计费与速率、字段细微差异（例如 Gemini `systemInstruction`/`responseJsonSchema` 字段名、Anthropic `output_config` 与版本头兼容性、阿里 `qwen3-asr-flash` 的 `asr_options` 与域名区域、MiniMax 错误码 HTTP 映射、SiliconFlow `.com` 国际站）。
- 未实现：OpenAI Realtime WebSocket 流式 ASR、阿里云旧版 NLS、Google/Azure 的 OAuth/Entra 令牌流（当前仅 API Key/订阅 Key 方式）。实时字幕当前统一采用 VAD 分片的近实时 HTTP 方案。
- 定价：模板不预置单价（默认 0，不计价），用户按需在编辑对话框高级设置中填写，费用仅为本地估算。
- 验证证据与未验证清单见 `docs/testing_report.md`。


---

## 11. DeepSeek Speech to Text（v1.0.1 新增；官方文档 + 真实 API 实测）

> 来源（2026-12-22 访问）：官方 API Reference <https://api-docs.deepseek.com/api/asr/>、官方指南 <https://api-docs.deepseek.com/guides/asr/>（由 <https://api-docs.deepseek.com/sitemap.xml> 发现）。此前仅检查 `/models` 与 OpenAI 风格 `/audio/transcriptions` 而遗漏该独立接口；`/models` 只列出对话模型（`deepseek-flash`、`deepseek-v4-pro`），不包含 ASR 路由。

### 11.1 接口契约
- **Endpoint**：`POST https://api.deepseek.com/v1/tools/asr`
- **认证**：`Authorization: Bearer <DEEPSEEK_API_KEY>`
- **请求**：`multipart/form-data`，**仅一个 `file` 字段**（音频二进制）。无 `model`、`language`、`response_format`、`prompt` 等字段。
- **音频格式**：16-bit PCM WAV（8000 / 16000 / 22050 / 24000 / 32000 / 44100 / 48000 Hz；mono 或 stereo，stereo 仅识别左声道）或 Ogg Opus（按文件内容检测）。
- **限制**：≤ 8 MiB；≤ 120 秒；上传需在 10 分钟内完成；**非流式**（整文件一次请求返回完整文本）；支持语言：zh、yue、en、ja、ko、de、fr、es、pt、it、ru、ar、hi、id、vi、th、tr、ms、fil、pl、hu（自动检测，无语言参数，响应不返回语言标签）。
- **响应 200**：`{"request_id":"...","text":"...","duration_ms":3200}`；空/静音音频返回 200、`text=""`、`duration_ms` 为实际时长。
- **无时间戳**：接口不返回段/词级时间轴。Lumina 对每个音频分片生成一条从 `0` 到 `duration_ms` 的字幕段，合并时加上分片起点偏移；时间轴精度等于分片长度（默认 25 s）。
- **错误**：400 音频格式非 16-bit PCM WAV/Ogg Opus 或缺少 file；408 上传 10 分钟超时；413 文件 >8 MiB；429 账号并发请求过多（上限 50 个 in-progress）；503 服务繁忙（可重试）；504 识别超时（可重试）。现有 `classifyHttpError` 将 408/429/503/504 视作可重试，400/413 不重试；429 无配额关键字时归为 `RATE_LIMIT`。
- **计费**：按音频小时计价，列表价 `$0.116/小时`、限时五折 `$0.058/小时`（2026-12-22 文档）；按秒计费，不足 1 秒按 1 秒。模板默认单价 0，用户可在高级设置填写 `音频单价（美元/分钟）`（如 0.116/60 ≈ 0.001933）以启用本地费用估算与上限。
- **无 ASR 模型列表接口**：`/models` 仅列出对话模型；Lumina 的「获取模型列表」对 DeepSeek ASR 隐藏，模型 ID 字段保留占位值 `deepseek-asr`（不会发送）。

### 11.2 Lumina 适配器 `DeepSeekAsrProvider`（`deepseek_asr`）
- Base URL 可填 `https://api.deepseek.com`、`https://api.deepseek.com/v1` 或完整 `/v1/tools/asr`，适配器自动规范化，避免 `/v1/v1` 重复。
- 请求 multipart 仅包含 `file`；不做多余字段发送。
- **测试连接**：发送 0.2 秒 16 kHz 静音 WAV（官方接口对静音返回 200 + 空 text），验证 Key 与 ASR 路由；实测 459–807 ms。
- 分片与限制：视频默认 25 s（全局可配 15–40 s）、实时 ≤9.5 s，均满足 ≤120 秒 / ≤8 MiB；适配器在发请求前显式校验时长与文件大小并给出中文错误。
- 响应解析：空文本视为静音/无语音返回空段；非空生成单段 `[0, duration_ms]`；`detectedLanguage` 仅在用户明确指定源语言时回填（响应无语言字段）。
- `listModels` 返回空列表；Provider 编辑界面隐藏模型列表按钮并显示说明。
- 模板：`title="DeepSeek ASR"`，Base URL `https://api.deepseek.com`，`timeoutSeconds=120`，`maxConcurrency=3`，`audioSegmentSeconds=25`。

### 11.3 真实 API 验证结果（2026-12-22，使用用户提供的 DeepSeek Key；Key 未写入任何文件/日志/APK）
| 测试 | 方式 | 结果 |
|---|---|---|
| `/v1/tools/asr` 真实语音（12.8 s 英文 TTS WAV，16 kHz mono PCM16） | 直接 HTTP | HTTP 200，1.45 s；text=`Hello everyone, welcome to Lumina Captions. Today we are testing DeepSeek speech recognition with a real audio clip. Please enjoy the video.`；`duration_ms=12800` |
| 静音 0.2 s 探针 | 直接 HTTP / 生产适配器 | HTTP 200，`text=""`，`duration_ms=200` |
| 生产 `DeepSeekAsrProvider.transcribe`（JVM live test） | 真实 API | 返回同一准确转写，1 段 0→12800 ms，`detectedLanguage=null`（auto） |
| 生产 `DeepSeekAsrProvider.testConnection` | 真实 API | 成功（静音样本探针，约 459 ms） |
| 生产 `OpenAiCompatibleTranslator` + `deepseek-flash` 翻译识别结果 | 真实 API | `大家好，欢迎来到 Lumina Captions。今天我们用一段真实音频来测试 DeepSeek 的语音识别。请欣赏视频。`；usage in=325 / out=158 |
| 术语表多句翻译（ja→zh，`Lumina=流光字幕`） | 真实 API | 3 条均正确返回；第 3 条 `流光字幕的字幕正在实时翻译。`；usage in=405 / out=244 |
| App 内端到端（release v1.0.1，模拟器） | 真实 API | 编辑页显示 1 条字幕：英文原文（同上）+ 中文译文（`大家好，欢迎来到 Lumina Captions。今天我们正在用一段真实音频测试 DeepSeek 的语音识别功能。请欣赏视频。`），`00:00.0 → 00:12.8`；后台任务约 6 s 完成 |
| 未验证 | — | 日语/中文真实音频、嘈杂/长音频、>25 s 分片、直播实时链路、错误 413/503/504 真实触发、真实计费单核对 |


---

## 12. OpenCode Go 推理网关（v1.1.0 新增；官方文档 + 真实 API 实测）

> 来源（2026-12-22/23 核对）：OpenCode Go 控制台文档 <https://opencode.ai/docs/console/go/> 与 Base URL 说明 <https://opencode.ai/docs/console/harnesses#base-urls>（旧 `/zen` 链接现重定向至控制台模型页）。OpenCode Go 推理入口为 `https://opencode.ai/inference/go`；OpenAI 兼容 Base 为 `https://opencode.ai/inference/go/openai/v1`。`GET /go/v1/models` 也可用；`GET /go/v1/usage` 返回用量（含 `opencode` 扩展字段，标准 usage 仍可解析）。

### 12.1 接口契约（Lumina 已使用的最小集合）
- **翻译**：`POST https://opencode.ai/inference/go/openai/v1/chat/completions`
  - Headers：`Authorization: Bearer <oc_sk_…>`、`Content-Type: application/json`、推荐 `User-Agent`（Lumina 默认 `Lumina-Captions/1.1`）与稳定 `x-opencode-session`（Lumina 默认 `lumina-captions-translation`，用于会话归属/提示缓存）；可选 `HTTP-Referer`、`X-Title`。
  - Body：标准 OpenAI Chat Completions（`model`、`messages`、`temperature=0.2`、`stream=false`、`max_tokens`/`max_completion_tokens`、`response_format={"type":"json_object"}`）；模型列表与上游网关对 `response_format` 支持不同，Lumina 在 400 时自动逐级回退。
  - Response：标准 `choices[0].message.content`（字符串或 content parts）+ `usage.prompt_tokens/completion_tokens`；`content` 可能被 markdown 围栏包裹，Lumina `TranslationParser` 兼容。
- **模型列表**：`GET https://opencode.ai/inference/go/openai/v1/models`（`Authorization: Bearer`）。实测返回 40 个模型，包含 `claude-haiku-5-5`、`gpt-5.6-luna`、`gpt-6-luna`、`glm-5.3-flash`、`minimax-m3.1-flash`、`deepseek-v4.1-flash`、`deepseek-v4-pro`、`gemini-4-argon` 等（以账号/服务实时返回为准）。
- **用量**：`GET https://opencode.ai/inference/go/v1/usage`（可选，当前 App 用量以单次响应 `usage` 为准，不额外轮询）。
- **错误**：401 无效/过期 Key；400 请求字段或模型不支持；429 限流；5xx/超时/网络错误沿用 `AiGateway` 分类与退避重试。

### 12.2 Lumina 适配器 `OpenCodeGoTranslator`（`opencode_go_chat`）
- 新文件 `provider/translate/OpenCodeGoTranslator.kt`：`TranslationProvider` 实现，内部委托 `OpenAiCompatibleTranslator` 完成请求构造、JSON 解析、usage 与 400 自动回退；自身负责：
  - `normalizeBaseUrl`：空串→默认；`.../inference/go`→补 `/openai/v1`；`.../inference/go/openai`→补 `/v1`；已含 `/openai/v1` 保持不变；其他自定义 HTTPS 代理原样使用。
  - 默认请求头 `User-Agent: Lumina-Captions/1.1`、`x-opencode-session: lumina-captions-translation`；用户在编辑页「自定义请求头」中填写同名头可覆盖（鉴权类头仍由适配器管理，禁止覆盖）。
  - 若配置未显式设置 `jsonMode`，默认启用 JSON Object 输出。
- 注册：`TranslationRegistry` 加入 `OpenCodeGoTranslator(client)`；`Adapters.OPENCODE_GO_CHAT = "opencode_go_chat"`，显示名「OpenCode Go 网关」；`ProviderTemplates.translation` 新增「OpenCode Go」模板（Base URL `https://opencode.ai/inference/go/openai/v1`，模型 `claude-haiku-5-5`，`jsonMode=true`，`timeoutSeconds=90`，`maxConcurrency=4`）；AI 服务编辑对话框翻译适配器下拉与 JSON/`max_tokens` 高级设置同时适用于该适配器。
- 单测：`OpenCodeGoTest`（8 项）覆盖 Base URL 规范化（空/根/`/openai`/`/openai/v1`/尾斜杠/自定义代理）、请求路径 `/inference/go/openai/v1/chat/completions`、`Authorization` + 默认头 + `response_format`，用户自定义头覆盖，JSON 400 回退（第二次不带 `response_format`），`/models` 解析与 `testConnection`，缺少 Key 本地 `CONFIG` 错误，401 → `AUTH`。

### 12.3 真实 API 验证（2026-12-23，使用用户提供的 OpenCode Go Key；Key 未写入任何文件/日志/APK）
| 测试 | 方式 | 结果 |
|---|---|---|
| `GET /inference/go/openai/v1/models` | 生产适配器 `listModels` | HTTP 200，40 个模型；含 `claude-haiku-5-5` |
| 生产适配器 `testConnection` | JVM live 测试 | 成功，362 ms（“连接成功，可用模型 40 个”） |
| 生产适配器 `translate`（`claude-haiku-5-5`，2 句 en→zh，上下文 + 术语表 `Lumina→流光字幕`） | JVM live 测试 | 1,062 ms；usage `541 in / 80 out`；译文 `大家好，欢迎来到流光字幕。` / `今天我们将用真实的字幕翻译来测试 OpenCode Go 网关。` |
| 其他模型探测（curl） | 2026-12-22 预研 | 均 HTTP 200：`gpt-5.6-luna` 2.28 s、`gpt-6-luna` 2.28 s、`glm-5.3-flash` 1.41 s（reasoning 169）、`minimax-m3.1-flash` 3.37 s、`deepseek-v4.1-flash` 4.58 s、`claude-haiku-5-5` 1.52 s（无 reasoning，选为默认） |
| App 内（模拟器 release v1.1.0 候选构建） | 生产适配器 + Keystore | 编辑 OpenCode Go 填入 Key →「测试连接」成功返回 40 个模型（模拟器软件网络约 7.4 s）→「保存并启用」→ 密钥状态“已由 Keystore 加密保存” → 导入 12.8 s WAV，演示 ASR + OpenCode Go 翻译后台任务完成，生成 2 条中文字幕（截图 09/10） |
| 未验证 | — | 真机网络延迟/限流/余额不足；`/go/v1/usage` 对接；流式 SSE；其他模型在 App 内逐项实测 |

**安全与清理**：Key 仅通过环境变量 `OPENCODE_API_KEY`（临时 live 测试，测试文件已删除未提交）与模拟器应用内 Android Keystore 使用；验证后强制停止 App 并 `pm clear com.lumina.captions`，移除推送到模拟器的测试 WAV；仓库/文档/APK 中仅存在示例占位 `oc_sk_...` 与单测假 Key `oc_sk_test_secret`。**请在 OpenCode 控制台轮换在对话中公开过的 Key。**

---

## 13. 本地离线 ASR（v1.2.0 实现：sherpa-onnx 2.0.4）

- **运行时**：官方 `sherpa-onnx-2.0.4.aar`（Apache-2.0）裁剪保留 `arm64-v8a` 与 `x86_64` 的 `libonnxruntime.so` / `libsherpa-onnx-{c-api,cxx-api,jni}.so`（AAR 压缩后 29.5 MB），通过 `implementation(files("libs/sherpa-onnx-2.0.4-arm64-x86_64.aar"))` 引入；`OfflineRecognizer` 必须调用不带 AssetManager 的构造（`assetManager = null`）才会走 `newFromFile` 校验文件系统路径，传 `assets` 会被当作资源名导致 `tokens ... does not exist`。
- **模型目录**（`LocalAsrModels`，`https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/...`）：
  | id | 名称 | 引擎 | 语言 | 下载 | 解压占用 | SHA-256 | 许可 |
  |---|---|---|---|---|---|---|---|
  | `sense_voice_small_int8` | SenseVoiceSmall int8 (2024-07-17) | SENSE_VOICE | zh/en/ja/ko/yue | 163 MB | ~228.5 MB | `7d1efa2138a65b0b488df37f8b89e3d91a60676e416f515b952358d83dfd347e` | FunASR Model License 1.1（自定义） |
  | `whisper_tiny_int8` | Whisper Tiny int8 | WHISPER | ~99 语言 | 116 MB | ~98.8 MB | `c46116994e539aa165266d96b325252728429c12535eb9d8b6a2b10f129e66b1` | MIT |
  | `whisper_base_int8` | Whisper Base int8 | WHISPER | ~99 语言 | 207 MB | ~153.2 MB | `911b2083efd7c0dca2ac3b358b75222660dc09fb716d64fbfc417ba6c99ff3de` | MIT |
- **下载/安装**：`LocalModelManager` 用 OkHttp 带 45 分钟 callTimeout 流式下载到 `cacheDir/local_asr_downloads`，同步计算 SHA-256；`commons-compress` 解 `.tar.bz2`，只按 `requiredFiles` 白名单提取（丢弃测试 wav、fp32 权重、脚本），完成后重命名至 `files/local_asr_models/<id>/` 并清理归档；状态：`NOT_INSTALLED / DOWNLOADING / EXTRACTING / INSTALLED / FAILED`。
- **推理适配器**：`local_sherpa`（`LocalSherpaAsrProvider`，无 API Key、无网络、无费用）。SenseVoice 语言传 `auto→""`、`zh/zh-TW→zh`、`en/ja/ko/yue` 原样；Whisper 使用 `Languages.whisperCode`（auto 为空）；单请求整段解码输出 1 个 `0..durationMs` 的 `AsrSegment`；`result.lang` 的 `<|en|>` 会被归一化。`AsrProvider.testConnection` 校验模型文件并加载 `OfflineRecognizer`。
- **Claude `max_tokens` 扩展**：Anthropic 模板新增 `maxTokens=8192`；编辑器高级设置可改 256–16384；`AnthropicTranslator` 在 `stop_reason=max_tokens` 时递归二分批次/单句翻倍重试，详见 `docs/architecture.md` 第 10 节。

---

## 14. OpenCode Go 思考模式与延迟优化（v1.3.0）

- **模型元数据（2026-12-23 `/models`，41 个模型）**：`GET /inference/go/openai/v1/models` 返回每个模型的 `capabilities.reasoning`：
  - `deepseek-v4.1-flash`：`supported=true, effort=["low","high","max"]`，`temperature=true`；
  - `deepseek-v4.1-flash-fast`：`supported=true, toggle=true, effort=["low","high","max"]`；
  - `claude-haiku-5-5`：`supported=true, toggle=true, effort=["low","medium","high","xhigh","max"]`，`temperature=false`（实测默认不产生 reasoning tokens）；
  - `glm-5.3-flash`、`minimax-m3.1-flash`、`qwen3.8-flash`、`mimo-v2.6-flash` 等亦声明 reasoning 能力。
- **请求参数**：OpenCode Go 的 OpenAI 兼容端点接受 `thinking: {"type":"disabled"}` 关闭思考（实测 `deepseek-v4.1-flash` 与 `deepseek-v4.1-flash-fast` 均生效，`usage.completion_tokens_details.reasoning_tokens=0`）；`reasoning_effort: "none"` 对 `deepseek-v4.1-flash-fast` 同样有效；`enable_thinking: false` 被忽略（仍产生 reasoning tokens）。`claude-haiku-5-5` 收到 `thinking` 字段返回 HTTP 400（`thinking: cannot be represented by anthropic-messages; use scoped provider_options...`），因此不能对所有模型无条件发送。
- **默认值**：应用此前（v1.1/v1.2）未传任何思考控制参数，DeepSeek 默认开启思考（8 句批次直连探针：4.83–10.18 秒，reasoning 143–242 tokens）。v1.3.0 对 OpenCode Go 的 `deepseek*` 模型默认发送 `thinking: {"type":"disabled"}`，其它模型默认不发送；如网关拒绝，`OpenAiCompatibleTranslator` 的 400 回退链会自动去掉 `thinking` 重试（最多多一次 400 往返）。
- **延迟实测（8 句英译中，JSON 模式，`max_tokens=2048`）**：

| 模型/参数 | 耗时 | reasoning tokens | 备注 |
|---|---|---|---|
| `deepseek-v4.1-flash` 默认 | 4.83 / 10.18 s | 143 / 242 | 应用旧行为 |
| `deepseek-v4.1-flash` + thinking disabled | 3.08 / 4.22 s | 0 | 质量一致 |
| `deepseek-v4.1-flash-fast` 默认 | 1.63 / 1.61 s（冷启动 6.85 s） | 180 / 0 | 网关默认可能仍思考 |
| `deepseek-v4.1-flash-fast` + thinking disabled | 3.96 s（冷）/ 1.46 s | 0 | 推荐组合 |
| `claude-haiku-5-5` 默认 | 1.48–1.65 s | 0 | 默认不思考，不能发送 thinking 字段 |
| 生产适配器 live（fast / 非 fast，thinking disabled） | 6.86 s（冷）/ 2.57 s | 0 | 8 条有效，usage 417/160 |

- **编辑器**：OpenCode Go 与 OpenAI 兼容翻译新增「关闭思考模式（低延迟）」开关；`disableThinking` 保存在 `ProviderConfig.extra`（`"true"/"false"`）；对 OpenCode Go 的 DeepSeek 模型未显式设置时默认开启。新增模板「OpenCode Go · DeepSeek 极速」（`deepseek-v4.1-flash-fast`）。
- **未验证**：`glm/qwen/minimax/mimo` 等的 `thinking` 兼容性；Claude 的准确关闭写法（默认已 0 reasoning，应用不发送该字段）。
