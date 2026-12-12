package app.voicetranscriber.ui.transcribe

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
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Spellcheck
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.text.font.FontWeight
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
import app.voicetranscriber.transcription.JobStage
import app.voicetranscriber.transcription.TranscriptionJob
import app.voicetranscriber.ui.components.AppTopBar
import app.voicetranscriber.ui.components.InfoRow
import app.voicetranscriber.ui.components.SectionCard
import app.voicetranscriber.ui.components.StatusChip
import app.voicetranscriber.ui.components.TextActions
import app.voicetranscriber.ui.theme.TranscriptTextStyle
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class TranscribeViewModel(app: Application, saved: SavedStateHandle) : AndroidViewModel(app) {
    private val c = (app as VoiceTranscriberApp).container
    val jobId: String = saved.get<String>("jobId").orEmpty()
    val job = c.transcriptions.job(jobId).stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val queue = c.transcriptions.jobs.map { list -> list.filter { it.isActive && it.id != jobId } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val installed = c.modelStore.installedIds.map { ids -> ModelCatalog.models.filter { it.id in ids } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun retranscribe(spec: ModelSpec): String? = c.transcriptions.retranscribe(jobId, spec)
    fun cancel() = c.transcriptions.cancel(jobId)
    suspend fun save(): Long? = c.transcriptions.saveToHistory(jobId)

    fun writeText(uri: android.net.Uri, text: String) = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
        getApplication<Application>().contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TranscribeScreen(
    jobId: String,
    onBack: () -> Unit,
    onOpenJob: (String) -> Unit,
    onCompare: (String) -> Unit,
    onOpenModels: () -> Unit,
    snackbar: SnackbarHostState,
    vm: TranscribeViewModel = viewModel(),
) {
    val job by vm.job.collectAsStateWithLifecycle()
    val queue by vm.queue.collectAsStateWithLifecycle()
    val installed by vm.installed.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showRaw by remember { mutableStateOf(false) }
    var modelMenu by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val text = job?.result?.text
        if (uri != null && text != null) {
            vm.writeText(uri, text)
            scope.launch { snackbar.showSnackbar("Als Textdatei gespeichert") }
        }
    }

    Column(Modifier.fillMaxSize()) {
        AppTopBar("Transkription", onBack = onBack)
        val j = job
        if (j == null) {
            Text("Dieser Auftrag ist nicht mehr verfügbar (z. B. nach einem Neustart der App). Gespeicherte Ergebnisse findest du im Verlauf.",
                Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Column
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            FileCard(j)

            if (j.isActive) {
                SectionCard {
                    Text(j.stage.label, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(progress = { j.progress }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${(j.progress * 100).toInt()} %", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                        TextButton(onClick = vm::cancel) { Text("Abbrechen") }
                    }
                    Text("Die Verarbeitung läuft vollständig auf diesem Gerät – auch im Flugmodus.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            if (j.stage == JobStage.FAILED || j.stage == JobStage.CANCELLED) {
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.ErrorOutline, null, tint = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.width(8.dp))
                        Text(if (j.stage == JobStage.CANCELLED) "Abgebrochen" else "Transkription fehlgeschlagen",
                            style = MaterialTheme.typography.titleMedium)
                    }
                    j.error?.let { Spacer(Modifier.height(6.dp)); Text(it, style = MaterialTheme.typography.bodyMedium) }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { vm.retranscribe(j.spec)?.let(onOpenJob) }) { Text("Erneut versuchen") }
                        OutlinedButton(onClick = onOpenModels) { Text("Modelle") }
                    }
                }
            }

            val r = j.result
            if (r != null) {
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Text", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f))
                        if (r.corrections.isNotEmpty()) {
                            TextButton(onClick = { showRaw = !showRaw }) { Text(if (showRaw) "Korrigiert anzeigen" else "Original anzeigen") }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    SelectionContainer {
                        Text(
                            (if (showRaw) r.rawText else r.text).ifBlank { "(Es wurde keine Sprache erkannt.)" },
                            style = TranscriptTextStyle,
                        )
                    }
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(onClick = { TextActions.copy(context, r.text); scope.launch { snackbar.showSnackbar("Text kopiert") } },
                        label = { Text("Kopieren") }, leadingIcon = { Icon(Icons.Filled.ContentCopy, null) })
                    AssistChip(onClick = { TextActions.share(context, r.text) },
                        label = { Text("Teilen") }, leadingIcon = { Icon(Icons.Filled.Share, null) })
                    AssistChip(onClick = {
                        scope.launch {
                            val wasSaved = j.historyId != null
                            vm.save()
                            if (!wasSaved) snackbar.showSnackbar("Im Verlauf gespeichert")
                            exportLauncher.launch(TextActions.suggestedFileName(j.audio.displayName))
                        }
                    }, label = { Text(if (j.historyId != null) "Als Datei speichern" else "Speichern") },
                        leadingIcon = { Icon(Icons.Filled.Save, null) })
                    AssistChip(onClick = { vm.retranscribe(j.spec)?.let(onOpenJob) ?: scope.launch { snackbar.showSnackbar("Audiodatei nicht mehr verfügbar") } },
                        label = { Text("Erneut transkribieren") }, leadingIcon = { Icon(Icons.Filled.Refresh, null) })
                    Column {
                        AssistChip(onClick = { modelMenu = true }, label = { Text("Modell wechseln") },
                            leadingIcon = { Icon(Icons.Filled.Memory, null) })
                        DropdownMenu(expanded = modelMenu, onDismissRequest = { modelMenu = false }) {
                            installed.forEach { spec ->
                                DropdownMenuItem(
                                    text = { Text(spec.name + if (spec.id == j.spec.id) "  (aktuell)" else "") },
                                    onClick = {
                                        modelMenu = false
                                        vm.retranscribe(spec)?.let(onOpenJob)
                                            ?: scope.launch { snackbar.showSnackbar("Audiodatei nicht mehr verfügbar") }
                                    },
                                )
                            }
                            DropdownMenuItem(text = { Text("Weitere Modelle installieren …") }, onClick = { modelMenu = false; onOpenModels() })
                        }
                    }
                    AssistChip(onClick = { onCompare(j.id) }, label = { Text("Vergleichen") },
                        leadingIcon = { Icon(Icons.Filled.CompareArrows, null) })
                }

                SectionCard {
                    Text("Details", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(6.dp))
                    InfoRow("Verarbeitungsdauer", Format.seconds(r.recognitionMs))
                    InfoRow("Im Verhältnis zur Audiodauer", Format.realTimeFactor(r.recognitionMs, r.audioDurationMs))
                    if (r.loadMs > 0) InfoRow("Modell laden", Format.seconds(r.loadMs))
                    InfoRow("Abschnitte", r.segmentCount.toString())
                    InfoRow("Gespeichert", if (j.historyId != null) "Ja, im Verlauf" else "Nein")
                }

                if (r.corrections.isNotEmpty()) {
                    SectionCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Spellcheck, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("${r.corrections.size} Korrektur(en) durch dein Wörterbuch", style = MaterialTheme.typography.titleSmall)
                        }
                        Spacer(Modifier.height(6.dp))
                        r.corrections.forEach { c ->
                            Text("„${c.original}“ → „${c.replacement}“", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }

            if (queue.isNotEmpty()) {
                SectionCard {
                    Text("Warteschlange", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    queue.forEach { q ->
                        TextButton(onClick = { onOpenJob(q.id) }) { Text("${q.audio.displayName} – ${q.stage.label}") }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FileCard(j: TranscriptionJob) {
    SectionCard {
        Text(j.audio.displayName, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            StatusChip(j.spec.name, icon = Icons.Filled.Memory)
            j.info?.let { info ->
                if (info.durationMs > 0) StatusChip(Format.duration(info.durationMs), color = MaterialTheme.colorScheme.secondary)
                StatusChip(info.container.label, color = MaterialTheme.colorScheme.secondary)
            }
            StatusChip(Format.bytes(j.audio.sizeBytes), color = MaterialTheme.colorScheme.secondary)
        }
        j.info?.let { info ->
            if (info.sampleRate > 0) {
                Spacer(Modifier.height(6.dp))
                Text("${info.codec} · ${info.sampleRate} Hz · ${if (info.channels == 1) "Mono" else "${info.channels} Kanäle"}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
