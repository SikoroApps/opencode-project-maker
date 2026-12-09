package com.sikoro.opencodeprojectmaker.data.opencode

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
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
import okhttp3.Response
import java.io.IOException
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

data class ProviderInfo(
    val id: String,
    val name: String,
    val models: List<ModelInfo>
)

class OpenCodeException(
    message: String,
    val httpCode: Int? = null,
    cause: Throwable? = null
) : Exception(message, cause)

class OpenCodeClient(
    baseUrl: String,
    private val apiKey: String? = null,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val root: okhttp3.HttpUrl

    init {
        val check = ServerUrlValidator.validate(baseUrl)
        require(check.valid) { check.message ?: "Invalid OpenCode server URL" }
        root = check.normalized!!.toHttpUrlOrNull()
            ?: throw OpenCodeException("Invalid OpenCode server URL: $baseUrl")
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun matches(url: String): Boolean {
        val check = ServerUrlValidator.validate(url)
        return check.valid && root.toString() == check.normalized
    }

    suspend fun testConnection(): ConnectionTestResult {
        val start = System.currentTimeMillis()
        return try {
            val providers = providers()
            val free = freeModels(providers)
            ConnectionTestResult(
                ok = true,
                url = root.toString(),
                latencyMs = System.currentTimeMillis() - start,
                providerCount = providers.size,
                freeModelCount = free.size,
                message = "Connected to ${root.host} in ${System.currentTimeMillis() - start} ms — " +
                    "${providers.size} provider(s), $free free model(s). API compatible."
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

    private fun Request.Builder.auth(): Request.Builder = apply {
        if (!apiKey.isNullOrBlank()) header("Authorization", "Bearer $apiKey")
        header("Accept", "application/json")
    }

    private suspend fun execute(request: Request): JsonObject = withContext(dispatcher) {
        val (response, body) = suspendCancellableCoroutine { cont ->
            val call = http.newCall(request)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = cont.resumeWithException(e)
                override fun onResponse(call: Call, response: Response) {
                    response.use {
                        val text = runCatching { it.body?.string() }.getOrNull().orEmpty()
                        cont.resume(response to text)
                    }
                }
            })
        }
        if (!response.isSuccessful) {
            throw OpenCodeException(
                "OpenCode server error ${response.code}: ${body.take(400)}",
                httpCode = response.code
            )
        }
        runCatching { json.parseToJsonElement(body).jsonObject }
            .getOrElse { throw OpenCodeException("Invalid JSON from OpenCode server: ${it.message}") }
    }

    suspend fun providers(): List<ProviderInfo> {
        val body = execute(Request.Builder().url(root.resolve("/config/providers")!!).get().auth().build())
        val array = body["providers"]?.jsonArray
            ?: body["default"]?.jsonObject?.get("providers")?.jsonArray
            ?: emptyList()
        return array.mapNotNull { el ->
            val obj = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
            val id = (obj["id"] as? JsonPrimitive)?.content ?: return@mapNotNull null
            val name = (obj["name"] as? JsonPrimitive)?.content ?: id
            val modelsJson = obj["models"]
            val models = when (modelsJson) {
                is JsonObject -> modelsJson.entries.mapNotNull { (modelId, m) ->
                    parseModel(modelId, id, runCatching { m.jsonObject }.getOrNull())
                }
                else -> emptyList()
            }
            ProviderInfo(id, name, models)
        }
    }

    private fun parseModel(modelId: String, providerId: String, obj: JsonObject?): ModelInfo {
        val label = (obj?.get("name") as? JsonPrimitive)?.content ?: modelId
        val free = detectFree(modelId, label, obj)
        val context = (obj?.get("context_length") as? JsonPrimitive)?.longOrNull
            ?: (obj?.get("limit")?.let { limit ->
                (limit as? JsonObject)?.get("context")?.let { (it as? JsonPrimitive)?.longOrNull }
            })
        return ModelInfo(
            id = modelId,
            providerId = providerId,
            label = label,
            isFree = free,
            contextLength = context
        )
    }

    private fun detectFree(modelId: String, label: String, obj: JsonObject?): Boolean {
        val name = "$modelId $label".lowercase()
        if (name.contains("free")) return true
        val cost = obj?.get("cost")
        if (cost is JsonObject) {
            val input = (cost["input"] as? JsonPrimitive)?.doubleOrNull
            val output = (cost["output"] as? JsonPrimitive)?.doubleOrNull
            if (input != null && output != null) return input == 0.0 && output == 0.0
        }
        if (obj?.get("price_in") != null || obj?.get("price_out") != null) {
            val pin = (obj["price_in"] as? JsonPrimitive)?.doubleOrNull ?: 0.0
            val pout = (obj["price_out"] as? JsonPrimitive)?.doubleOrNull ?: 0.0
            return pin == 0.0 && pout == 0.0
        }
        if (obj?.get("release_date") != null && cost == null) return true
        return false
    }

    fun freeModels(all: List<ProviderInfo>): List<ModelInfo> =
        all.flatMap { it.models }.filter { it.isFree }

    suspend fun createSession(title: String): String {
        val payload = """{"title":${JsonPrimitive(title.take(80))}}"""
        val body = execute(
            Request.Builder().url(root.resolve("/session")!!)
                .post(payload.toRequestBody("application/json".toMediaType()))
                .auth().build()
        )
        return (body["id"] as? JsonPrimitive)?.content
            ?: throw OpenCodeException("OpenCode session response missing id")
    }

    suspend fun prompt(sessionId: String, providerId: String, modelId: String, text: String): String {
        val payload = buildString {
            append("{\"providerID\":")
            append(JsonPrimitive(providerId))
            append(",\"modelID\":")
            append(JsonPrimitive(modelId))
            append(",\"parts\":[{\"type\":\"text\",\"text\":")
            append(JsonPrimitive(text))
            append("}]}")
        }
        val body = execute(
            Request.Builder().url(root.resolve("/session/$sessionId/message")!!)
                .post(payload.toRequestBody("application/json".toMediaType()))
                .auth().build()
        )
        return extractText(body)
    }

    private fun extractText(body: JsonObject): String {
        val parts = body["parts"]?.jsonArray ?: return body.toString()
        val text = parts.mapNotNull { el ->
            val obj = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
            if ((obj["type"] as? JsonPrimitive)?.content == "text") {
                (obj["text"] as? JsonPrimitive)?.content
            } else null
        }.joinToString("\n").trim()
        return text.ifEmpty { body.toString() }
    }
}
