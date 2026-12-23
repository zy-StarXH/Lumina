package com.lumina.captions.provider.translate

import com.lumina.captions.domain.model.Adapters
import com.lumina.captions.domain.model.AiKind
import com.lumina.captions.domain.model.ProviderConfig
import com.lumina.captions.provider.ErrorCategory
import com.lumina.captions.provider.ProviderException
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class OpenCodeGoTest {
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

    private fun config(
        baseUrl: String = server.url("/inference/go/openai/v1").toString().trimEnd('/'),
        model: String = "claude-haiku-5-5",
        key: String = "oc_sk_test_secret",
        customHeaders: Map<String, String> = emptyMap(),
        extra: Map<String, String> = mapOf("jsonMode" to "true"),
    ) = ProviderConfig(
        id = 1,
        kind = AiKind.TRANSLATION,
        name = "OpenCode Go",
        adapter = Adapters.OPENCODE_GO_CHAT,
        baseUrl = baseUrl,
        model = model,
        apiKey = key,
        customHeaders = customHeaders,
        extra = extra,
        timeoutSeconds = 20,
        maxRetries = 0,
    )

    private fun request() = TranslationRequest(
        items = listOf(TranslationInput(11, "Hello everyone")),
        sourceLanguage = "en",
        targetLanguage = "zh",
    )

    private fun chatResponse(content: String = """{"translations":[{"id":11,"text":"大家好"}]}"""): String =
        """{"id":"chatcmpl-1","choices":[{"index":0,"message":{"role":"assistant","content":${quote(content)}},"finish_reason":"stop"}],"usage":{"prompt_tokens":42,"completion_tokens":17,"total_tokens":59}}"""

    private fun quote(text: String): String = "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    @Test fun normalizeBaseUrlAcceptsDocumentedRoots() {
        assertEquals(
            "https://opencode.ai/inference/go/openai/v1",
            OpenCodeGoTranslator.normalizeBaseUrl(""),
        )
        assertEquals(
            "https://opencode.ai/inference/go/openai/v1",
            OpenCodeGoTranslator.normalizeBaseUrl("https://opencode.ai/inference/go"),
        )
        assertEquals(
            "https://opencode.ai/inference/go/openai/v1",
            OpenCodeGoTranslator.normalizeBaseUrl("https://opencode.ai/inference/go/"),
        )
        assertEquals(
            "https://opencode.ai/inference/go/openai/v1",
            OpenCodeGoTranslator.normalizeBaseUrl("https://opencode.ai/inference/go/openai"),
        )
        assertEquals(
            "https://opencode.ai/inference/go/openai/v1",
            OpenCodeGoTranslator.normalizeBaseUrl("https://opencode.ai/inference/go/openai/v1/"),
        )
        assertEquals(
            "https://proxy.example.com/v1",
            OpenCodeGoTranslator.normalizeBaseUrl("https://proxy.example.com/v1"),
        )
    }

    @Test fun sendsOpenCodeNativeHeadersAndParsesTranslation() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody(chatResponse()))
        val translator = OpenCodeGoTranslator(client)
        val result = translator.translate(config(), request())

        assertEquals(listOf(TranslatedItem(11, "大家好")), result.items)
        assertEquals(42, result.usage.inputTokens)
        assertEquals(17, result.usage.outputTokens)

        val recorded = server.takeRequest()
        assertEquals("POST", recorded.method)
        assertEquals("/inference/go/openai/v1/chat/completions", recorded.path)
        assertEquals("Bearer oc_sk_test_secret", recorded.getHeader("Authorization"))
        assertEquals(OpenCodeGoTranslator.USER_AGENT, recorded.getHeader("User-Agent"))
        assertEquals(OpenCodeGoTranslator.SESSION_HEADER, recorded.getHeader("x-opencode-session"))
        val body = recorded.body.readUtf8()
        assertTrue(body.contains("\"model\":\"claude-haiku-5-5\""))
        assertTrue(body.contains("\"response_format\":{\"type\":\"json_object\"}"))
        assertTrue(body.contains("\"stream\":false"))
    }

    @Test fun shorthandBaseUrlIsNormalizedBeforeRequest() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody(chatResponse()))
        val shortBase = server.url("/inference/go").toString().trimEnd('/')
        OpenCodeGoTranslator(client).translate(config(baseUrl = shortBase), request())
        assertEquals("/inference/go/openai/v1/chat/completions", server.takeRequest().path)
    }

    @Test fun userCustomHeadersOverrideDefaults() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody(chatResponse()))
        val cfg = config(
            customHeaders = mapOf(
                "User-Agent" to "MyClient/2.0",
                "x-opencode-session" to "custom-session",
                "X-Trace" to "lumina-test",
            )
        )
        OpenCodeGoTranslator(client).translate(cfg, request())
        val recorded = server.takeRequest()
        assertEquals("MyClient/2.0", recorded.getHeader("User-Agent"))
        assertEquals("custom-session", recorded.getHeader("x-opencode-session"))
        assertEquals("lumina-test", recorded.getHeader("X-Trace"))
    }

    @Test fun jsonMode400FallsBackWithoutResponseFormat() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":{"message":"response_format unsupported"}}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody(chatResponse()))
        val result = OpenCodeGoTranslator(client).translate(config(), request())
        assertEquals("大家好", result.items.single().text)
        val first = server.takeRequest()
        assertTrue(first.body.readUtf8().contains("response_format"))
        val second = server.takeRequest()
        assertFalse(second.body.readUtf8().contains("response_format"))
    }

    @Test fun listModelsAndTestConnectionUseOpenAiModelsEndpoint() = runBlocking {
        val modelsJson = """{"object":"list","data":[{"id":"claude-haiku-5-5"},{"id":"gpt-5.6-luna"},{"id":"deepseek-v4.1-flash"}]}"""
        server.enqueue(MockResponse().setResponseCode(200).setBody(modelsJson))
        val translator = OpenCodeGoTranslator(client)
        val models = translator.listModels(config())
        assertEquals(listOf("claude-haiku-5-5", "deepseek-v4.1-flash", "gpt-5.6-luna"), models)
        val recorded = server.takeRequest()
        assertEquals("/inference/go/openai/v1/models", recorded.path)
        assertEquals("Bearer oc_sk_test_secret", recorded.getHeader("Authorization"))
        assertEquals(OpenCodeGoTranslator.USER_AGENT, recorded.getHeader("User-Agent"))

        server.enqueue(MockResponse().setResponseCode(200).setBody(modelsJson))
        val test = translator.testConnection(config())
        assertTrue(test.ok)
        assertTrue(test.message.contains("3"))
        assertEquals(3, test.models.size)
        assertEquals("/inference/go/openai/v1/models", server.takeRequest().path)
    }

    @Test fun deepSeekModelDefaultsToThinkingDisabledAndJsonModeEnabled() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody(chatResponse()))
        // No jsonMode/disableThinking extras: OpenCodeGoTranslator fills both defaults.
        OpenCodeGoTranslator(client).translate(
            config(model = "deepseek-v4.1-flash-fast", extra = emptyMap()),
            request(),
        )
        val body = server.takeRequest().body.readUtf8()
        assertTrue("thinking should be disabled by default for DeepSeek", body.contains("\"thinking\":{\"type\":\"disabled\"}"))
        assertTrue(body.contains("\"response_format\":{\"type\":\"json_object\"}"))
        assertTrue(body.contains("\"model\":\"deepseek-v4.1-flash-fast\""))
    }

    @Test fun claudeModelDoesNotSendThinkingByDefault() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody(chatResponse()))
        OpenCodeGoTranslator(client).translate(config(model = "claude-haiku-5-5"), request())
        val body = server.takeRequest().body.readUtf8()
        assertFalse("Claude rejects the thinking field", body.contains("\"thinking\""))
    }

    @Test fun explicitDisableThinkingFalseIsRespected() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody(chatResponse()))
        OpenCodeGoTranslator(client).translate(
            config(
                model = "deepseek-v4.1-flash-fast",
                extra = mapOf("jsonMode" to "true", "disableThinking" to "false"),
            ),
            request(),
        )
        val body = server.takeRequest().body.readUtf8()
        assertFalse(body.contains("\"thinking\""))
    }

    @Test fun thinkingRejected400FallsBackWithoutThinking() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":{"message":"thinking unsupported"}}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody(chatResponse()))
        val result = OpenCodeGoTranslator(client).translate(
            config(model = "claude-haiku-5-5", extra = mapOf("jsonMode" to "true", "disableThinking" to "true")),
            request(),
        )
        assertEquals("大家好", result.items.single().text)
        val first = server.takeRequest().body.readUtf8()
        assertTrue(first.contains("\"thinking\""))
        val second = server.takeRequest().body.readUtf8()
        assertFalse(second.contains("\"thinking\""))
        assertTrue("JSON mode should survive thinking fallback", second.contains("\"response_format\""))
    }

    @Test fun missingKeyIsRejectedLocally() = runBlocking {
        try {
            OpenCodeGoTranslator(client).translate(config(key = ""), request())
            fail("Expected ProviderException")
        } catch (e: ProviderException) {
            assertEquals(ErrorCategory.CONFIG, e.category)
            assertNotNull(e.message)
            assertTrue(server.requestCount == 0)
        }
    }

    @Test fun authErrorIsClassified() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"message":"invalid api key"}}"""))
        try {
            OpenCodeGoTranslator(client).translate(config(), request())
            fail("Expected ProviderException")
        } catch (e: ProviderException) {
            assertEquals(ErrorCategory.AUTH, e.category)
        }
    }
}
