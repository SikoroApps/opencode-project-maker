package com.sikoro.opencodeprojectmaker.data.zip

class PathTraversalException(message: String) : Exception(message)

object PathGuard {

    fun sanitize(rawPath: String): String {
        val path = rawPath.trim().replace('\\', '/')
        require(path.isNotEmpty()) { "Empty file path" }
        require(!path.startsWith("/")) { "Absolute paths are not allowed: $rawPath" }
        require(!path.contains(':')) { "Drive-qualified paths are not allowed: $rawPath" }
        val segments = path.split('/').filter { it.isNotEmpty() }
        require(segments.isNotEmpty()) { "Empty file path" }
        segments.forEach { segment ->
            require(segment != "..") { "Path traversal is not allowed: $rawPath" }
            require(segment != ".") { "Redundant path segment is not allowed: $rawPath" }
        }
        val normalized = segments.joinToString("/")
        return normalized
    }

    fun isUnder(relativePath: String, root: String): Boolean {
        val child = sanitize(relativePath)
        val parent = root.trimEnd('/')
        return child == parent || child.startsWith("$parent/")
    }
}
