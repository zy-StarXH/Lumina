package com.lumina.captions.provider

import com.lumina.captions.provider.asr.AliyunQwenAsrProvider
import com.lumina.captions.provider.asr.AsrRequest
import com.lumina.captions.provider.asr.AzureFastAsrProvider
import com.lumina.captions.provider.asr.DeepgramAsrProvider
import com.lumina.captions.provider.asr.GoogleV1AsrProvider
import com.lumina.captions.provider.asr.OpenAiCompatibleAsrProvider
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

class ProviderParsingTest {
    private fun request(language: String = "ja", durationMs: Long = 4000L) = AsrRequest(
        audioFile = File("unused.wav"),
        languageCode = language,
        durationMs = durationMs,
        sequence = 0,
    )

    @Test fun openAiVerboseJsonSegmentsAreOffsetInMsAndClamped() {
        val body = """
            {"task":"transcribe","language":"japanese","duration":4.2,
             "text":"こんにちは。さようなら。",
             "segments":[
               {"id":0,"start":0.0,"end":1.8,"text":" こんにちは。 "},
               {"id":1,"start":1.8,"end":4.2,"text":"さようなら。"}
             ]}
        """.trimIndent()
        val result = OpenAiCompatibleAsrProvider.parseTranscription(body, durationMs = 5000, requestedLanguage = "auto")
        assertEquals("japanese", result.detectedLanguage)
        assertEquals(4200L, result.durationMs)
        assertEquals(2, result.segments.size)
        assertEquals(0L, result.segments[0].startMs)
        assertEquals(1800L, result.segments[0].endMs)
        assertEquals("こんにちは。", result.segments[0].text)
        assertEquals("さようなら。", result.segments[1].text)
    }

    @Test fun openAiPlainJsonFallsBackToSingleSegment() {
        val result = OpenAiCompatibleAsrProvider.parseTranscription(
            """{"text":"Hello world"}""", durationMs = 2500, requestedLanguage = "en",
        )
        assertEquals("en", result.detectedLanguage)
        assertEquals(1, result.segments.size)
        assertEquals(0L, result.segments[0].startMs)
        assertEquals(2500L, result.segments[0].endMs)
        assertEquals("Hello world", result.segments[0].text)
    }

    @Test fun openAiEmptyTextReturnsNoSegments() {
        val result = OpenAiCompatibleAsrProvider.parseTranscription("""{"text":""}""", 3000, "ja")
        assertTrue(result.segments.isEmpty())
    }

    @Test(expected = ProviderException::class)
    fun openAiNonJsonThrows() {
        OpenAiCompatibleAsrProvider.parseTranscription("<html>bad gateway</html>", 1000, "ja")
    }

    @Test fun deepgramUtterancesAreParsed() {
        val body = """
            {"metadata":{"duration":4.4},
             "results":{"channels":[{"detected_language":"ja","alternatives":[{"transcript":"こんにちは。","words":[]}]}],
               "utterances":[{"start":0.2,"end":1.9,"transcript":"こんにちは。"},
                             {"start":2.0,"end":4.1,"transcript":"元気ですか。"}]}}
        """.trimIndent()
        val result = DeepgramAsrProvider.parseResponse(body, request(durationMs = 5000))
        assertEquals("ja", result.detectedLanguage)
        assertEquals(4400L, result.durationMs)
        assertEquals(2, result.segments.size)
        assertEquals(200L, result.segments[0].startMs)
        assertEquals(1900L, result.segments[0].endMs)
        assertEquals("元気ですか。", result.segments[1].text)
    }

    @Test fun deepgramFallsBackToWordsWhenUtterancesMissing() {
        val body = """
            {"metadata":{"duration":3.0},
             "results":{"channels":[{"alternatives":[{"transcript":"hello world again","words":[
               {"word":"hello","punctuated_word":"Hello","start":0.1,"end":0.4},
               {"word":"world","punctuated_word":"world","start":0.45,"end":0.8},
               {"word":"again","punctuated_word":"again","start":2.1,"end":2.5}
             ]}]}]}}
        """.trimIndent()
        val result = DeepgramAsrProvider.parseResponse(body, request(language = "en", durationMs = 3000))
        assertEquals(2, result.segments.size)
        assertEquals("Hello world", result.segments[0].text)
        assertEquals("again", result.segments[1].text)
        assertTrue(result.segments[1].startMs >= 2000L)
    }

    @Test fun googleV1ResultEndTimesBecomeSequentialSegments() {
        val body = """
            {"results":[
              {"alternatives":[{"transcript":"大家好。","confidence":0.98}],"resultEndTime":"1.600s","languageCode":"zh-CN"},
              {"alternatives":[{"transcript":"欢迎收看。"}],"resultEndTime":"3.250s","languageCode":"zh-CN"}
            ]}
        """.trimIndent()
        val result = GoogleV1AsrProvider.parseResponse(body, request("zh", 4000))
        assertEquals("zh-CN", result.detectedLanguage)
        assertEquals(2, result.segments.size)
        assertEquals(0L, result.segments[0].startMs)
        assertEquals(1600L, result.segments[0].endMs)
        assertEquals(1600L, result.segments[1].startMs)
        assertEquals(3250L, result.segments[1].endMs)
        assertEquals("欢迎收看。", result.segments[1].text)
    }

    @Test fun azureFastPhrasesUseMilliseconds() {
        val body = """
            {"durationMilliseconds":4200,
             "combinedPhrases":[{"text":"こんにちは。元気ですか。","channel":0}],
             "phrases":[
               {"channel":0,"offsetMilliseconds":80,"durationMilliseconds":1800,"text":"こんにちは。","locale":"ja-JP","confidence":0.95},
               {"channel":0,"offsetMilliseconds":2000,"durationMilliseconds":2100,"text":"元気ですか。","locale":"ja-JP","confidence":0.91}
             ]}
        """.trimIndent()
        val result = AzureFastAsrProvider.parseResponse(body, request("auto", 5000))
        assertEquals("ja-JP", result.detectedLanguage)
        assertEquals(4200L, result.durationMs)
        assertEquals(2, result.segments.size)
        assertEquals(80L, result.segments[0].startMs)
        assertEquals(1880L, result.segments[0].endMs)
        assertEquals(2000L, result.segments[1].startMs)
        assertEquals(4100L, result.segments[1].endMs)
    }

    @Test fun azureCombinedPhrasesFallbackWhenNoPhrases() {
        val body = """{"durationMilliseconds":2000,"combinedPhrases":[{"text":"Hello there."}],"phrases":[]}"""
        val result = AzureFastAsrProvider.parseResponse(body, request("en", 2000))
        assertEquals(1, result.segments.size)
        assertEquals("Hello there.", result.segments[0].text)
        assertEquals(2000L, result.segments[0].endMs)
    }

    @Test fun aliyunQwenChatResponseUsesChunkDuration() {
        val body = """
            {"choices":[{"message":{"role":"assistant","content":"こんにちは、元気ですか。"}}],
             "usage":{"prompt_tokens":120,"completion_tokens":20}}
        """.trimIndent()
        val result = AliyunQwenAsrProvider.parseResponse(body, request("ja", 3200))
        assertEquals(1, result.segments.size)
        assertEquals("こんにちは、元気ですか。", result.segments[0].text)
        assertEquals(0L, result.segments[0].startMs)
        assertEquals(3200L, result.segments[0].endMs)
        assertEquals("ja", result.detectedLanguage)
    }

    @Test fun httpErrorClassification() {
        val auth = classifyHttpError(401, """{"error":{"message":"Incorrect API key provided"}}""")
        assertEquals(ErrorCategory.AUTH, auth.category)
        assertFalse(auth.retryable)
        assertTrue(auth.message.orEmpty().contains("401"))

        assertEquals(ErrorCategory.PAYMENT, classifyHttpError(402, "insufficient balance").category)
        assertEquals(ErrorCategory.FORBIDDEN, classifyHttpError(403, "forbidden").category)
        assertEquals(ErrorCategory.BAD_REQUEST, classifyHttpError(400, """{"error":{"message":"bad model"}}""").category)
        assertEquals(ErrorCategory.BAD_REQUEST, classifyHttpError(404, "not found").category)
        assertEquals(ErrorCategory.TIMEOUT, classifyHttpError(408, "").category)
        assertEquals(ErrorCategory.BAD_REQUEST, classifyHttpError(413, "too large").category)
        assertEquals(ErrorCategory.SERVER, classifyHttpError(500, "oops").category)
        assertEquals(ErrorCategory.SERVER, classifyHttpError(529, "overloaded").category)
        assertTrue(classifyHttpError(503, "down").retryable)
    }

    @Test fun rateLimitVsQuotaOn429() {
        val quota = classifyHttpError(429, """{"error":{"type":"insufficient_quota","message":"You exceeded your current quota"}}""")
        assertEquals(ErrorCategory.QUOTA, quota.category)
        assertFalse(quota.retryable)
        val chineseQuota = classifyHttpError(429, """{"error":{"code":"1113","message":"余额不足"}}""")
        assertEquals(ErrorCategory.QUOTA, chineseQuota.category)

        val rate = classifyHttpError(429, """{"error":{"type":"rate_limit_error","message":"Rate limit reached"}}""", "7")
        assertEquals(ErrorCategory.RATE_LIMIT, rate.category)
        assertTrue(rate.retryable)
        assertEquals(7L, rate.retryAfterSeconds)
    }

    @Test fun retryAfterSupportsSecondsAndHttpDate() {
        assertEquals(12L, parseRetryAfterSeconds("12"))
        assertEquals(60L, parseRetryAfterSeconds("999"))
        assertNull(parseRetryAfterSeconds("not-a-date"))
        val now = ZonedDateTime.of(2026, 12, 21, 12, 0, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli()
        val future = DateTimeFormatter.RFC_1123_DATE_TIME.format(ZonedDateTime.of(2026, 12, 21, 12, 0, 15, 0, ZoneOffset.UTC))
        assertEquals(15L, parseRetryAfterSeconds(future, now))
    }

    @Test fun secretsAreRedactedFromErrors() {
        val raw = "Authorization: Bearer abcdef123456 failed with sk-proj-ABCDEF1234567890 and api_key=supersecret"
        val clean = redactSecrets(raw)
        assertFalse(clean.contains("abcdef123456"))
        assertFalse(clean.contains("sk-proj-ABCDEF1234567890"))
        assertFalse(clean.contains("supersecret"))
        assertTrue(clean.contains("***"))
    }

    @Test fun embeddedErrorsAreDetectedInHttp200Bodies() {
        val minimax = LUMINA_JSON.parseToJsonElement(
            """{"base_resp":{"status_code":1008,"status_msg":"insufficient balance"}}"""
        ) as JsonObject
        val mmError = checkEmbeddedError(minimax)
        assertNotNull(mmError)
        assertEquals(ErrorCategory.PAYMENT, mmError!!.category)

        val minimaxAuth = LUMINA_JSON.parseToJsonElement(
            """{"base_resp":{"status_code":1004,"status_msg":"authorization failed"}}"""
        ) as JsonObject
        assertEquals(ErrorCategory.AUTH, checkEmbeddedError(minimaxAuth)!!.category)

        val openRouter = LUMINA_JSON.parseToJsonElement(
            """{"error":{"code":502,"message":"Provider returned error"}}"""
        ) as JsonObject
        val orError = checkEmbeddedError(openRouter)
        assertNotNull(orError)
        assertEquals(ErrorCategory.SERVER, orError!!.category)

        val ok = LUMINA_JSON.parseToJsonElement("""{"choices":[{"message":{"content":"ok"}}]}""") as JsonObject
        assertNull(checkEmbeddedError(ok))
    }

    @Test fun modelListParsing() {
        val body = """{"object":"list","data":[{"id":"deepseek-flash"},{"id":"deepseek-v4-pro"},{"id":"deepseek-flash"}]}"""
        assertEquals(listOf("deepseek-flash", "deepseek-v4-pro"), parseOpenAiModelIds(body))
        assertEquals(listOf("a", "b"), parseOpenAiModelIds("""[{"name":"b"},{"name":"a"}]"""))
        assertTrue(parseOpenAiModelIds("not json").isEmpty())
    }
}
