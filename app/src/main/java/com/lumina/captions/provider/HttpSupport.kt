package com.lumina.captions.provider

import com.lumina.captions.domain.model.ProviderConfig
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException

val LUMINA_JSON: Json = Json {
    ignoreUnknownKeys = true
    isLenient = true
    explicitNulls = false
    encodeDefaults = true
}

val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
val WAV_MEDIA_TYPE = "audio/wav".toMediaType()

/** Network classes that never contain a request body or credentials. */
private val REDACTED_HEADERS = setOf("authorization", "x-api-key", "ocp-apim-subscription-key", "api-key")

/**
 * Returns a derived client with provider-specific timeouts. Custom headers are attached per request.
 * There is intentionally no logging interceptor: request headers contain API keys.
 */
fun OkHttpClient.forProvider(config: ProviderConfig): OkHttpClient {
    val timeout = config.timeoutSeconds.coerceIn(10, 600).toLong()
    return newBuilder()
        .callTimeout(timeout, TimeUnit.SECONDS)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(timeout, TimeUnit.SECONDS)
        .writeTimeout(timeout, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()
}

fun Request.Builder.withCommonHeaders(config: ProviderConfig): Request.Builder {
    header("Accept", "application/json")
    config.customHeaders.forEach { (name, value) ->
        if (name.isNotBlank() && name.lowercase() !in REDACTED_HEADERS) {
            header(name.trim(), value.trim())
        }
    }
    return this
}

fun jsonBody(json: String): RequestBody = json.toRequestBody(JSON_MEDIA_TYPE)

/** Cancellable await for OkHttp's async queue; cancelling the coroutine cancels the HTTP call. */
suspend fun Call.awaitResponse(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { runCatching { cancel() } }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (cont.isActive) {
                cont.resumeWithException(e.toProviderNetworkException())
            }
        }

        override fun onResponse(call: Call, response: Response) {
            if (cont.isActive) {
                cont.resumeWith(Result.success(response))
            } else {
                runCatching { response.close() }
            }
        }
    })
}

fun IOException.toProviderNetworkException(): ProviderException = when (this) {
    is SocketTimeoutException -> ProviderException(
        ErrorCategory.TIMEOUT, "请求超时，请检查网络或增大超时时间", cause = this
    )
    else -> ProviderException(
        ErrorCategory.NETWORK, "网络连接失败：${redactSecrets(message ?: "unknown")}", cause = this
    )
}

/** Reads the body and throws a classified [ProviderException] for non-2xx responses. */
suspend fun Response.bodyOrThrow(): String {
    val text = body?.string().orEmpty()
    if (!isSuccessful) {
        throw classifyHttpError(code, text, header("Retry-After"))
    }
    return text
}

/** Parses OpenAI-style `{ "data": [ { "id": "..." } ] }` lists. */
fun parseOpenAiModelIds(body: String): List<String> = runCatching {
    val root = LUMINA_JSON.parseToJsonElement(body)
    val data = root.let { it as? kotlinx.serialization.json.JsonObject }?.get("data")
        ?: (root as? kotlinx.serialization.json.JsonArray)
    when (data) {
        is kotlinx.serialization.json.JsonArray -> data.mapNotNull { element ->
            val obj = element as? kotlinx.serialization.json.JsonObject
            (obj?.get("id") ?: obj?.get("name") ?: element)?.let {
                (it as? kotlinx.serialization.json.JsonPrimitive)?.content
            }
        }
        else -> emptyList()
    }
}.getOrDefault(emptyList()).distinct().sorted()
