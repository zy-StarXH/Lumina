package com.lumina.captions.provider.translate

import com.lumina.captions.domain.model.Adapters
import com.lumina.captions.domain.model.AiKind
import com.lumina.captions.domain.model.ProviderConfig
import com.lumina.captions.domain.model.ProviderTemplates
import com.lumina.captions.provider.ErrorCategory
import com.lumina.captions.provider.LUMINA_JSON
import com.lumina.captions.provider.ProviderException
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class AnthropicTruncationTest {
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

    private fun config(extra: Map<String, String> = emptyMap()) = ProviderConfig(
        id = 1,
        kind = AiKind.TRANSLATION,
        name = "Claude",
        adapter = Adapters.ANTHROPIC_CHAT,
        baseUrl = server.url("").toString().trimEnd('/'),
        model = "claude-haiku-5-5",
        apiKey = "sk-ant-test",
        extra = extra,
        timeoutSeconds = 20,
        maxRetries = 0,
    )

    private fun request(ids: List<Int>) = TranslationRequest(
        items = ids.map { TranslationInput(it, "Source line $it") },
        sourceLanguage = "ja",
        targetLanguage = "zh",
        contextBefore = listOf("Earlier source"),
        contextTranslations = listOf("Earlier translation"),
    )

    private fun truncatedResponse(): MockResponse = MockResponse().setResponseCode(200).setBody(
        """{"id":"msg_t","type":"message","role":"assistant","stop_reason":"max_tokens","content":[{"type":"text","text":"{\"translations\":[{\"id\":1,\"text\":\"部分"}],"usage":{"input_tokens":900,"output_tokens":8192}}"""
    )

    private fun successResponse(id: Int, text: String, input: Int = 100, output: Int = 20): MockResponse {
        val content = """{"translations":[{"id":$id,"text":"$text"}]}"""
        val escaped = content.replace("\"", "\\\"")
        return MockResponse().setResponseCode(200).setBody(
            """{"id":"msg_ok","type":"message","role":"assistant","stop_reason":"end_turn","content":[{"type":"text","text":"$escaped"}],"usage":{"input_tokens":$input,"output_tokens":$output}}"""
        )
    }

    private fun cueTexts(requestBody: String): List<String> {
        val root = LUMINA_JSON.parseToJsonElement(requestBody).jsonObject
        val content = root["messages"]!!.jsonArray[0].jsonObject["content"]!!.jsonPrimitive.content
        val user = LUMINA_JSON.parseToJsonElement(content).jsonObject
        return user["cues"]!!.jsonArray.map { it.jsonObject["text"]!!.jsonPrimitive.content }
    }

    @Test fun splitsBatchInHalfWhenClaudeTruncatesAndMergesUsage() = runBlocking {
        server.enqueue(truncatedResponse())
        server.enqueue(successResponse(1, "第一句", input = 60, output = 12))
        server.enqueue(successResponse(2, "第二句", input = 70, output = 14))

        val result = AnthropicTranslator(client).translate(config(), request(listOf(1, 2)))

        assertEquals(listOf(1 to "第一句", 2 to "第二句"), result.items.map { it.id to it.text })
        assertEquals(130, result.usage.inputTokens)
        assertEquals(26, result.usage.outputTokens)

        val first = server.takeRequest()
        val firstBody = first.body.readUtf8()
        assertEquals("/v1/messages", first.path)
        assertTrue(firstBody.contains("\"max_tokens\":8192"))
        assertEquals(listOf("Source line 1", "Source line 2"), cueTexts(firstBody))

        val secondBody = server.takeRequest().body.readUtf8()
        assertEquals(listOf("Source line 1"), cueTexts(secondBody))
        assertTrue(secondBody.contains("\"max_tokens\":8192"))

        val thirdBody = server.takeRequest().body.readUtf8()
        assertEquals(listOf("Source line 2"), cueTexts(thirdBody))
        assertTrue("right half gets left source as context", thirdBody.contains("Source line 1"))
        assertTrue("right half gets left translation as context", thirdBody.contains("第一句"))
    }

    @Test fun singleCueBoostsMaxTokensOnceBeforeFailing() = runBlocking {
        server.enqueue(truncatedResponse())
        server.enqueue(successResponse(1, "恢复成功", input = 40, output = 9))

        val result = AnthropicTranslator(client).translate(
            config(extra = mapOf(ProviderTemplates.KEY_MAX_TOKENS to "1024")),
            request(listOf(1)),
        )

        assertEquals("恢复成功", result.items.single().text)
        val first = server.takeRequest().body.readUtf8()
        val second = server.takeRequest().body.readUtf8()
        assertTrue(first.contains("\"max_tokens\":1024"))
        assertTrue(second.contains("\"max_tokens\":2048"))
    }

    @Test fun configuredMaxTokensIsRespectedAndCapped() = runBlocking {
        server.enqueue(successResponse(1, "好"))
        AnthropicTranslator(client).translate(
            config(extra = mapOf(ProviderTemplates.KEY_MAX_TOKENS to "4096")),
            request(listOf(1)),
        )
        assertTrue(server.takeRequest().body.readUtf8().contains("\"max_tokens\":4096"))

        server.enqueue(successResponse(1, "好"))
        AnthropicTranslator(client).translate(
            config(extra = mapOf(ProviderTemplates.KEY_MAX_TOKENS to "999999")),
            request(listOf(1)),
        )
        assertTrue(server.takeRequest().body.readUtf8().contains("\"max_tokens\":16384"))
    }

    @Test fun singleCueStillTruncatedAfterBoostReportsTruncatedError() = runBlocking {
        server.enqueue(truncatedResponse())
        server.enqueue(truncatedResponse())
        try {
            AnthropicTranslator(client).translate(config(), request(listOf(3)))
            fail("Expected ProviderException")
        } catch (e: ProviderException) {
            assertEquals(ErrorCategory.TRUNCATED, e.category)
            assertTrue(e.message.orEmpty(), e.message.orEmpty().contains("16384"))
        }
        assertEquals(2, server.requestCount)
    }
}
