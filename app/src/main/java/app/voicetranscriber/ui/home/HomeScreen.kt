package app.voicetranscriber.ui.home

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.voicetranscriber.VoiceTranscriberApp
import app.voicetranscriber.core.audio.Format
import app.voicetranscriber.core.model.SelectionMode
import app.voicetranscriber.data.settings.AppSettings
import app.voicetranscriber.transcription.IncomingResult
import app.voicetranscriber.ui.components.SectionCard
import app.voicetranscriber.ui.components.StatusChip
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

class HomeViewModel(app: Application) : AndroidViewModel(app) {
    private val c = (app as VoiceTranscriberApp).container
    val settings = c.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    val installed = c.modelStore.installedIds
    val latest = c.history.observeLatest().stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val historyCount = c.history.observeCount().stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    val jobs = c.transcriptions.jobs
    val selectedModel = combine(c.settings.settings, c.modelStore.installedIds) { s, _ -> c.transcriptions.selectModel(s) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    suspend fun import(uris: List<android.net.Uri>) = c.transcriptions.handleIncoming(uris)
}

@Composable
fun HomeScreen(
    onOpenJob: (String) -> Unit,
    onOpenHistory: () -> Unit,
    onOpenHistoryEntry: (Long) -> Unit,
    onOpenModels: () -> Unit,
    onOpenCompare: () -> Unit,
    onOpenRecord: () -> Unit,
    onOpenSettings: () -> Unit,
    snackbar: SnackbarHostState,
    vm: HomeViewModel = viewModel(),
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val installed by vm.installed.collectAsStateWithLifecycle()
    val latest by vm.latest.collectAsStateWithLifecycle()
    val historyCount by vm.historyCount.collectAsStateWithLifecycle()
    val jobs by vm.jobs.collectAsStateWithLifecycle()
    val selected by vm.selectedModel.collectAsStateWithLifecycle()
    val online = rememberIsOnline()
    val scope = rememberCoroutineScope()

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            when (val r = vm.import(uris)) {
                is IncomingResult.Started -> r.jobIds.firstOrNull()?.let(onOpenJob)
                is IncomingResult.NeedsModel -> { onOpenModels(); snackbar.showSnackbar("Bitte zuerst ein Modell herunterladen.") }
                is IncomingResult.Failed -> snackbar.showSnackbar(r.message)
            }
        }
    }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("VOICE TRANSCRIBER", style = MaterialTheme.typography.headlineSmall.copy(letterSpacing = MaterialTheme.typography.headlineLarge.letterSpacing),
                    color = MaterialTheme.colorScheme.onBackground)
                Text("„Deine Sprachnachrichten. Dein Text. Deine Daten.“", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onOpenSettings) { Icon(Icons.Filled.Settings, contentDescription = "Einstellungen") }
        }

        // Status
        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(selected?.name ?: "Kein Modell installiert", style = MaterialTheme.typography.titleMedium)
                    Text(
                        when {
                            selected == null -> "Lade ein Modell herunter, um zu starten."
                            settings.selectionMode == SelectionMode.MANUAL -> "Standardmodell · bereit"
                            else -> "Automatische Auswahl (${modeLabel(settings.selectionMode)}) · bereit"
                        },
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusChip("${installed.size} Modell${if (installed.size == 1) "" else "e"} installiert")
                if (installed.isNotEmpty()) StatusChip("Offline-bereit", icon = Icons.Filled.Lock)
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (online) Icons.Filled.Wifi else Icons.Filled.CloudOff, null, Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(6.dp))
                Text(
                    if (online) "Internet nur für Modell-Downloads. Transkription läuft lokal."
                    else "Kein Internet – Transkription funktioniert trotzdem vollständig.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (installed.isEmpty()) {
                Spacer(Modifier.height(12.dp))
                FilledTonalButton(onClick = onOpenModels) { Text("Modell herunterladen") }
            }
        }

        // Main action
        Button(
            onClick = { picker.launch(arrayOf("audio/*", "application/ogg", "video/mp4", "video/webm")) },
            modifier = Modifier.fillMaxWidth().height(64.dp),
            shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(),
        ) {
            Icon(Icons.Filled.AudioFile, contentDescription = null)
            Spacer(Modifier.width(10.dp))
            Text("Audiodatei importieren", style = MaterialTheme.typography.titleMedium)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FilledTonalButton(onClick = onOpenRecord, modifier = Modifier.weight(1f).height(52.dp), shape = RoundedCornerShape(16.dp)) {
                Icon(Icons.Filled.Mic, null); Spacer(Modifier.width(8.dp)); Text("Aufnehmen")
            }
            FilledTonalButton(onClick = onOpenCompare, modifier = Modifier.weight(1f).height(52.dp), shape = RoundedCornerShape(16.dp)) {
                Icon(Icons.Filled.CompareArrows, null); Spacer(Modifier.width(8.dp)); Text("Vergleichen")
            }
        }

        // Running jobs
        val active = jobs.filter { it.isActive }
        if (active.isNotEmpty()) {
            SectionCard(onClick = { onOpenJob(active.first().id) }) {
                Text("Läuft gerade", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(6.dp))
                active.take(3).forEach { j ->
                    Text(j.audio.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    LinearProgressIndicator(progress = { j.progress }, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
                }
            }
        }

        // Latest transcription
        SectionCard(onClick = latest?.let { l -> { onOpenHistoryEntry(l.id) } }) {
            Text("Letzte Transkription", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(6.dp))
            val l = latest
            if (l == null) {
                Text("Noch keine Transkription. Teile eine WhatsApp-Sprachnachricht mit der App oder importiere eine Datei.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text(l.text.ifBlank { "(kein Text erkannt)" }, style = MaterialTheme.typography.bodyLarge, maxLines = 4, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(6.dp))
                Text("${l.fileName} · ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(l.createdAt))} · ${l.modelName}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        NavRow(Icons.Filled.History, "Transkriptionsverlauf", "$historyCount Einträge", onOpenHistory)
        NavRow(Icons.Filled.Memory, "Modellverwaltung", "${installed.size} installiert", onOpenModels)

        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Share, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Text("So geht’s mit WhatsApp", style = MaterialTheme.typography.titleSmall)
            }
            Spacer(Modifier.height(6.dp))
            Text("Sprachnachricht im Chat lange drücken → Teilen → „Voice Transcriber“ wählen. Die Transkription startet sofort – komplett auf deinem Handy.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun NavRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    SectionCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

fun modeLabel(mode: SelectionMode) = when (mode) {
    SelectionMode.FASTEST -> "schnellstes Modell"
    SelectionMode.QUALITY -> "Qualitätsmodell"
    SelectionMode.LAST_USED -> "zuletzt verwendet"
    SelectionMode.MANUAL -> "manuell"
}

/** Observes whether any network is available (read-only system state, no traffic). */
@Composable
fun rememberIsOnline(): Boolean {
    val context = LocalContext.current
    var online by remember { mutableStateOf(isOnline(context)) }
    DisposableEffect(Unit) {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { online = true }
            override fun onLost(network: Network) { online = isOnline(context) }
        }
        runCatching { cm.registerDefaultNetworkCallback(cb) }
        onDispose { runCatching { cm.unregisterNetworkCallback(cb) } }
    }
    return online
}

private fun isOnline(context: Context): Boolean {
    val cm = context.getSystemService(ConnectivityManager::class.java)
    val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}

@Suppress("unused")
private fun bytes(b: Long) = Format.bytes(b)
