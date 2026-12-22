package com.lumina.captions.provider

import com.lumina.captions.domain.model.Adapters
import com.lumina.captions.domain.model.AiKind
import com.lumina.captions.domain.model.ProviderConfig
import com.lumina.captions.provider.asr.AsrRequest
import com.lumina.captions.provider.asr.DeepSeekAsrProvider
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit

class DeepSeekAsrTest {
    private lateinit var server: MockWebServer
    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()
    private val tempFiles = mutableListOf<File>()

    @Before fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After fun tearDown() {
        server.shutdown()
        tempFiles.forEach { runCatching { it.delete() } }
    }

    private fun wavFile(content: String = "RIFF-valid-test-audio"): File {
        val f = File.createTempFile("lumina_ds_asr_", ".wav")
        f.writeBytes(content.toByteArray())
        tempFiles += f
        return f
    }

    private fun request(
        file: File = wavFile(),
        language: String = "auto",
        durationMs: Long = 3000L,
    ) = AsrRequest(audioFile = file, languageCode = language, durationMs = durationMs, sequence = 0)

    private fun config(baseUrl: String = server.url("").toString().trimEnd('/'), key: String = "sk-test-deepseek-secret") = ProviderConfig(
        id = 9,
        kind = AiKind.ASR,
        name = "DeepSeek ASR",
        adapter = Adapters.DEEPSEEK_ASR,
        baseUrl = baseUrl,
        model = "deepseek-asr",
        apiKey = key,
        timeoutSeconds = 60,
        maxRetries = 0,
    )

    @Test fun urlNormalizationHandlesBaseV1AndFullEndpoint() {
        assertEquals("https://api.deepseek.com/v1/tools/asr", DeepSeekAsrProvider.asrUrl("https://api.deepseek.com"))
        assertEquals("https://api.deepseek.com/v1/tools/asr", DeepSeekAsrProvider.asrUrl("https://api.deepseek.com/"))
        assertEquals("https://api.deepseek.com/v1/tools/asr", DeepSeekAsrProvider.asrUrl("https://api.deepseek.com/v1"))
        assertEquals("https://api.deepseek.com/v1/tools/asr", DeepSeekAsrProvider.asrUrl("https://api.deepseek.com/v1/tools/asr"))
    }

    @Test fun sendsOnlyFileMultipartAndParsesTranscript() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"request_id":"req-1","text":"Hello everyone, welcome to Lumina Captions.","duration_ms":3000}"""
            )
        )
        val result = DeepSeekAsrProvider(client).transcribe(config(), request(durationMs = 3000))
        assertEquals(1, result.segments.size)
        assertEquals(0L, result.segments.single().startMs)
        assertEquals(3000L, result.segments.single().endMs)
        assertEquals("Hello everyone, welcome to Lumina Captions.", result.segments.single().text)
        assertEquals(3000L, result.durationMs)
        assertNull("DeepSeek does not return a language tag", result.detectedLanguage)

        val recorded = server.takeRequest()
        assertEquals("POST", recorded.method)
        assertEquals("/v1/tools/asr", recorded.path)
        assertEquals("Bearer sk-test-deepseek-secret", recorded.getHeader("Authorization"))
        assertTrue(recorded.getHeader("Content-Type").orEmpty().startsWith("multipart/form-data"))
        val body = recorded.body.readUtf8()
        assertTrue(body.contains("name=\"file\"; filename="))
        assertFalse("must not send model", body.contains("name=\"model\""))
        assertFalse("must not send language", body.contains("name=\"language\""))
        assertFalse("must not send response_format", body.contains("name=\"response_format\""))
        assertFalse("must not send prompt", body.contains("name=\"prompt\""))
        assertTrue(body.contains("Hello") || body.contains("RIFF-valid-test-audio"))
    }

    @Test fun acceptsV1BaseUrlWithoutDuplicatingPath() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"request_id":"r","text":"こんにちは","duration_ms":1500}"""))
        val v1Base = server.url("/v1").toString().trimEnd('/')
        val result = DeepSeekAsrProvider(client).transcribe(config(baseUrl = v1Base), request(language = "ja", durationMs = 1500))
        assertEquals("こんにちは", result.segments.single().text)
        assertEquals("ja", result.detectedLanguage)
        assertEquals("/v1/tools/asr", server.takeRequest().path)
    }

    @Test fun emptyOrWhitespaceTextReturnsNoSegments() {
        val empty = DeepSeekAsrProvider.parseResponse("""{"request_id":"r","text":"","duration_ms":200}""", request())
        assertTrue(empty.segments.isEmpty())
        assertEquals(200L, empty.durationMs)
        val whitespace = DeepSeekAsrProvider.parseResponse("""{"request_id":"r","text":"  \n ","duration_ms":1200}""", request())
        assertTrue(whitespace.segments.isEmpty())
    }

    @Test fun missingDurationFallsBackToRequestDuration() {
        val result = DeepSeekAsrProvider.parseResponse("""{"request_id":"r","text":"Hi"}""", request(durationMs = 2300))
        assertEquals(2300L, result.durationMs)
        assertEquals(2300L, result.segments.single().endMs)
    }

    @Test fun rejectsAudioLongerThan120SecondsWithoutNetworkCall() = runBlocking {
        val error = runCatching {
            DeepSeekAsrProvider(client).transcribe(config(), request(durationMs = 120_001L))
        }.exceptionOrNull() as? ProviderException
        assertEquals(ErrorCategory.BAD_REQUEST, error?.category)
        assertTrue(error!!.message.orEmpty().contains("120"))
        assertEquals(0, server.requestCount)
    }

    @Test fun rejectsFileLargerThan8MiBWithoutNetworkCall() = runBlocking {
        val big = File.createTempFile("lumina_ds_big_", ".wav")
        tempFiles += big
        RandomAccessFile(big, "rw").use { it.setLength(DeepSeekAsrProvider.MAX_FILE_BYTES + 1) }
        val error = runCatching {
            DeepSeekAsrProvider(client).transcribe(config(), request(file = big, durationMs = 5000))
        }.exceptionOrNull() as? ProviderException
        assertEquals(ErrorCategory.BAD_REQUEST, error?.category)
        assertTrue(error!!.message.orEmpty().contains("8 MiB"))
        assertEquals(0, server.requestCount)
    }

    @Test fun testConnectionUsesSilentProbeAndReportsAuthErrors() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"request_id":"probe","text":"","duration_ms":200}"""))
        val ok = DeepSeekAsrProvider(client).testConnection(config())
        assertTrue(ok.ok)
        assertTrue(ok.message.contains("静音样本"))
        val probe = server.takeRequest()
        assertEquals("/v1/tools/asr", probe.path)
        assertTrue(probe.body.readUtf8().contains("name=\"file\""))

        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"message":"Authentication Fails","type":"authentication_error"}}"""))
        val bad = DeepSeekAsrProvider(client).testConnection(config(key = "sk-wrong"))
        assertFalse(bad.ok)
        assertTrue(bad.message.contains("401"))
    }

    @Test fun maps429InProgressLimitToRetryableRateLimit() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(429)
                .setHeader("Retry-After", "2")
                .setBody("""{"error":{"message":"Too many requests in progress"}}""")
        )
        val error = runCatching {
            DeepSeekAsrProvider(client).transcribe(config(), request())
        }.exceptionOrNull() as? ProviderException
        assertEquals(ErrorCategory.RATE_LIMIT, error?.category)
        assertEquals(2L, error?.retryAfterSeconds)
        assertTrue(error!!.retryable)
    }

    @Test fun rejectsNonJsonResponse() {
        val error = runCatching {
            DeepSeekAsrProvider.parseResponse("<html>bad gateway</html>", request())
        }.exceptionOrNull() as? ProviderException
        assertEquals(ErrorCategory.INVALID_RESPONSE, error?.category)
    }
}
