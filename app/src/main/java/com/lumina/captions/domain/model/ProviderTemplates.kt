package com.lumina.captions.domain.model

/**
 * Ready-to-edit provider presets. Endpoints, API versions and model IDs reflect official docs
 * checked on 2026-12-21; every field is user-editable and defaults can change quickly.
 */
data class ProviderTemplate(
    val title: String,
    val subtitle: String,
    val kind: AiKind,
    val adapter: String,
    val baseUrl: String,
    val model: String,
    val extra: Map<String, String> = emptyMap(),
    val timeoutSeconds: Int = 120,
    val maxConcurrency: Int = 2,
    val audioSegmentSeconds: Int = 25,
)

object ProviderTemplates {
    const val LOCAL_BASE_URL = "local://sherpa-onnx"
    const val KEY_JSON_MODE = "jsonMode"
    const val KEY_REGION = "region"
    const val KEY_RESPONSE_FORMAT = "responseFormat"
    const val KEY_TIMESTAMP_GRANULARITIES = "timestampGranularities"
    const val KEY_MINIMAL_FIELDS = "minimalFields"
    const val KEY_MAX_TOKENS = "maxTokens"
    const val KEY_MAX_TOKENS_PARAM = "maxTokensParam"
    const val KEY_DISABLE_THINKING = "disableThinking"
    const val KEY_API_VERSION = "apiVersion"
    const val KEY_ANTHROPIC_VERSION = "anthropicVersion"

    val asr: List<ProviderTemplate> = listOf(
        ProviderTemplate(
            title = "Groq Whisper",
            subtitle = "whisper-large-v3-turbo · 低延迟、高性价比，OpenAI 兼容",
            kind = AiKind.ASR,
            adapter = Adapters.OPENAI_ASR,
            baseUrl = "https://api.groq.com/openai/v1",
            model = "whisper-large-v3-turbo",
            timeoutSeconds = 90,
            maxConcurrency = 3,
        ),
        ProviderTemplate(
            title = "OpenAI Whisper",
            subtitle = "whisper-1 · verbose_json 分段与时间戳（官方标记为 legacy）",
            kind = AiKind.ASR,
            adapter = Adapters.OPENAI_ASR,
            baseUrl = "https://api.openai.com/v1",
            model = "whisper-1",
            timeoutSeconds = 120,
            maxConcurrency = 2,
        ),
        ProviderTemplate(
            title = "OpenAI gpt-transcribe",
            subtitle = "gpt-transcribe · 仅返回整段文本、无时间戳，按分片对齐",
            kind = AiKind.ASR,
            adapter = Adapters.OPENAI_ASR,
            baseUrl = "https://api.openai.com/v1",
            model = "gpt-transcribe",
            extra = mapOf(KEY_RESPONSE_FORMAT to "json", KEY_TIMESTAMP_GRANULARITIES to "false"),
            timeoutSeconds = 120,
            maxConcurrency = 2,
        ),
        ProviderTemplate(
            title = "DeepSeek ASR",
            subtitle = "POST /v1/tools/asr · 自动语言检测，≤120 秒 / 8 MiB，无时间戳（按分片对齐）",
            kind = AiKind.ASR,
            adapter = Adapters.DEEPSEEK_ASR,
            baseUrl = "https://api.deepseek.com",
            model = "deepseek-asr",
            timeoutSeconds = 120,
            maxConcurrency = 3,
            audioSegmentSeconds = 25,
        ),
        ProviderTemplate(
            title = "硅基流动 SiliconFlow",
            subtitle = "FunAudioLLM/SenseVoiceSmall · 仅返回整段文本，按分片对齐",
            kind = AiKind.ASR,
            adapter = Adapters.OPENAI_ASR,
            baseUrl = "https://api.siliconflow.cn/v1",
            model = "FunAudioLLM/SenseVoiceSmall",
            extra = mapOf(
                KEY_RESPONSE_FORMAT to "json",
                KEY_TIMESTAMP_GRANULARITIES to "false",
                KEY_MINIMAL_FIELDS to "true",
            ),
            timeoutSeconds = 90,
            maxConcurrency = 3,
        ),
        ProviderTemplate(
            title = "Deepgram",
            subtitle = "nova-3 · 预录制接口，语句与时间戳对齐",
            kind = AiKind.ASR,
            adapter = Adapters.DEEPGRAM_ASR,
            baseUrl = "https://api.deepgram.com",
            model = "nova-3",
            timeoutSeconds = 120,
            maxConcurrency = 3,
        ),
        ProviderTemplate(
            title = "Google Cloud Speech",
            subtitle = "Speech-to-Text v1 · API Key 请求头，单段 ≤ 60 秒",
            kind = AiKind.ASR,
            adapter = Adapters.GOOGLE_V1_ASR,
            baseUrl = "https://speech.googleapis.com",
            model = "latest_long",
            timeoutSeconds = 90,
            maxConcurrency = 3,
        ),
        ProviderTemplate(
            title = "Azure AI Speech",
            subtitle = "快速转录 REST · 将 YOUR-RESOURCE 替换为 Azure 资源名",
            kind = AiKind.ASR,
            adapter = Adapters.AZURE_FAST_ASR,
            baseUrl = "https://YOUR-RESOURCE.cognitiveservices.azure.com",
            model = "fast-transcription",
            extra = mapOf(KEY_API_VERSION to "2025-10-15"),
            timeoutSeconds = 180,
            maxConcurrency = 2,
        ),
        ProviderTemplate(
            title = "阿里云百炼 Qwen-ASR",
            subtitle = "qwen3-asr-flash · OpenAI 兼容 chat 接口，无时间戳，单段 ≤ 5 分钟",
            kind = AiKind.ASR,
            adapter = Adapters.ALIYUN_QWEN_ASR,
            baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1",
            model = "qwen3-asr-flash",
            timeoutSeconds = 120,
            maxConcurrency = 2,
        ),
        ProviderTemplate(
            title = "本地 SenseVoiceSmall",
            subtitle = "离线运行 · 中/英/日/韩/粤 · 需在 AI 服务页下载模型（约 163 MB）",
            kind = AiKind.ASR,
            adapter = Adapters.LOCAL_SHERPA,
            baseUrl = LOCAL_BASE_URL,
            model = LocalAsrModels.SENSE_VOICE_SMALL,
            timeoutSeconds = 120,
            maxConcurrency = 1,
            audioSegmentSeconds = 25,
        ),
        ProviderTemplate(
            title = "本地 Whisper Tiny",
            subtitle = "离线运行 · 约 99 种语言 · 下载约 116 MB，适合低配/尝鲜",
            kind = AiKind.ASR,
            adapter = Adapters.LOCAL_SHERPA,
            baseUrl = LOCAL_BASE_URL,
            model = LocalAsrModels.WHISPER_TINY,
            timeoutSeconds = 120,
            maxConcurrency = 1,
            audioSegmentSeconds = 25,
        ),
        ProviderTemplate(
            title = "本地 Whisper Base",
            subtitle = "离线运行 · 约 99 种语言 · 下载约 208 MB，比 Tiny 准确但更慢",
            kind = AiKind.ASR,
            adapter = Adapters.LOCAL_SHERPA,
            baseUrl = LOCAL_BASE_URL,
            model = LocalAsrModels.WHISPER_BASE,
            timeoutSeconds = 120,
            maxConcurrency = 1,
            audioSegmentSeconds = 25,
        ),
        ProviderTemplate(
            title = "自定义语音识别",
            subtitle = "任意 OpenAI 兼容 /audio/transcriptions 服务",
            kind = AiKind.ASR,
            adapter = Adapters.OPENAI_ASR,
            baseUrl = "",
            model = "",
            timeoutSeconds = 90,
            maxConcurrency = 2,
        ),
    )

    val translation: List<ProviderTemplate> = listOf(
        ProviderTemplate(
            title = "DeepSeek",
            subtitle = "deepseek-flash · 中文语境自然，JSON Object 输出",
            kind = AiKind.TRANSLATION,
            adapter = Adapters.OPENAI_CHAT,
            baseUrl = "https://api.deepseek.com",
            model = "deepseek-flash",
            extra = mapOf(KEY_JSON_MODE to "true"),
            timeoutSeconds = 90,
            maxConcurrency = 4,
        ),
        ProviderTemplate(
            title = "OpenCode Go",
            subtitle = "claude-haiku-5-5 · 原生 Go 推理网关，一个 Key 调用多家模型，快速低延迟档",
            kind = AiKind.TRANSLATION,
            adapter = Adapters.OPENCODE_GO_CHAT,
            baseUrl = "https://opencode.ai/inference/go/openai/v1",
            model = "claude-haiku-5-5",
            extra = mapOf(KEY_JSON_MODE to "true"),
            timeoutSeconds = 90,
            maxConcurrency = 4,
        ),
        ProviderTemplate(
            title = "OpenCode Go · DeepSeek 极速",
            subtitle = "deepseek-v4.1-flash-fast · 关闭思考模式，字幕翻译约 1–2 秒",
            kind = AiKind.TRANSLATION,
            adapter = Adapters.OPENCODE_GO_CHAT,
            baseUrl = "https://opencode.ai/inference/go/openai/v1",
            model = "deepseek-v4.1-flash-fast",
            extra = mapOf(KEY_JSON_MODE to "true", KEY_DISABLE_THINKING to "true"),
            timeoutSeconds = 90,
            maxConcurrency = 4,
        ),
        ProviderTemplate(
            title = "OpenAI",
            subtitle = "gpt-6-luna · 低价快速档，通用字幕翻译",
            kind = AiKind.TRANSLATION,
            adapter = Adapters.OPENAI_CHAT,
            baseUrl = "https://api.openai.com/v1",
            model = "gpt-6-luna",
            extra = mapOf(KEY_JSON_MODE to "true", KEY_MAX_TOKENS_PARAM to "max_completion_tokens"),
            timeoutSeconds = 90,
            maxConcurrency = 4,
        ),
        ProviderTemplate(
            title = "Google Gemini",
            subtitle = "gemini-3.5-flash-lite · 原生 generateContent 接口",
            kind = AiKind.TRANSLATION,
            adapter = Adapters.GEMINI_CHAT,
            baseUrl = "https://generativelanguage.googleapis.com",
            model = "gemini-3.5-flash-lite",
            timeoutSeconds = 90,
            maxConcurrency = 4,
        ),
        ProviderTemplate(
            title = "Anthropic Claude",
            subtitle = "claude-haiku-5-5 · 原生 Messages API，快速低价档",
            kind = AiKind.TRANSLATION,
            adapter = Adapters.ANTHROPIC_CHAT,
            baseUrl = "https://api.anthropic.com",
            model = "claude-haiku-5-5",
            extra = mapOf(KEY_MAX_TOKENS to "8192"),
            timeoutSeconds = 90,
            maxConcurrency = 4,
        ),
        ProviderTemplate(
            title = "通义千问 Qwen",
            subtitle = "qwen-plus · 阿里云百炼 OpenAI 兼容模式",
            kind = AiKind.TRANSLATION,
            adapter = Adapters.OPENAI_CHAT,
            baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1",
            model = "qwen-plus",
            timeoutSeconds = 90,
            maxConcurrency = 4,
        ),
        ProviderTemplate(
            title = "智谱 GLM",
            subtitle = "glm-5.3-flash · GLM-5.3 系列支持 JSON Object（思考模式始终开启）",
            kind = AiKind.TRANSLATION,
            adapter = Adapters.OPENAI_CHAT,
            baseUrl = "https://open.bigmodel.cn/api/paas/v4",
            model = "glm-5.3-flash",
            extra = mapOf(KEY_JSON_MODE to "true", KEY_MAX_TOKENS to "2048"),
            timeoutSeconds = 120,
            maxConcurrency = 4,
        ),
        ProviderTemplate(
            title = "MiniMax",
            subtitle = "MiniMax-M4-Highspeed · 不发送 response_format，使用 max_completion_tokens",
            kind = AiKind.TRANSLATION,
            adapter = Adapters.OPENAI_CHAT,
            baseUrl = "https://api.minimax.cn/v1",
            model = "MiniMax-M4-Highspeed",
            extra = mapOf(
                KEY_JSON_MODE to "false",
                KEY_MAX_TOKENS to "2048",
                KEY_MAX_TOKENS_PARAM to "max_completion_tokens",
            ),
            timeoutSeconds = 90,
            maxConcurrency = 4,
        ),
        ProviderTemplate(
            title = "OpenRouter",
            subtitle = "google/gemini-3.5-flash-lite · 多模型聚合路由，模型可自由替换",
            kind = AiKind.TRANSLATION,
            adapter = Adapters.OPENAI_CHAT,
            baseUrl = "https://openrouter.ai/api/v1",
            model = "google/gemini-3.5-flash-lite",
            timeoutSeconds = 90,
            maxConcurrency = 4,
        ),
        ProviderTemplate(
            title = "硅基流动 SiliconFlow",
            subtitle = "deepseek-ai/DeepSeek-V4-Flash · OpenAI 兼容对话",
            kind = AiKind.TRANSLATION,
            adapter = Adapters.OPENAI_CHAT,
            baseUrl = "https://api.siliconflow.cn/v1",
            model = "deepseek-ai/DeepSeek-V4-Flash",
            timeoutSeconds = 90,
            maxConcurrency = 4,
        ),
        ProviderTemplate(
            title = "自定义翻译",
            subtitle = "任意 OpenAI 兼容 /chat/completions 服务",
            kind = AiKind.TRANSLATION,
            adapter = Adapters.OPENAI_CHAT,
            baseUrl = "",
            model = "",
            timeoutSeconds = 90,
            maxConcurrency = 4,
        ),
    )

    fun all(): List<ProviderTemplate> = asr + translation

    val localAsrTemplates: List<ProviderTemplate>
        get() = asr.filter { it.adapter == Adapters.LOCAL_SHERPA }

    fun demo(kind: AiKind): ProviderConfig = ProviderConfig(
        kind = kind,
        name = "演示模式 · 离线模拟",
        adapter = if (kind == AiKind.ASR) Adapters.MOCK_ASR else Adapters.MOCK_TRANSLATION,
        baseUrl = "mock://local",
        model = if (kind == AiKind.ASR) "lumina-demo-asr" else "lumina-demo-translate",
        isActive = true,
        timeoutSeconds = 10,
        maxConcurrency = 4,
        audioSegmentSeconds = 25,
        builtInDemo = true,
    )

    fun defaultsForSeeding(): List<ProviderConfig> {
        // Demo providers stay active out of the box so the full pipeline is testable without keys.
        // Real templates are seeded as inactive editable cards; a key is required before activation.
        val demoAsr = demo(AiKind.ASR)
        val demoTranslation = demo(AiKind.TRANSLATION)
        val realTemplates = all().filter { it.baseUrl.isNotBlank() }.map { templateToConfig(it) }
        return listOf(demoAsr, demoTranslation) + realTemplates
    }

    fun templateToConfig(template: ProviderTemplate, active: Boolean = false): ProviderConfig = ProviderConfig(
        kind = template.kind,
        name = template.title,
        adapter = template.adapter,
        baseUrl = template.baseUrl,
        model = template.model,
        isActive = active,
        timeoutSeconds = template.timeoutSeconds,
        maxConcurrency = template.maxConcurrency,
        audioSegmentSeconds = template.audioSegmentSeconds,
        extra = template.extra,
    )
}
