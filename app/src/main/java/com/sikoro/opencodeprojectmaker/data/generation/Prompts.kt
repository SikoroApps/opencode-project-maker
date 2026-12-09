package com.sikoro.opencodeprojectmaker.data.generation

object Prompts {

    fun analyze(idea: String): String = """
        You are a senior Android architect. Analyze the following app idea.
        Reply with a short summary of what the app must do, its target users,
        and the key technical risks. Do not output code.

        APP IDEA:
        $idea
    """.trimIndent()

    fun plan(idea: String, summary: String, suggestedPackage: String): String = """
        You are a senior Android architect. Produce a project plan as a single JSON object.
        Respond with ONLY JSON, no prose. Shape:
        {
          "appName": "...",
          "packageId": "$suggestedPackage",
          "summary": "...",
          "screens": ["..."],
          "features": ["..."],
          "dataModels": ["..."],
          "dependencies": ["androidx.lifecycle:lifecycle-viewmodel-compose", "..."]
        }
        Requirements:
        - Native Kotlin + Jetpack Compose, MVVM, minSdk 26, targetSdk 35, Kotlin DSL Gradle.
        - Keep the app buildable: prefer standard AndroidX libraries over exotic dependencies.

        APP IDEA:
        $idea

        ANALYSIS:
        $summary
    """.trimIndent()

    fun tasks(plan: PlanData): String = """
        You are a senior Android architect. Split this plan into ordered file-generation
        tasks. Respond with ONLY JSON: {"tasks": [{"title": "...", "detail": "which files to
        create and what they contain"}]}
        Group related files per task. Every task detail must name the exact relative file
        paths inside the Android Studio project (for example app/src/main/java/.../MainActivity.kt).
        Never assign gradlew, gradlew.bat or gradle/wrapper/gradle-wrapper.jar to a task:
        they are provided by the build system.

        PLAN:
        appName=${plan.appName}
        packageId=${plan.packageId}
        screens=${plan.screens.joinToString()}
        features=${plan.features.joinToString()}
        dataModels=${plan.models.joinToString()}
        summary=${plan.summary.take(1200)}
    """.trimIndent()

    fun filesForTask(plan: PlanData, taskTitle: String, taskDetail: String, existingPaths: List<String>): String = """
        You are an expert Android engineer. Generate the complete files for ONE task of an
        existing Kotlin + Jetpack Compose project (MVVM, minSdk 26, targetSdk 35).
        Respond with ONLY a JSON object: {"files": [{"path": "relative/path", "content": "full file content"}]}
        Rules:
        - Full file contents, no placeholders, no TODO-only bodies, no "..." elisions.
        - Package for Kotlin files: ${plan.packageId}
        - Gradle Kotlin DSL for .gradle.kts files.
        - All Kotlin code must compile with stable AndroidX releases. No experimental preview APIs required.
        - Do not regenerate files outside this task.
        - Do not output these files: ${existingPaths.take(60).joinToString()}

        PROJECT: appName=${plan.appName}, packageId=${plan.packageId}
        SCREENS: ${plan.screens.joinToString()}
        DEPENDENCIES: ${plan.dependencies.joinToString()}

        TASK: $taskTitle
        DETAIL: $taskDetail
    """.trimIndent()

    fun repair(plan: PlanData, errors: List<String>, relevantFiles: Map<String, String>): String = """
        You are an expert Android engineer. The generated project has validation errors.
        Fix them. Respond with ONLY JSON: {"files": [{"path": "...", "content": "corrected full file"}]}
        Only include files you changed. Keep every file complete and compilable.

        PROJECT: appName=${plan.appName}, packageId=${plan.packageId}

        ERRORS:
        ${errors.take(30).joinToString("\n") { "- $it" }}

        CURRENT FILES:
        ${relevantFiles.entries.take(20).joinToString("\n\n") { (path, content) -> "### $path\n${content.take(4000)}" }}
    """.trimIndent()

    fun scaffoldNote(plan: PlanData): String = """
        You are an expert Android engineer. Generate ONLY these files for a Kotlin +
        Jetpack Compose project (AGP 8.5.2, Kotlin 2.0.20, minSdk 26, targetSdk 35):
        settings.gradle.kts, build.gradle.kts, gradle.properties, app/build.gradle.kts,
        app/src/main/AndroidManifest.xml, app/proguard-rules.pro.
        Respond with ONLY JSON: {"files": [{"path": "...", "content": "..."}]}
        - namespace and applicationId must be ${plan.packageId}
        - app module must enable Compose with the Compose BOM
        - manifest must declare a launcher MainActivity named ${plan.packageId}.MainActivity

        PROJECT SUMMARY: ${plan.summary.take(800)}
        SCREENS: ${plan.screens.joinToString()}
        DEPENDENCIES: ${plan.dependencies.joinToString()}
    """.trimIndent()
}
