package com.lumina.captions.provider

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

enum class ErrorCategory(val labelZh: String) {
    AUTH("鉴权失败"),
    PAYMENT("额度/付费问题"),
    FORBIDDEN("权限不足"),
    RATE_LIMIT("触发限流"),
    QUOTA("配额耗尽"),
    SERVER("服务端错误"),
    TIMEOUT("请求超时"),
    NETWORK("网络错误"),
    BAD_REQUEST("请求被拒绝"),
    TRUNCATED("输出被截断"),
    INVALID_RESPONSE("响应解析失败"),
    CONFIG("配置不完整"),
    BUDGET("超出消费上限"),
    CANCELLED("已取消"),
    UNKNOWN("未知错误"),
}

class ProviderException(
    val category: ErrorCategory,
    message: String,
    val httpCode: Int? = null,
    val retryAfterSeconds: Long? = null,
    cause: Throwable? = null,
) : Exception(message, cause) {
    val retryable: Boolean
        get() = category in setOf(
            ErrorCategory.RATE_LIMIT,
            ErrorCategory.SERVER,
            ErrorCategory.TIMEOUT,
            ErrorCategory.NETWORK,
        )
}

/** Removes anything token-like from server error strings before they reach UI or logs. */
fun redactSecrets(input: String): String {
    if (input.isEmpty()) return input
    var out = input
    out = Regex("(?i)Bearer\\s+[A-Za-z0-9._\\-]{6,}").replace(out, "Bearer ***")
    out = Regex("\\bsk-[A-Za-z0-9_\\-]{6,}").replace(out, "sk-***")
    out = Regex("\\bAIza[0-9A-Za-z_\\-]{10,}").replace(out, "AIza***")
    out = Regex("(?i)(x-api-key|api[_-]?key|authorization|token)(\\s*[:=]\\s*)[^\\s,;\"}]+")
        .replace(out, "$1$2***")
    return out.take(400)
}

/** Extracts a human-readable message from the common provider error envelopes. */
fun extractApiErrorMessage(body: String): String {
    if (body.isBlank()) return ""
    val parsed = runCatching { Json.parseToJsonElement(body) }.getOrNull()
    val raw = when (parsed) {
        is JsonObject -> {
            val error = parsed["error"]
            val baseResp = parsed["base_resp"] as? JsonObject
            when (error) {
                is JsonObject -> error["message"]?.stringOrNull()
                    ?: error["code"]?.stringOrNull()
                    ?: error["type"]?.stringOrNull()
                is JsonPrimitive -> error.contentOrNull
                else -> parsed["message"]?.stringOrNull()
                    ?: parsed["msg"]?.stringOrNull()
                    ?: parsed["err_msg"]?.stringOrNull()
                    ?: baseResp?.get("status_msg")?.stringOrNull()
                    ?: parsed["detail"]?.stringOrNull()
                    ?: parsed["error_msg"]?.stringOrNull()
            }
        }
        else -> null
    } ?: body.lineSequence().firstOrNull().orEmpty()
    return redactSecrets(raw).trim().take(180)
}

private fun JsonElement.stringOrNull(): String? = (this as? JsonPrimitive)?.contentOrNull

/** Parses `Retry-After` given either as delay-seconds or an HTTP-date. */
fun parseRetryAfterSeconds(raw: String?, nowMs: Long = System.currentTimeMillis()): Long? {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return null
    text.toLongOrNull()?.let { return it.coerceIn(0L, 60L) }
    return runCatching {
        val target = ZonedDateTime.parse(text, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
        ((target - nowMs + 999) / 1000).coerceIn(0L, 60L)
    }.getOrNull()
}

/**
 * Some gateways report logical failures inside a HTTP 200 body (OpenRouter upstream errors,
 * MiniMax `base_resp`, 429-style quota codes). Returns a classified exception when found.
 */
fun checkEmbeddedError(root: JsonObject): ProviderException? {
    val baseResp = root["base_resp"] as? JsonObject
    val statusCode = baseResp?.get("status_code")?.stringOrNull()?.toIntOrNull()
    if (statusCode != null && statusCode != 0) {
        val message = baseResp["status_msg"]?.stringOrNull() ?: "MiniMax 返回错误码 $statusCode"
        val category = when (statusCode) {
            1000, 1001, 1004 -> ErrorCategory.AUTH
            1008, 1113 -> ErrorCategory.PAYMENT
            1002 -> ErrorCategory.RATE_LIMIT
            1013, 1033 -> ErrorCategory.SERVER
            else -> ErrorCategory.UNKNOWN
        }
        return ProviderException(category, "服务返回错误（$statusCode）：${redactSecrets(message).take(150)}")
    }
    val error = root["error"] ?: return null
    if (error is JsonPrimitive && (error.contentOrNull.isNullOrBlank() || error.contentOrNull == "null")) return null
    val errObj = error as? JsonObject
    val message = when {
        errObj != null -> errObj["message"]?.stringOrNull() ?: errObj["code"]?.stringOrNull() ?: "服务返回错误"
        error is JsonPrimitive -> error.contentOrNull ?: "服务返回错误"
        else -> "服务返回错误"
    }
    val type = (errObj?.get("type")?.stringOrNull() ?: "").lowercase()
    val code = (errObj?.get("code")?.stringOrNull() ?: "").lowercase()
    val lower = "$type $code $message".lowercase()
    val numericCode = code.toIntOrNull()
    val category = when {
        numericCode == 401 -> ErrorCategory.AUTH
        numericCode == 402 -> ErrorCategory.PAYMENT
        numericCode == 403 -> ErrorCategory.FORBIDDEN
        numericCode == 429 -> ErrorCategory.RATE_LIMIT
        numericCode != null && numericCode in 500..599 -> ErrorCategory.SERVER
        errObj == null && error !is JsonPrimitive -> ErrorCategory.UNKNOWN
        listOf("invalid_api_key", "authentication", "unauthorized", "1000", "1001", "1004").any { it in lower } -> ErrorCategory.AUTH
        listOf("insufficient_quota", "quota", "balance", "billing", "credit", "1008", "1113", "余额", "额度").any { it in lower } -> ErrorCategory.QUOTA
        listOf("rate_limit", "rate limit", "too_many_requests", "1002").any { it in lower } -> ErrorCategory.RATE_LIMIT
        listOf("server_error", "overloaded", "unavailable", "timeout", "1013", "1033").any { it in lower } -> ErrorCategory.SERVER
        else -> ErrorCategory.UNKNOWN
    }
    return ProviderException(category, "服务返回错误：${redactSecrets(message).take(160)}")
}

fun classifyHttpError(code: Int, body: String, retryAfterRaw: String? = null): ProviderException {
    val detail = extractApiErrorMessage(body)
    val suffix = if (detail.isBlank()) "" else "：$detail"
    val lower = body.lowercase()
    val retryAfter = parseRetryAfterSeconds(retryAfterRaw)
    return when {
        code == 400 -> ProviderException(
            ErrorCategory.BAD_REQUEST, "请求参数被拒绝 (400)$suffix", code
        )
        code == 401 -> ProviderException(
            ErrorCategory.AUTH, "API Key 无效或已过期 (401)$suffix", code
        )
        code == 402 -> ProviderException(
            ErrorCategory.PAYMENT, "账户余额不足或需要付费 (402)$suffix", code
        )
        code == 403 -> ProviderException(
            ErrorCategory.FORBIDDEN, "无权访问该模型或服务 (403)$suffix", code
        )
        code == 404 -> ProviderException(
            ErrorCategory.BAD_REQUEST, "接口地址或模型不存在 (404)$suffix", code
        )
        code == 408 -> ProviderException(
            ErrorCategory.TIMEOUT, "服务端请求超时 (408)$suffix", code, retryAfter
        )
        code == 413 -> ProviderException(
            ErrorCategory.BAD_REQUEST, "音频文件过大，请缩短分段长度 (413)$suffix", code
        )
        code == 429 -> {
            val quotaLike = listOf(
                "insufficient_quota", "quota", "billing", "balance", "credit", "余额", "配额", "额度",
            ).any { it in lower }
            if (quotaLike) {
                ProviderException(
                    ErrorCategory.QUOTA,
                    "账户配额或余额已耗尽，请检查服务商账单 (429)$suffix",
                    code,
                    retryAfter,
                )
            } else {
                ProviderException(
                    ErrorCategory.RATE_LIMIT,
                    "请求过于频繁，已触发限流 (429)$suffix",
                    code,
                    retryAfter,
                )
            }
        }
        code in 500..599 -> ProviderException(
            ErrorCategory.SERVER, "服务商暂时不可用 ($code)$suffix", code, retryAfter
        )
        else -> ProviderException(
            ErrorCategory.UNKNOWN, "请求失败 ($code)$suffix", code, retryAfter
        )
    }
}
