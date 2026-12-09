package com.sikoro.opencodeprojectmaker.data.validate

import com.sikoro.opencodeprojectmaker.data.zip.PathGuard

data class ValidationError(val path: String, val code: String, val message: String) {
    override fun toString(): String = "[$code] $path: $message"
}

class ProjectValidator {

    fun validate(files: Map<String, String>, packageId: String): List<ValidationError> {
        val errors = mutableListOf<ValidationError>()
        errors += validatePaths(files)
        errors += validateRequiredFiles(files)
        files["settings.gradle.kts"]?.let { errors += validateSettings(it) }
        files["app/build.gradle.kts"]?.let { errors += validateAppGradle(it, packageId) }
        files["gradle.properties"]?.let { errors += validateGradleProperties(it) }
        val manifestPath = files.keys.firstOrNull { it == "app/src/main/AndroidManifest.xml" }
        if (manifestPath == null) {
            errors.add(ValidationError("app/src/main/AndroidManifest.xml", "MISSING_MANIFEST", "AndroidManifest.xml is required"))
        } else {
            errors += validateManifest(files[manifestPath]!!, packageId)
        }
        errors += validateKotlinSources(files, packageId)
        errors += validateResources(files)
        return errors
    }

    private fun validatePaths(files: Map<String, String>): List<ValidationError> = files.keys.mapNotNull { raw ->
        try {
            PathGuard.sanitize(raw)
            if (files.keys.count { PathGuard.sanitize(it) == PathGuard.sanitize(raw) } > 1) {
                ValidationError(raw, "DUPLICATE_PATH", "Duplicate file path after normalization")
            } else null
        } catch (e: Exception) {
            ValidationError(raw, "UNSAFE_PATH", e.message ?: "Unsafe path")
        }
    }

    private fun validateRequiredFiles(files: Map<String, String>): List<ValidationError> {
        val required = listOf(
            "settings.gradle.kts",
            "build.gradle.kts",
            "gradle.properties",
            "app/build.gradle.kts",
            "app/src/main/AndroidManifest.xml",
            "README.md"
        )
        return required.filter { it !in files.keys }.map {
            ValidationError(it, "MISSING_REQUIRED_FILE", "Required Android Studio project file is missing")
        }
    }

    private fun validateSettings(content: String): List<ValidationError> =
        if (!content.contains(":app")) {
            listOf(ValidationError("settings.gradle.kts", "MISSING_APP_MODULE", "settings.gradle.kts must include the :app module"))
        } else emptyList()

    private fun validateAppGradle(content: String, packageId: String): List<ValidationError> {
        val errors = mutableListOf<ValidationError>()
        if (!content.contains("namespace")) {
            errors.add(ValidationError("app/build.gradle.kts", "MISSING_NAMESPACE", "app/build.gradle.kts must declare a namespace"))
        }
        if (!content.contains(packageId)) {
            errors.add(ValidationError("app/build.gradle.kts", "NAMESPACE_MISMATCH", "applicationId/namespace must match package $packageId"))
        }
        if (!content.contains("compose", ignoreCase = true) && !content.contains("Compose")) {
            errors.add(ValidationError("app/build.gradle.kts", "MISSING_COMPOSE", "app module must enable Jetpack Compose"))
        }
        return errors
    }

    private fun validateGradleProperties(content: String): List<ValidationError> =
        if (!content.contains("android.useAndroidX")) {
            listOf(ValidationError("gradle.properties", "MISSING_ANDROIDX", "gradle.properties must enable AndroidX"))
        } else emptyList()

    private fun validateManifest(content: String, packageId: String): List<ValidationError> {
        val errors = mutableListOf<ValidationError>()
        if (!content.contains("<application")) {
            errors.add(ValidationError("app/src/main/AndroidManifest.xml", "NO_APPLICATION", "Manifest must declare an <application> element"))
        }
        if (!content.contains("android.intent.action.MAIN")) {
            errors.add(ValidationError("app/src/main/AndroidManifest.xml", "NO_LAUNCHER", "Manifest must declare a launcher activity"))
        }
        Regex("package\\s*=\\s*\"([^\"]+)\"").find(content)?.groupValues?.get(1)?.let { pkg ->
            if (pkg != packageId) {
                errors.add(ValidationError("app/src/main/AndroidManifest.xml", "MANIFEST_PACKAGE_MISMATCH", "Manifest package '$pkg' does not match $packageId"))
            }
        }
        return errors
    }

    private fun validateKotlinSources(files: Map<String, String>, packageId: String): List<ValidationError> {
        val errors = mutableListOf<ValidationError>()
        val seenClassNames = mutableMapOf<String, String>()
        files.forEach { (path, content) ->
            if (!path.endsWith(".kt") && !path.endsWith(".kts")) return@forEach
            if (path.endsWith("build.gradle.kts") || path.endsWith("settings.gradle.kts")) return@forEach
            try {
                PathGuard.sanitize(path)
            } catch (e: Exception) {
                return@forEach
            }
            val braces = content.count { it == '{' } - content.count { it == '}' }
            if (braces != 0) {
                errors.add(ValidationError(path, "UNBALANCED_BRACES", "Unbalanced braces (delta $braces)"))
            }
            val parens = content.count { it == '(' } - content.count { it == ')' }
            if (parens != 0) {
                errors.add(ValidationError(path, "UNBALANCED_PARENS", "Unbalanced parentheses (delta $parens)"))
            }
            if (!content.contains("package ")) {
                errors.add(ValidationError(path, "MISSING_PACKAGE", "Kotlin file must declare a package"))
            } else {
                val declared = Regex("package\\s+([\\w.]+)").find(content)?.groupValues?.get(1)
                if (declared != null && !declared.startsWith(packageId.substringBeforeLast('.'))) {
                    errors.add(ValidationError(path, "WRONG_PACKAGE", "Package '$declared' is outside the application package"))
                }
            }
            val className = path.substringAfterLast('/').substringBeforeLast('.')
            val previous = seenClassNames.put(className, path)
            if (previous != null && previous != path) {
                errors.add(ValidationError(path, "DUPLICATE_CLASS_NAME", "Class file name '$className' already exists at $previous"))
            }
        }
        return errors
    }

    private fun validateResources(files: Map<String, String>): List<ValidationError> {
        val errors = mutableListOf<ValidationError>()
        val hasIcons = files.keys.any { it.startsWith("app/src/main/res/") && it.contains("ic_launcher") }
        if (!hasIcons) {
            errors.add(ValidationError("app/src/main/res/", "MISSING_LAUNCHER_ICON", "Launcher icon resource is required"))
        }
        files.forEach { (path, content) ->
            if (path.endsWith(".xml") && path.startsWith("app/src/main/res/")) {
                if (!content.contains('<') || !content.contains('>')) {
                    errors.add(ValidationError(path, "INVALID_XML", "Resource file does not look like valid XML"))
                }
                if (content.contains("xmlns:android") && !content.contains("</") && !content.endsWith("/>")) {
                    errors.add(ValidationError(path, "UNCLOSED_XML", "XML root element appears unclosed"))
                }
            }
        }
        return errors
    }
}
