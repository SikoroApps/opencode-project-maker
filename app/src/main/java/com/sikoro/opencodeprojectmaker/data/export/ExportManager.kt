package com.sikoro.opencodeprojectmaker.data.export

import android.content.Context
import com.sikoro.opencodeprojectmaker.data.zip.PathGuard
import com.sikoro.opencodeprojectmaker.data.zip.ProjectZipper
import com.sikoro.opencodeprojectmaker.data.zip.ZipResult
import java.io.File

class ExportManager(private val context: Context) {

    fun exportsDir(): File = File(context.cacheDir, "exports").apply { mkdirs() }

    fun export(projectId: String, projectName: String, files: Map<String, String>): ZipResult {
        require(files.isNotEmpty()) { "No files to export" }
        files.keys.forEach { PathGuard.sanitize(it) }
        val safeName = projectName.ifBlank { "project" }
            .replace(Regex("[^A-Za-z0-9._-]"), "_").take(60)
        val output = File(exportsDir(), "${safeName}_$projectId.zip")
        val result = ProjectZipper.zip(files, output)
        val errors = ProjectZipper.verify(output)
        require(errors.isEmpty()) { "Export failed integrity check: ${errors.joinToString("; ")}" }
        return result
    }

    fun find(projectId: String, projectName: String): File? {
        val safeName = projectName.ifBlank { "project" }
            .replace(Regex("[^A-Za-z0-9._-]"), "_").take(60)
        val file = File(exportsDir(), "${safeName}_$projectId.zip")
        return if (file.exists()) file else null
    }
}
