package app.voicetranscriber.ui.compare

import android.app.Application
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.voicetranscriber.VoiceTranscriberApp
import app.voicetranscriber.core.audio.Format
import app.voicetranscriber.core.model.ModelCatalog
import app.voicetranscriber.core.text.DiffWord
import app.voicetranscriber.core.text.WordDiff
import app.voicetranscriber.data.db.TranscriptionEntity
import app.voicetranscriber.importer.ImportedAudio
import app.voicetranscriber.transcription.CompareStatus
import app.voicetranscriber.transcription.ComparisonEntry
import app.voicetranscriber.ui.components.AppTopBar
import app.voicetranscriber.ui.components.InfoRow
import app.voicetranscriber.ui.components.SectionCard
import app.voicetranscriber.ui.components.StatusChip
import app.voicetranscriber.ui.components.TextActions
import app.voicetranscriber.ui.theme.TranscriptTextStyle
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class CompareViewModel(app: Application, saved: SavedStateHandle) : AndroidViewModel(app) {
    private val c = (app as VoiceTranscriberApp).container
    val installed = c.modelStore.installedIds.map { ids -> ModelCatalog.models.filter { it.id in ids } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val audio = MutableStateFlow<ImportedAudio?>(null)
    val selected = MutableStateFlow<Set<String>>(emptySet())
    val entries = MutableStateFlow<List<ComparisonEntry>>(emptyList())
    val decodeProgress = MutableStateFlow(0f)
    val running = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)
    private var job: Job? = null

    init {
        val jobId = saved.get<String>("jobId").orEmpty()
        val historyId = saved.get<Long>("historyId") ?: -1L
        if (jobId.isNotEmpty()) audio.value = c.transcriptions.jobs.value.firstOrNull { it.id == jobId }?.audio
        if (historyId > 0) viewModelScope.launch {
            c.history.get(historyId)?.let { e: TranscriptionEntity -> audio.value = c.transcriptions.audioFromHistory(e) }
        }
    }

    fun pick(uri: android.net.Uri) = viewModelScope.launch {
        try {
            audio.value = c.importer.import(uri)
            entries.value = emptyList()
        } catch (e: Exception) { error.value = e.message }
    }

    fun toggle(id: String) { selected.value = if (id in selected.value) selected.value - id else selected.value + id }

    fun start() {
        val a = audio.value ?: return
        val specs = installed.value.filter { it.id in selected.value }
        if (specs.size < 2) return
        c.comparison.reset()
        running.value = true
        error.value = null
        job = viewModelScope.launch {
            try {
                c.comparison.run(a, specs, onDecodeProgress = { decodeProgress.value = it }, onUpdate = { entries.value = it })
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error.value = e.message
            } finally {
                running.value = false
            }
        }
    }

    fun stop() { c.comparison.stop(); job?.cancel() }

    /** Stores the chosen result in the history. */
    fun keep(entry: ComparisonEntry) = viewModelScope.launch {
        val a = audio.value ?: return@launch
        c.history.insert(
            TranscriptionEntity(
                fileName = a.displayName, text = entry.text, rawText = entry.text, createdAt = System.currentTimeMillis(),
                audioDurationMs = entry.audioDurationMs, modelId = entry.spec.id, modelName = entry.spec.name,
                processingMs = entry.recognitionMs, modelLoadMs = entry.loadMs, language = c.settings.current().language,
            )
        )
    }

    override fun onCleared() { c.comparison.stop() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CompareScreen(
    jobId: String,
    historyId: Long,
    onBack: () -> Unit,
    onOpenModels: () -> Unit,
    snackbar: SnackbarHostState,
    vm: CompareViewModel = viewModel(),
) {
    val installed by vm.installed.collectAsStateWithLifecycle()
    val audio by vm.audio.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val entries by vm.entries.collectAsStateWithLifecycle()
    val running by vm.running.collectAsStateWithLifecycle()
    val decode by vm.decodeProgress.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    var reference by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { vm.pick(it) } }

    Column(Modifier.fillMaxSize()) {
        AppTopBar("Modellvergleich", onBack = onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {

            SectionCard {
                Text("1. Audiodatei", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.AudioFile, null)
                    Spacer(Modifier.width(8.dp))
                    Text(audio?.displayName ?: "Keine Datei gewählt", modifier = Modifier.weight(1f))
                    TextButton(enabled = !running, onClick = { picker.launch(arrayOf("audio/*", "application/ogg", "video/mp4", "video/webm")) }) {
                        Text(if (audio == null) "Auswählen" else "Ändern")
                    }
                }
            }

            SectionCard {
                Text("2. Modelle (mindestens zwei)", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                if (installed.size < 2) {
                    Spacer(Modifier.height(6.dp))
                    Text("Für einen Vergleich müssen mindestens zwei Modelle installiert sein.", style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = onOpenModels) { Text("Zur Modellverwaltung") }
                }
                installed.forEach { spec ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = spec.id in selected, enabled = !running, onCheckedChange = { vm.toggle(spec.id) })
                        Column(Modifier.weight(1f)) {
                            Text(spec.name)
                            Text(Format.bytes(spec.installedBytes), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !running && audio != null && selected.size >= 2, onClick = { reference = 0; vm.start() }) {
                    Text("3. Vergleich starten")
                }
                if (running) OutlinedButton(onClick = vm::stop) { Text("Stoppen") }
            }
            if (running && entries.all { it.status == CompareStatus.WAITING }) {
                Text("Audio wird gelesen …", style = MaterialTheme.typography.bodySmall)
                LinearProgressIndicator(progress = { decode }, modifier = Modifier.fillMaxWidth())
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            val done = entries.filter { it.status == CompareStatus.DONE }
            if (done.size >= 2) {
                SectionCard {
                    Text("Unterschiede markieren gegenüber", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        done.forEachIndexed { i, e ->
                            FilterChip(selected = reference == i, onClick = { reference = i }, label = { Text(e.spec.name) })
                        }
                    }
                    Text("Wörter, die im Referenztext fehlen oder anders lauten, sind farbig hervorgehoben.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            val diffs: Map<String, List<DiffWord>> = remember(done.map { it.text }, reference) {
                if (done.size < 2) emptyMap() else {
                    val ref = reference.coerceIn(0, done.lastIndex)
                    val texts = done.map { it.text }
                    WordDiff.diffAgainstReference(texts, ref).mapIndexed { i, d -> done[i].spec.id to d }.toMap()
                }
            }
            val similarity: Map<String, Double> = remember(done.map { it.text }, reference) {
                if (done.size < 2) emptyMap() else {
                    val ref = done[reference.coerceIn(0, done.lastIndex)].text
                    done.associate { it.spec.id to WordDiff.diff(ref, it.text).similarity }
                }
            }

            entries.forEach { e ->
                ResultCard(e, diffs[e.spec.id], similarity[e.spec.id],
                    onCopy = { TextActions.copy(context, e.text) },
                    onKeep = { vm.keep(e); scope.launch { snackbar.showSnackbar("${e.spec.name}: im Verlauf gespeichert") } })
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ResultCard(e: ComparisonEntry, diff: List<DiffWord>?, similarity: Double?, onCopy: () -> Unit, onKeep: () -> Unit) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Memory, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
            Text(e.spec.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            when (e.status) {
                CompareStatus.WAITING -> StatusChip("Wartet", color = MaterialTheme.colorScheme.secondary)
                CompareStatus.LOADING -> StatusChip("Lädt Modell")
                CompareStatus.RUNNING -> StatusChip("${(e.progress * 100).toInt()} %")
                CompareStatus.DONE -> StatusChip("Fertig", icon = Icons.Filled.CheckCircle)
                CompareStatus.FAILED -> StatusChip("Fehler", color = MaterialTheme.colorScheme.error)
            }
        }
        if (e.status == CompareStatus.RUNNING) {
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(progress = { e.progress }, modifier = Modifier.fillMaxWidth())
        }
        e.error?.let { Spacer(Modifier.height(6.dp)); Text(it, color = MaterialTheme.colorScheme.error) }
        if (e.status == CompareStatus.DONE) {
            Spacer(Modifier.height(8.dp))
            InfoRow("Audiodauer", Format.seconds(e.audioDurationMs))
            InfoRow("Transkription", Format.seconds(e.recognitionMs))
            InfoRow("Verhältnis zur Audiodauer", Format.realTimeFactor(e.recognitionMs, e.audioDurationMs))
            InfoRow("Modell laden", Format.seconds(e.loadMs))
            InfoRow("Modellgröße", Format.bytes(e.spec.installedBytes))
            similarity?.let { InfoRow("Übereinstimmung", "${(it * 100).toInt()} %") }
            Spacer(Modifier.height(10.dp))
            val highlight = MaterialTheme.colorScheme.tertiaryContainer
            val onHighlight = MaterialTheme.colorScheme.onSurface
            SelectionContainer {
                if (diff == null) Text(e.text.ifBlank { "(kein Text)" }, style = TranscriptTextStyle)
                else Text(
                    buildAnnotatedString {
                        diff.forEachIndexed { i, w ->
                            if (i > 0) append(" ")
                            if (w.changed) withStyle(SpanStyle(background = highlight, color = onHighlight, fontWeight = FontWeight.SemiBold,
                                textDecoration = TextDecoration.Underline)) { append(w.text) }
                            else append(w.text)
                        }
                    },
                    style = TranscriptTextStyle,
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(onClick = onCopy, label = { Text("Kopieren") }, leadingIcon = { Icon(Icons.Filled.ContentCopy, null) })
                AssistChip(onClick = onKeep, label = { Text("Dieses Ergebnis speichern") })
            }
        }
    }
}
