package com.lumina.captions.provider.translate

import com.lumina.captions.provider.ErrorCategory
import com.lumina.captions.provider.LUMINA_JSON
import com.lumina.captions.provider.ProviderException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class TranslationParserTest {

    @Test fun parsesStandardTranslationsArray() {
        val raw = """{"translations":[{"id":11,"text":"你好"},{"id":12,"text":"世界"}]}"""
        val items = TranslationParser.parse(raw, listOf(11, 12))
        assertEquals(listOf(TranslatedItem(11, "你好"), TranslatedItem(12, "世界")), items)
    }

    @Test fun parsesFencedJsonWithCommentary() {
        val raw = "Here is the result:\n```json\n{\"translations\":[{\"id\":1,\"text\":\"早安\"}]}\n```\nHope this helps."
        val items = TranslationParser.parse(raw, listOf(1))
        assertEquals(listOf(TranslatedItem(1, "早安")), items)
    }

    @Test fun parsesBareArrayOfObjects() {
        val raw = """[{"id":2,"translation":"第二句"},{"id":1,"text":"第一句"}]"""
        val items = TranslationParser.parse(raw, listOf(1, 2))
        assertEquals(listOf(TranslatedItem(1, "第一句"), TranslatedItem(2, "第二句")), items)
    }

    @Test fun parsesBareArrayOfStringsInOrder() {
        val raw = """["第一句","第二句"]"""
        val items = TranslationParser.parse(raw, listOf(7, 8))
        assertEquals(listOf(TranslatedItem(7, "第一句"), TranslatedItem(8, "第二句")), items)
    }

    @Test fun parsesIdKeyedObject() {
        val raw = """{"10":"甲","20":"乙"}"""
        val items = TranslationParser.parse(raw, listOf(20, 10))
        assertEquals(listOf(TranslatedItem(20, "乙"), TranslatedItem(10, "甲")), items)
    }

    @Test fun renumberedIdsAreAlignedByOrderWhenCountMatches() {
        val raw = """{"translations":[{"id":1,"text":"一"},{"id":2,"text":"二"}]}"""
        val items = TranslationParser.parse(raw, listOf(101, 102))
        assertEquals(listOf(TranslatedItem(101, "一"), TranslatedItem(102, "二")), items)
    }

    @Test fun singleCueFallsBackToPlainText() {
        assertEquals(listOf(TranslatedItem(5, "你好世界")), TranslationParser.parse("你好世界", listOf(5)))
        assertEquals(listOf(TranslatedItem(5, "你好世界")), TranslationParser.parse("\"你好世界\"", listOf(5)))
    }

    @Test fun multipleCuesFallBackToLinePerCue() {
        val items = TranslationParser.parse("第一行\n第二行\n第三行", listOf(1, 2, 3))
        assertEquals(3, items.size)
        assertEquals("第三行", items[2].text)
        assertEquals(3, items[2].id)
    }

    @Test fun missingCueThrowsInvalidResponse() {
        try {
            TranslationParser.parse("""{"translations":[{"id":1,"text":"只有一条"}]}""", listOf(1, 2))
            fail("Expected ProviderException")
        } catch (e: ProviderException) {
            assertEquals(ErrorCategory.INVALID_RESPONSE, e.category)
        }
    }

    @Test fun brokenJsonForMultipleCuesThrows() {
        try {
            TranslationParser.parse("""{"translations":[{"id":1,"text":"截断了""", listOf(1, 2))
            fail("Expected ProviderException")
        } catch (e: ProviderException) {
            assertEquals(ErrorCategory.INVALID_RESPONSE, e.category)
        }
    }

    @Test fun emptyExpectedIdsReturnsEmpty() {
        assertTrue(TranslationParser.parse("anything", emptyList()).isEmpty())
    }

    @Test fun promptIncludesGlossaryContextAndJsonContract() {
        val request = TranslationRequest(
            items = listOf(TranslationInput(11, "Luminaはすごい"), TranslationInput(12, "今日は晴れ")),
            sourceLanguage = "ja",
            targetLanguage = "zh",
            contextBefore = listOf("前の文"),
            contextTranslations = listOf("前一句"),
            glossary = mapOf("Lumina" to "流光字幕"),
            customPrompt = "保留语气词",
        )
        val built = TranslationPrompt.build(request)
        assertTrue(built.system.contains("Japanese"))
        assertTrue(built.system.contains("Chinese (Simplified)"))
        assertTrue(built.system.contains("Lumina => 流光字幕"))
        assertTrue(built.system.contains("exactly 2 entries"))
        assertTrue(built.system.contains("11, 12"))
        assertTrue(built.system.contains("保留语气词"))
        assertTrue(built.system.contains("JSON"))
        val user = LUMINA_JSON.parseToJsonElement(built.user) as JsonObject
        val cues = user["cues"]!!.jsonArray
        assertEquals(2, cues.size)
        assertEquals(11, cues[0].jsonObject["id"]!!.jsonPrimitive.content.toInt())
        assertEquals("Luminaはすごい", cues[0].jsonObject["text"]!!.jsonPrimitive.content)
        assertEquals("前の文", user["previous_source_context"]!!.jsonArray[0].jsonPrimitive.content)
        assertEquals("前一句", user["previous_translation_context"]!!.jsonArray[0].jsonPrimitive.content)
        assertEquals("流光字幕", user["glossary"]!!.jsonObject["Lumina"]!!.jsonPrimitive.content)
        assertFalse(built.system.contains("```"))
    }

    @Test fun promptMentionsAutoDetectAndEnglishTarget() {
        val built = TranslationPrompt.build(
            TranslationRequest(
                items = listOf(TranslationInput(1, "こんにちは")),
                sourceLanguage = "auto",
                targetLanguage = "en",
            )
        )
        assertTrue(built.system.contains("detected source language"))
        assertTrue(built.system.contains("English"))
        assertEquals("en", built.system.substringAfter("into ").substringBefore(" (").lowercase().let { if (it.contains("english")) "en" else it })
    }
}
