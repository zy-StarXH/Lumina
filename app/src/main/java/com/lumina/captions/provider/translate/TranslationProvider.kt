package com.lumina.captions.provider.translate

import com.lumina.captions.domain.model.ConnectionTestResult
import com.lumina.captions.domain.model.Languages
import com.lumina.captions.domain.model.ProviderConfig
import com.lumina.captions.provider.ErrorCategory
import com.lumina.captions.provider.LUMINA_JSON
import com.lumina.captions.provider.ProviderException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

data class TranslationInput(
    val id: Int,
    val text: String,
)

data class TranslationRequest(
    val items: List<TranslationInput>,
    val sourceLanguage: String,
    val targetLanguage: String,
    /** Recent finalized source lines, oldest first, for pronoun/terminology continuity. */
    val contextBefore: List<String> = emptyList(),
    /** Recent finalized translations, aligned with contextBefore when available. */
    val contextTranslations: List<String> = emptyList(),
    val glossary: Map<String, String> = emptyMap(),
    val customPrompt: String = "",
)

data class TranslatedItem(
    val id: Int,
    val text: String,
)

data class TokenUsage(
    val inputTokens: Int,
    val outputTokens: Int,
) {
    companion object {
        /** Rough fallback when a provider omits usage; documented as an estimate in the UI. */
        fun estimate(inputText: String, outputText: String): TokenUsage = TokenUsage(
            inputTokens = (inputText.length / 3.0).toInt().coerceAtLeast(1),
            outputTokens = (outputText.length / 2.0).toInt().coerceAtLeast(1),
        )
    }
}

data class TranslationResult(
    val items: List<TranslatedItem>,
    val usage: TokenUsage,
)

interface TranslationProvider {
    val adapterId: String

    suspend fun translate(config: ProviderConfig, request: TranslationRequest): TranslationResult

    suspend fun testConnection(config: ProviderConfig): ConnectionTestResult

    suspend fun listModels(config: ProviderConfig): List<String> = emptyList()
}

object TranslationPrompt {
    const val JSON_ONLY_HINT =
        "Output ONLY the JSON object, with no markdown fence, no commentary and no extra keys."

    data class Built(
        val system: String,
        val user: String,
    )

    fun build(request: TranslationRequest): Built {
        val source = if (request.sourceLanguage == "auto") {
            "the detected source language"
        } else {
            val lang = Languages.byCode(request.sourceLanguage)
            "${lang.englishName} (${lang.labelZh})"
        }
        val targetLang = Languages.byCode(request.targetLanguage)
        val target = "${targetLang.englishName} (${targetLang.labelZh})"
        val ids = request.items.joinToString(", ") { it.id.toString() }
        val system = buildString {
            append("You are a professional subtitle translator. ")
            append("Translate each subtitle cue from $source into $target. ")
            append("Rules:\n")
            append("1. Produce natural, concise spoken-language subtitles that fit on screen comfortably.\n")
            append("2. Translate every cue independently: never merge, split, omit, reorder or renumber cues.\n")
            append("3. Keep names, numbers, honorifics and terminology accurate. Apply the glossary strictly when a term appears.\n")
            append("4. Use the provided previous context only for continuity (pronouns, tone, names); never output context lines again.\n")
            append("5. Preserve the original meaning and tone; do not add explanations, notes, quotes or pinyin/romaji.\n")
            append("6. Return valid JSON exactly in this shape: ")
            append("{\"translations\":[{\"id\":<cue id>,\"text\":\"<translation>\"}]}. ")
            append("The array must contain exactly ${request.items.size} entries with ids: $ids.\n")
            if (request.glossary.isNotEmpty()) {
                append("7. Glossary (source term => required translation): ")
                append(request.glossary.entries.joinToString("; ") { "${it.key} => ${it.value}" })
                append("\n")
            }
            if (request.customPrompt.isNotBlank()) {
                append("Additional user instructions: ${request.customPrompt.trim()}\n")
            }
            append(JSON_ONLY_HINT)
        }
        val user = buildJsonObject {
            if (request.contextBefore.isNotEmpty()) {
                put("previous_source_context", buildJsonArray {
                    request.contextBefore.forEach { add(JsonPrimitive(it)) }
                })
            }
            if (request.contextTranslations.isNotEmpty()) {
                put("previous_translation_context", buildJsonArray {
                    request.contextTranslations.forEach { add(JsonPrimitive(it)) }
                })
            }
            if (request.glossary.isNotEmpty()) {
                putJsonObject("glossary") {
                    request.glossary.forEach { (key, value) -> put(key, value) }
                }
            }
            put("cues", buildJsonArray {
                request.items.forEach { item ->
                    add(buildJsonObject {
                        put("id", item.id)
                        put("text", item.text)
                    })
                }
            })
            put("target_language", "$target")
        }
        return Built(system, LUMINA_JSON.encodeToString(JsonObject.serializer(), user))
    }
}

object TranslationParser {
    private val json = LUMINA_JSON

    /**
     * Parses model output into one translation per input cue, tolerating markdown fences,
     * {"translations":[...]}, bare arrays, id-keyed objects and (for a single cue) plain text.
     * Throws INVALID_RESPONSE when a cue is missing so the gateway can retry.
     */
    fun parse(raw: String, expectedIds: List<Int>): List<TranslatedItem> {
        if (expectedIds.isEmpty()) return emptyList()
        val cleaned = stripFence(raw)
        val elements = buildList {
            extractJsonCandidates(cleaned).forEach { candidate ->
                runCatching { json.parseToJsonElement(candidate) }.getOrNull()?.let { add(it) }
            }
        }
        for (element in elements) {
            val mapped = mapElement(element)
            if (mapped.isNotEmpty()) {
                val ordered = alignToExpected(mapped, expectedIds) ?: continue
                return ordered
            }
        }
        // Some models ignore JSON instructions; accept plain text only in unambiguous cases.
        val plainCandidates = listOf(cleaned, raw)
            .map { it.trim().trim('"').trim() }
            .filter { it.isNotEmpty() && !it.startsWith("{") && !it.startsWith("[") }
        if (expectedIds.size == 1) {
            val text = plainCandidates.firstOrNull { it.length <= 1200 }
            if (text != null) return listOf(TranslatedItem(expectedIds.first(), text))
        }
        val lines = plainCandidates.firstOrNull()
            ?.lineSequence()?.map { it.trim() }?.filter { it.isNotEmpty() }?.toList().orEmpty()
        if (lines.size == expectedIds.size && lines.none { it.startsWith("{") || it.startsWith("[") }) {
            return expectedIds.mapIndexed { index, id -> TranslatedItem(id, lines[index].trim('"')) }
        }
        throw ProviderException(ErrorCategory.INVALID_RESPONSE, "翻译响应无法解析为有效 JSON，请检查模型是否支持 JSON 输出")
    }

    private fun stripFence(raw: String): String {
        var text = raw.trim()
        if (text.startsWith("```")) {
            text = text.removePrefix("```json").removePrefix("```JSON").removePrefix("```")
            val closing = text.lastIndexOf("```")
            if (closing >= 0) text = text.substring(0, closing)
        }
        return text.trim()
    }

    private fun extractJsonCandidates(text: String): List<String> {
        val candidates = LinkedHashSet<String>()
        candidates += text
        val objStart = text.indexOf('{')
        val arrStart = text.indexOf('[')
        val start = listOf(objStart, arrStart).filter { it >= 0 }.minOrNull()
        if (start != null) {
            val endObj = text.lastIndexOf('}')
            val endArr = text.lastIndexOf(']')
            val end = maxOf(endObj, endArr)
            if (end > start) candidates += text.substring(start, end + 1)
            // Handle a leading brace followed by a trailing array or vice versa.
            val firstChar = text[start]
            val closeChar = if (firstChar == '{') '}' else ']'
            val matchingEnd = text.lastIndexOf(closeChar)
            if (matchingEnd > start) candidates += text.substring(start, matchingEnd + 1)
        }
        return candidates.toList()
    }

    private fun mapElement(element: JsonElement): Map<Int, String> {
        val result = LinkedHashMap<Int, String>()
        when (element) {
            is JsonArray -> {
                element.forEachIndexed { index, item ->
                    when (item) {
                        is JsonObject -> {
                            val id = item.intId() ?: (index + 1)
                            val text = item.textValue()
                            if (!text.isNullOrBlank()) result[id] = text.trim()
                        }
                        is JsonPrimitive -> {
                            val text = item.contentOrNull?.trim().orEmpty()
                            if (text.isNotEmpty()) result[index + 1] = text
                        }
                        else -> Unit
                    }
                }
            }
            is JsonObject -> {
                val nested = element["translations"] ?: element["items"] ?: element["results"]
                if (nested is JsonArray) return mapElement(nested)
                if (nested is JsonObject) return mapElement(nested)
                // {"17": "text", ...} or {"17": {"text": "..."}}
                element.forEach { (key, value) ->
                    val id = key.trim().toIntOrNull() ?: return@forEach
                    when (value) {
                        is JsonPrimitive -> value.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }?.let { result[id] = it }
                        is JsonObject -> value.textValue()?.trim()?.takeIf { it.isNotEmpty() }?.let { result[id] = it }
                        else -> Unit
                    }
                }
                // {"id": 17, "text": "..."} single object
                if (result.isEmpty()) {
                    val id = element.intId()
                    val text = element.textValue()
                    if (id != null && !text.isNullOrBlank()) result[id] = text.trim()
                }
            }
            else -> Unit
        }
        return result
    }

    private fun alignToExpected(mapped: Map<Int, String>, expectedIds: List<Int>): List<TranslatedItem>? {
        val exact = expectedIds.map { id -> mapped[id]?.let { TranslatedItem(id, it) } }
        if (exact.all { it != null }) return exact.filterNotNull()
        // Models occasionally renumber ids 1..N. Only reorder when the count matches exactly.
        if (mapped.size == expectedIds.size) {
            val ordered = mapped.values.toList()
            if (mapped.keys.none { it in expectedIds } || mapped.keys.sorted() == (1..expectedIds.size).toList()) {
                return expectedIds.mapIndexed { index, id -> TranslatedItem(id, ordered[index]) }
            }
        }
        return null
    }

    private fun JsonObject.intId(): Int? = when (val value = this["id"]) {
        is JsonPrimitive -> value.intOrNull ?: value.contentOrNull?.trim()?.toIntOrNull()
        else -> null
    }

    private fun JsonObject.textValue(): String? {
        val keys = listOf("text", "translation", "translated", "target", "content")
        for (key in keys) {
            val value = this[key] as? JsonPrimitive ?: continue
            val content = value.contentOrNull
            if (!content.isNullOrBlank()) return content
        }
        return null
    }
}
