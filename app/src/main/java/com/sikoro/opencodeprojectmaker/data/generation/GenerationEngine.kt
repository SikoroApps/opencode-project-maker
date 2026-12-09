package com.sikoro.opencodeprojectmaker.data.generation

import android.content.Context
import com.sikoro.opencodeprojectmaker.data.export.ExportManager
import com.sikoro.opencodeprojectmaker.data.fallback.ErrorClassifier
import com.sikoro.opencodeprojectmaker.data.fallback.FailureKind
import com.sikoro.opencodeprojectmaker.data.fallback.FallbackEngine
import com.sikoro.opencodeprojectmaker.data.opencode.ModelInfo
import com.sikoro.opencodeprojectmaker.data.opencode.OpenCodeClient
import com.sikoro.opencodeprojectmaker.data.opencode.OpenCodeException
import com.sikoro.opencodeprojectmaker.data.store.AppDatabase
import com.sikoro.opencodeprojectmaker.data.store.AppSettings
import com.sikoro.opencodeprojectmaker.data.store.GeneratedFileEntity
import com.sikoro.opencodeprojectmaker.data.store.ProjectEntity
import com.sikoro.opencodeprojectmaker.data.store.SettingsStore
import com.sikoro.opencodeprojectmaker.data.store.TaskEntity
import com.sikoro.opencodeprojectmaker.data.validate.ProjectValidator
import com.sikoro.opencodeprojectmaker.data.validate.ValidationError
import com.sikoro.opencodeprojectmaker.data.zip.ProjectZipper
import com.sikoro.opencodeprojectmaker.data.zip.ZipResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.util.UUID

enum class GenerationStage {
    ANALYZE, PLAN, TASKS, STRUCTURE, CODE_BATCHES, VALIDATE, BUILD_FIX, EXPORT, DONE, FAILED
}

enum class StageStatus { PENDING, RUNNING, DONE, FAILED }

enum class BuildStatus { NOT_RUN, VALIDATION_PASSED, VALIDATION_FAILED, EXPORTED }

@Serializable
data class StageStatuses(val stages: MutableMap<String, String> = mutableMapOf())

@Serializable
data class PlannedTask(val title: String, val detail: String)

data class GenerationProgress(
    val projectId: String = "",
    val stage: GenerationStage = GenerationStage.ANALYZE,
    val stageStatus: StageStatus = StageStatus.PENDING,
    val currentTask: String = "",
    val completedTasks: Int = 0,
    val totalTasks: Int = 0,
    val failedTasks: Int = 0,
    val currentProvider: String = "",
    val currentModel: String = "",
    val fallbackEvents: List<String> = emptyList(),
    val buildStatus: BuildStatus = BuildStatus.NOT_RUN,
    val validationErrors: List<String> = emptyList(),
    val fileCount: Int = 0,
    val message: String = "",
    val finished: Boolean = false,
    val succeeded: Boolean = false,
    val zip: ZipResult? = null
)

class GenerationEngine(
    @Suppress("unused") private val context: Context,
    private val client: OpenCodeClient,
    private val db: AppDatabase,
    private val settings: SettingsStore,
    private val fallbackEngine: FallbackEngine,
    private val errorClassifier: ErrorClassifier,
    private val outputParser: OutputParser,
    private val exportManager: ExportManager,
    private val json: Json,
    private val progressFlow: MutableStateFlow<GenerationProgress>
) {
    val progress: StateFlow<GenerationProgress> = progressFlow

    private val validator = ProjectValidator()

    @Volatile
    private var cancelled = false

    private lateinit var stageStatuses: StageStatuses

    fun cancel() {
        cancelled = true
    }

    suspend fun run(projectId: String): GenerationProgress {
        cancelled = false
        val project = db.projectDao().get(projectId)
            ?: return GenerationProgress(projectId = projectId, finished = true, message = "Project not found")
        val appSettings = settings.current()
        stageStatuses = decodeStages(project.stageStatusesJson)

        progressFlow.value = GenerationProgress(
            projectId = projectId,
            stage = runCatching { GenerationStage.valueOf(project.stage) }.getOrDefault(GenerationStage.ANALYZE),
            currentProvider = project.currentProvider.orEmpty(),
            currentModel = project.currentModel.orEmpty(),
            buildStatus = runCatching { BuildStatus.valueOf(project.buildStatus) }.getOrDefault(BuildStatus.NOT_RUN)
        )

        try {
            val freeModels = loadFreeModels(appSettings)
            var sessionId = project.sessionId
            if (sessionId == null) {
                sessionId = client.createSession(project.name)
                db.projectDao().upsert(project.copy(sessionId = sessionId))
            }

            var plan = project.planJson?.let { raw -> runCatching { json.decodeFromString<PlanData>(raw) }.getOrNull() }

            runStage(GenerationStage.ANALYZE) {
                val summary = promptWithFallback(freeModels, appSettings, Prompts.analyze(project.idea), sessionId)
                if (plan == null) {
                    val planResponse = promptWithFallback(
                        freeModels, appSettings, Prompts.plan(project.idea, summary, project.packageId), sessionId
                    )
                    plan = outputParser.parsePlan(planResponse).copy(packageId = project.packageId)
                    db.projectDao().upsert(
                        currentProject(project).copy(planJson = json.encodeToString(plan!!))
                    )
                }
            }

            val confirmedPlan = plan ?: throw IllegalStateException("No project plan was produced")

            runStage(GenerationStage.TASKS) {
                val tasksResponse = promptWithFallback(freeModels, appSettings, Prompts.tasks(confirmedPlan), sessionId)
                val tasks = parseTasks(tasksResponse)
                db.taskDao().deleteAll(projectId)
                db.taskDao().insertAll(
                    tasks.mapIndexed { index, task ->
                        TaskEntity(
                            id = UUID.randomUUID().toString(),
                            projectId = projectId,
                            orderIndex = index,
                            title = task.title,
                            detail = task.detail,
                            status = "PENDING",
                            updatedAt = now()
                        )
                    }
                )
            }

            val tasks = db.taskDao().all(projectId)

            runStage(GenerationStage.STRUCTURE) {
                val scaffold = promptWithFallback(freeModels, appSettings, Prompts.scaffoldNote(confirmedPlan), sessionId)
                val scaffoldFiles = outputParser.parseFiles(scaffold) + scaffoldTemplates(confirmedPlan)
                db.generatedFileDao().upsertAll(
                    scaffoldFiles.map { (path, content) -> GeneratedFileEntity(projectId, path, content, now()) }
                )
            }

            runStage(GenerationStage.CODE_BATCHES) {
                var existing = db.generatedFileDao().all(projectId).associate { it.path to it.content }
                var completed = 0
                var failed = 0
                progressFlow.value = progressFlow.value.copy(totalTasks = tasks.size)
                for (task in tasks.filter { it.status != "DONE" }) {
                    checkCancelled()
                    progressFlow.value = progressFlow.value.copy(currentTask = task.title)
                    db.taskDao().upsert(task.copy(status = "RUNNING", updatedAt = now()))
                    try {
                        val response = promptWithFallback(
                            freeModels, appSettings,
                            Prompts.filesForTask(confirmedPlan, task.title, task.detail, existing.keys.toList()),
                            sessionId
                        )
                        val generated = outputParser.parseFiles(response)
                        if (generated.isEmpty()) {
                            failed += 1
                            db.taskDao().upsert(
                                task.copy(status = "FAILED", detail = "Model produced no parsable files", updatedAt = now())
                            )
                        } else {
                            db.generatedFileDao().upsertAll(
                                generated.map { (path, content) -> GeneratedFileEntity(projectId, path, content, now()) }
                            )
                            existing = existing + generated
                            completed += 1
                            db.taskDao().upsert(task.copy(status = "DONE", updatedAt = now()))
                        }
                    } catch (e: OperationCancelled) {
                        throw e
                    } catch (e: Exception) {
                        failed += 1
                        db.taskDao().upsert(
                            task.copy(status = "FAILED", detail = e.message?.take(300).orEmpty(), updatedAt = now())
                        )
                    }
                    progressFlow.value = progressFlow.value.copy(completedTasks = completed, failedTasks = failed)
                }
            }

            val currentFiles = db.generatedFileDao().all(projectId).associate { it.path to it.content }
            val validationErrors = validator.validate(currentFiles, project.packageId)
            progressFlow.value = progressFlow.value.copy(
                stage = GenerationStage.VALIDATE,
                stageStatus = StageStatus.RUNNING,
                validationErrors = validationErrors.map { it.toString() },
                fileCount = currentFiles.size,
                buildStatus = if (validationErrors.isEmpty()) BuildStatus.VALIDATION_PASSED else BuildStatus.VALIDATION_FAILED
            )
            stageStatuses.stages[GenerationStage.VALIDATE.name] =
                if (validationErrors.isEmpty()) StageStatus.DONE.name else StageStatus.FAILED.name

            runStage(GenerationStage.BUILD_FIX, forceRun = validationErrors.isNotEmpty()) {
                var errors = validationErrors
                var round = 0
                while (errors.isNotEmpty() && round < MAX_REPAIR_ROUNDS) {
                    checkCancelled()
                    round += 1
                    progressFlow.value = progressFlow.value.copy(
                        message = "Repair round $round: fixing ${errors.size} validation error(s)"
                    )
                    val filesNow = db.generatedFileDao().all(projectId).associate { it.path to it.content }
                    val repairResponse = promptWithFallback(
                        freeModels, appSettings,
                        Prompts.repair(confirmedPlan, errors.map { it.toString() }, relevantFilesForErrors(filesNow, errors)),
                        sessionId
                    )
                    val repaired = outputParser.parseFiles(repairResponse)
                    if (repaired.isEmpty()) break
                    db.generatedFileDao().upsertAll(
                        repaired.map { (path, content) -> GeneratedFileEntity(projectId, path, content, now()) }
                    )
                    errors = validator.validate(
                        db.generatedFileDao().all(projectId).associate { it.path to it.content },
                        project.packageId
                    )
                }
                if (errors.isNotEmpty()) {
                    throw ValidationFailedException(errors)
                }
            }

            checkCancelled()
            progressFlow.value = progressFlow.value.copy(
                stage = GenerationStage.EXPORT,
                stageStatus = StageStatus.RUNNING,
                message = "Exporting project ZIP"
            )
            val filesToExport = db.generatedFileDao().all(projectId).associate { it.path to it.content }
            val zipResult = exportManager.export(projectId, project.name, filesToExport)
            val integrity = ProjectZipper.verify(zipResult.file)
            if (integrity.isNotEmpty()) {
                throw IllegalStateException("ZIP integrity check failed: ${integrity.joinToString("; ")}")
            }
            stageStatuses.stages[GenerationStage.EXPORT.name] = StageStatus.DONE.name
            db.projectDao().upsert(
                currentProject(project).copy(
                    status = "EXPORTED",
                    buildStatus = BuildStatus.EXPORTED.name
                )
            )

            persistStages(projectId, GenerationStage.DONE.name, "EXPORTED")
            progressFlow.value = progressFlow.value.copy(
                stage = GenerationStage.DONE,
                stageStatus = StageStatus.DONE,
                finished = true,
                succeeded = true,
                buildStatus = BuildStatus.EXPORTED,
                zip = zipResult,
                message = "Project exported: ${zipResult.entryCount} files, ${zipResult.sizeBytes / 1024} KB"
            )
            return progressFlow.value
        } catch (e: OperationCancelled) {
            persistStages(projectId, progressFlow.value.stage.name, "PAUSED")
            progressFlow.value = progressFlow.value.copy(
                finished = true,
                succeeded = false,
                message = "Generation paused — open the project to resume"
            )
            return progressFlow.value
        } catch (e: ValidationFailedException) {
            persistStages(projectId, GenerationStage.BUILD_FIX.name, "FAILED")
            progressFlow.value = progressFlow.value.copy(
                stage = GenerationStage.BUILD_FIX,
                stageStatus = StageStatus.FAILED,
                finished = true,
                succeeded = false,
                validationErrors = e.errors.map { it.toString() },
                buildStatus = BuildStatus.VALIDATION_FAILED,
                message = "Unresolved validation errors after $MAX_REPAIR_ROUNDS repair rounds. " +
                    "The project is preserved for manual or resumed fixes — no fake success is reported."
            )
            return progressFlow.value
        } catch (e: Exception) {
            persistStages(projectId, progressFlow.value.stage.name, "FAILED")
            progressFlow.value = progressFlow.value.copy(
                finished = true,
                succeeded = false,
                message = "Generation failed: ${e.message?.take(400)}"
            )
            return progressFlow.value
        }
    }

    private class ValidationFailedException(val errors: List<ValidationError>) : Exception()

    private class OperationCancelled : Exception()

    private suspend fun loadFreeModels(appSettings: AppSettings): List<ModelInfo> {
        val providers = client.providers()
        val free = client.freeModels(providers)
        require(free.isNotEmpty()) { "No free models available on the OpenCode server" }
        val order = appSettings.fallbackOrder
        return free.sortedBy { model ->
            val index = order.indexOf(model.key)
            if (index >= 0) index else order.size + 1
        }
    }

    private suspend fun promptWithFallback(
        freeModels: List<ModelInfo>,
        appSettings: AppSettings,
        prompt: String,
        sessionId: String
    ): String {
        var attempts = 0
        var lastError: Exception? = null
        while (attempts <= freeModels.size) {
            checkCancelled()
            val preferred = freeModels.firstOrNull {
                it.providerId == appSettings.preferredProvider && it.id == appSettings.preferredModel
            }
            val model = fallbackEngine.nextEligible(freeModels, preferred)
                ?: throw lastError ?: IllegalStateException(
                    "All free models are unavailable. The project is preserved — resume when a model recovers."
                )
            attempts += 1
            progressFlow.value = progressFlow.value.copy(
                currentProvider = model.providerId,
                currentModel = model.id,
                message = "Using ${model.key}"
            )
            try {
                val response = client.prompt(sessionId, model.providerId, model.id, prompt)
                fallbackEngine.recordSuccess(model)
                progressFlow.value.projectId.takeIf { it.isNotEmpty() }?.let { pid ->
                    db.projectDao().get(pid)?.let { project ->
                        db.projectDao().upsert(
                            project.copy(currentProvider = model.providerId, currentModel = model.id, updatedAt = now())
                        )
                    }
                }
                return response
            } catch (e: OpenCodeException) {
                val kind = errorClassifier.classify(e.httpCode, e.message)
                fallbackEngine.recordFailure(model, kind, e.message.orEmpty())
                lastError = e
                noteFallback(model, kind)
                if (kind == FailureKind.AUTH) {
                    throw IllegalStateException(
                        "Provider ${model.providerId} rejected its credentials. Fix the provider key before continuing.",
                        e
                    )
                }
            } catch (e: OperationCancelled) {
                throw e
            } catch (e: Exception) {
                val kind = errorClassifier.classifyException(e)
                fallbackEngine.recordFailure(model, kind, e.message.orEmpty())
                lastError = e
                noteFallback(model, kind)
            }
        }
        throw lastError ?: IllegalStateException("No free model could complete the request")
    }

    private fun noteFallback(model: ModelInfo, kind: FailureKind) {
        progressFlow.value = progressFlow.value.copy(
            fallbackEvents = progressFlow.value.fallbackEvents + "Model ${model.key} failed ($kind) — switching models",
            message = "Model ${model.key} failed ($kind)"
        )
    }

    private suspend fun runStage(stage: GenerationStage, forceRun: Boolean = false, block: suspend () -> Unit) {
        if (!forceRun && stageStatuses.stages[stage.name] == StageStatus.DONE.name) {
            progressFlow.value = progressFlow.value.copy(stage = stage, stageStatus = StageStatus.DONE)
            return
        }
        checkCancelled()
        progressFlow.value = progressFlow.value.copy(stage = stage, stageStatus = StageStatus.RUNNING, message = stage.name)
        stageStatuses.stages[stage.name] = StageStatus.RUNNING.name
        try {
            block()
            stageStatuses.stages[stage.name] = StageStatus.DONE.name
            progressFlow.value = progressFlow.value.copy(stageStatus = StageStatus.DONE)
        } catch (e: OperationCancelled) {
            stageStatuses.stages[stage.name] = StageStatus.PENDING.name
            throw e
        } catch (e: Exception) {
            stageStatuses.stages[stage.name] = StageStatus.FAILED.name
            throw e
        }
    }

    private suspend fun parseTasks(response: String): List<PlannedTask> {
        val start = response.indexOf('{')
        val end = response.lastIndexOf('}')
        if (start >= 0 && end > start) {
            runCatching {
                val obj = json.parseToJsonElement(response.substring(start, end + 1)).jsonObject
                val arr = obj["tasks"]?.jsonArray
                if (arr != null) {
                    return arr.mapNotNull { el ->
                        val t = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
                        PlannedTask(
                            title = t["title"].toString().trim('"'),
                            detail = t["detail"]?.toString()?.trim('"').orEmpty()
                        )
                    }
                }
            }
        }
        return listOf(PlannedTask("Generate application code", response.take(1500)))
    }

    private fun relevantFilesForErrors(files: Map<String, String>, errors: List<ValidationError>): Map<String, String> {
        val selected = files.filterKeys { path -> errors.any { it.path == path } }
        if (selected.isNotEmpty()) return selected
        return files.filterKeys {
            it.endsWith("build.gradle.kts") || it.endsWith("AndroidManifest.xml")
        }.ifEmpty { files.entries.take(3).associate { (k, v) -> k to v } }
    }

    private fun scaffoldTemplates(plan: PlanData): Map<String, String> = mapOf(
        "gradle.properties" to """
            org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8
            android.useAndroidX=true
            android.nonTransitiveRClass=true
            kotlin.code.style=official
        """.trimIndent(),
        "README.md" to """
            # ${plan.appName}

            Generated by OpenCode Project Maker.

            ${plan.summary}

            ## Screens
            ${plan.screens.joinToString("\n") { "- $it" }}

            ## Build
            1. Open this folder in Android Studio, or upload the ZIP to AndroidForge or another
               GitHub Actions Android builder.
            2. Run `./gradlew assembleDebug`.

            - Package: ${plan.packageId}
            - minSdk 26, targetSdk 35
        """.trimIndent()
    )

    private fun checkCancelled() {
        if (cancelled) throw OperationCancelled()
    }

    private suspend fun currentProject(project: ProjectEntity): ProjectEntity =
        db.projectDao().get(project.id) ?: project

    private suspend fun persistStages(projectId: String, stageName: String, status: String) {
        db.projectDao().get(projectId)?.let { project ->
            db.projectDao().upsert(
                project.copy(
                    stage = stageName,
                    status = status,
                    stageStatusesJson = json.encodeToString(stageStatuses),
                    updatedAt = now()
                )
            )
        }
    }

    private fun decodeStages(raw: String): StageStatuses =
        runCatching { json.decodeFromString<StageStatuses>(raw) }.getOrDefault(StageStatuses())

    private fun now(): Long = System.currentTimeMillis()

    private companion object {
        const val MAX_REPAIR_ROUNDS = 4
    }
}
