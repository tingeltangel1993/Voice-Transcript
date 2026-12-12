package app.voicetranscriber

import android.app.Application
import app.voicetranscriber.audio.AudioDecoder
import app.voicetranscriber.audio.AudioRecorder
import app.voicetranscriber.data.DictionaryRepository
import app.voicetranscriber.data.TranscriptionRepository
import app.voicetranscriber.data.db.AppDatabase
import app.voicetranscriber.data.settings.SettingsRepository
import app.voicetranscriber.engine.EngineManager
import app.voicetranscriber.importer.AudioImporter
import app.voicetranscriber.models.ModelRepository
import app.voicetranscriber.models.ModelStore
import app.voicetranscriber.transcription.ComparisonRunner
import app.voicetranscriber.transcription.TranscriptionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class VoiceTranscriberApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.appScope.launch(Dispatchers.IO) { container.importer.cleanupOldImports() }
    }
}

/** Simple manual dependency container (no DI framework needed). */
class AppContainer(app: Application) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val database = AppDatabase.create(app)
    val settings = SettingsRepository(app)
    val history = TranscriptionRepository(database.transcriptions())
    val dictionary = DictionaryRepository(database.dictionary())
    val importer = AudioImporter(app)
    val decoder = AudioDecoder()
    val modelStore = ModelStore(app)
    val models = ModelRepository(app, modelStore, appScope)
    val engines = EngineManager(app, modelStore)
    val recorder = AudioRecorder(app)
    val transcriptions = TranscriptionManager(app, appScope, importer, decoder, engines, modelStore, settings, history, dictionary)
    val comparison = ComparisonRunner(decoder, engines, settings)
}
