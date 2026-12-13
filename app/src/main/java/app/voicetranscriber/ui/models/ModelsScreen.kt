package app.voicetranscriber.ui.models

import android.Manifest
import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.voicetranscriber.VoiceTranscriberApp
import app.voicetranscriber.core.audio.Format
import app.voicetranscriber.core.model.ModelSpec
import app.voicetranscriber.data.settings.AppSettings
import app.voicetranscriber.models.ModelState
import app.voicetranscriber.models.ModelStatus
import app.voicetranscriber.transcription.IncomingResult
import app.voicetranscriber.ui.components.AppTopBar
import app.voicetranscriber.ui.components.ConfirmDialog
import app.voicetranscriber.ui.components.InfoRow
import app.voicetranscriber.ui.components.RatingDots
import app.voicetranscriber.ui.components.SectionCard
import app.voicetranscriber.ui.components.StatusChip
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ModelsViewModel(app: Application) : AndroidViewModel(app) {
    private val c = (app as VoiceTranscriberApp).container
    val states = c.models.states.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val settings = c.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    val pending = c.transcriptions.pending

    fun freeBytes() = c.modelStore.freeBytes()
    fun download(spec: ModelSpec) = c.models.startDownload(spec)
    fun pause(spec: ModelSpec) = c.models.pause(spec)
    fun cancel(spec: ModelSpec) = c.models.cancel(spec)
    fun delete(spec: ModelSpec) = viewModelScope.launch {
        c.models.delete(spec)
        if (c.settings.current().manualModelId == spec.id) c.settings.setManualModel(null)
    }
    fun setDefault(spec: ModelSpec) = viewModelScope.launch { c.settings.setManualModel(spec.id) }
    suspend fun startPending() = c.transcriptions.startPending()
    fun discardPending() = c.transcriptions.discardPending()
}

@Composable
fun ModelsScreen(onBack: () -> Unit, onOpenJob: (String) -> Unit, snackbar: SnackbarHostState, vm: ModelsViewModel = viewModel()) {
    val states by vm.states.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val pending by vm.pending.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var confirmDownload by remember { mutableStateOf<ModelSpec?>(null) }
    var confirmDelete by remember { mutableStateOf<ModelSpec?>(null) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val anyInstalled = states.any { it.status == ModelStatus.INSTALLED }

    Column(Modifier.fillMaxSize()) {
        AppTopBar("Modellverwaltung", onBack = onBack)
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (pending.isNotEmpty()) item {
                SectionCard {
                    Text("${pending.size} Datei(en) warten auf ein Modell", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(if (anyInstalled) "Ein Modell ist installiert. Du kannst jetzt starten."
                        else "Lade ein Modell herunter. Empfehlung für Deutsch: Parakeet TDT 0.6B v3 oder Whisper Small.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(enabled = anyInstalled, onClick = {
                            scope.launch {
                                when (val r = vm.startPending()) {
                                    is IncomingResult.Started -> r.jobIds.firstOrNull()?.let(onOpenJob)
                                    else -> snackbar.showSnackbar("Noch kein Modell installiert.")
                                }
                            }
                        }) { Text("Jetzt transkribieren") }
                        TextButton(onClick = vm::discardPending) { Text("Verwerfen") }
                    }
                }
            }
            item {
                Text("Alle Modelle laufen ausschließlich lokal. Das Internet wird nur für den Download genutzt, den du hier startest. " +
                    "Danach funktioniert die Transkription auch im Flugmodus.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(states, key = { it.spec.id }) { state ->
                ModelCard(
                    state = state,
                    isDefault = settings.manualModelId == state.spec.id,
                    onDownload = { confirmDownload = state.spec },
                    onPause = { vm.pause(state.spec) },
                    onResume = { vm.download(state.spec) },
                    onCancel = { vm.cancel(state.spec) },
                    onDelete = { confirmDelete = state.spec },
                    onSetDefault = { vm.setDefault(state.spec) },
                )
            }
        }
    }

    confirmDownload?.let { spec ->
        val free = vm.freeBytes()
        val enough = free > spec.requiredFreeBytesForInstall + 100_000_000
        ConfirmDialog(
            title = "${spec.name} herunterladen?",
            text = "Download: ${Format.bytes(spec.archiveBytes)}\n" +
                "Speicherbedarf nach Installation: ${Format.bytes(spec.installedBytes)}\n" +
                "Während der Installation benötigt: ${Format.bytes(spec.requiredFreeBytesForInstall)}\n" +
                "Frei auf dem Gerät: ${Format.bytes(free)}\n\n" +
                (if (enough) "Quelle: GitHub (sherpa-onnx Releases). Die Datei wird per SHA-256 geprüft. Es werden keine Daten von dir übertragen."
                else "Nicht genug freier Speicher. Bitte zuerst Platz schaffen."),
            confirmLabel = if (enough) "Herunterladen" else "Trotzdem versuchen",
            onConfirm = {
                if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                vm.download(spec)
            },
            onDismiss = { confirmDownload = null },
        )
    }
    confirmDelete?.let { spec ->
        ConfirmDialog("${spec.name} löschen?",
            "Das Modell (${Format.bytes(spec.installedBytes)}) wird vom Gerät entfernt. Deine gespeicherten Transkriptionen bleiben erhalten.",
            "Löschen", onConfirm = { vm.delete(spec) }, onDismiss = { confirmDelete = null }, destructive = true)
    }
}

@Composable
private fun ModelCard(
    state: ModelState,
    isDefault: Boolean,
    onDownload: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    onSetDefault: () -> Unit,
) {
    val spec = state.spec
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(spec.name, style = MaterialTheme.typography.titleMedium)
                    if (isDefault) {
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.Filled.Star, "Standardmodell", tint = MaterialTheme.colorScheme.tertiary)
                    }
                }
                Text(spec.family, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            when (state.status) {
                ModelStatus.INSTALLED -> StatusChip("Installiert", icon = Icons.Filled.CheckCircle)
                ModelStatus.PAUSED -> StatusChip("Pausiert", color = MaterialTheme.colorScheme.tertiary)
                ModelStatus.FAILED -> StatusChip("Fehler", color = MaterialTheme.colorScheme.error)
                ModelStatus.NOT_INSTALLED -> StatusChip(Format.bytes(spec.archiveBytes), color = MaterialTheme.colorScheme.secondary)
                else -> StatusChip("Läuft", color = MaterialTheme.colorScheme.primary)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(spec.description, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Qualität", style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(90.dp))
            RatingDots(spec.quality)
            Spacer(Modifier.width(20.dp))
            Text("Tempo", style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(56.dp))
            RatingDots(spec.speed)
        }

        if (state.isBusy || state.status == ModelStatus.PAUSED) {
            Spacer(Modifier.height(12.dp))
            val label = when (state.status) {
                ModelStatus.WAITING -> "Wartet auf Internetverbindung …"
                ModelStatus.DOWNLOADING -> "Download: ${Format.bytes(state.downloadedBytes)} von ${Format.bytes(spec.archiveBytes)}"
                ModelStatus.VERIFYING -> "Integrität wird geprüft (SHA-256) …"
                ModelStatus.EXTRACTING -> "Wird installiert …"
                ModelStatus.PAUSED -> "Pausiert bei ${Format.bytes(state.downloadedBytes)} von ${Format.bytes(spec.archiveBytes)}"
                else -> ""
            }
            Text(label, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(progress = { state.fraction.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
        }
        state.error?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }

        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            when (state.status) {
                ModelStatus.NOT_INSTALLED -> Button(onClick = onDownload) {
                    Icon(Icons.Filled.Download, null); Spacer(Modifier.width(6.dp)); Text("Herunterladen")
                }
                ModelStatus.WAITING, ModelStatus.DOWNLOADING -> {
                    FilledTonalButton(onClick = onPause) { Icon(Icons.Filled.Pause, null); Spacer(Modifier.width(6.dp)); Text("Pausieren") }
                    TextButton(onClick = onCancel) { Text("Abbrechen") }
                }
                ModelStatus.VERIFYING, ModelStatus.EXTRACTING -> TextButton(onClick = onCancel) { Text("Abbrechen") }
                ModelStatus.PAUSED, ModelStatus.FAILED -> {
                    Button(onClick = onResume) {
                        Icon(Icons.Filled.PlayArrow, null); Spacer(Modifier.width(6.dp))
                        Text(if (state.downloadedBytes > 0) "Fortsetzen" else "Erneut versuchen")
                    }
                    TextButton(onClick = onCancel) { Text("Verwerfen") }
                }
                ModelStatus.INSTALLED -> {
                    if (!isDefault) FilledTonalButton(onClick = onSetDefault) { Text("Als Standard") }
                    OutlinedButton(onClick = onDelete) { Text("Löschen") }
                }
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { expanded = !expanded }) {
                Icon(if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, "Details")
            }
        }

        if (expanded) {
            Spacer(Modifier.height(4.dp))
            InfoRow("Hersteller / Projekt", spec.vendor)
            InfoRow("Modellfamilie", spec.family)
            InfoRow("Sprachen", when {
                spec.family == "Whisper" -> "99 Sprachen inkl. Deutsch"
                spec.languages.size > 6 -> "${spec.languages.size} Sprachen inkl. Deutsch"
                else -> spec.languages.joinToString { languageName(it) }
            })
            InfoRow("Download", Format.bytes(spec.archiveBytes))
            InfoRow("Speicherbedarf", Format.bytes(spec.installedBytes))
            InfoRow("Arbeitsspeicher (ca.)", Format.bytes(spec.ramBytes))
            InfoRow("Laufzeit", spec.runtime)
            InfoRow("Lizenz", spec.license)
            InfoRow("SHA-256", spec.archiveSha256.take(16) + "…")
            Spacer(Modifier.height(4.dp))
            Row {
                TextButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(spec.modelPage))) }) { Text("Modellseite") }
                TextButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(spec.licenseUrl))) }) { Text("Lizenz") }
                TextButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(spec.archiveUrl.substringBeforeLast("/download/") + "/tag/asr-models"))) }) { Text("Quelle") }
            }
        }
    }
}

fun languageName(code: String) = when (code) {
    "de" -> "Deutsch"; "en" -> "Englisch"; "fr" -> "Französisch"; "es" -> "Spanisch"; "it" -> "Italienisch"
    else -> code
}
