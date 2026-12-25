package com.lumina.captions.domain.model

import kotlinx.serialization.Serializable

/** Logical service kind. ASR and translation configs live in the same table but never mix. */
@Serializable
enum class AiKind(val labelZh: String) {
    ASR("语音识别"),
    TRANSLATION("翻译")
}

/** Adapter identifiers persisted as strings so new providers never break the database schema. */
object Adapters {
    const val OPENAI_ASR = "openai_asr"
    const val DEEPSEEK_ASR = "deepseek_asr"
    const val DEEPGRAM_ASR = "deepgram_asr"
    const val AZURE_FAST_ASR = "azure_fast_asr"
    const val GOOGLE_V1_ASR = "google_v1_asr"
    const val ALIYUN_QWEN_ASR = "aliyun_qwen_asr"
    const val LOCAL_SHERPA = "local_sherpa"
    const val MOCK_ASR = "mock_asr"

    const val OPENAI_CHAT = "openai_chat"
    const val OPENCODE_GO_CHAT = "opencode_go_chat"
    const val GEMINI_CHAT = "gemini_chat"
    const val ANTHROPIC_CHAT = "anthropic_chat"
    const val MOCK_TRANSLATION = "mock_translation"

    fun label(adapter: String): String = when (adapter) {
        OPENAI_ASR -> "OpenAI 兼容语音识别"
        DEEPSEEK_ASR -> "DeepSeek 语音识别 (/v1/tools/asr)"
        DEEPGRAM_ASR -> "Deepgram 预录制"
        AZURE_FAST_ASR -> "Azure 快速转录"
        GOOGLE_V1_ASR -> "Google Speech v1"
        ALIYUN_QWEN_ASR -> "阿里云百炼 Qwen-ASR"
        LOCAL_SHERPA -> "本地离线识别（sherpa-onnx）"
        MOCK_ASR -> "内置演示 ASR（离线）"
        OPENAI_CHAT -> "OpenAI 兼容对话"
        OPENCODE_GO_CHAT -> "OpenCode Go 网关"
        GEMINI_CHAT -> "Google Gemini 原生"
        ANTHROPIC_CHAT -> "Anthropic Claude 原生"
        MOCK_TRANSLATION -> "内置演示翻译（离线）"
        else -> adapter
    }
}

@Serializable
data class ProviderConfig(
    val id: Long = 0L,
    val kind: AiKind,
    val name: String,
    val adapter: String,
    val baseUrl: String,
    val model: String,
    val apiKey: String = "",
    val isActive: Boolean = false,
    val timeoutSeconds: Int = 90,
    val maxConcurrency: Int = 2,
    val customHeaders: Map<String, String> = emptyMap(),
    val prompt: String = "",
    val audioSegmentSeconds: Int = 25,
    val maxRetries: Int = 2,
    val inputCostPerMillion: Double = 0.0,
    val outputCostPerMillion: Double = 0.0,
    val audioCostPerMinute: Double = 0.0,
    val backupProviderId: Long? = null,
    val extra: Map<String, String> = emptyMap(),
    val builtInDemo: Boolean = false,
) {
    /** On-device sherpa-onnx provider: no API key, HTTPS endpoint or cloud bill; needs a downloaded model. */
    val isLocal: Boolean get() = adapter == Adapters.LOCAL_SHERPA

    /** True when this provider can run without a user-supplied cloud API key. */
    val requiresApiKey: Boolean get() = !builtInDemo && !isLocal

    val hasKey: Boolean get() = apiKey.isNotBlank() || builtInDemo || isLocal
}

@Serializable
enum class SubtitleDisplayMode(val labelZh: String) {
    SOURCE("原文"),
    TRANSLATION("译文"),
    BILINGUAL("双语")
}

@Serializable
enum class ThemeMode(val labelZh: String) {
    DARK("深色"),
    LIGHT("浅色"),
    SYSTEM("跟随系统")
}

@Serializable
enum class OverlayTheme(val labelZh: String) {
    DARK("黑色"),
    LIGHT("白色"),
    CLEAR("透明"),
    CUSTOM("深灰")
}

@Serializable
enum class CaptureMode(val labelZh: String) {
    INTERNAL_AUDIO("内部音频"),
    MICROPHONE("麦克风")
}

@Serializable
enum class PerformanceMode(val labelZh: String) {
    SMOOTH("流畅优先"),
    BALANCED("均衡"),
    POWER_SAVER("低功耗")
}

/** VAD segmentation + pacing presets for realtime captions. */
enum class RealtimeLatencyProfile(
    val labelZh: String,
    val endSilenceMs: Int,
    val maxSegmentMs: Long,
    val interimIntervalMs: Long,
    val preRollMs: Int,
) {
    LOW_LATENCY("极速", 380, 5_500L, 1_200L, 200),
    BALANCED("均衡", 500, 7_000L, 1_500L, 240),
    ECONOMY("省额度", 620, 9_500L, 2_000L, 280),
    ;

    companion object {
        fun fromName(raw: String?): RealtimeLatencyProfile =
            entries.firstOrNull { it.name == raw } ?: LOW_LATENCY
    }
}

@Serializable
data class OverlayConfig(
    val x: Int? = null,
    val y: Int? = null,
    val widthDp: Int = 340,
    val sourceFontSp: Int = 14,
    val translationFontSp: Int = 21,
    val opacity: Float = 0.82f,
    val maxLines: Int = 2,
    val mode: SubtitleDisplayMode = SubtitleDisplayMode.BILINGUAL,
    val theme: OverlayTheme = OverlayTheme.DARK,
    val locked: Boolean = false,
    val clickThrough: Boolean = false,
    val minimized: Boolean = false,
    val accentHex: String = "#FFFFFF",
)

@Serializable
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val sourceLanguage: String = "auto",
    val targetLanguage: String = "zh",
    val subtitleMode: SubtitleDisplayMode = SubtitleDisplayMode.BILINGUAL,
    val overlay: OverlayConfig = OverlayConfig(),
    val videoSegmentSeconds: Int = 25,
    val captureMode: CaptureMode = CaptureMode.INTERNAL_AUDIO,
    val performanceMode: PerformanceMode = PerformanceMode.BALANCED,
    val reduceMotion: Boolean = false,
    val hapticsEnabled: Boolean = true,
    val highRefreshRate: Boolean = true,
    val glossaryText: String = "",
    val customTranslationPrompt: String = "",
    val spendLimitUsd: Double = 5.0,
    val spendLimitEnabled: Boolean = false,
    val onboardingCompleted: Boolean = false,
    val keepRealtimeAudio: Boolean = false,
    val realtimeLatencyProfile: String = "LOW_LATENCY",
    val autoPauseOnExternalSilence: Boolean = true,
) {
    /** Parses "term=translation" or "term：translation" lines into a glossary map. */
    fun parseGlossary(): Map<String, String> = glossaryText.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") }
        .mapNotNull { line ->
            val idx = line.indexOfFirst { it == '=' || it == '：' || it == ':' || it == '→' }
            if (idx <= 0 || idx >= line.lastIndex) null
            else line.substring(0, idx).trim() to line.substring(idx + 1).trim()
        }
        .filter { it.first.isNotEmpty() && it.second.isNotEmpty() }
        .toMap()
}

data class Language(
    val code: String,
    val labelZh: String,
    val englishName: String,
    val nativeName: String,
    val whisperCode: String?,
    val googleCode: String?,
    val azureLocale: String?,
    val deepgramCode: String?,
) {
    val displayName: String get() = if (nativeName == labelZh || code == "auto") labelZh else "$labelZh · $nativeName"
}

object Languages {
    val all: List<Language> = listOf(
        Language("auto", "自动检测", "Auto detect", "自动检测", null, null, null, null),
        Language("zh", "简体中文", "Chinese (Simplified)", "简体中文", "zh", "zh-CN", "zh-CN", "zh-CN"),
        Language("zh-TW", "繁体中文", "Chinese (Traditional)", "繁體中文", "zh", "zh-TW", "zh-TW", "zh-TW"),
        Language("en", "英语", "English", "English", "en", "en-US", "en-US", "en-US"),
        Language("ja", "日语", "Japanese", "日本語", "ja", "ja-JP", "ja-JP", "ja"),
        Language("ko", "韩语", "Korean", "한국어", "ko", "ko-KR", "ko-KR", "ko"),
        Language("fr", "法语", "French", "Français", "fr", "fr-FR", "fr-FR", "fr"),
        Language("de", "德语", "German", "Deutsch", "de", "de-DE", "de-DE", "de"),
        Language("es", "西班牙语", "Spanish", "Español", "es", "es-ES", "es-ES", "es"),
        Language("ru", "俄语", "Russian", "Русский", "ru", "ru-RU", "ru-RU", "ru"),
        Language("pt", "葡萄牙语", "Portuguese", "Português", "pt", "pt-BR", "pt-BR", "pt-BR"),
        Language("it", "意大利语", "Italian", "Italiano", "it", "it-IT", "it-IT", "it"),
        Language("ar", "阿拉伯语", "Arabic", "العربية", "ar", "ar-SA", "ar-SA", "ar"),
        Language("hi", "印地语", "Hindi", "हिन्दी", "hi", "hi-IN", "hi-IN", "hi"),
        Language("th", "泰语", "Thai", "ไทย", "th", "th-TH", "th-TH", "th"),
        Language("vi", "越南语", "Vietnamese", "Tiếng Việt", "vi", "vi-VN", "vi-VN", "vi"),
        Language("id", "印尼语", "Indonesian", "Bahasa Indonesia", "id", "id-ID", "id-ID", "id"),
        Language("tr", "土耳其语", "Turkish", "Türkçe", "tr", "tr-TR", "tr-TR", "tr"),
        Language("uk", "乌克兰语", "Ukrainian", "Українська", "uk", "uk-UA", "uk-UA", "uk"),
    )

    fun byCode(code: String): Language = all.firstOrNull { it.code == code } ?: all.first()

    /** Target languages exclude auto-detect. */
    val targets: List<Language> get() = all.filter { it.code != "auto" }
}

data class AsrSegment(
    val startMs: Long,
    val endMs: Long,
    val text: String,
)

data class AsrResult(
    val segments: List<AsrSegment>,
    val detectedLanguage: String? = null,
    val durationMs: Long? = null,
)

@Serializable
enum class TaskStatus(val labelZh: String) {
    QUEUED("排队中"),
    RUNNING("处理中"),
    PAUSED("已暂停"),
    COMPLETED("已完成"),
    FAILED("失败"),
    CANCELLED("已取消")
}

@Serializable
enum class TaskStage(val labelZh: String, val progressBase: Float) {
    QUEUED("等待开始", 0f),
    EXTRACTING("提取音频", 0.02f),
    TRANSCRIBING("语音识别", 0.14f),
    TRANSLATING("上下文翻译", 0.58f),
    FINALIZING("整理时间轴", 0.94f),
    DONE("已完成", 1f)
}

@Serializable
enum class CueStatus(val labelZh: String) {
    PENDING("待处理"),
    TRANSCRIBED("已识别"),
    TRANSLATED("已翻译"),
    EDITED("已编辑"),
    TRANSLATION_FAILED("翻译失败")
}

data class VideoTask(
    val id: Long,
    val uri: String,
    val displayName: String,
    val sizeBytes: Long = 0L,
    val durationMs: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val thumbnailPath: String? = null,
    val mimeType: String = "",
    val sourceLanguage: String = "auto",
    val targetLanguage: String = "zh",
    val asrProviderId: Long? = null,
    val translationProviderId: Long? = null,
    val status: TaskStatus = TaskStatus.QUEUED,
    val stage: TaskStage = TaskStage.QUEUED,
    val progress: Float = 0f,
    val errorMessage: String? = null,
    val chunkCount: Int = 0,
    val completedChunks: Set<Int> = emptySet(),
    val subtitleOffsetMs: Long = 0L,
    val lastPositionMs: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

data class SubtitleCue(
    val id: Long = 0L,
    val taskId: Long,
    val index: Int,
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val translation: String = "",
    val status: CueStatus = CueStatus.TRANSCRIBED,
    val updatedAt: Long = System.currentTimeMillis(),
) {
    val durationMs: Long get() = (endMs - startMs).coerceAtLeast(0L)
}

data class UsageRecord(
    val id: Long = 0L,
    val timestamp: Long = System.currentTimeMillis(),
    val kind: AiKind,
    val providerName: String,
    val model: String,
    val units: Double,
    val unitLabel: String,
    val costUsd: Double,
    val note: String = "",
)

data class UsageSummary(
    val totalCostUsd: Double = 0.0,
    val monthCostUsd: Double = 0.0,
    val totalCalls: Int = 0,
    val asrSeconds: Double = 0.0,
    val translationTokens: Double = 0.0,
    val records: List<UsageRecord> = emptyList(),
)

data class ConnectionTestResult(
    val ok: Boolean,
    val message: String,
    val models: List<String> = emptyList(),
    val latencyMs: Long = 0L,
)
