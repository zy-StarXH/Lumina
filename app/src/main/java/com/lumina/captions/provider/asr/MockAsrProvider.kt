package com.lumina.captions.provider.asr

import com.lumina.captions.audio.WavUtils
import com.lumina.captions.domain.model.Adapters
import com.lumina.captions.domain.model.AsrResult
import com.lumina.captions.domain.model.AsrSegment
import com.lumina.captions.domain.model.ConnectionTestResult
import com.lumina.captions.domain.model.ProviderConfig
import com.lumina.captions.provider.DemoScript
import kotlinx.coroutines.delay
import java.io.File

/**
 * Offline demo ASR. Produces a deterministic bilingual script so the complete realtime,
 * overlay and video pipeline can be exercised without API keys. Never sends audio anywhere.
 */
class MockAsrProvider : AsrProvider {
    override val adapterId: String = Adapters.MOCK_ASR

    override suspend fun transcribe(config: ProviderConfig, request: AsrRequest): AsrResult {
        delay(240)
        val durationMs = request.durationMs.coerceIn(900L, 120_000L)
        val lines = DemoScript.linesFor(request.languageCode)
        val segmentCount = if (durationMs >= 9_000L) 2 else 1
        val base = (request.sequence * 2).coerceAtLeast(0)
        val segments = (0 until segmentCount).map { i ->
            val start = durationMs * i / segmentCount + 80L
            val end = (durationMs * (i + 1) / segmentCount - 80L).coerceAtLeast(start + 400L)
            val line = lines[(base + i) % lines.size]
            AsrSegment(start, end.coerceAtMost(durationMs), line.source)
        }
        return AsrResult(
            segments = segments,
            detectedLanguage = DemoScript.detectedLanguage(request.languageCode),
            durationMs = durationMs,
        )
    }

    override suspend fun testConnection(config: ProviderConfig): ConnectionTestResult =
        ConnectionTestResult(true, "演示模式可用：不调用任何网络服务，仅用于体验流程与界面")

    override suspend fun listModels(config: ProviderConfig): List<String> = listOf("lumina-demo-asr")

    companion object {
        /** Creates a tiny silent WAV request used for lightweight provider probes. */
        fun silentRequest(): AsrRequest {
            val file = File.createTempFile("lumina_probe_", ".wav")
            WavUtils.writeSilentWav(file, durationMs = 200L)
            return AsrRequest(audioFile = file, languageCode = "en", durationMs = 200L)
        }
    }
}
