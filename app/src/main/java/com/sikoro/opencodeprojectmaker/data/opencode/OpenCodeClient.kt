package com.sikoro.opencodeprojectmaker.data.opencode

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class ModelInfo(
    val id: String,
    val providerId: String,
    val label: String,
    val isFree: Boolean,
    val contextLength: Long? = null
) {
    val key: String get() = "$providerId/$id"
}

data class ProviderInfo(val id: String, val name: String, val models: List<ModelInfo>)

class OpenCodeException(message: String, val httpCode: Int? = null, cause: Throwable? = null) :
    Exception(message, cause)

class OpenCodeClient(
    baseUrl: String,
    private val apiKey: String? = null,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val root: okhttp3.HttpUrl
    private val isOpenRouter: Boolean

    init {
        val check = ServerUrlValidator.validate(baseUrl)
        require(check.valid) { check.message ?: "Invalid API URL" }
        root = check.normalized!!.toHttpUrlOrNull()
            ?: throw OpenCodeException("Invalid API URL: $baseUrl")
        isOpenRouter = root.host.equals("openrouter.ai", ignoreCase = true)
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(240, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun matches(url: String): Boolean {
        val check = ServerUrlValidator.validate(url)
        return check.valid && root.toString() == check.normalized
    }

    private fun Request.Builder.auth(): Request.Builder = apply {
        if (!apiKey.isNullOrBlank()) header("Authorization", "Bearer $apiKey")
        header("Accept", "application/json")
        if (isOpenRouter) {
            header("HTTP-Referer", "https://github.com/SikoroApps/opencode-project-maker")
            header("X-Title", "OpenCode Project Maker")
        }
    }

    private suspend fun execute(request: Request): JsonObject = withContext(dispatcher) {
        val (code, text) = suspendCancellableCoroutine { cont ->
            val call = http.newCall(request)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = cont.resumeWithException(e)
                override fun onResponse(call: Call, response: okhttp3.Response) {
                    val result = response.use { it.code to it.body?.string().orEmpty() }
                    cont.resume(result)
                }
            })
        }
        if (code !in 200..299) {
            val detail = runCatching {
                json.parseToJsonElement(text).jsonObject["error"]?.toString()
            }.getOrNull() ?: text.take(350)
            throw OpenCodeException("API error $code: $detail", httpCode = code)
        }
        runCatching { json.parseToJsonElement(text).jsonObject }
            .getOrElse { throw OpenCodeException("Invalid JSON response: ${it.message}") }
    }

    suspend fun testConnection(): ConnectionTestResult {
        val start = System.currentTimeMillis()
        return try {
            val all = providers()
            val free = freeModels(all)
            ConnectionTestResult(
                ok = true,
                url = root.toString(),
                latencyMs = System.currentTimeMillis() - start,
                providerCount = all.size,
                freeModelCount = free.size,
                message = "Connected to ${if (isOpenRouter) "OpenRouter" else root.host} — ${all.size} provider(s), ${free.size} free model(s)."
            )
        } catch (e: Exception) {
            val kind = ConnectionDiagnostics.describe(e)
            ConnectionTestResult(
                ok = false,
                url = root.toString(),
                latencyMs = System.currentTimeMillis() - start,
                errorKind = kind,
                message = ConnectionDiagnostics.message(kind, root.toString(), e.message)
            )
        }
    }

    suspend fun providers(): List<ProviderInfo> =
        if (isOpenRouter) openRouterProviders() else openCodeProviders()

    private suspend fun openCodeProviders(): List<ProviderInfo> {
        val body = execute(Request.Builder().url(root.resolve("/config/providers")!!).get().auth().build())
        val array = body["providers"]?.jsonArray
            ?: body["default"]?.jsonObject?.get("providers")?.jsonArray
            ?: JsonArray(emptyList())
        return array.mapNotNull { el ->
            val obj = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
            val id = (obj["id"] as? JsonPrimitive)?.content ?: return@mapNotNull null
            val name = (obj["name"] as? JsonPrimitive)?.content ?: id
            val models = (obj["models"] as? JsonObject)?.mapNotNull { (modelId, value) ->
                val model = runCatching { value.jsonObject }.getOrNull()
                parseOpenCodeModel(modelId, id, model)
            }.orEmpty()
            ProviderInfo(id, name, models)
        }
    }

    private suspend fun openRouterProviders(): List<ProviderInfo> {
        val body = execute(Request.Builder().url(root.resolve("/api/v1/models")!!).get().auth().build())
        val data = body["data"]?.jsonArray ?: JsonArray(emptyList())
        val models = data.mapNotNull { item ->
            val obj = runCatching { item.jsonObject }.getOrNull() ?: return@mapNotNull null
            val id = (obj["id"] as? JsonPrimitive)?.content ?: return@mapNotNull null
            val pricing = obj["pricing"] as? JsonObject
            val input = (pricing?.get("prompt") as? JsonPrimitive)?.content?.toDoubleOrNull()
            val output = (pricing?.get("completion") as? JsonPrimitive)?.content?.toDoubleOrNull()
            val free = id.endsWith(":free", ignoreCase = true) ||
                (input != null && output != null && input == 0.0 && output == 0.0)
            ModelInfo(
                id = id,
                providerId = "openrouter",
                label = (obj["name"] as? JsonPrimitive)?.content ?: id,
                isFree = free,
                contextLength = (obj["context_length"] as? JsonPrimitive)?.longOrNull
            )
        }
        return listOf(ProviderInfo("openrouter", "OpenRouter", models))
    }

    private fun parseOpenCodeModel(modelId: String, providerId: String, obj: JsonObject?): ModelInfo {
        val label = (obj?.get("name") as? JsonPrimitive)?.content ?: modelId
        val cost = obj?.get("cost") as? JsonObject
        val input = (cost?.get("input") as? JsonPrimitive)?.doubleOrNull
        val output = (cost?.get("output") as? JsonPrimitive)?.doubleOrNull
        val free = modelId.contains("free", true) ||
            (input != null && output != null && input == 0.0 && output == 0.0)
        val context = (obj?.get("context_length") as? JsonPrimitive)?.longOrNull
            ?: ((obj?.get("limit") as? JsonObject)?.get("context") as? JsonPrimitive)?.longOrNull
        return ModelInfo(modelId, providerId, label, free, context)
    }

    fun freeModels(all: List<ProviderInfo>): List<ModelInfo> =
        all.flatMap { it.models }.filter { it.isFree }

    suspend fun createSession(title: String): String {
        if (isOpenRouter) return UUID.randomUUID().toString()
        val payload = JsonObject(mapOf("title" to JsonPrimitive(title.take(80)))).toString()
        val body = execute(Request.Builder().url(root.resolve("/session")!!)
            .post(payload.toRequestBody("application/json".toMediaType())).auth().build())
        return (body["id"] as? JsonPrimitive)?.content
            ?: throw OpenCodeException("OpenCode session response missing id")
    }

    suspend fun prompt(sessionId: String, providerId: String, modelId: String, text: String): String {
        if (isOpenRouter) return openRouterPrompt(modelId, text)
        val payload = buildString {
            append("{\"providerID\":").append(JsonPrimitive(providerId))
            append(",\"modelID\":").append(JsonPrimitive(modelId))
            append(",\"parts\":[{\"type\":\"text\",\"text\":").append(JsonPrimitive(text))
            append("}]}")
        }
        val body = execute(Request.Builder().url(root.resolve("/session/$sessionId/message")!!)
            .post(payload.toRequestBody("application/json".toMediaType())).auth().build())
        val parts = body["parts"]?.jsonArray ?: return body.toString()
        val result = parts.mapNotNull { el ->
            val obj = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
            if ((obj["type"] as? JsonPrimitive)?.content == "text")
                (obj["text"] as? JsonPrimitive)?.content else null
        }.joinToString("\n").trim()
        return result.ifEmpty { body.toString() }
    }

    private suspend fun openRouterPrompt(modelId: String, text: String): String {
        if (apiKey.isNullOrBlank()) throw OpenCodeException("Add your OpenRouter API key in Settings to use OpenRouter.")
        val payload = JsonObject(mapOf(
            "model" to JsonPrimitive(modelId),
            "messages" to JsonArray(listOf(JsonObject(mapOf(
                "role" to JsonPrimitive("user"),
                "content" to JsonPrimitive(text)
            )))),
            "temperature" to JsonPrimitive(0.2)
        )).toString()
        val body = execute(Request.Builder().url(root.resolve("/api/v1/chat/completions")!!)
            .post(payload.toRequestBody("application/json".toMediaType())).auth().build())
        val message = body["choices"]?.jsonArray?.firstOrNull()
            ?.jsonObject?.get("message")?.jsonObject
        return when (val content = message?.get("content")) {
            is JsonPrimitive -> content.content
            is JsonArray -> content.joinToString("\n") { part ->
                runCatching { part.jsonObject["text"]?.jsonPrimitive?.content }.getOrNull().orEmpty()
            }
            else -> throw OpenCodeException("OpenRouter returned no message content.")
        }
    }
}
