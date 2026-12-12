package app.voicetranscriber

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.voicetranscriber.data.settings.AppSettings
import app.voicetranscriber.importer.SharedIntentParser
import app.voicetranscriber.transcription.IncomingResult
import app.voicetranscriber.ui.AppNavHost
import app.voicetranscriber.ui.theme.VoiceTranscriberTheme
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Only handle the share intent once (not again after rotation).
        if (savedInstanceState == null) viewModel.handleIntent(intent)
        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            VoiceTranscriberTheme(settings.themeMode) {
                AppNavHost(events = viewModel.events)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        viewModel.handleIntent(intent)
    }
}

sealed interface MainEvent {
    data class OpenJob(val jobId: String, val more: Int) : MainEvent
    data class OpenModels(val message: String) : MainEvent
    data class Message(val text: String) : MainEvent
}

class MainViewModel(app: android.app.Application) : AndroidViewModel(app) {
    private val container = (app as VoiceTranscriberApp).container
    private val _events = Channel<MainEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    val settings = container.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    fun handleIntent(intent: Intent?) {
        if (intent == null || !SharedIntentParser.isAudioIntent(intent)) return
        val uris: List<Uri> = SharedIntentParser.extractUris(intent)
        // Import immediately while the temporary read permission for the shared URIs is valid.
        viewModelScope.launch {
            when (val r = container.transcriptions.handleIncoming(uris)) {
                is IncomingResult.Started -> r.jobIds.firstOrNull()?.let { _events.send(MainEvent.OpenJob(it, r.jobIds.size - 1)) }
                is IncomingResult.NeedsModel -> _events.send(
                    MainEvent.OpenModels("Es ist noch kein Spracherkennungsmodell installiert. Bitte lade ein Modell herunter – die Datei wird danach transkribiert.")
                )
                is IncomingResult.Failed -> _events.send(MainEvent.Message(r.message))
            }
        }
    }
}
