package com.sikoro.opencodeprojectmaker.data.store

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Database
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.dataStore by preferencesDataStore(name = "settings")

@Serializable
data class AppSettings(
    val serverUrl: String = "http://10.0.2.2:4096",
    val preferredProvider: String = "",
    val preferredModel: String = "",
    val fallbackOrder: List<String> = emptyList(),
    val apiKeyEncrypted: String = ""
)

class SettingsStore(
    private val context: Context,
    private val json: Json
) {
    private val serverUrlKey = stringPreferencesKey("server_url")
    private val preferredProviderKey = stringPreferencesKey("preferred_provider")
    private val preferredModelKey = stringPreferencesKey("preferred_model")
    private val fallbackOrderKey = stringPreferencesKey("fallback_order")
    private val apiKeyKey = stringPreferencesKey("api_key_encrypted")

    fun observe(): Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            serverUrl = prefs[serverUrlKey] ?: AppSettings().serverUrl,
            preferredProvider = prefs[preferredProviderKey].orEmpty(),
            preferredModel = prefs[preferredModelKey].orEmpty(),
            fallbackOrder = prefs[fallbackOrderKey]?.let { raw ->
                runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
            }.orEmpty(),
            apiKeyEncrypted = prefs[apiKeyKey].orEmpty()
        )
    }

    suspend fun current(): AppSettings = observe().first()

    suspend fun save(settings: AppSettings) {
        context.dataStore.edit { prefs ->
            prefs[serverUrlKey] = settings.serverUrl
            prefs[preferredProviderKey] = settings.preferredProvider
            prefs[preferredModelKey] = settings.preferredModel
            prefs[fallbackOrderKey] = json.encodeToString(settings.fallbackOrder)
            prefs[apiKeyKey] = settings.apiKeyEncrypted
        }
    }

    suspend fun apiKey(vault: com.sikoro.opencodeprojectmaker.data.crypto.SecretVault): String? {
        val encrypted = current().apiKeyEncrypted
        if (encrypted.isBlank()) return null
        return runCatching { vault.decrypt(encrypted) }.getOrNull()
    }
}

@Database(
    entities = [ProjectEntity::class, GeneratedFileEntity::class, TaskEntity::class],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao
    abstract fun generatedFileDao(): GeneratedFileDao
    abstract fun taskDao(): TaskDao
}
