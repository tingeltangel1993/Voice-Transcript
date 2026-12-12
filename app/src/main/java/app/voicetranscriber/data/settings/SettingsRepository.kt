package app.voicetranscriber.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.voicetranscriber.core.model.SelectionMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class ThemeMode(val label: String) { SYSTEM("Systemstandard"), LIGHT("Hell"), DARK("Dunkel") }

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** "de", "en", ... or "auto". */
    val language: String = "de",
    val selectionMode: SelectionMode = SelectionMode.MANUAL,
    val manualModelId: String? = null,
    val lastUsedModelId: String? = null,
    val keepOriginalAudio: Boolean = false,
    val autoSaveHistory: Boolean = true,
    val dictionaryEnabled: Boolean = true,
    /** 0 = automatic. */
    val numThreads: Int = 0,
)

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val theme = stringPreferencesKey("theme")
        val language = stringPreferencesKey("language")
        val selection = stringPreferencesKey("selection_mode")
        val manualModel = stringPreferencesKey("manual_model")
        val lastModel = stringPreferencesKey("last_model")
        val keepAudio = booleanPreferencesKey("keep_audio")
        val autoSave = booleanPreferencesKey("auto_save")
        val dictionary = booleanPreferencesKey("dictionary_enabled")
        val threads = intPreferencesKey("threads")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
        AppSettings(
            themeMode = p[Keys.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM,
            language = p[Keys.language] ?: "de",
            selectionMode = p[Keys.selection]?.let { runCatching { SelectionMode.valueOf(it) }.getOrNull() } ?: SelectionMode.MANUAL,
            manualModelId = p[Keys.manualModel],
            lastUsedModelId = p[Keys.lastModel],
            keepOriginalAudio = p[Keys.keepAudio] ?: false,
            autoSaveHistory = p[Keys.autoSave] ?: true,
            dictionaryEnabled = p[Keys.dictionary] ?: true,
            numThreads = p[Keys.threads] ?: 0,
        )
    }

    suspend fun current(): AppSettings = settings.first()

    suspend fun setTheme(mode: ThemeMode) = context.dataStore.edit { it[Keys.theme] = mode.name }
    suspend fun setLanguage(lang: String) = context.dataStore.edit { it[Keys.language] = lang }
    suspend fun setSelectionMode(mode: SelectionMode) = context.dataStore.edit { it[Keys.selection] = mode.name }
    suspend fun setManualModel(id: String?) = context.dataStore.edit {
        if (id == null) it.remove(Keys.manualModel) else it[Keys.manualModel] = id
    }
    suspend fun setLastUsedModel(id: String) = context.dataStore.edit { it[Keys.lastModel] = id }
    suspend fun setKeepOriginalAudio(v: Boolean) = context.dataStore.edit { it[Keys.keepAudio] = v }
    suspend fun setAutoSave(v: Boolean) = context.dataStore.edit { it[Keys.autoSave] = v }
    suspend fun setDictionaryEnabled(v: Boolean) = context.dataStore.edit { it[Keys.dictionary] = v }
    suspend fun setNumThreads(v: Int) = context.dataStore.edit { it[Keys.threads] = v }
}
