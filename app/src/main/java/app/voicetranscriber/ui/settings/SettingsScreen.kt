package app.voicetranscriber.ui.settings

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.voicetranscriber.BuildConfig
import app.voicetranscriber.VoiceTranscriberApp
import app.voicetranscriber.core.audio.Format
import app.voicetranscriber.core.model.ModelCatalog
import app.voicetranscriber.core.model.SelectionMode
import app.voicetranscriber.data.settings.AppSettings
import app.voicetranscriber.data.settings.ThemeMode
import app.voicetranscriber.ui.components.AppTopBar
import app.voicetranscriber.ui.components.ConfirmDialog
import app.voicetranscriber.ui.components.InfoRow
import app.voicetranscriber.ui.components.SectionCard
import app.voicetranscriber.ui.home.modeLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class StorageInfo(val models: Long, val audio: Long, val cache: Long, val database: Long, val free: Long)

class SettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val c = (app as VoiceTranscriberApp).container
    val settings = c.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    val installed = c.modelStore.installedIds.map { ids -> ModelCatalog.models.filter { it.id in ids } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val historyCount = c.history.observeCount().stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    fun setTheme(m: ThemeMode) = viewModelScope.launch { c.settings.setTheme(m) }
    fun setLanguage(l: String) = viewModelScope.launch { c.settings.setLanguage(l) }
    fun setMode(m: SelectionMode) = viewModelScope.launch { c.settings.setSelectionMode(m) }
    fun setDefaultModel(id: String) = viewModelScope.launch { c.settings.setManualModel(id) }
    fun setThreads(n: Int) = viewModelScope.launch { c.settings.setNumThreads(n) }
    fun setKeepAudio(v: Boolean) = viewModelScope.launch { c.settings.setKeepOriginalAudio(v) }
    fun setAutoSave(v: Boolean) = viewModelScope.launch { c.settings.setAutoSave(v) }
    fun setDictionary(v: Boolean) = viewModelScope.launch { c.settings.setDictionaryEnabled(v) }
    fun deleteHistory() = viewModelScope.launch { c.history.deleteAll() }
    fun clearCache() = viewModelScope.launch(Dispatchers.IO) { if (!c.transcriptions.isBusy) c.importer.clearCache() }
    fun recommendedThreads() = c.engines.recommendedThreads()

    suspend fun storage(): StorageInfo = withContext(Dispatchers.IO) {
        val app = getApplication<Application>()
        fun size(f: File) = if (f.exists()) f.walkBottomUp().filter { it.isFile }.sumOf { it.length() } else 0L
        StorageInfo(
            models = c.modelStore.installedBytes(),
            audio = size(File(app.filesDir, "audio")),
            cache = c.importer.cacheBytes(),
            database = size(app.getDatabasePath("voice_transcriber.db").parentFile ?: app.filesDir),
            free = c.modelStore.freeBytes(),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenDictionary: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenHistory: () -> Unit,
    snackbar: SnackbarHostState,
    vm: SettingsViewModel = viewModel(),
) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val installed by vm.installed.collectAsStateWithLifecycle()
    val historyCount by vm.historyCount.collectAsStateWithLifecycle()
    var storage by remember { mutableStateOf<StorageInfo?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var confirmDeleteHistory by remember { mutableStateOf(false) }
    var showLicenses by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(refresh, historyCount) { storage = vm.storage() }

    Column(Modifier.fillMaxSize()) {
        AppTopBar("Einstellungen", onBack = onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {

            SectionCard {
                Header("Erscheinungsbild")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { m -> FilterChip(selected = s.themeMode == m, onClick = { vm.setTheme(m) }, label = { Text(m.label) }) }
                }
            }

            SectionCard {
                Header("Sprache der Sprachnachrichten")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("de" to "Deutsch", "auto" to "Automatisch", "en" to "Englisch").forEach { (code, label) ->
                        FilterChip(selected = s.language == code, onClick = { vm.setLanguage(code) }, label = { Text(label) })
                    }
                }
                Hint("„Automatisch“ nutzt die Spracherkennung von Whisper/Parakeet. Canary verwendet dann Deutsch.")
            }

            SectionCard {
                Header("Modellauswahl")
                SelectionMode.entries.forEach { m ->
                    Row(Modifier.fillMaxWidth().selectable(selected = s.selectionMode == m, onClick = { vm.setMode(m) }, role = Role.RadioButton),
                        verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = s.selectionMode == m, onClick = null)
                        Text(when (m) {
                            SelectionMode.MANUAL -> "Manuell ausgewähltes Modell"
                            else -> modeLabel(m).replaceFirstChar { it.uppercase() }
                        }, Modifier.padding(start = 8.dp, top = 10.dp, bottom = 10.dp))
                    }
                }
                Hint("Es werden ausschließlich installierte, lokale Modelle verwendet – niemals ein Online-Dienst.")
                Spacer(Modifier.height(8.dp))
                Text("Standardmodell", style = MaterialTheme.typography.titleSmall)
                if (installed.isEmpty()) TextButton(onClick = onOpenModels) { Text("Noch kein Modell installiert – jetzt herunterladen") }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    installed.forEach { spec ->
                        FilterChip(selected = s.manualModelId == spec.id, onClick = { vm.setDefaultModel(spec.id) }, label = { Text(spec.name) })
                    }
                }
            }

            SectionCard {
                Header("Leistung")
                Text("CPU-Threads", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0, 2, 4, 6).forEach { n ->
                        FilterChip(selected = s.numThreads == n, onClick = { vm.setThreads(n) },
                            label = { Text(if (n == 0) "Automatisch (${vm.recommendedThreads()})" else "$n") })
                    }
                }
                Hint("Mehr Threads sind nicht immer schneller, erhöhen aber Wärme und Akkuverbrauch.")
            }

            SectionCard {
                Header("Persönliches Wörterbuch")
                SwitchRow("Korrektur mit Wörterbuch", s.dictionaryEnabled, vm::setDictionary)
                TextButton(onClick = onOpenDictionary) { Text("Wörterbuch bearbeiten") }
            }

            SectionCard {
                Header("Daten")
                SwitchRow("Transkriptionen automatisch im Verlauf speichern", s.autoSaveHistory, vm::setAutoSave)
                SwitchRow("Originalaudiodateien speichern", s.keepOriginalAudio, vm::setKeepAudio)
                Hint("Standardmäßig wird nur der Text gespeichert. Mit gespeichertem Audio kannst du später mit einem anderen Modell erneut transkribieren.")
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                TextButton(onClick = onOpenHistory) { Text("Transkriptionsverlauf verwalten ($historyCount)") }
                TextButton(onClick = { confirmDeleteHistory = true }) { Text("Verlauf vollständig löschen", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onOpenModels) { Text("Installierte Modelle verwalten (${installed.size})") }
            }

            SectionCard {
                Header("Speicherplatz")
                storage?.let { st ->
                    InfoRow("Modelle", Format.bytes(st.models))
                    InfoRow("Verlauf (Datenbank)", Format.bytes(st.database))
                    InfoRow("Gespeicherte Audiodateien", Format.bytes(st.audio))
                    InfoRow("Temporäre Dateien", Format.bytes(st.cache))
                    InfoRow("Frei auf dem Gerät", Format.bytes(st.free))
                }
                TextButton(onClick = { vm.clearCache(); refresh++; scope.launch { snackbar.showSnackbar("Temporäre Dateien gelöscht") } }) {
                    Text("Temporäre Dateien löschen")
                }
            }

            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Lock, null, tint = MaterialTheme.colorScheme.primary)
                    Text("  Datenschutz", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(8.dp))
                PrivacyText()
            }

            SectionCard {
                Header("Über")
                InfoRow("Version", BuildConfig.VERSION_NAME)
                InfoRow("Spracherkennung", ModelCatalog.RUNTIME)
                TextButton(onClick = { showLicenses = true }) { Text("Lizenzen anzeigen") }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
    if (confirmDeleteHistory) ConfirmDialog("Verlauf löschen?", "Alle $historyCount Transkriptionen werden endgültig gelöscht.",
        "Alles löschen", onConfirm = { vm.deleteHistory() }, onDismiss = { confirmDeleteHistory = false }, destructive = true)
    if (showLicenses) ConfirmDialog("Lizenzen", LICENSES, "OK", onConfirm = {}, onDismiss = { showLicenses = false })
}

@Composable
private fun Header(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun Hint(text: String) {
    Spacer(Modifier.height(6.dp))
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun PrivacyText() {
    val points = listOf(
        "Die Spracherkennung läuft ausschließlich auf diesem Smartphone (sherpa-onnx / ONNX Runtime).",
        "Audiodateien und Texte werden niemals an Server übertragen. Es gibt kein Backend, keine Cloud-KI und keine OpenAI-/Google-Dienste.",
        "Keine Analytics, kein Tracking, keine Werbung, keine automatische Synchronisierung. Android-Backups der App-Daten sind deaktiviert.",
        "Das Internet wird nur genutzt, wenn du selbst ein Modell herunterlädst – und nur von GitHub (sherpa-onnx Releases).",
        "Fehlt ein Modell, wirst du informiert. Es wird nie auf eine Online-Erkennung ausgewichen.",
        "Originalaudiodateien werden nur als temporäre Kopie verarbeitet und standardmäßig nicht dauerhaft gespeichert.",
        "„Teilen“ öffnet nur das Android-Teilen-Menü – wohin der Text geht, entscheidest du.",
    )
    points.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 3.dp)) }
}

private const val LICENSES = """Voice Transcriber verwendet:

• sherpa-onnx 2.0.4 – Apache License 2.0 (k2-fsa)
• ONNX Runtime – MIT License (Microsoft)
• Apache Commons Compress – Apache License 2.0
• AndroidX / Jetpack Compose / Room / WorkManager – Apache License 2.0

Spracherkennungsmodelle (werden separat heruntergeladen):
• OpenAI Whisper (tiny, base, small, medium, large-v3-turbo) – MIT License
• NVIDIA Parakeet TDT 0.6B v3 – CC BY 4.0
• NVIDIA Canary 180M Flash – CC BY 4.0
ONNX-Exporte: k2-fsa/sherpa-onnx.

Details siehe docs/LICENSES.md im Quellcode."""
