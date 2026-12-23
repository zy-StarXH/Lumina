package com.lumina.captions.provider

import com.lumina.captions.domain.model.Adapters
import com.lumina.captions.domain.model.AiKind
import com.lumina.captions.domain.model.ProviderConfig
import com.lumina.captions.provider.asr.AsrRequest
import com.lumina.captions.provider.asr.AzureFastAsrProvider
import com.lumina.captions.provider.asr.DeepgramAsrProvider
import com.lumina.captions.provider.asr.OpenAiCompatibleAsrProvider
import com.lumina.captions.provider.translate.AnthropicTranslator
import com.lumina.captions.provider.translate.GeminiTranslator
import com.lumina.captions.provider.translate.OpenAiCompatibleTranslator
import com.lumina.captions.provider.translate.TranslationInput
import com.lumina.captions.provider.translate.TranslationPrompt
import com.lumina.captions.provider.translate.TranslationRequest
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit

class ProviderHttpTest {
    private lateinit var server: MockWebServer
    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    @Before fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After fun tearDown() {
        server.shutdown()
    }

    private fun base(path: String = "/v1"): String = server.url(path).toString().trimEnd('/')

    private fun translationConfig(
        adapter: String,
        model: String = "test-model",
        path: String = "/v1",
        extra: Map<String, String> = emptyMap(),
    ) = ProviderConfig(
        id = 1,
        kind = AiKind.TRANSLATION,
        name = "Test",
        adapter = adapter,
        baseUrl = base(path),
        model = model,
        apiKey = "sk-test-secret-123456",
        extra = extra,
        timeoutSeconds = 20,
        maxRetries = 0,
    )

    private fun translateRequest(text: String = "こんにちは") = TranslationRequest(
        items = listOf(TranslationInput(11, text)),
        sourceLanguage = "ja",
        targetLanguage = "zh",
        contextBefore = listOf("前の文"),
        contextTranslations = listOf("前一句"),
        glossary = mapOf("Lumina" to "流光字幕"),
    )

    // -----------------------------------------------------------------------------------------
    // OpenAI-compatible translation
    // -----------------------------------------------------------------------------------------

    @Test fun openAiTranslatorSendsExpectedContractAndParsesUsage() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {"id":"chatcmpl-1","choices":[{"index":0,"finish_reason":"stop","message":{"role":"assistant",
                 "content":"{\"translations\":[{\"id\":11,\"text\":\"你好\"}]}"}}],
                 "usage":{"prompt_tokens":321,"completion_tokens":12,"total_tokens":333}}
                """.trimIndent()
            )
        )
        val config = translationConfig(Adapters.OPENAI_CHAT, extra = mapOf("jsonMode" to "true"))
        val result = OpenAiCompatibleTranslator(client).translate(config, translateRequest())
        assertEquals(listOf(11 to "你好"), result.items.map { it.id to it.text })
        assertEquals(321, result.usage.inputTokens)
        assertEquals(12, result.usage.outputTokens)

        val recorded = server.takeRequest()
        assertEquals("POST", recorded.method)
        assertEquals("/v1/chat/completions", recorded.path)
        assertEquals("Bearer sk-test-secret-123456", recorded.getHeader("Authorization"))
        val body = recorded.body.readUtf8()
        assertTrue(body.contains("\"model\":\"test-model\""))
        assertTrue(body.contains("\"response_format\":{\"type\":\"json_object\"}"))
        assertTrue(body.contains("\"max_tokens\":2048"))
        assertTrue(body.contains("\"stream\":false"))
        assertTrue(body.contains("\"role\":\"system\""))
        assertTrue(body.contains("Lumina => 流光字幕"))
        // The user payload is a JSON string inside the chat message, so its quotes are escaped.
        assertTrue(body.contains("\\\"id\\\":11"))
        assertTrue(body.contains("\\\"text\\\":\\\"こんにちは\\\""))
    }

    @Test fun openAiTranslatorFallsBackToNoJsonModeOn400() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":{"message":"response_format unsupported"}}"""))
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"choices":[{"finish_reason":"stop","message":{"content":"{\"translations\":[{\"id\":11,\"text\":\"你好\"}]}"}}],"usage":{"prompt_tokens":10,"completion_tokens":5}}"""
            )
        )
        val config = translationConfig(Adapters.OPENAI_CHAT, extra = mapOf("jsonMode" to "true"))
        val result = OpenAiCompatibleTranslator(client).translate(config, translateRequest())
        assertEquals("你好", result.items.single().text)
        val first = server.takeRequest().body.readUtf8()
        val second = server.takeRequest().body.readUtf8()
        assertTrue(first.contains("response_format"))
        assertFalse(second.contains("response_format"))
        assertTrue(second.contains("max_tokens"))
    }

    @Test fun openAiTranslatorUsesMaxCompletionTokensWhenConfigured() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"choices":[{"finish_reason":"stop","message":{"content":"{\"translations\":[{\"id\":11,\"text\":\"你好\"}]}"}}]}"""
            )
        )
        val config = translationConfig(
            Adapters.OPENAI_CHAT,
            extra = mapOf("jsonMode" to "false", "maxTokensParam" to "max_completion_tokens", "maxTokens" to "1024"),
        )
        OpenAiCompatibleTranslator(client).translate(config, translateRequest())
        val body = server.takeRequest().body.readUtf8()
        assertTrue(body.contains("\"max_completion_tokens\":1024"))
        assertFalse(body.contains("\"max_tokens\""))
        assertFalse(body.contains("response_format"))
        // Missing usage falls back to an estimate rather than 0.
    }

    @Test fun openAiTranslatorThrowsRateLimitWithRetryAfter() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(429)
                .setHeader("Retry-After", "3")
                .setBody("""{"error":{"type":"rate_limit_error","message":"slow down"}}""")
        )
        val error = runCatching {
            OpenAiCompatibleTranslator(client).translate(translationConfig(Adapters.OPENAI_CHAT), translateRequest())
        }.exceptionOrNull() as? ProviderException
        assertNotNull(error)
        assertEquals(ErrorCategory.RATE_LIMIT, error!!.category)
        assertEquals(3L, error.retryAfterSeconds)
        assertTrue(error.retryable)
    }

    @Test fun openAiTranslatorRejectsTruncatedOutput() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"choices":[{"finish_reason":"length","message":{"content":"{\"translations\":[{\"id\":11,\"text\":\"你"}}]}"""
            )
        )
        val error = runCatching {
            OpenAiCompatibleTranslator(client).translate(translationConfig(Adapters.OPENAI_CHAT), translateRequest())
        }.exceptionOrNull() as? ProviderException
        assertEquals(ErrorCategory.INVALID_RESPONSE, error?.category)
        assertTrue(error!!.message!!.contains("截断"))
    }

    @Test fun openAiTranslatorSurfacesEmbeddedHttp200Error() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody("""{"error":{"code":502,"message":"Provider returned error"}}""")
        )
        val error = runCatching {
            OpenAiCompatibleTranslator(client).translate(translationConfig(Adapters.OPENAI_CHAT), translateRequest())
        }.exceptionOrNull() as? ProviderException
        assertEquals(ErrorCategory.SERVER, error?.category)
    }

    // -----------------------------------------------------------------------------------------
    // Gemini
    // -----------------------------------------------------------------------------------------

    @Test fun geminiTranslatorSendsNativeContractAndParsesResponse() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {"candidates":[{"finishReason":"STOP","content":{"role":"model","parts":[
                  {"text":"{\"translations\":[{\"id\":11,\"text\":\"你好\"}]}","thought":false}
                ]}}],
                "usageMetadata":{"promptTokenCount":150,"candidatesTokenCount":20}}
                """.trimIndent()
            )
        )
        val config = translationConfig(Adapters.GEMINI_CHAT, model = "gemini-3.5-flash-lite", path = "")
        val result = GeminiTranslator(client).translate(config, translateRequest())
        assertEquals("你好", result.items.single().text)
        assertEquals(150, result.usage.inputTokens)
        assertEquals(20, result.usage.outputTokens)

        val recorded = server.takeRequest()
        assertEquals("/v1beta/models/gemini-3.5-flash-lite:generateContent", recorded.path)
        assertEquals("sk-test-secret-123456", recorded.getHeader("x-goog-api-key"))
        val body = recorded.body.readUtf8()
        assertTrue(body.contains("\"systemInstruction\""))
        assertTrue(body.contains("\"responseMimeType\":\"application/json\""))
        assertTrue(body.contains("\"responseJsonSchema\""))
        assertTrue(body.contains("\"maxOutputTokens\":4096"))
        assertFalse(body.contains("?key="))
    }

    @Test fun geminiTranslatorFiltersThoughtPartsAndRejectsTruncation() = runBlocking {
        val cfg = translationConfig(Adapters.GEMINI_CHAT, model = "gemini-3.5-flash-lite", path = "")
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"candidates":[{"finishReason":"STOP","content":{"parts":[{"text":"thinking...","thought":true},{"text":"{\"translations\":[{\"id\":11,\"text\":\"你好\"}]}"}]}}]}"""
            )
        )
        val ok = GeminiTranslator(client).translate(cfg, translateRequest())
        assertEquals("你好", ok.items.single().text)

        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"candidates":[{"finishReason":"MAX_TOKENS","content":{"parts":[{"text":"{\"translations\":[{\"id\":11,\"text\":\"你"}]}}]}"""
            )
        )
        val error = runCatching { GeminiTranslator(client).translate(cfg, translateRequest()) }.exceptionOrNull() as? ProviderException
        assertEquals(ErrorCategory.INVALID_RESPONSE, error?.category)
    }

    // -----------------------------------------------------------------------------------------
    // Anthropic
    // -----------------------------------------------------------------------------------------

    @Test fun anthropicTranslatorSendsStructuredOutputAndParsesUsage() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {"id":"msg_1","type":"message","role":"assistant","stop_reason":"end_turn",
                 "content":[{"type":"text","text":"{\"translations\":[{\"id\":11,\"text\":\"你好\"}]}"}],
                 "usage":{"input_tokens":210,"output_tokens":18}}
                """.trimIndent()
            )
        )
        val config = translationConfig(Adapters.ANTHROPIC_CHAT, model = "claude-haiku-5-5", path = "")
        val result = AnthropicTranslator(client).translate(config, translateRequest())
        assertEquals("你好", result.items.single().text)
        assertEquals(210, result.usage.inputTokens)
        assertEquals(18, result.usage.outputTokens)

        val recorded = server.takeRequest()
        assertEquals("/v1/messages", recorded.path)
        assertEquals("sk-test-secret-123456", recorded.getHeader("x-api-key"))
        assertEquals(AnthropicTranslator.ANTHROPIC_VERSION, recorded.getHeader("anthropic-version"))
        val body = recorded.body.readUtf8()
        assertTrue(body.contains("\"max_tokens\":8192"))
        assertTrue(body.contains("\"output_config\""))
        assertTrue(body.contains("\"type\":\"json_schema\""))
        assertTrue(body.contains("\"system\":"))
    }

    @Test fun anthropicFallsBackFromStructuredAndApiKeyAuth() = runBlocking {
        // 1) structured + x-api-key -> 401
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"type":"error","error":{"type":"authentication_error","message":"invalid x-api-key"}}"""))
        // 2) structured + bearer -> 400 (structured output unsupported by model)
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"type":"error","error":{"type":"invalid_request_error","message":"output_config unsupported"}}"""))
        // 3) prompt-only JSON + bearer -> 200
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"id":"msg_2","stop_reason":"end_turn","content":[{"type":"text","text":"{\"translations\":[{\"id\":11,\"text\":\"你好\"}]}"}],"usage":{"input_tokens":50,"output_tokens":10}}"""
            )
        )
        val config = translationConfig(Adapters.ANTHROPIC_CHAT, model = "claude-haiku-5-5", path = "")
        val result = AnthropicTranslator(client).translate(config, translateRequest())
        assertEquals("你好", result.items.single().text)

        val r1 = server.takeRequest()
        val r2 = server.takeRequest()
        val r3 = server.takeRequest()
        assertNotNull(r1.getHeader("x-api-key"))
        assertEquals("Bearer sk-test-secret-123456", r2.getHeader("Authorization"))
        assertTrue(r2.body.readUtf8().contains("output_config"))
        assertEquals("Bearer sk-test-secret-123456", r3.getHeader("Authorization"))
        assertFalse(r3.body.readUtf8().contains("output_config"))
    }

    // -----------------------------------------------------------------------------------------
    // ASR adapters
    // -----------------------------------------------------------------------------------------

    private fun wavRequest(language: String = "ja", durationMs: Long = 4000L): AsrRequest {
        val wav = File.createTempFile("lumina_test_", ".wav")
        wav.writeBytes("RIFF".toByteArray() + ByteArray(128))
        wav.deleteOnExit()
        return AsrRequest(wav, language, durationMs, sequence = 3)
    }

    @Test fun openAiAsrSendsMultipartWithVerboseJsonAndParsesSegments() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"task":"transcribe","language":"japanese","duration":4.0,"text":"こんにちは。",
                    "segments":[{"id":0,"start":0.0,"end":2.1,"text":"こんにちは。"},{"id":1,"start":2.1,"end":4.0,"text":"元気ですか。"}]}"""
            )
        )
        val config = ProviderConfig(
            id = 2, kind = AiKind.ASR, name = "Groq", adapter = Adapters.OPENAI_ASR,
            baseUrl = base("/openai/v1"), model = "whisper-large-v3-turbo", apiKey = "gsk_test_123456789",
            timeoutSeconds = 30, maxRetries = 0, prompt = "固有名詞: Lumina",
        )
        val result = OpenAiCompatibleAsrProvider(client).transcribe(config, wavRequest())
        assertEquals(2, result.segments.size)
        assertEquals("japanese", result.detectedLanguage)
        assertEquals("元気ですか。", result.segments[1].text)

        val recorded = server.takeRequest()
        assertEquals("/openai/v1/audio/transcriptions", recorded.path)
        assertEquals("Bearer gsk_test_123456789", recorded.getHeader("Authorization"))
        assertTrue(recorded.getHeader("Content-Type").orEmpty().startsWith("multipart/form-data"))
        val body = recorded.body.readUtf8()
        assertTrue(body.contains("name=\"file\"; filename="))
        assertTrue(body.contains("name=\"model\""))
        assertTrue(body.contains("whisper-large-v3-turbo"))
        assertTrue(body.contains("name=\"response_format\""))
        assertTrue(body.contains("verbose_json"))
        assertTrue(body.contains("name=\"timestamp_granularities[]\""))
        assertTrue(body.contains("name=\"language\""))
        assertTrue(body.contains("ja"))
        assertTrue(body.contains("name=\"prompt\""))
    }

    @Test fun openAiAsrFallsBackToMinimalRequestWhenVerboseJsonRejected() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":{"message":"verbose_json not supported"}}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"text":"こんにちは"}"""))
        val config = ProviderConfig(
            id = 2, kind = AiKind.ASR, name = "Custom", adapter = Adapters.OPENAI_ASR,
            baseUrl = base("/v1"), model = "whisper-1", apiKey = "sk-test-secret-123456",
            timeoutSeconds = 30, maxRetries = 0,
        )
        val result = OpenAiCompatibleAsrProvider(client).transcribe(config, wavRequest(durationMs = 3000))
        assertEquals(1, result.segments.size)
        assertEquals(3000L, result.segments[0].endMs)
        val first = server.takeRequest().body.readUtf8()
        val second = server.takeRequest().body.readUtf8()
        assertTrue(first.contains("verbose_json"))
        assertTrue(second.contains("name=\"response_format\""))
        assertTrue(second.contains("json"))
        assertFalse(second.contains("timestamp_granularities"))
        assertFalse(second.contains("name=\"prompt\""))
    }

    @Test fun openAiAsrMinimalFieldsSendsOnlyFileAndModel() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"text":"你好"}"""))
        val config = ProviderConfig(
            id = 3, kind = AiKind.ASR, name = "SiliconFlow", adapter = Adapters.OPENAI_ASR,
            baseUrl = base("/v1"), model = "FunAudioLLM/SenseVoiceSmall", apiKey = "sk-test-secret-123456",
            timeoutSeconds = 30, maxRetries = 0,
            extra = mapOf("minimalFields" to "true"),
        )
        val result = OpenAiCompatibleAsrProvider(client).transcribe(config, wavRequest("zh", 2000))
        assertEquals("你好", result.segments.single().text)
        val body = server.takeRequest().body.readUtf8()
        assertTrue(body.contains("name=\"file\""))
        assertTrue(body.contains("name=\"model\""))
        assertFalse(body.contains("response_format"))
        assertFalse(body.contains("temperature"))
        assertFalse(body.contains("language"))
        assertFalse(body.contains("timestamp_granularities"))
    }

    @Test fun deepgramSendsTokenRawWavAndMultilingualQuery() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"metadata":{"duration":3.5},"results":{"channels":[{"detected_language":"ja","alternatives":[{"transcript":"こんにちは。"}]}],"utterances":[{"start":0.1,"end":1.5,"transcript":"こんにちは。"}]}}"""
            )
        )
        val config = ProviderConfig(
            id = 4, kind = AiKind.ASR, name = "Deepgram", adapter = Adapters.DEEPGRAM_ASR,
            baseUrl = base(""), model = "nova-3", apiKey = "dg_secret_key_123456",
            timeoutSeconds = 30, maxRetries = 0,
        )
        val result = DeepgramAsrProvider(client).transcribe(config, wavRequest(language = "auto"))
        assertEquals("こんにちは。", result.segments.single().text)
        val recorded = server.takeRequest()
        assertEquals("POST", recorded.method)
        assertTrue(recorded.path!!.startsWith("/v1/listen?"))
        assertTrue(recorded.path!!.contains("model=nova-3"))
        assertTrue(recorded.path!!.contains("utterances=true"))
        assertTrue(recorded.path!!.contains("language=multi"))
        assertTrue(recorded.path!!.contains("smart_format=true"))
        assertEquals("Token dg_secret_key_123456", recorded.getHeader("Authorization"))
        assertTrue(recorded.getHeader("Content-Type").orEmpty().startsWith("audio/wav"))
        assertTrue(recorded.body.readByteArray().size > 10)
    }

    @Test fun azureFastTranscriptionSendsDefinitionAndParsesMilliseconds() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"durationMilliseconds":3000,"phrases":[{"offsetMilliseconds":100,"durationMilliseconds":1200,"text":"こんにちは。","locale":"ja-JP"}]}"""
            )
        )
        val config = ProviderConfig(
            id = 5, kind = AiKind.ASR, name = "Azure", adapter = Adapters.AZURE_FAST_ASR,
            baseUrl = base(""), model = "fast-transcription", apiKey = "az_secret_key_123456",
            timeoutSeconds = 30, maxRetries = 0, extra = mapOf("apiVersion" to "2025-10-15"),
        )
        val result = AzureFastAsrProvider(client).transcribe(config, wavRequest(language = "auto"))
        assertEquals("こんにちは。", result.segments.single().text)
        assertEquals(100L, result.segments.single().startMs)
        assertEquals(1300L, result.segments.single().endMs)
        val recorded = server.takeRequest()
        assertEquals("/speechtotext/transcriptions:transcribe?api-version=2025-10-15", recorded.path)
        assertEquals("az_secret_key_123456", recorded.getHeader("Ocp-Apim-Subscription-Key"))
        val body = recorded.body.readUtf8()
        assertTrue(body.contains("name=\"definition\""))
        assertTrue(body.contains("name=\"audio\""))
        assertTrue(body.contains("\"locales\":[]"))
        assertTrue(body.contains("\"channels\":[0]"))
    }
}
