package com.sikoro.opencodeprojectmaker

import com.sikoro.opencodeprojectmaker.data.generation.OutputParser
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OutputParserTest {

    private val parser = OutputParser(Json { ignoreUnknownKeys = true; isLenient = true })

    @Test
    fun `parses json files block`() {
        val response = """
            Here are the files:
            ```json
            {
              "files": [
                {"path": "app/src/main/java/app/Main.kt", "content": "package app\n\nclass Main"},
                {"path": "app/src/main/AndroidManifest.xml", "content": "<manifest />"}
              ]
            }
            ```
        """.trimIndent()
        val files = parser.parseFiles(response)
        assertEquals(2, files.size)
        assertTrue(files.containsKey("app/src/main/java/app/Main.kt"))
        assertEquals("<manifest />", files["app/src/main/AndroidManifest.xml"])
    }

    @Test
    fun `parses raw json without fences`() {
        val response = """{"files":[{"path":"README.md","content":"# App"}]}"""
        val files = parser.parseFiles(response)
        assertEquals(1, files.size)
        assertEquals("# App", files["README.md"])
    }

    @Test
    fun `parses fenced blocks with path header`() {
        val response = """
            ```kotlin path="app/src/main/java/app/Util.kt"
            package app

            object Util
            ```
        """.trimIndent()
        val files = parser.parseFiles(response)
        assertEquals(1, files.size)
        assertTrue(files.containsKey("app/src/main/java/app/Util.kt"))
        assertTrue(files.getValue("app/src/main/java/app/Util.kt").contains("object Util"))
    }

    @Test
    fun `rejects traversal paths silently`() {
        val response = """{"files":[{"path":"../evil.kt","content":"x"},{"path":"ok.kt","content":"y"}]}"""
        val files = parser.parseFiles(response)
        assertEquals(1, files.size)
        assertTrue(files.containsKey("ok.kt"))
    }

    @Test
    fun `parses plan json`() {
        val response = """
            ```json
            {"appName":"Todo","packageId":"com.example.todo","summary":"A todo app","screens":["Home","Detail"],"features":["add","complete"],"dataModels":["Task"],"dependencies":["room"]}
            ```
        """.trimIndent()
        val plan = parser.parsePlan(response)
        assertEquals("Todo", plan.appName)
        assertEquals("com.example.todo", plan.packageId)
        assertEquals(listOf("Home", "Detail"), plan.screens)
    }

    @Test
    fun `plan falls back to raw text`() {
        val plan = parser.parsePlan("This is not json")
        assertTrue(plan.summary.contains("This is not json"))
    }
}
