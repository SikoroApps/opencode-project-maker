package com.sikoro.opencodeprojectmaker.data.generation

import com.sikoro.opencodeprojectmaker.data.zip.PathGuard
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class OutputParser(private val json: Json = Json { ignoreUnknownKeys = true; isLenient = true }) {

    fun parseFiles(response: String): Map<String, String> {
        val files = linkedMapOf<String, String>()
        parseJsonFileBlocks(response, files)
        if (files.isEmpty()) parseFencedFiles(response, files)
        if (files.isEmpty()) parseWholeResponseJson(response, files)
        return files
    }

    fun parsePlan(response: String): PlanData {
        val cleaned = stripFences(response)
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start >= 0 && end > start) {
            val candidate = cleaned.substring(start, end + 1)
            runCatching {
                val obj = json.parseToJsonElement(candidate).jsonObject
                return PlanData(
                    appName = obj.str("appName") ?: obj.str("name") ?: "Generated App",
                    packageId = obj.str("packageId") ?: obj.str("package") ?: "",
                    summary = obj.str("summary") ?: obj.str("description") ?: "",
                    screens = obj.list("screens"),
                    features = obj.list("features"),
                    models = obj.list("dataModels"),
                    dependencies = obj.list("dependencies")
                )
            }
        }
        return PlanData(
            appName = "Generated App",
            packageId = "",
            summary = response.trim().take(2000),
            screens = emptyList(),
            features = emptyList(),
            models = emptyList(),
            dependencies = emptyList()
        )
    }

    private fun parseJsonFileBlocks(response: String, files: MutableMap<String, String>) {
        val fenceRegex = Regex("```(?:json)?\\s*\\n(.*?)```", RegexOption.DOT_MATCHES_ALL)
        fenceRegex.findAll(response).forEach { match ->
            val body = match.groupValues[1].trim()
            if (!body.startsWith("{")) return@forEach
            runCatching {
                val obj = json.parseToJsonElement(body).jsonObject
                val arr = obj["files"]?.jsonArray ?: return@forEach
                arr.forEach { el ->
                    val fileObj = runCatching { el.jsonObject }.getOrNull() ?: return@forEach
                    val path = fileObj["path"]?.jsonPrimitive?.content ?: return@forEach
                    val content = fileObj["content"]?.jsonPrimitive?.content ?: return@forEach
                    putFile(files, path, content)
                }
            }
        }
    }

    private fun parseFencedFiles(response: String, files: MutableMap<String, String>) {
        val fenceRegex = Regex("```(\\w+)?\\s*(?:path=)?\"?([^\\n\"`]*)\"?\\s*\\n(.*?)```", RegexOption.DOT_MATCHES_ALL)
        fenceRegex.findAll(response).forEach { match ->
            val lang = match.groupValues[1]
            val header = match.groupValues[2].trim()
            val body = match.groupValues[3]
            val declaredPath = headerToPath(header, body, lang) ?: return@forEach
            putFile(files, declaredPath, body.trimEnd('\n'))
        }
    }

    private fun headerToPath(header: String, body: String, lang: String): String? {
        if (header.contains('/') && header.contains('.')) return header.trim('"', '\'', ':', ' ')
        val firstLine = body.lineSequence().firstOrNull()?.trim().orEmpty()
        val commentPath = Regex("^(?://|#)\\s*(?:file:)?\\s*([\\w./-]+\\.[\\w]+)").find(firstLine)
            ?.groupValues?.get(1)
        if (commentPath != null) return commentPath
        return null
    }

    private fun parseWholeResponseJson(response: String, files: MutableMap<String, String>) {
        val cleaned = stripFences(response)
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start < 0 || end <= start) return
        runCatching {
            val obj = json.parseToJsonElement(cleaned.substring(start, end + 1)).jsonObject
            val arr = obj["files"]?.jsonArray ?: return
            arr.forEach { el ->
                val fileObj = runCatching { el.jsonObject }.getOrNull() ?: return@forEach
                val path = fileObj["path"]?.jsonPrimitive?.content ?: return@forEach
                val content = fileObj["content"]?.jsonPrimitive?.content ?: return@forEach
                putFile(files, path, content)
            }
        }
    }

    private fun putFile(files: MutableMap<String, String>, rawPath: String, content: String) {
        val path = try {
            PathGuard.sanitize(rawPath)
        } catch (e: Exception) {
            return
        }
        files[path] = content
    }

    private fun stripFences(response: String): String = response
        .replace(Regex("```(?:json)?"), "")
        .trim()

    private fun JsonObject.str(key: String): String? =
        (this[key]?.jsonPrimitive)?.content

    private fun JsonObject.list(key: String): List<String> =
        runCatching {
            this[key]?.jsonArray?.map { it.jsonPrimitive.content }
        }.getOrNull().orEmpty()
}

data class PlanData(
    val appName: String,
    val packageId: String,
    val summary: String,
    val screens: List<String>,
    val features: List<String>,
    val models: List<String>,
    val dependencies: List<String>
)
