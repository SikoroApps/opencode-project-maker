package com.sikoro.opencodeprojectmaker.data.zip

import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

data class ZipResult(val file: File, val entryCount: Int, val sizeBytes: Long)

object ProjectZipper {

    fun zip(files: Map<String, String>, output: File): ZipResult {
        val safeFiles = linkedMapOf<String, String>()
        files.forEach { (rawPath, content) ->
            val path = PathGuard.sanitize(rawPath)
            require(!safeFiles.containsKey(path)) { "Duplicate file path: $path" }
            safeFiles[path] = content
        }
        output.parentFile?.mkdirs()
        ZipOutputStream(output.outputStream().buffered()).use { zip ->
            safeFiles.forEach { (path, content) ->
                val entry = ZipEntry(path)
                entry.time = FIXED_TIME
                zip.putNextEntry(entry)
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return ZipResult(output, safeFiles.size, output.length())
    }

    fun verify(zipFile: File): List<String> {
        val errors = mutableListOf<String>()
        if (!zipFile.exists() || zipFile.length() == 0L) return listOf("ZIP file is missing or empty")
        try {
            ZipFile(zipFile).use { zip ->
                val entries = zip.entries().asSequence().toList()
                if (entries.isEmpty()) errors.add("ZIP contains no entries")
                entries.forEach { entry ->
                    if (entry.name.startsWith("/") || entry.name.split('/').contains("..")) {
                        errors.add("Unsafe entry path: ${entry.name}")
                        return@forEach
                    }
                    val stream = try {
                        zip.getInputStream(entry)
                    } catch (e: Exception) {
                        errors.add("Cannot read ${entry.name}: ${e.message}")
                        return@forEach
                    }
                    val crc = CRC32()
                    var read: Int
                    val buffer = ByteArray(8192)
                    try {
                        while (stream.read(buffer).also { read = it } >= 0) {
                            crc.update(buffer, 0, read)
                        }
                    } catch (e: Exception) {
                        errors.add("CRC read failed for ${entry.name}: ${e.message}")
                        return@forEach
                    } finally {
                        stream.close()
                    }
                    if (entry.crc != -1L && entry.crc != crc.value) {
                        errors.add("CRC mismatch for ${entry.name}")
                    }
                }
            }
        } catch (e: Exception) {
            errors.add("ZIP cannot be opened: ${e.message}")
        }
        return errors
    }

    private const val FIXED_TIME = 1_700_000_000_000L
}
