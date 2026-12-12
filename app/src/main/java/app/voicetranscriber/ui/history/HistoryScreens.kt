package app.voicetranscriber.ui.history

import android.app.Application
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.voicetranscriber.VoiceTranscriberApp
import app.voicetranscriber.core.audio.Format
import app.voicetranscriber.core.model.ModelCatalog
import app.voicetranscriber.core.model.ModelSpec
import app.voicetranscriber.data.CorrectionsJson
import app.voicetranscriber.data.db.TranscriptionEntity
import app.voicetranscriber.ui.components.AppTopBar
import app.voicetranscriber.ui.components.ConfirmDialog
import app.voicetranscriber.ui.components.EmptyState
import app.voicetranscriber.ui.components.InfoRow
import app.voicetranscriber.ui.components.SectionCard
import app.voicetranscriber.ui.components.TextActions
import app.voicetranscriber.ui.theme.TranscriptTextStyle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalCoroutinesApi::class, kotlinx.coroutines.FlowPreview::class)
class HistoryViewModel(app: Application) : AndroidViewModel(app) {
    private val c = (app as VoiceTranscriberApp).container
    val query = MutableStateFlow("")
    val entries = query.debounce(200).flatMapLatest { c.history.observeAll(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun delete(id: Long) = viewModelScope.launch { c.history.delete(id) }
    fun deleteAll() = viewModelScope.launch { c.history.deleteAll() }
}

@Composable
fun HistoryScreen(onBack: () -> Unit, onOpen: (Long) -> Unit, vm: HistoryViewModel = viewModel()) {
    val query by vm.query.collectAsStateWithLifecycle()
    val entries by vm.entries.collectAsStateWithLifecycle()
    var confirmAll by remember { mutableStateOf(false) }
    var confirmOne by remember { mutableStateOf<TranscriptionEntity?>(null) }
    val context = LocalContext.current

    Column(Modifier.fillMaxSize()) {
        AppTopBar("Verlauf", onBack = onBack) {
            if (entries.isNotEmpty() || query.isNotBlank()) IconButton(onClick = { confirmAll = true }) {
                Icon(Icons.Filled.DeleteSweep, contentDescription = "Verlauf löschen")
            }
        }
        OutlinedTextField(
            value = query,
            onValueChange = { vm.query.value = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            placeholder = { Text("Nach Begriffen suchen") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { vm.query.value = "" }) { Icon(Icons.Filled.Clear, "Leeren") } },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
        )
        if (entries.isEmpty()) {
            EmptyState(Icons.Filled.History,
                if (query.isBlank()) "Noch keine Transkriptionen" else "Nichts gefunden",
                if (query.isBlank()) "Transkriptionen werden hier dauerhaft und nur lokal gespeichert." else "Kein Eintrag enthält „$query“.")
        } else {
            LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(entries, key = { it.id }) { e ->
                    SectionCard(onClick = { onOpen(e.id) }) {
                        Row(verticalAlignment = Alignment.Top) {
                            Column(Modifier.weight(1f)) {
                                Text(e.fileName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${dateTime(e.createdAt)} · ${Format.duration(e.audioDurationMs)} · ${e.modelName}",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { TextActions.copy(context, e.text) }) { Icon(Icons.Filled.ContentCopy, "Kopieren") }
                            IconButton(onClick = { confirmOne = e }) { Icon(Icons.Filled.Delete, "Löschen") }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(e.text.ifBlank { "(kein Text)" }, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
    if (confirmAll) ConfirmDialog("Verlauf löschen?", "Alle gespeicherten Transkriptionen werden endgültig von diesem Gerät gelöscht.",
        "Alles löschen", onConfirm = { vm.deleteAll() }, onDismiss = { confirmAll = false }, destructive = true)
    confirmOne?.let { e ->
        ConfirmDialog("Eintrag löschen?", "„${e.fileName}“ wird endgültig gelöscht.", "Löschen",
            onConfirm = { vm.delete(e.id) }, onDismiss = { confirmOne = null }, destructive = true)
    }
}

class HistoryDetailViewModel(app: Application, saved: SavedStateHandle) : AndroidViewModel(app) {
    private val c = (app as VoiceTranscriberApp).container
    val id: Long = saved.get<Long>("id") ?: -1
    val entry = c.history.observe(id).stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val installed = c.modelStore.installedIds.map { ids -> ModelCatalog.models.filter { it.id in ids } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun delete() = viewModelScope.launch { c.history.delete(id) }

    fun retranscribe(e: TranscriptionEntity, spec: ModelSpec): String? {
        val audio = c.transcriptions.audioFromHistory(e) ?: return null
        return c.transcriptions.enqueue(audio, spec)
    }

    fun writeText(uri: android.net.Uri, text: String) = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
        getApplication<Application>().contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HistoryDetailScreen(
    id: Long,
    onBack: () -> Unit,
    onOpenJob: (String) -> Unit,
    onCompare: (Long) -> Unit,
    snackbar: SnackbarHostState,
    vm: HistoryDetailViewModel = viewModel(),
) {
    val entry by vm.entry.collectAsStateWithLifecycle()
    val installed by vm.installed.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirmDelete by remember { mutableStateOf(false) }
    var showRaw by remember { mutableStateOf(false) }
    var modelMenu by remember { mutableStateOf(false) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val text = entry?.text
        if (uri != null && text != null) { vm.writeText(uri, text); scope.launch { snackbar.showSnackbar("Als Textdatei gespeichert") } }
    }

    Column(Modifier.fillMaxSize()) {
        AppTopBar("Transkription", onBack = onBack) {
            IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, "Löschen") }
        }
        val e = entry ?: return@Column
        val corrections = remember(e.correctionsJson) { CorrectionsJson.decode(e.correctionsJson) }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(e.fileName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (corrections.isNotEmpty()) TextButton(onClick = { showRaw = !showRaw }) {
                        Text(if (showRaw) "Korrigiert" else "Original")
                    }
                }
                Spacer(Modifier.height(8.dp))
                SelectionContainer { Text((if (showRaw) e.rawText else e.text).ifBlank { "(kein Text erkannt)" }, style = TranscriptTextStyle) }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(onClick = { TextActions.copy(context, e.text); scope.launch { snackbar.showSnackbar("Text kopiert") } },
                    label = { Text("Kopieren") }, leadingIcon = { Icon(Icons.Filled.ContentCopy, null) })
                AssistChip(onClick = { TextActions.share(context, e.text) }, label = { Text("Teilen") },
                    leadingIcon = { Icon(Icons.Filled.Share, null) })
                AssistChip(onClick = { exportLauncher.launch(TextActions.suggestedFileName(e.fileName)) },
                    label = { Text("Als Datei speichern") }, leadingIcon = { Icon(Icons.Filled.Save, null) })
                if (e.audioPath != null) {
                    Column {
                        AssistChip(onClick = { modelMenu = true }, label = { Text("Erneut transkribieren") },
                            leadingIcon = { Icon(Icons.Filled.Refresh, null) })
                        DropdownMenu(expanded = modelMenu, onDismissRequest = { modelMenu = false }) {
                            installed.forEach { spec ->
                                DropdownMenuItem(text = { Text(spec.name) }, onClick = {
                                    modelMenu = false
                                    vm.retranscribe(e, spec)?.let(onOpenJob)
                                        ?: scope.launch { snackbar.showSnackbar("Originalaudio nicht mehr vorhanden") }
                                })
                            }
                        }
                    }
                    AssistChip(onClick = { onCompare(e.id) }, label = { Text("Vergleichen") },
                        leadingIcon = { Icon(Icons.Filled.CompareArrows, null) })
                }
            }
            SectionCard {
                InfoRow("Datum", dateTime(e.createdAt))
                InfoRow("Audiodauer", Format.duration(e.audioDurationMs))
                InfoRow("Modell", e.modelName)
                InfoRow("Verarbeitungsdauer", Format.seconds(e.processingMs))
                InfoRow("Verhältnis zur Audiodauer", Format.realTimeFactor(e.processingMs, e.audioDurationMs))
                InfoRow("Originalaudio gespeichert", if (e.audioPath != null) "Ja" else "Nein")
                if (corrections.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text("Wörterbuch-Korrekturen", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    corrections.forEach { Text("„${it.original}“ → „${it.replacement}“", style = MaterialTheme.typography.bodyMedium) }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
    if (confirmDelete) ConfirmDialog("Eintrag löschen?", "Die Transkription wird endgültig gelöscht.", "Löschen",
        onConfirm = { vm.delete(); onBack() }, onDismiss = { confirmDelete = false }, destructive = true)
}

fun dateTime(ms: Long): String = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ms))
