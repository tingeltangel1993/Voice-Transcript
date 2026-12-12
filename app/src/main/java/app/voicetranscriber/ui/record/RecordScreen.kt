package app.voicetranscriber.ui.record

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.voicetranscriber.VoiceTranscriberApp
import app.voicetranscriber.audio.RecorderStatus
import app.voicetranscriber.core.audio.Format
import app.voicetranscriber.transcription.IncomingResult
import app.voicetranscriber.ui.components.AppTopBar
import kotlinx.coroutines.launch

class RecordViewModel(app: Application) : AndroidViewModel(app) {
    private val c = (app as VoiceTranscriberApp).container
    val state = c.recorder.state

    fun start() = c.recorder.start()
    fun pause() = c.recorder.pause()
    fun resume() = c.recorder.resume()
    fun stop() = viewModelScope.launch { c.recorder.stop() }
    fun discard() = viewModelScope.launch { c.recorder.discard() }

    suspend fun transcribe(): IncomingResult {
        val file = c.recorder.stop() ?: return IncomingResult.Failed("Keine Aufnahme vorhanden.")
        val audio = c.importer.fromLocalFile(file, file.name)
        c.recorder.reset()
        return c.transcriptions.enqueueAuto(listOf(audio))
    }
}

@Composable
fun RecordScreen(
    onBack: () -> Unit,
    onOpenJob: (String) -> Unit,
    onOpenModels: () -> Unit,
    snackbar: SnackbarHostState,
    vm: RecordViewModel = viewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.start() else scope.launch { snackbar.showSnackbar("Ohne Mikrofonberechtigung ist keine Aufnahme möglich.") }
    }
    val level by animateFloatAsState(state.level, label = "level")

    Column(Modifier.fillMaxSize()) {
        AppTopBar("Sprachaufnahme", onBack = onBack)
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(Format.duration(state.elapsedMs), style = MaterialTheme.typography.displayMedium)
            Spacer(Modifier.height(8.dp))
            Text(
                when (state.status) {
                    RecorderStatus.IDLE -> "Bereit"
                    RecorderStatus.RECORDING -> "Aufnahme läuft"
                    RecorderStatus.PAUSED -> "Pausiert"
                    RecorderStatus.FINISHED -> "Aufnahme beendet"
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(40.dp))
            Box(contentAlignment = Alignment.Center) {
                Box(
                    Modifier.size(160.dp).scale(1f + level * 0.35f)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f), CircleShape)
                )
                FilledIconButton(
                    onClick = {
                        when (state.status) {
                            RecorderStatus.IDLE, RecorderStatus.FINISHED -> {
                                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) vm.start()
                                else permission.launch(Manifest.permission.RECORD_AUDIO)
                            }
                            RecorderStatus.RECORDING -> vm.pause()
                            RecorderStatus.PAUSED -> vm.resume()
                        }
                    },
                    modifier = Modifier.size(112.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(),
                ) {
                    Icon(
                        when (state.status) {
                            RecorderStatus.RECORDING -> Icons.Filled.Pause
                            RecorderStatus.PAUSED -> Icons.Filled.PlayArrow
                            else -> Icons.Filled.Mic
                        },
                        contentDescription = "Aufnahme",
                        modifier = Modifier.size(48.dp),
                    )
                }
            }
            Spacer(Modifier.height(40.dp))
            if (state.status == RecorderStatus.RECORDING || state.status == RecorderStatus.PAUSED) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = vm::discard) { Icon(Icons.Filled.Delete, null); Text(" Verwerfen") }
                    OutlinedButton(onClick = vm::stop) { Icon(Icons.Filled.Stop, null); Text(" Beenden") }
                }
                Spacer(Modifier.height(12.dp))
            }
            if (state.status != RecorderStatus.IDLE && state.elapsedMs > 500) {
                Button(
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    onClick = {
                        scope.launch {
                            when (val r = vm.transcribe()) {
                                is IncomingResult.Started -> r.jobIds.firstOrNull()?.let(onOpenJob)
                                is IncomingResult.NeedsModel -> { onOpenModels(); snackbar.showSnackbar("Bitte zuerst ein Modell herunterladen.") }
                                is IncomingResult.Failed -> snackbar.showSnackbar(r.message)
                            }
                        }
                    },
                ) { Text("Aufnahme transkribieren") }
            }
            state.error?.let { Spacer(Modifier.height(12.dp)); Text(it, color = MaterialTheme.colorScheme.error) }
            Spacer(Modifier.height(24.dp))
            Text("Die Aufnahme bleibt auf deinem Gerät und wird lokal verarbeitet.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
