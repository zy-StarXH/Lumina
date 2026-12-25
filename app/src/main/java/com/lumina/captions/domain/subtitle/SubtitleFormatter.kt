package com.lumina.captions.domain.subtitle

import com.lumina.captions.domain.model.SubtitleCue
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.Locale

enum class ExportFormat(val labelZh: String, val extension: String, val mimeType: String) {
    SRT("SRT 字幕", "srt", "application/x-subrip"),
    ASS("ASS 特效字幕", "ass", "text/x-ssa"),
    VTT("WebVTT 字幕", "vtt", "text/vtt"),
    TXT("纯文本", "txt", "text/plain"),
    JSON("JSON 结构化", "json", "application/json"),
}

enum class ExportContent(val labelZh: String) {
    SOURCE("仅原文"),
    TRANSLATION("仅译文"),
    BILINGUAL("双语")
}

/**
 * Pure Kotlin subtitle formatters shared by the editor export flow and JVM unit tests.
 * All times are milliseconds; invalid/blank cues are skipped for the selected content mode.
 */
object SubtitleFormatter {

    fun build(
        cues: List<SubtitleCue>,
        format: ExportFormat,
        content: ExportContent,
        exportedAt: Long = System.currentTimeMillis(),
        offsetMs: Long = 0L,
    ): String = when (format) {
        ExportFormat.SRT -> formatSrt(cues, content, offsetMs)
        ExportFormat.ASS -> formatAss(cues, content, offsetMs)
        ExportFormat.VTT -> formatVtt(cues, content, offsetMs)
        ExportFormat.TXT -> formatTxt(cues, content, offsetMs)
        ExportFormat.JSON -> formatJson(cues, content, exportedAt, offsetMs)
    }

    /** Applies [offsetMs] before clamping; cues whose end lands at or before 0 are dropped. */
    fun visibleCues(
        cues: List<SubtitleCue>,
        content: ExportContent,
        offsetMs: Long = 0L,
    ): List<Pair<SubtitleCue, String>> {
        return cues.mapNotNull { cue ->
            val rawStart = cue.startMs + offsetMs
            val rawEnd = cue.endMs + offsetMs
            if (rawEnd <= 0L) return@mapNotNull null
            val text = textFor(cue, content) ?: return@mapNotNull null
            val start = rawStart.coerceIn(0L, rawEnd)
            cue.copy(startMs = start, endMs = rawEnd) to text
        }.sortedWith(compareBy({ it.first.startMs }, { it.first.index }))
    }

    fun textFor(cue: SubtitleCue, content: ExportContent): String? {
        val source = cue.text.trim().replace("\r\n", "\n")
        val translation = cue.translation.trim().replace("\r\n", "\n")
        val text = when (content) {
            ExportContent.SOURCE -> source
            ExportContent.TRANSLATION -> translation
            ExportContent.BILINGUAL -> listOf(source, translation).filter { it.isNotEmpty() }.joinToString("\n")
        }
        return text.ifBlank { null }
    }

    fun formatSrt(cues: List<SubtitleCue>, content: ExportContent, offsetMs: Long = 0L): String {
        val visible = visibleCues(cues, content, offsetMs)
        if (visible.isEmpty()) return ""
        return buildString {
            visible.forEachIndexed { i, (cue, text) ->
                append(i + 1).append('\n')
                append(srtTime(cue.startMs)).append(" --> ").append(srtTime(cue.endMs)).append('\n')
                append(text.replace("\n", "\r\n")).append("\n\n")
            }
        }.trimEnd() + "\n"
    }

    fun formatVtt(cues: List<SubtitleCue>, content: ExportContent, offsetMs: Long = 0L): String {
        val visible = visibleCues(cues, content, offsetMs)
        return buildString {
            append("WEBVTT\n\n")
            visible.forEachIndexed { i, (cue, text) ->
                append(i + 1).append('\n')
                append(vttTime(cue.startMs)).append(" --> ").append(vttTime(cue.endMs)).append('\n')
                append(text).append("\n\n")
            }
        }.trimEnd() + "\n"
    }

    fun formatAss(cues: List<SubtitleCue>, content: ExportContent, offsetMs: Long = 0L): String {
        val visible = visibleCues(cues, content, offsetMs)
        return buildString {
            append("[Script Info]\n")
            append("Title: Lumina Captions Export\n")
            append("ScriptType: v4.00+\n")
            append("WrapStyle: 0\n")
            append("ScaledBorderAndShadow: yes\n")
            append("PlayResX: 1920\n")
            append("PlayResY: 1080\n\n")
            append("[V4+ Styles]\n")
            append("Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, ")
            append("Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, ")
            append("Shadow, Alignment, MarginL, MarginR, MarginV, Encoding\n")
            append("Style: Default,Noto Sans CJK SC,54,&H00FFFFFF,&H000000FF,&H00101010,&H80000000,")
            append("0,0,0,0,100,100,0,0,1,2.5,1,2,60,60,48,1\n\n")
            append("[Events]\n")
            append("Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n")
            visible.forEach { (cue, text) ->
                val assText = text.replace("\\", "\\\\")
                    .replace("{", "\\{")
                    .replace("}", "\\}")
                    .replace("\n", "\\N")
                append("Dialogue: 0,").append(assTime(cue.startMs)).append(',')
                    .append(assTime(cue.endMs)).append(",Default,,0,0,0,,")
                    .append(assText).append('\n')
            }
        }
    }

    fun formatTxt(cues: List<SubtitleCue>, content: ExportContent, offsetMs: Long = 0L): String {
        val visible = visibleCues(cues, content, offsetMs)
        if (visible.isEmpty()) return ""
        return buildString {
            visible.forEach { (cue, text) ->
                append('[').append(clockTime(cue.startMs)).append("] ")
                append(text.replace("\n", " / ")).append('\n')
            }
        }
    }

    fun formatJson(cues: List<SubtitleCue>, content: ExportContent, exportedAt: Long = System.currentTimeMillis(), offsetMs: Long = 0L): String {
        val visible = visibleCues(cues, content, offsetMs)
        val root = buildJsonObject {
            put("format", "lumina-subtitles")
            put("version", 1)
            put("contentMode", content.name)
            put("exportedAt", exportedAt)
            put("cueCount", visible.size)
            put("cues", buildJsonArray {
                visible.forEachIndexed { i, (cue, text) ->
                    add(buildJsonObject {
                        put("index", i + 1)
                        put("startMs", cue.startMs)
                        put("endMs", cue.endMs)
                        when (content) {
                            ExportContent.SOURCE -> put("text", cue.text.trim())
                            ExportContent.TRANSLATION -> put("text", cue.translation.trim())
                            ExportContent.BILINGUAL -> {
                                put("source", cue.text.trim())
                                put("translation", cue.translation.trim())
                                put("text", text)
                            }
                        }
                    })
                }
            })
        }
        return kotlinx.serialization.json.Json { prettyPrint = true }
            .encodeToString(JsonObject.serializer(), root) + "\n"
    }

    fun srtTime(ms: Long): String {
        val t = ms.coerceAtLeast(0L)
        val h = t / 3_600_000
        val m = (t % 3_600_000) / 60_000
        val s = (t % 60_000) / 1000
        val milli = t % 1000
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", h, m, s, milli)
    }

    fun vttTime(ms: Long): String = srtTime(ms).replace(',', '.')

    fun assTime(ms: Long): String {
        val t = ms.coerceAtLeast(0L)
        val h = t / 3_600_000
        val m = (t % 3_600_000) / 60_000
        val s = (t % 60_000) / 1000
        val centi = (t % 1000) / 10
        return String.format(Locale.US, "%d:%02d:%02d.%02d", h, m, s, centi)
    }

    fun clockTime(ms: Long): String {
        val t = ms.coerceAtLeast(0L)
        val h = t / 3_600_000
        val m = (t % 3_600_000) / 60_000
        val s = (t % 60_000) / 1000
        return String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
    }

    /** Parses "HH:MM:SS,mmm", "MM:SS.mmm" or plain seconds into milliseconds; null if invalid. */
    fun parseTimecode(input: String): Long? {
        val text = input.trim().replace(',', '.')
        if (text.isEmpty()) return null
        text.toDoubleOrNull()?.let { seconds ->
            if (seconds < 0 || seconds > 359_999.0) return null
            return (seconds * 1000.0).toLong()
        }
        val parts = text.split(':')
        if (parts.size !in 2..3) return null
        val nums = parts.map { it.toDoubleOrNull() ?: return null }
        if (nums.any { it < 0 }) return null
        val (h, m, s) = when (nums.size) {
            3 -> Triple(nums[0], nums[1], nums[2])
            else -> Triple(0.0, nums[0], nums[1])
        }
        if (m >= 60 || s >= 60) return null
        return ((h * 3600 + m * 60 + s) * 1000.0).toLong()
    }
}
