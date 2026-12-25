package com.lumina.captions.domain.subtitle

import com.lumina.captions.domain.model.CueStatus
import com.lumina.captions.domain.model.SubtitleCue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleFormatterTest {
    private val cues = listOf(
        SubtitleCue(id = 1, taskId = 1, index = 0, startMs = 0, endMs = 1500, text = "こんにちは", translation = "你好", status = CueStatus.TRANSLATED),
        SubtitleCue(id = 2, taskId = 1, index = 1, startMs = 1500, endMs = 3200, text = "さようなら", translation = "", status = CueStatus.TRANSCRIBED),
        SubtitleCue(id = 3, taskId = 1, index = 2, startMs = 3_600_000, endMs = 3_602_500, text = "one line\nsecond", translation = "第一行\n第二行", status = CueStatus.TRANSLATED),
    )

    @Test fun timestampFormatsAreCorrect() {
        assertEquals("00:00:00,000", SubtitleFormatter.srtTime(0))
        assertEquals("00:00:01,500", SubtitleFormatter.srtTime(1500))
        assertEquals("01:02:03,004", SubtitleFormatter.srtTime(3_723_004))
        assertEquals("01:02:03.004", SubtitleFormatter.vttTime(3_723_004))
        assertEquals("1:02:03.00", SubtitleFormatter.assTime(3_723_004))
        assertEquals("1:02:03.00", SubtitleFormatter.assTime(3_723_009))
        assertEquals("01:00:00", SubtitleFormatter.clockTime(3_600_000))
    }

    @Test fun parseTimecodeAcceptsCommonForms() {
        assertEquals(3_723_004L, SubtitleFormatter.parseTimecode("01:02:03,004"))
        assertEquals(3_723_004L, SubtitleFormatter.parseTimecode("01:02:03.004"))
        assertEquals(62_500L, SubtitleFormatter.parseTimecode("01:02.5"))
        assertEquals(62_500L, SubtitleFormatter.parseTimecode("62.5"))
        assertEquals(0L, SubtitleFormatter.parseTimecode("0"))
        assertNull(SubtitleFormatter.parseTimecode(""))
        assertNull(SubtitleFormatter.parseTimecode("abc"))
        assertNull(SubtitleFormatter.parseTimecode("00:61:00"))
        assertNull(SubtitleFormatter.parseTimecode("-1"))
        assertNull(SubtitleFormatter.parseTimecode("1:2:3:4"))
    }

    @Test fun srtBilingualIncludesBothAndSkipsNothing() {
        val srt = SubtitleFormatter.formatSrt(cues, ExportContent.BILINGUAL)
        assertTrue(srt.startsWith("1\n00:00:00,000 --> 00:00:01,500\nこんにちは\r\n你好\n\n"))
        assertTrue(srt.contains("2\n00:00:01,500 --> 00:00:03,200\nさようなら\n\n"))
        assertTrue(srt.contains("3\n01:00:00,000 --> 01:00:02,500\none line\r\nsecond\r\n第一行\r\n第二行"))
    }

    @Test fun srtTranslationSkipsUntranslatedCue() {
        val srt = SubtitleFormatter.formatSrt(cues, ExportContent.TRANSLATION)
        assertTrue(srt.startsWith("1\n"))
        assertTrue(srt.contains("你好"))
        assertFalse(srt.contains("さようなら"))
        assertTrue(srt.contains("2\n01:00:00,000"))
        assertEquals(2, SubtitleFormatter.visibleCues(cues, ExportContent.TRANSLATION).size)
        assertEquals(3, SubtitleFormatter.visibleCues(cues, ExportContent.SOURCE).size)
        assertEquals(3, SubtitleFormatter.visibleCues(cues, ExportContent.BILINGUAL).size)
    }

    @Test fun vttHasHeaderAndDotTimestamps() {
        val vtt = SubtitleFormatter.formatVtt(cues, ExportContent.SOURCE)
        assertTrue(vtt.startsWith("WEBVTT\n\n"))
        assertTrue(vtt.contains("00:00:00.000 --> 00:00:01.500"))
        assertFalse(vtt.contains("你好"))
    }

    @Test fun assHasHeaderStylesAndDialogue() {
        val ass = SubtitleFormatter.formatAss(cues, ExportContent.BILINGUAL)
        assertTrue(ass.contains("[Script Info]"))
        assertTrue(ass.contains("[V4+ Styles]"))
        assertTrue(ass.contains("Style: Default"))
        assertTrue(ass.contains("Dialogue: 0,0:00:00.00,0:00:01.50,Default,,0,0,0,,こんにちは\\N你好"))
        assertTrue(ass.contains("one line\\Nsecond\\N第一行\\N第二行"))
        assertEquals(3, Regex("^Dialogue:", RegexOption.MULTILINE).findAll(ass).count())
    }

    @Test fun txtIsTimestamped() {
        val txt = SubtitleFormatter.formatTxt(cues, ExportContent.SOURCE)
        assertEquals("[00:00:00] こんにちは\n[00:00:01] さようなら\n[01:00:00] one line / second\n", txt)
    }

    @Test fun jsonContainsStructuredCuesPerMode() {
        val json = SubtitleFormatter.formatJson(cues, ExportContent.BILINGUAL, exportedAt = 1234L)
        val root = Json.parseToJsonElement(json).jsonObject
        assertEquals("lumina-subtitles", root["format"]!!.jsonPrimitive.content)
        assertEquals(1, root["version"]!!.jsonPrimitive.content.toInt())
        assertEquals("BILINGUAL", root["contentMode"]!!.jsonPrimitive.content)
        assertEquals(1234L, root["exportedAt"]!!.jsonPrimitive.content.toLong())
        assertEquals(3, root["cueCount"]!!.jsonPrimitive.content.toInt())
        val arr = root["cues"]!!.jsonArray
        assertEquals(3, arr.size)
        val first = arr[0].jsonObject
        assertEquals(0, first["startMs"]!!.jsonPrimitive.content.toInt())
        assertEquals(1500, first["endMs"]!!.jsonPrimitive.content.toInt())
        assertEquals("こんにちは", first["source"]!!.jsonPrimitive.content)
        assertEquals("你好", first["translation"]!!.jsonPrimitive.content)

        val translationJson = Json.parseToJsonElement(SubtitleFormatter.formatJson(cues, ExportContent.TRANSLATION, 1L)).jsonObject
        assertEquals(2, translationJson["cueCount"]!!.jsonPrimitive.content.toInt())
        val firstTr = translationJson["cues"]!!.jsonArray[0].jsonObject
        assertEquals("你好", firstTr["text"]!!.jsonPrimitive.content)
        assertFalse(firstTr.containsKey("source"))

        val sourceJson = Json.parseToJsonElement(SubtitleFormatter.formatJson(cues, ExportContent.SOURCE, 1L)).jsonObject
        assertEquals(3, sourceJson["cueCount"]!!.jsonPrimitive.content.toInt())
    }

    @Test fun clipsInvalidTimingAndSorts() {
        val bad = listOf(
            SubtitleCue(id = 5, taskId = 1, index = 5, startMs = 2000, endMs = 1000, text = "late", translation = "晚"),
            SubtitleCue(id = 4, taskId = 1, index = 4, startMs = -50, endMs = 500, text = "early", translation = "早"),
        )
        val srt = SubtitleFormatter.formatSrt(bad, ExportContent.SOURCE)
        assertTrue(srt.indexOf("early") < srt.indexOf("late"))
        assertTrue(srt.startsWith("1\n00:00:00,000 --> 00:00:00,500\nearly"))
    }

    @Test fun emptyExportIsBlank() {
        assertEquals("", SubtitleFormatter.formatSrt(emptyList(), ExportContent.SOURCE))
        assertEquals("", SubtitleFormatter.formatTxt(emptyList(), ExportContent.SOURCE))
        assertTrue(SubtitleFormatter.formatVtt(emptyList(), ExportContent.SOURCE).startsWith("WEBVTT"))
        assertEquals(0, (Json.parseToJsonElement(SubtitleFormatter.formatJson(emptyList(), ExportContent.SOURCE, 0L)) as JsonObject)["cues"]!!.jsonArray.size)
    }

    @Test fun positiveOffsetShiftsAllFormatsAndDropsNegativeOverflow() {
        val small = listOf(
            SubtitleCue(id = 1, taskId = 1, index = 0, startMs = 200, endMs = 900, text = "早句", translation = "早句译"),
            SubtitleCue(id = 2, taskId = 1, index = 1, startMs = 2_000, endMs = 3_000, text = "次句", translation = "次句译"),
        )
        // +1500 ms: first becomes 1700..2400, second 3500..4500
        val srt = SubtitleFormatter.build(small, ExportFormat.SRT, ExportContent.BILINGUAL, offsetMs = 1_500L)
        assertTrue(srt.contains("00:00:01,700 --> 00:00:02,400"))
        assertTrue(srt.contains("00:00:03,500 --> 00:00:04,500"))
        val vtt = SubtitleFormatter.build(small, ExportFormat.VTT, ExportContent.TRANSLATION, offsetMs = 1_500L)
        assertTrue(vtt.contains("00:00:03.500 --> 00:00:04.500"))
        val ass = SubtitleFormatter.build(small, ExportFormat.ASS, ExportContent.TRANSLATION, offsetMs = 1_500L)
        assertTrue(ass.contains("0:00:03.50,0:00:04.50"))
        val json = SubtitleFormatter.build(small, ExportFormat.JSON, ExportContent.TRANSLATION, offsetMs = 1_500L)
        val arr = Json.parseToJsonElement(json).jsonObject["cues"]!!.jsonArray
        assertEquals(3500L, arr[1].jsonObject["startMs"]!!.jsonPrimitive.content.toLong())
        val txt = SubtitleFormatter.build(small, ExportFormat.TXT, ExportContent.SOURCE, offsetMs = 1_500L)
        assertTrue(txt.contains("[00:00:03]"))

        // -1000 ms: first cue (200..900) ends at -100 -> dropped entirely; second starts at 1000.
        val shifted = SubtitleFormatter.visibleCues(small, ExportContent.SOURCE, offsetMs = -1_000L)
        assertEquals(1, shifted.size)
        assertEquals("次句", shifted.single().second)
        assertEquals(1_000L, shifted.single().first.startMs)

        // -2100 ms: second (2000..3000) becomes -100..900 -> clamped start to 0.
        val clamped = SubtitleFormatter.visibleCues(small, ExportContent.SOURCE, offsetMs = -2_100L)
        assertEquals(1, clamped.size)
        assertEquals(0L, clamped.single().first.startMs)
        assertEquals(900L, clamped.single().first.endMs)
    }

    @Test fun defaultZeroOffsetMatchesLegacyOutput() {
        val a = SubtitleFormatter.build(cues, ExportFormat.SRT, ExportContent.BILINGUAL, exportedAt = 123L)
        val b = SubtitleFormatter.build(cues, ExportFormat.SRT, ExportContent.BILINGUAL, exportedAt = 123L, offsetMs = 0L)
        assertEquals(a, b)
    }
}
