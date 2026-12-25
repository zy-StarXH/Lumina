# 用户指南 & API 配置教程 — Lumina 字幕 v1.4.0

## 1. 安装

- 交付 APK：`dist/lumina-captions-v1.4.0.apk`（约 46.5 MB，Android 8.0+，目标 Android 16 / ColorOS 16；极简黑白界面 + 本地离线 ASR 运行库；模型需按需下载）。
- 当前交付包使用本地调试证书签名，适合直接安装体验；如需上架或长期分发，请用你自己的 release keystore 重新签名构建。
- 安装时系统可能提示“未知来源应用”，按提示允许即可（不同 ColorOS 版本路径略有差异）。

---

## 2. 首次启动与权限（ColorOS 16 重点）

App 内「权限与兼容性引导」会逐项展示状态与操作按钮：

| 权限 | 为什么需要 | 如何授权 |
|---|---|---|
| **录音**（RECORD_AUDIO） | Android 10+ 规定 AudioPlaybackCapture 采集内部音频同样需要录音权限；麦克风模式也使用它 | 权限引导页点「授权录音」→ 允许 |
| **悬浮窗**（显示在其他应用上层） | 在其他视频 App 上方显示字幕胶囊 | 权限引导页点「打开悬浮窗设置」→ 允许 Lumina 显示在其他应用上层 |
| **通知**（POST_NOTIFICATIONS，Android 13+） | 显示实时字幕运行状态、暂停/结束按钮、视频任务进度与完成提醒 | 权限引导页点「授权通知」 |
| **电池优化 / 后台运行**（无运行时弹窗） | 防止锁屏或切后台后被系统冻结，导致实时字幕中断/视频任务暂停 | 权限引导页提供「电池优化设置」「应用详情」按钮 |

### ColorOS 建议步骤（菜单名称随版本略有差异，请以真机为准）

1. **允许后台运行**：系统设置 → 电池 → 更多设置 → 应用耗电管理（或 应用详情 → 耗电管理）→ 找到 Lumina → 允许后台运行；关闭「睡眠待机优化」。
2. **允许自启动**：系统设置 → 应用 → 自启动 → 打开 Lumina（部分版本位于 手机管家 → 权限隐私）。
3. **锁定最近任务**：打开多任务界面，在 Lumina 卡片上点击菜单/下拉选择「锁定」，避免一键清理时被关闭。
4. **应用速冻/极致省电**：如开启，请将 Lumina 加入白名单，否则长时间后台任务可能被暂停。
5. **悬浮窗**：若系统设置中未找到，可在 App 权限引导页直接跳转。

> 说明：ColorOS 15/16 的自启动/后台运行菜单路径没有 OPPO 官方统一文档，以上为通用经验，**必须在真机上确认**。App 不做任何绕过系统限制的尝试。

### 内部音频采集（MediaProjection）如何授权

- 每次点击「开始实时字幕」时弹出系统「录制或投射」确认框；**每次会话都需重新授权**，授权结果不可复用。
- 请选择「共享整个屏幕 / Share entire screen」→ 点击「共享 / Share screen」。Lumina 请求的是整屏配置（Android 14+ `createConfigForDefaultDisplay`），以便混合所有允许采集的 App 音频；**它不创建虚拟画面、不读取屏幕内容**。
- 若点击「取消」或系统停止共享（如锁屏、状态栏停止按钮），实时字幕立即结束并提示。

---

## 3. 离线演示模式 vs 真实 AI 服务

- 首次安装默认启用两条**离线演示模式**服务（ASR + 翻译）：使用内置日中/英中示例词库，**不发起任何网络请求、零费用**，用于无 Key 体验完整流程。界面在首页、实时页、视频页、服务卡均明确标注“演示模式/离线演示”。
- 接入真实 AI：打开「AI 服务」→ 顶部分段控件选择「语音识别」或「翻译」→ 在「当前…服务」下拉栏直接选择已有配置（或点「添加」）→ 在详情卡点「编辑」或「启用」→ 填入 API Key →「测试连接」→「保存并启用」。v1.1.0 起配置页不再需要长距离滚动，ASR 与翻译彼此独立。
- 演示模式不产生费用，也不受「每月消费上限」限制。

---

## 4. AI 服务配置教程

入口：首页右上角 ✨ 或 「AI 服务 → 管理」。页面顶部为「语音识别 / 翻译」分段控件，下方为「当前…服务」下拉栏 + 选中配置详情卡（接口地址、模型、密钥状态、启用/测试/编辑/删除）；点击「添加」创建新配置，点击下拉栏快速切换任一配置。

### 4.0 本地离线识别（无需 API Key，v1.2.0 推荐先体验）

1. 进入「AI 服务」→ 顶部保持「语音识别」分段 → 向下找到「本地语音识别模型」卡片。
2. 选择一个模型 →「下载并安装」（保持网络与 App 在前台/后台运行，下载完成后会自动校验 SHA-256 并解压；进度条显示百分比与已下载 MB）：
   - **SenseVoiceSmall（多语种 int8）**（推荐）：中/英/日/韩/粤，下载约 163 MB，占用约 228.5 MB；日语/中文精度高。
   - **Whisper Tiny（多语种 int8）**：约 99 种语言，下载约 116 MB，占用约 98.8 MB；体积较小，实测英文准确度较好。
   - **Whisper Base（多语种 int8）**：约 99 种语言，下载约 207 MB，占用约 153.2 MB；更慢、占用更大，本版未实测。
3. 安装完成后点「使用此模型」→ 该模型立即成为当前本地识别服务；AI 服务详情卡显示「本地 · 使用中」，本机离线推理、不发起网络请求、无需 API Key，也不计费用/不受月消费上限影响。
4. 之后实时字幕/视频字幕的识别会使用本地模型；字幕翻译仍可使用离线演示或 OpenCode Go / DeepSeek 等云端翻译。
5. 管理：已安装未使用的模型可点「删除」释放空间；正在使用的模型需先切换到其他识别服务后才能删除。模型权重不在 APK 内；SenseVoice 适用 FunASR Model License 1.1（商用分发前请确认），Whisper 适用 MIT，sherpa-onnx 为 Apache-2.0。

### 4.1 通用步骤（以 DeepSeek ASR + OpenCode Go / DeepSeek 翻译为例，均已真实 API 实测）

> DeepSeek 的语音识别不是 OpenAI 风格的 `/audio/transcriptions`，而是独立接口 **`POST https://api.deepseek.com/v1/tools/asr`**。Lumina 已内置 `deepseek_asr` 适配器与「DeepSeek ASR」模板，并用真实 Key 完成英文语音识别 + 翻译端到端验证。OpenCode Go 翻译原生适配器与模板于 v1.1.0 新增（详见 4.6）。

1. 进入「AI 服务」，保持顶部「语音识别」分段 → 打开「当前语音识别服务」下拉栏选择 **DeepSeek ASR** → 在详情卡点「编辑」。
2. 在编辑对话框中：
   - **配置名称**：自定义（如“DeepSeek ASR”）。
   - **适配器协议**：`DeepSeek 语音识别 (/v1/tools/asr)`。
   - **Base URL**：`https://api.deepseek.com`（保持默认；填 `.../v1` 或完整 `/v1/tools/asr` 也可，会自动规范化）。
   - **模型 ID**：`deepseek-asr`（占位；该接口无 model 参数，**不会发送**；因此不显示「获取模型列表」）。
   - **API Key**：粘贴 DeepSeek 控制台生成的 Key，右侧眼睛可临时显示。
   - 点「测试连接」→ 适配器发送 0.2 秒静音 WAV 验证 Key 与 ASR 路由，成功提示“连接成功（已通过 0.2 秒静音样本验证 DeepSeek ASR 鉴权与接口）”。
   - 点「保存并启用」→ 卡片变为“使用中”，首页“识别”一行更新。
3. 切换到顶部「翻译」分段，在下拉栏选择 **DeepSeek** 或 **OpenCode Go** → 点「编辑」：
   - **DeepSeek**：Base URL `https://api.deepseek.com`，模型 `deepseek-flash`（或 `deepseek-v4-pro` 等）；JSON 模式保持开启；粘贴同一 DeepSeek API Key →「测试连接」→「保存并启用」。
   - **OpenCode Go**：Base URL 保持 `https://opencode.ai/inference/go/openai/v1`，模型默认 `claude-haiku-5-5`；填入 `oc_sk_…` Key →「测试连接」（应提示可用模型 40 个）→「保存并启用」。
4. 回到首页确认识别/翻译名称已更新且不再显示“演示模式”；开始实时或视频任务前可先在详情卡点「编辑」→ 高级设置 → 备用服务，为两者分别设置**备用服务**。如识别使用其他服务（例如 Groq Whisper：Base URL `https://api.groq.com/openai/v1`，模型 `whisper-large-v3-turbo`），翻译仍可独立使用 OpenCode Go / DeepSeek。

### 4.2 预设 ASR 模板

| 模板 | 适配器 | Base URL | 默认模型 | 备注 |
|---|---|---|---|---|
| Groq Whisper | OpenAI 兼容 | `https://api.groq.com/openai/v1` | `whisper-large-v3-turbo` | 低延迟、高性价比；prompt 截断 600 字符 |
| OpenAI Whisper | OpenAI 兼容 | `https://api.openai.com/v1` | `whisper-1` | 支持 `verbose_json` 时间戳；官方已标为 legacy（公告停用 2027-02-26） |
| OpenAI gpt-transcribe | OpenAI 兼容 | `https://api.openai.com/v1` | `gpt-transcribe` | 模板已设 `responseFormat=json`，无时间戳，按分片对齐 |
| **DeepSeek ASR** | DeepSeek `/v1/tools/asr` | `https://api.deepseek.com` | `deepseek-asr`（不发送） | **已实测**；multipart 仅发送 `file`；自动检测语言但不返回语言标签；≤120 秒且 ≤8 MiB；16-bit PCM WAV / Ogg Opus；无时间戳，字幕按分片对齐；429 为并发过多（上限 50） |
| 硅基流动 SiliconFlow | OpenAI 兼容（最小字段） | `https://api.siliconflow.cn/v1` | `FunAudioLLM/SenseVoiceSmall` | 仅发送 `file + model`；仅返回整段文本，无时间戳 |
| Deepgram | Deepgram | `https://api.deepgram.com` | `nova-3` | `utterances` 语句级时间戳；自动语言用 `language=multi` |
| Google Cloud Speech | Google v1 | `https://speech.googleapis.com` | `latest_long` | `x-goog-api-key` 请求头；**不支持自动检测源语言**，必须指定；单段 ≤60 s；API Key 需在 GCP 启用 Speech-to-Text 并允许该 Key |
| Azure AI Speech | Azure Fast Transcription | 模板占位 `https://YOUR-RESOURCE.cognitiveservices.azure.com` | `fast-transcription`（不发送） | **把 YOUR-RESOURCE 替换为你的 Azure 资源名**；`api-version=2025-10-15` 可改；自动语言传空 locales |
| 阿里云百炼 Qwen-ASR | 阿里云 Qwen | `https://dashscope.aliyuncs.com/compatible-mode/v1` | `qwen3-asr-flash` | OpenAI 兼容 chat + `input_audio` data URI；仅返回文本、无时间戳；单段 ≤10 MB/5 min；新账号也可改为工作空间域名 |
| 自定义语音识别 | OpenAI 兼容 | 自填 | 自填 | 任意兼容 `/audio/transcriptions` 服务；可调高级设置里的响应格式/最小字段 |

### 4.3 预设翻译模板

| 模板 | 适配器 | Base URL | 默认模型 | JSON 模式/备注 |
|---|---|---|---|---|
| **OpenCode Go** | OpenCode Go 网关 | `https://opencode.ai/inference/go/openai/v1` | `claude-haiku-5-5` | **v1.1.0 新增并实测**；自动附加 `User-Agent: Lumina-Captions/1.1` 与 `x-opencode-session`；`jsonMode=true` + 400 回退；也可选列表中的 `gpt-6-luna`、`glm-5.3-flash` 等 40 个模型；Base URL 填 `.../inference/go` 会自动补全 |
| DeepSeek | OpenAI 兼容 | `https://api.deepseek.com` | `deepseek-flash` | `jsonMode=true`；`max_tokens`；也支持 `deepseek-v4-pro` 等 |
| OpenAI | OpenAI 兼容 | `https://api.openai.com/v1` | `gpt-6-luna` | `jsonMode=true`；`max_completion_tokens`；可替换为账号可用模型 |
| Google Gemini | Gemini 原生 | `https://generativelanguage.googleapis.com` | `gemini-3.5-flash-lite` | 原生 `generateContent` + `responseJsonSchema`；`systemInstruction` |
| Anthropic Claude | Anthropic 原生 | `https://api.anthropic.com` | `claude-haiku-5-5` | `output_config` JSON Schema；版本头默认 `2026-10-21`；400 去结构化、401 回退 Bearer |
| 通义千问 Qwen | OpenAI 兼容 | `https://dashscope.aliyuncs.com/compatible-mode/v1` | `qwen-plus` | `jsonMode=true` |
| 智谱 GLM | OpenAI 兼容 | `https://open.bigmodel.cn/api/paas/v4` | `glm-5.3-flash` | `jsonMode=true`（GLM-5.3 系列及以上支持）；思考模式可能始终开启、耗时更长 |
| MiniMax | OpenAI 兼容 | `https://api.minimax.cn/v1` | `MiniMax-M4-Highspeed` | 不发送 `response_format`；使用 `max_completion_tokens` |
| OpenRouter | OpenAI 兼容 | `https://openrouter.ai/api/v1` | `google/gemini-3.5-flash-lite` | 模型 ID 以模型列表为准；JSON 支持取决于上游模型 |
| 硅基流动 SiliconFlow | OpenAI 兼容 | `https://api.siliconflow.cn/v1` | `deepseek-ai/DeepSeek-V4-Flash` | `jsonMode=true` |
| 自定义翻译 | OpenAI 兼容 | 自填 | 自填 | 任意兼容 `/chat/completions` 服务 |

> **重要**：以上模型名/端点为 2026-12-21/22 官方文档核对结果，服务商迭代很快。所有字段均可编辑；若测试或调用报 404/模型不存在，请先在服务商控制台确认模型 ID，再用编辑对话框里的「获取模型列表」选择可用模型。详见 `docs/api_providers.md`。

### 4.3.1 OpenCode Go 快速配置（v1.1.0）

1. 「AI 服务」→ 顶部分段选「翻译」→ 下拉栏选「OpenCode Go」→ 详情卡点「编辑」（或点「添加」→ 模板选「OpenCode Go」）。
2. 保持适配器协议 `OpenCode Go 网关`、Base URL `https://opencode.ai/inference/go/openai/v1`、模型 `claude-haiku-5-5`。
3. 粘贴 OpenCode Go Key（`oc_sk_…`）→「测试连接」确认返回 40 个模型 →「保存并启用」。
4. **低延迟设置（v1.3.0）**：编辑页保留「关闭思考模式（低延迟）」开关——对 DeepSeek 模型默认开启，请求会附带 `thinking: {"type":"disabled"}`，推理 token 从 143–242 降到 0（8 句批次实测默认 4.8–10.2 s → 1.5–4.3 s）；Claude 等不接受该字段的模型会自动在 400 时去掉重试。若手动关闭该开关，DeepSeek 会恢复默认思考（更慢）。也可在「从模板开始」选择「OpenCode Go · DeepSeek 极速」（`deepseek-v4.1-flash-fast` + 关闭思考），或把模型改为 `deepseek-v4.1-flash-fast`；`claude-haiku-5-5` 默认不思考，约 1.5 s。
5. 高级设置中可改模型（例如 `gpt-6-luna`、`glm-5.3-flash`、`deepseek-v4.1-flash-fast`）、JSON 模式、`max_tokens`/`max_completion_tokens`、自定义请求头（可覆盖默认 `User-Agent` / `x-opencode-session`）。若服务拒绝 `response_format` / `thinking`，适配器会自动回退。

### 4.4 高级设置说明

| 字段 | 作用 | 建议 |
|---|---|---|
| 超时（秒） | 单次 HTTP 请求总超时（10–600） | 语音识别 90–120；翻译 60–90 |
| 最大并发 | 视频分片并行 ASR 数（1–16） | Groq/Deepgram 可 3；OpenAI/Google/Azure 2；翻译批次目前串行，并发字段预留 |
| 重试次数 | 可重试错误（429 限流/5xx/超时/网络/解析失败）的最大重试次数（0–5） | 推荐 2 |
| 音频分段长度（ASR） | 视频/单句重新识别分段秒数（10–60，**当前流水线使用「设置 → 视频音频分段长度」全局值**；此字段保留给后续按 Provider 覆盖） | 默认 25 s；Google ≤60 s 同步限制内；阿里 ≤5 min；DeepSeek ≤120 s |
| response_format / timestamp_granularities / minimalFields | 控制 OpenAI 兼容 ASR 的返回格式与请求字段 | 默认 verbose_json+时间戳；SiliconFlow 模板为 json + 仅 file+model；若服务 400 会自动降级 |
| api-version（Azure） | Fast Transcription API 版本 | 默认 `2025-10-15` |
| JSON 模式 / maxTokens / tokens 参数名 | 控制 OpenAI 兼容翻译的结构化输出与上限 | 默认开启 JSON + 2048 tokens + `max_tokens`；OpenAI 模板用 `max_completion_tokens`；若服务拒绝会自动逐级降级 |
| anthropic-version | Anthropic API 版本头 | 默认 `2026-10-21`；如账号/模型要求旧版可改为 `2023-06-01` 实测 |
| 备用服务 | 主服务重试仍失败后自动切换的同类型服务 | 推荐为识别、翻译各设置一个不同服务商/模型 |
| 识别提示词 / 附加翻译指令 | 识别：专有名词提示；翻译：附加风格/术语指令 | 与「设置 → 翻译附加指令 + 术语表」叠加 |
| 自定义请求头 | 额外 HTTP 头（每行 `Header: value`） | 禁止覆盖鉴权头；可用于 OpenRouter 的 `HTTP-Referer`/`X-Title` 等 |
| 费用单价 | ASR：美元/分钟；翻译：美元/百万输入/输出 tokens | 仅用于本地估算与消费上限；**以服务商账单为准**；模板默认 0（不计价） |

### 4.5 测试连接与模型列表

- **测试连接**：OpenCode Go 与 OpenAI 兼容服务调用 `GET {baseUrl}/models`（OpenCode Go 要求 Base URL 已规范化，默认 `/inference/go/openai/v1/models`）；Gemini 调用 `/v1beta/models`；Anthropic 调用 `/v1/models`；Deepgram 调用 `/v1/projects`；Azure 与 DeepSeek ASR 发送 0.2 s 静音样本到各自 ASR 接口；阿里云调用 `/models`。缺少 Key 时会直接提示。
- **获取模型列表**（编辑对话框）：需先填 Base URL 与 API Key；返回列表可点选填充模型 ID；若服务未提供 `/models` 会显示错误，请手动填写模型 ID。
- **常见提示**：
  - `API Key 无效或已过期 (401)` → 检查 Key 是否复制完整、是否选错区域（如百炼/硅基流动国际站）。
  - `账户余额不足或需要付费 (402)` / `配额或余额已耗尽 (429)` → 充值或更换 Key/服务商；不会自动重试。
  - `请求过于频繁，已触发限流 (429)` → 网关按 Retry-After/指数退避重试，可降低最大并发或配置备用服务。
  - `接口地址或模型不存在 (404)` → 检查 Base URL 是否多了 `/chat/completions`、模型 ID 是否拼错。
  - `请求参数被拒绝 (400)` → 阅读括号内服务端原因；适配器会对常见字段差异自动降级一次。
  - 连接超时/网络失败 → 检查网络、代理或 Base URL 是否可访问（必须 HTTPS）。

---

## 5. 实时字幕使用

1. 进入「实时」页；确认源语言（或自动检测）、目标语言；选择音频来源（内部音频 / 麦克风）；确认识别与翻译服务（点击服务摘要可切换）。
2. 如需调整悬浮窗：展开「悬浮窗样式」设置主题、宽度、不透明度、原文/译文字号、最大行数、锁定、点击穿透、最小化为悬浮球。也可以先点「开始」再实时调整（除音频来源与语言外，样式即时生效）。
3. 点「开始实时字幕」：
   - 首次会请求录音权限 → 允许；
   - 内部音频模式会弹出系统共享确认 → 选择「共享整个屏幕」→ 共享；
   - 状态变为「LIVE 识别中」，悬浮窗出现（若已授权悬浮窗权限；否则页面顶部提示去开启）。
4. 按 Home 切到 YouTube/Bilibili/浏览器/本地播放器播放视频；悬浮窗会跟随显示双语字幕（原文小字 + 译文大字）。
5. 悬浮窗控制：
   - **双/原/译**：切换双语 / 只看原文 / 只看译文；
   - **⏸/▶**：暂停/恢复识别（与 App 同步）；
   - **🔒**：锁定位置（禁止拖动/缩放，控制按钮仍可用）；
   - **⌄**：最小化为 58 dp 悬浮球（球内波形随声音律动；点击小球恢复胶囊）；
   - 拖动空白区域移动；拖动右下角斜线手柄调整宽度。
6. 返回 App 点「暂停字幕」或「结束字幕」。结束会立即释放 AudioRecord/MediaProjection、移除悬浮窗与通知。
7. **点击穿透**：开启后悬浮窗不拦截触摸（适合遮挡原字幕区域），但穿透时无法再点悬浮窗按钮；需回到「实时」页或「设置」关闭。

### 实时字幕常见问题

| 现象 | 原因与处理 |
|---|---|
| 播放中约 8.5 s 后提示“已采集约 8 秒静音” | 当前 App 禁止内部音频采集（`allowAudioPlaybackCapture=false`）、DRM 保护、视频暂停/静音、系统限制（通话/通知音不采集）或模拟器无音频。结束本次 → 实时页把「音频来源」切换为「麦克风」→ 将手机靠近扬声器重新开始。 |
| 点开始后没有弹出「共享屏幕」 | 可能未授予录音权限或系统已取消；确认权限引导页录音为“已授权”；部分系统限制后台/非前台启动，请在 App 可见时点击开始。 |
| 悬浮窗没有出现，但 App 内预览有字幕 | 未授予悬浮窗权限；到权限引导页开启后重新开始会话。 |
| 状态显示“系统已停止屏幕/音频捕获” | 你点击了状态栏停止共享/锁屏，或系统回收了投射；重新点击开始并再次授权即可。 |
| 字幕延迟较高 | 受网络与所用模型影响；可改用更低延迟的 ASR/翻译（如 Groq Whisper + gpt-6-luna/deepseek-flash）、降低分段等待或检查网络。实际延迟以页面显示的“延迟 x.x s”为准。 |
| 翻译失败但原文仍出现 | 翻译服务报错（限流/超时/余额/配置）；查看横幅提示，原文会保留，检查 AI 服务或备用配置。 |
| 切到其他 App 后字幕停止 | ColorOS 后台限制：按第 2 节设置允许后台运行/自启动/锁定最近任务/关闭睡眠待机优化。 |

---

## 6. 视频字幕使用

1. 进入「视频」页 → 点导入卡片或「选择视频」→ 系统文件选择器选择视频/音频文件（也支持从相册/文件管理器「分享」到 Lumina）。
2. 预览卡确认文件信息、缩略图、源/目标语言与服务；点「开始生成字幕」。任务立即进入后台队列，可离开页面或切换 App。
3. 任务卡状态：`排队中 → 处理中（提取音频 / 语音识别 / 上下文翻译 / 整理时间轴，带进度条与已识别分片数）→ 已完成`；失败显示原因并可「重试/断点续跑」。
   - **暂停**：保留已提取音频与识别检查点；点「继续」从中断处恢复。
   - **取消**：删除临时音频与已生成字幕并标记已取消；可「重新开始」。
   - **App 重启/进程被杀**：启动时自动恢复排队/处理中的任务（保留检查点）。
   - **完成**：自动删除提取的 WAV 临时音频；字幕与缩略图保留。
4. 点已完成任务的「编辑与导出」或卡片进入编辑器：
   - 顶部播放器：播放/暂停/拖动进度；画面下方叠加当前句译文（小字原文），播放时自动跟随高亮当前句并滚动列表（展开编辑时暂停自动滚动）。
   - 搜索框：按原文或译文过滤。
   - 点击字幕卡：定位视频到该句起点并展开编辑区；点右侧 ▶ 从该句开始播放。
   - 编辑区：修改开始/结束时间（`HH:MM:SS,mmm`）、原文、译文 →「保存修改」（结束必须晚于开始，原文不能为空）；「重新翻译」结合前 3 句上下文重译本句；「重新识别」从原视频截取该句前后约 0.15 s 音频重新 ASR 并自动重译（耗时数秒，取决于视频长度与设备）。
   - 点「导出」或右上角下载图标 → 选择格式与内容 → 预览文件名（`{视频名}.{目标语言}.{扩展名}`）与将导出条数（译文为空时提示将被跳过）→「选择保存位置」在系统文件选择器指定目录保存。
5. 导出格式：
   - **SRT**：通用字幕；双语时原文一行、译文一行。
   - **ASS**：带样式头（Noto Sans CJK SC / 白字 / 黑描边）；双语用 `\N` 换行。
   - **WebVTT**：`WEBVTT` 头 + 点号毫秒。
   - **TXT**：`[HH:MM:SS]` 时间戳 + 文本（双语用 ` / ` 连接行）。
   - **JSON**：`lumina-subtitles` v1 结构：`contentMode`、`exportedAt`、`cueCount`、`cues[]`（`startMs/endMs/text`；双语另含 `source`/`translation`）。
6. 视频常见问题：
   - **“该文件不包含音频轨道”/“未能解码出有效音频”**：文件无音轨或设备系统解码器不支持该编码（部分 MKV 的 AC-3/E-AC-3 或 MOV 编码）；可先用系统相册/其他工具转成 H.264/AAC MP4 再导入。
   - **任务失败**：查看卡片红色错误信息（如 401 Key 无效、429 限流、余额不足、网络超时）；修复服务配置后点「断点续跑」。
   - **重新识别后译文变成“（演示译文）…”**：演示翻译词库只覆盖内置单句，重新识别合并出更长句子时只能返回占位译文；真实翻译服务不会出现该占位。
   - **播放器无法加载视频**：URI 读取权限可能失效（文件被移动/删除或提供方撤销）；字幕编辑与导出仍可使用，重新导入可恢复预览。

---

## 7. 设置说明

- **外观与动效**：主题（深色/浅色/跟随系统）；性能模式（流畅/均衡/低功耗）；减少动画；高刷新率（请求屏幕最高刷新率，省电或系统省电时自动 60 Hz）；触感反馈。
- **字幕与翻译**：默认源/目标语言；默认显示模式；视频音频分段长度（15/20/25/30/40 s）；**术语表**（每行 `原文=译文`，支持 `=`、`:`、`：`、`→` 分隔；用于实时与视频翻译提示词）；**附加翻译指令**（叠加在所有翻译服务的内置提示词后）。
- **实时字幕与悬浮窗**：默认音频来源；完整悬浮窗样式（主题、宽度、透明度、字号、行数、锁定、点击穿透、最小化为悬浮球）。
- **用量与费用**：本月/累计估算、API 调用次数、识别音频秒数、翻译 tokens；每月消费上限开关与金额（启用后达到上限将阻止真实 AI 请求并提示，演示模式不受限）；最近 6 条记录；清除用量记录。费用单价请在 AI 服务编辑 → 高级设置中填写（默认 0 不计价）。
- **数据与隐私**：权限引导、清理临时文件、清除全部 API Key（销毁 Keystore 密钥并将激活的真实服务切回演示模式）、重置所有设置（不删除任务/字幕/服务配置/密钥）。
- **关于**：版本与组件信息。

---

## 8. 隐私与数据处理

- **不上传完整视频**：视频/音频解码在本机完成，仅将识别所需的 16 kHz 单声道音频分片发送给你启用的 ASR 服务，将字幕文本发送给你启用的翻译服务。
- **实时音频不保存**：每次识别请求结束即删除临时 WAV；实时字幕历史仅保存在本次会话内存（最多 40 条），结束即清空。
- **API Key**：Android Keystore 不可导出 AES-256-GCM 密钥加密，密文存于应用私有存储；不写入数据库、日志或系统备份；清除全部 Key 会销毁 Keystore 密钥与全部密文。
- **日志/错误**：不启用请求日志拦截器；错误信息在 UI 展示前移除疑似 Key/Token 片段。
- **网络**：真实 AI 服务 Base URL 强制 HTTPS，系统禁止明文流量。
- **权限**：仅在用户点击开始实时字幕后采集；无后台静默录音；通知栏持续显示运行状态与结束入口。
- **调试包说明**：`debug` 构建包含一个仅用于自动化/模拟器验证的 `DebugInjectReceiver`（可接收 adb 广播向运行中的实时管线注入合成音频分片），**release APK 不包含该组件**（已通过 manifest 校验）。

---

## 9. 故障排查速查

| 现象/错误 | 处理 |
|---|---|
| `尚未配置 X 的 API Key` | AI 服务 → 编辑 X → 输入 Key → 保存并启用（或先只保存 Key 再启用） |
| 401 / `API Key 无效或已过期` | 核对 Key、区域与是否过期；重新粘贴并测试连接 |
| 402 / 429 配额 / 余额不足 | 服务商控制台充值或更换服务商/Key；429 限流可稍后重试或降低并发 |
| 404 / `接口地址或模型不存在` | 检查 Base URL 不要包含 `/chat/completions` 或 `/audio/transcriptions`；确认模型 ID |
| 400 / 请求参数被拒绝 | 阅读错误详情；尝试打开/关闭 JSON 模式、最小字段、改用正确 tokens 参数；查看 `docs/api_providers.md` |
| 翻译 JSON 解析失败 | 多数模型会自动重试一次；若持续失败，关闭/开启 JSON 模式或更换模型（GLM-5.3+、DeepSeek、OpenAI、Gemini、Claude 支持较好） |
| 翻译延迟高（OpenCode Go + DeepSeek） | v1.3.0 默认已对 DeepSeek 关闭思考（`thinking: disabled`）；确认编辑页「关闭思考模式（低延迟）」为开启。仍慢可在 OpenCode Go 模型中使用 `deepseek-v4.1-flash-fast` 或 `claude-haiku-5-5`；实时字幕最终原文会先显示，译文随后补上 |
| Claude 翻译报「响应被 max_tokens 截断」 | v1.2.0 已修复：默认 max_tokens 提高为 8192，且遇到截断会自动二分字幕批次并重试（单句上限自动翻倍至 16384）；在任务列表对原失败任务点「重试/断点续跑」即可只重试未翻译字幕。仍失败时在 AI 服务 → Claude 编辑 → 高级设置提高「最大输出 tokens」（最高 16384） |
| 本地模型报 `tokens ... does not exist` / 加载失败 | v1.2.0 使用不带 AssetManager 的 `OfflineRecognizer` 从文件系统加载；若真机仍报错，先删除模型重新下载，确认应用私有目录可写且存储空间足够 |
| 本地模型下载失败 / 一直 0% | 需要可访问 GitHub Releases 的网络；稍后点「重试下载」；检查存储空间（SenseVoice 解压约 239 MB） |
| DeepSeek ASR 返回 400 / 413 | 仅支持 16-bit PCM WAV / Ogg Opus，单文件 ≤8 MiB、≤120 秒；Lumina 输出 16 kHz 单声道 PCM16 分片，默认 25 s 满足限制；若自定义分段请不超过 120 s |
| DeepSeek ASR 返回 429 | 同时进行的请求超过账号上限（50 个）：降低最大并发或稍后重试；Lumina 会按 `Retry-After`/退避重试，主服务失败时切换备用服务 |
| 视频任务卡在“处理中”很久 | 长视频提取较慢（尤其模拟器）；查看通知进度；若长时间无变化可取消后重试；确认未受 ColorOS 后台限制 |
| 导出提示“当前内容模式下没有可导出的字幕” | 选择“仅译文”但所有译文为空/失败：先重新翻译，或选择“双语/仅原文” |
| 实时无字幕但状态为 LIVE | 看是否出现静音警告；当前 App 可能禁止采集或处于 DRM/静音；改用麦克风模式 |
| 悬浮窗无法拖动/点击无反应 | 检查是否开启「锁定位置」或「点击穿透」；在实时页或设置中关闭后再试 |
| 切换深/浅色后个别文字对比度异常 | 请反馈具体页面；当前所有主要页面均已适配并与 `20_settings_light.png` 核对 |

---

## 10. 已知问题与后续计划

**已知问题**
1. 未在 ColorOS 16 真机验证内部音频采集、后台保活与延迟；模拟器 `-no-audio` 下只能验证静音诊断。
2. 已用真实 Key 验证 **DeepSeek ASR（英文 12.8 s 语音）+ DeepSeek 翻译（`deepseek-flash`）** 与 **OpenCode Go 翻译（`claude-haiku-5-5`，40 个模型可选，含术语表）** 的适配器与 App 后台任务链路；v1.2.0 已在模拟器验证本地 SenseVoiceSmall / Whisper Tiny 下载安装与英文离线识别，但日语/中文真实语音、真机本地 RTF/功耗、实时音频直播链路、Claude 真实 Key 复测原失败视频、计费核对与其他服务商（Groq/OpenAI/Deepgram/Azure/Google/阿里云/Gemini/Claude/Qwen/GLM/MiniMax/OpenRouter/SiliconFlow）尚未实测。模型名与接口可能随服务商更新，请以模板/模型列表为准。
3. release 交付 APK 使用 debug keystore 签名；上架前请替换。
4. UI 文案主要硬编码中文，`values-en` 仅覆盖应用名；完整英文界面为后续项。
5. 实时识别采用分片 HTTP（非 WebSocket 流式）；延迟受服务商/网络影响，目标 1–3 s 需实测，不作保证。
6. MKV/MOV 等格式的音频解码依赖设备系统解码器；不支持时给出明确错误。
7. v1.0.0 构建时 `lintVitalRelease` 在本机耗时极长（约 12 小时）；v1.0.1 起已在 `app/build.gradle.kts` 将 `checkReleaseBuilds=false` 以使本地 release 构建约 1–2 分钟完成，lint 建议在 CI 单独执行。
8. v1.2.0 已集成 sherpa-onnx 2.0.4 + 3 个可下载离线模型（SenseVoiceSmall / Whisper Tiny / Whisper Base），在模拟器完成下载安装与 Whisper/SenseVoice 英文离线识别验证；真机 RTF/内存、日语真实语音与 Whisper Base 未测，实时识别仍是 VAD 分片离线解码而非真流式；Claude 截断修复仅通过 MockWebServer 单测，未用真实 Anthropic Key 复测。
9. 实时悬浮窗宽度缩放/锁定/点击穿透已实现，但尚未逐项在真机手势下验证；点击穿透时按系统要求整体透明度限制在 80%。
10. APK 因内置 arm64-v8a + x86_64 的 sherpa-onnx 原生运行库增至约 46 MB；模型权重不在包内、需另行下载（SenseVoice 约 163 MB，解压约 239 MB）。

**后续计划**
- 真机（OPPO Find X8 Ultra / ColorOS 16）完整验收与参数调优。
- 真实多 Provider 端到端验证（延迟、准确率、成本、限流降级）。
- 可选：实时 WebSocket 流式 ASR（OpenAI Realtime / Deepgram Live 等）、字幕烧录进视频、完整国际化、云端费用单价自动刷新、长视频性能优化与后台保活增强（合规前提下）。

---

## 6. 内置字幕播放器与时间轴偏移（v1.4.0）

### 6.1 进入播放器
- 首页「最近任务」点击已完成任务直接进入播放器；
- 视频页任务卡片：已完成任务点击卡片或「播放视频」；处理中/暂停/排队任务点「边生成边播」；「编辑与导出」仍进入字幕编辑；
- 编辑器顶栏的播放图标也可进入播放器。

### 6.2 播放操作
- 单击画面显示/隐藏控制栏（播放中约 3.5 秒自动隐藏，暂停时保持显示）；双击画面左半侧快退 10 秒、右半侧快进 10 秒；
- 顶部：返回、标题、倍速（0.5x–3.0x）、偏移（打开字幕时间轴偏移弹窗）、编辑（跳字幕编辑/导出）；
- 中央：快退 10 秒、播放/暂停、快进 10 秒；
- 底部：原文/译文/双语切换、进度条（点击或拖动跳转）、字号（小/标准/大/超大）、底色（黑底白字/无底色白字/白底黑字）、填满/适应、全屏；
- 全屏：隐藏系统状态栏与导航栏并保持亮屏，横屏视频自动转横屏；按返回键先退出全屏再退出播放器；
- 进度记忆：暂停或退出时自动保存播放位置，下次进入若进度在 3 秒以后会自动续播并提示；
- 未完成字幕的任务：「偏移」弹窗内提供「暂停播放时暂停字幕生成（节省额度）」开关（默认开启），暂停/退出播放即暂停后台识别翻译并保留断点，继续播放自动续跑；字幕已完成的任务播放时不发起任何模型请求。

### 6.3 字幕时间轴偏移与导出
- 播放器/编辑器「字幕时间轴偏移」弹窗：`-1s / -0.5s / -0.1s / +0.1s / +0.5s / +1s / 归零`，正数表示字幕延后显示、负数表示提前显示；偏移立即生效并保存到任务；
- 导出 SRT/ASS/VTT/TXT/JSON 时自动应用该偏移（导出弹窗提示当前偏移）；不同任务偏移互不影响。

### 6.4 源文件失效处理
- 若原视频被移动、删除或 SAF 权限失效，进入播放器会显示「视频文件无法访问或已被移动」；
- 点击「重新选择视频文件」选择原视频（或同一视频的新位置），会重新绑定当前任务并保留全部字幕与编辑，无需重新识别。

## 7. 实时字幕低延迟档位与自动暂停（v1.4.0）

### 7.1 识别延迟档位（实时页）
- **极速（默认）**：句尾静音约 0.38 秒即定稿、最长句约 5.5 秒、临时片段约 1.2 秒；识别与翻译并行、预译结果自动复用，最省等待；
- **均衡**：句尾静音约 0.50 秒、最长句 7 秒、临时片段 1.5 秒；
- **省额度**：句尾静音约 0.62 秒、最长句 9.5 秒、临时片段 2.0 秒，请求次数更少；
- 运行中切换档位即时生效（从下一段起使用新参数）。

### 7.2 外部暂停时自动停止请求（省额度）
- 开关默认开启：结合系统播放器活跃状态与采集音频能量，检测到外部视频暂停约 1.2–1.5 秒后自动停止识别与翻译请求、取消在途临时/预翻译请求并清空待处理队列；检测到恢复播放或持续声音约 0.2 秒后自动恢复识别；
- 状态显示：实时页状态变为「外部已暂停」，预览角标「外部已暂停」，悬浮窗显示「外部播放已暂停 / 恢复播放后自动继续字幕」；此时不会触发 8.5 秒 DRM/静音误报警告；
- 手动点「暂停字幕」或通知栏暂停时，会立即取消全部在途 ASR 与翻译请求并清空队列；
- 麦克风模式没有系统播放器状态信号，仅按持续静音触发自动暂停。

### 7.3 延迟指标说明
- 顶部延迟徽标优先显示「译文 x.xs」（语音结束→译文上屏），无译文时显示「原文 x.xs」（语音结束→原文上屏）；延迟基于采集时刻与 VAD 尾静音修正计算。

