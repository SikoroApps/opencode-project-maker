package com.sikoro.opencodeprojectmaker.di

import android.content.Context
import androidx.room.Room
import com.sikoro.opencodeprojectmaker.data.crypto.SecretVault
import com.sikoro.opencodeprojectmaker.data.export.ExportManager
import com.sikoro.opencodeprojectmaker.data.fallback.ErrorClassifier
import com.sikoro.opencodeprojectmaker.data.fallback.FallbackEngine
import com.sikoro.opencodeprojectmaker.data.generation.GenerationEngine
import com.sikoro.opencodeprojectmaker.data.generation.GenerationProgress
import com.sikoro.opencodeprojectmaker.data.generation.OutputParser
import com.sikoro.opencodeprojectmaker.data.opencode.OpenCodeClient
import com.sikoro.opencodeprojectmaker.data.store.AppDatabase
import com.sikoro.opencodeprojectmaker.data.store.SettingsStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.Json

class AppContainer(context: Context) {

    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    val database: AppDatabase = Room.databaseBuilder(
        context.applicationContext,
        AppDatabase::class.java,
        "opencode-project-maker.db"
    ).fallbackToDestructiveMigration().build()

    val settingsStore: SettingsStore = SettingsStore(context.applicationContext, json)

    val secretVault: SecretVault = SecretVault()

    val errorClassifier: ErrorClassifier = ErrorClassifier()

    val fallbackEngine: FallbackEngine = FallbackEngine()

    val outputParser: OutputParser = OutputParser()

    val exportManager: ExportManager = ExportManager(context.applicationContext)

    private val appContext: Context = context.applicationContext

    val progressBus = MutableStateFlow(GenerationProgress())

    @Volatile
    var opencodeClient: OpenCodeClient? = null
        private set

    private var cachedEngine: GenerationEngine? = null

    fun clientFor(baseUrl: String, apiKey: String?): OpenCodeClient {
        val existing = opencodeClient
        if (existing != null && existing.matches(baseUrl)) return existing
        val created = OpenCodeClient(baseUrl, apiKey)
        opencodeClient = created
        cachedEngine = null
        return created
    }

    fun generationEngine(client: OpenCodeClient): GenerationEngine {
        cachedEngine?.let { return it }
        val engine = GenerationEngine(
            context = appContext,
            client = client,
            db = database,
            settings = settingsStore,
            fallbackEngine = fallbackEngine,
            errorClassifier = errorClassifier,
            outputParser = outputParser,
            exportManager = exportManager,
            json = json,
            progressFlow = progressBus
        )
        cachedEngine = engine
        return engine
    }
}
