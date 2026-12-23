package com.lumina.captions.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class LocalAsrEngine {
    SENSE_VOICE,
    WHISPER,
}

/**
 * Downloadable offline ASR model built for the on-device sherpa-onnx runtime.
 * The archives and hashes were verified against the official k2-fsa/sherpa-onnx release assets
 * on 2026-12-23; nothing is bundled in the APK and no model file leaves the device after download.
 */
data class LocalAsrModel(
    val id: String,
    val name: String,
    val description: String,
    val engine: LocalAsrEngine,
    val languagesLabel: String,
    val archiveUrl: String,
    val archiveSizeBytes: Long,
    val sha256: String,
    val extractedSizeBytes: Long,
    /** Exact basenames extracted from the tar.bz2 archive (everything else is skipped). */
    val requiredFiles: List<String>,
    val licenseLabel: String,
    val recommended: Boolean = false,
) {
    val downloadLabel: String get() = "${archiveSizeBytes / 1_000_000} MB"
}

object LocalAsrModels {
    const val SENSE_VOICE_SMALL = "sense_voice_small_int8"
    const val WHISPER_TINY = "whisper_tiny_int8"
    const val WHISPER_BASE = "whisper_base_int8"
    const val DEFAULT_ID = SENSE_VOICE_SMALL

    private const val RELEASE_BASE = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/"

    val all: List<LocalAsrModel> = listOf(
        LocalAsrModel(
            id = SENSE_VOICE_SMALL,
            name = "SenseVoiceSmall（多语种 int8）",
            description = "支持中文、英语、日语、韩语、粤语；日语/中文识别精度高，速度最快，推荐作为默认本地模型。",
            engine = LocalAsrEngine.SENSE_VOICE,
            languagesLabel = "中 / 英 / 日 / 韩 / 粤",
            archiveUrl = RELEASE_BASE + "sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2024-07-17.tar.bz2",
            archiveSizeBytes = 163_002_883L,
            sha256 = "7d1efa2138a65b0b488df37f8b89e3d91a60676e416f515b952358d83dfd347e",
            extractedSizeBytes = 239_549_910L,
            requiredFiles = listOf("model.int8.onnx", "tokens.txt", "LICENSE"),
            licenseLabel = "FunASR Model License 1.1（自定义模型许可）",
            recommended = true,
        ),
        LocalAsrModel(
            id = WHISPER_TINY,
            name = "Whisper Tiny（多语种 int8）",
            description = "支持约 99 种语言，下载体积较小、速度较快；日语等小语种精度低于 SenseVoice，适合尝鲜或低配设备。",
            engine = LocalAsrEngine.WHISPER,
            languagesLabel = "约 99 种语言（含中 / 英 / 日）",
            archiveUrl = RELEASE_BASE + "sherpa-onnx-whisper-tiny.tar.bz2",
            archiveSizeBytes = 116_204_861L,
            sha256 = "c46116994e539aa165266d96b325252728429c12535eb9d8b6a2b10f129e66b1",
            extractedSizeBytes = 103_609_903L,
            requiredFiles = listOf("tiny-encoder.int8.onnx", "tiny-decoder.int8.onnx", "tiny-tokens.txt"),
            licenseLabel = "MIT（Whisper / sherpa-onnx）",
        ),
        LocalAsrModel(
            id = WHISPER_BASE,
            name = "Whisper Base（多语种 int8）",
            description = "支持约 99 种语言，比 Tiny 更准确但推理更慢、内存占用更高；不适合低配手机长时间实时字幕。",
            engine = LocalAsrEngine.WHISPER,
            languagesLabel = "约 99 种语言（含中 / 英 / 日）",
            archiveUrl = RELEASE_BASE + "sherpa-onnx-whisper-base.tar.bz2",
            archiveSizeBytes = 207_557_382L,
            sha256 = "911b2083efd7c0dca2ac3b358b75222660dc09fb716d64fbfc417ba6c99ff3de",
            extractedSizeBytes = 160_609_290L,
            requiredFiles = listOf("base-encoder.int8.onnx", "base-decoder.int8.onnx", "base-tokens.txt"),
            licenseLabel = "MIT（Whisper / sherpa-onnx）",
        ),
    )

    fun byId(id: String?): LocalAsrModel? = all.firstOrNull { it.id == id }

    fun engineOf(modelId: String?): LocalAsrEngine? = byId(modelId)?.engine
}
