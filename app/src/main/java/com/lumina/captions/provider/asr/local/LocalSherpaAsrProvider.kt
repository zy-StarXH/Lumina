package com.lumina.captions.provider.asr.local

import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import com.k2fsa.sherpa.onnx.WaveReader
import com.lumina.captions.domain.model.Adapters
import com.lumina.captions.domain.model.AsrResult
import com.lumina.captions.domain.model.AsrSegment
import com.lumina.captions.domain.model.ConnectionTestResult
import com.lumina.captions.domain.model.Languages
import com.lumina.captions.domain.model.LocalAsrEngine
import com.lumina.captions.domain.model.LocalAsrModel
import com.lumina.captions.domain.model.LocalAsrModels
import com.lumina.captions.domain.model.ProviderConfig
import com.lumina.captions.provider.ErrorCategory
import com.lumina.captions.provider.ProviderException
import com.lumina.captions.provider.asr.AsrProvider
import com.lumina.captions.provider.asr.AsrRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * On-device ASR backed by sherpa-onnx (Apache-2.0 runtime). Supports downloadable
 * SenseVoiceSmall (zh/en/ja/ko/yue) and Whisper int8 (multilingual) models.
 *
 * Native decode is synchronous and cannot be interrupted; everything runs on a single-threaded
 * IO dispatcher, with stale interim/final results already filtered by the pipeline. Only one
 * recognizer is kept loaded at a time to bound native memory use.
 */
class LocalSherpaAsrProvider(
    private val modelManager: LocalModelManager,
) : AsrProvider {
    override val adapterId: String = Adapters.LOCAL_SHERPA

    private val decodeDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val recognizerLock = Any()
    private var cachedKey: String? = null
    private var cachedRecognizer: OfflineRecognizer? = null

    override suspend fun transcribe(config: ProviderConfig, request: AsrRequest): AsrResult =
        withContext(decodeDispatcher) {
            val model = modelFor(config)
            if (!modelManager.isInstalled(model)) {
                throw ProviderException(
                    ErrorCategory.CONFIG,
                    "本地模型「${model.name}」尚未下载安装，请前往「AI 服务 → 语音识别 → 本地语音识别模型」下载",
                )
            }
            val language = localLanguage(model, request.languageCode)
                ?: throw ProviderException(
                    ErrorCategory.CONFIG,
                    "本地模型「${model.name}」不支持当前源语言（${Languages.byCode(request.languageCode).labelZh}）；SenseVoice 仅支持中文/英语/日语/韩语/粤语，请改用 Whisper 本地模型或云端 ASR",
                )
            val recognizer = try {
                ensureRecognizer(model, language)
            } catch (e: Exception) {
                throw ProviderException(
                    ErrorCategory.UNKNOWN,
                    "加载本地模型「${model.name}」失败：${e.message ?: e.javaClass.simpleName}",
                    cause = e,
                )
            }
            val wave = try {
                WaveReader.readWave(request.audioFile.absolutePath)
            } catch (e: Exception) {
                throw ProviderException(ErrorCategory.UNKNOWN, "读取音频失败：${e.message ?: "未知错误"}", cause = e)
            }
            val samples = wave.samples
            if (samples.isEmpty()) {
                return@withContext AsrResult(emptyList(), null, request.durationMs.takeIf { it > 0L })
            }
            val stream = recognizer.createStream()
            try {
                stream.acceptWaveform(samples, wave.sampleRate)
                recognizer.decode(stream)
                val result = recognizer.getResult(stream)
                val text = result.text.trim()
                val durationMs = request.durationMs.takeIf { it > 0L }
                    ?: ((samples.size.coerceAtLeast(1) * 1000L) / wave.sampleRate.coerceAtLeast(1))
                val segments = if (text.isEmpty()) {
                    emptyList()
                } else {
                    listOf(AsrSegment(startMs = 0L, endMs = durationMs.coerceAtLeast(1L), text = text))
                }
                val detected = normalizeDetectedLanguage(result.lang)
                    ?: request.languageCode.takeIf { it != "auto" }
                AsrResult(
                    segments = segments,
                    detectedLanguage = detected,
                    durationMs = durationMs,
                )
            } finally {
                runCatching { stream.release() }
            }
        }

    override suspend fun testConnection(config: ProviderConfig): ConnectionTestResult {
        val started = System.currentTimeMillis()
        val model = runCatching { modelFor(config) }.getOrElse { e ->
            return ConnectionTestResult(false, e.message ?: "本地模型配置无效")
        }
        if (!modelManager.isInstalled(model)) {
            return ConnectionTestResult(
                ok = false,
                message = "本地模型「${model.name}」尚未下载安装，请在本地语音识别模型列表中下载",
                latencyMs = System.currentTimeMillis() - started,
            )
        }
        return try {
            withContext(decodeDispatcher) {
                val language = localLanguage(model, "auto").orEmpty()
                ensureRecognizer(model, language)
            }
            ConnectionTestResult(
                ok = true,
                message = "本地模型已就绪：${model.name}（离线运行，无网络请求）",
                latencyMs = System.currentTimeMillis() - started,
            )
        } catch (e: Exception) {
            ConnectionTestResult(
                ok = false,
                message = "本地模型加载失败：${e.message ?: e.javaClass.simpleName}".take(160),
                latencyMs = System.currentTimeMillis() - started,
            )
        }
    }

    override suspend fun listModels(config: ProviderConfig): List<String> = emptyList()

    /** Releases native recognizer memory; call on low-memory or when no realtime session is active. */
    fun releaseRecognizer() {
        synchronized(recognizerLock) {
            runCatching { cachedRecognizer?.release() }
            cachedRecognizer = null
            cachedKey = null
        }
    }

    private fun modelFor(config: ProviderConfig): LocalAsrModel =
        LocalAsrModels.byId(config.model)
            ?: throw ProviderException(ErrorCategory.CONFIG, "未选择有效的本地识别模型：${config.model.ifBlank { "（空）" }}")

    private fun ensureRecognizer(model: LocalAsrModel, language: String): OfflineRecognizer {
        val key = "${model.id}|$language"
        synchronized(recognizerLock) {
            cachedRecognizer?.let { existing ->
                if (cachedKey == key) return existing
                runCatching { existing.release() }
                cachedRecognizer = null
                cachedKey = null
            }
            val dir = modelManager.modelDir(model.id)
            val tokens = File(dir, model.requiredFiles.first { it.endsWith("tokens.txt", ignoreCase = true) }).absolutePath
            val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
            val modelConfig = when (model.engine) {
                LocalAsrEngine.SENSE_VOICE -> OfflineModelConfig(
                    senseVoice = OfflineSenseVoiceModelConfig(
                        model = File(dir, "model.int8.onnx").absolutePath,
                        language = language,
                        useInverseTextNormalization = true,
                    ),
                    tokens = tokens,
                    numThreads = threads,
                    provider = "cpu",
                    debug = false,
                )
                LocalAsrEngine.WHISPER -> OfflineModelConfig(
                    whisper = OfflineWhisperModelConfig(
                        encoder = File(dir, model.requiredFiles.first { it.contains("encoder") }).absolutePath,
                        decoder = File(dir, model.requiredFiles.first { it.contains("decoder") }).absolutePath,
                        language = language,
                        task = "transcribe",
                    ),
                    tokens = tokens,
                    numThreads = threads,
                    provider = "cpu",
                    debug = false,
                )
            }
            val config = OfflineRecognizerConfig(
                featConfig = FeatureConfig(sampleRate = 16000, featureDim = 80),
                modelConfig = modelConfig,
            )
            // Pass no AssetManager: sherpa-onnx must validate and load model files from the filesystem.
            val recognizer = OfflineRecognizer(config = config)
            cachedRecognizer = recognizer
            cachedKey = key
            return recognizer
        }
    }

    /**
     * Maps the app language code to the sherpa model language value.
     * Returns null when the selected model does not support the language.
     */
    private fun localLanguage(model: LocalAsrModel, appCode: String): String? = when (model.engine) {
        LocalAsrEngine.SENSE_VOICE -> when (appCode) {
            "auto" -> ""
            "zh", "zh-TW" -> "zh"
            "en", "ja", "ko" -> appCode
            "yue" -> "yue"
            else -> null
        }
        LocalAsrEngine.WHISPER -> {
            if (appCode == "auto") "" else Languages.byCode(appCode).whisperCode.orEmpty()
        }
    }

    private fun normalizeDetectedLanguage(raw: String?): String? {
        // SenseVoice reports language tags like "<|en|>"; Whisper reports "en".
        val code = raw?.trim()?.trim('<', '|', '>')?.lowercase().orEmpty()
        if (code.isEmpty() || code == "auto") return null
        return when (code) {
            "zh", "zh-cn", "zh-hans" -> "zh"
            "zh-tw", "zh-hant" -> "zh-TW"
            "en", "ja", "ko", "yue" -> code
            else -> code
        }
    }
}
