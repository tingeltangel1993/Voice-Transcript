package app.voicetranscriber.transcription

import android.content.Context
import android.net.Uri
import app.voicetranscriber.audio.AudioDecodeException
import app.voicetranscriber.audio.AudioDecoder
import app.voicetranscriber.audio.AudioInfo
import app.voicetranscriber.core.engine.EngineException
import app.voicetranscriber.core.engine.EngineOptions
import app.voicetranscriber.core.model.ModelCatalog
import app.voicetranscriber.core.model.ModelSelector
import app.voicetranscriber.core.model.ModelSpec
import app.voicetranscriber.core.pipeline.PipelineResult
import app.voicetranscriber.core.pipeline.TranscriptionCancelledException
import app.voicetranscriber.core.pipeline.TranscriptionPipeline
import app.voicetranscriber.core.text.Correction
import app.voicetranscriber.core.text.DictionaryCorrector
import app.voicetranscriber.data.CorrectionsJson
import app.voicetranscriber.data.DictionaryRepository
import app.voicetranscriber.data.TranscriptionRepository
import app.voicetranscriber.data.db.TranscriptionEntity
import app.voicetranscriber.data.settings.AppSettings
import app.voicetranscriber.data.settings.SettingsRepository
import app.voicetranscriber.engine.EngineManager
import app.voicetranscriber.importer.AudioImporter
import app.voicetranscriber.importer.ImportedAudio
import app.voicetranscriber.models.ModelStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class JobStage(val label: String) {
    QUEUED("Wartet …"),
    DECODING("Audio wird gelesen …"),
    LOADING_MODEL("Modell wird geladen …"),
    TRANSCRIBING("Wird transkribiert …"),
    DONE("Fertig"),
    FAILED("Fehler"),
    CANCELLED("Abgebrochen"),
}

data class JobResult(
    val text: String,
    val rawText: String,
    val corrections: List<Correction>,
    val recognitionMs: Long,
    val loadMs: Long,
    val audioDurationMs: Long,
    val segmentCount: Int,
)

data class TranscriptionJob(
    val id: String,
    val audio: ImportedAudio,
    val spec: ModelSpec,
    val stage: JobStage = JobStage.QUEUED,
    val progress: Float = 0f,
    val info: AudioInfo? = null,
    val result: JobResult? = null,
    val error: String? = null,
    val historyId: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
) {
    val isActive: Boolean get() = stage in setOf(JobStage.QUEUED, JobStage.DECODING, JobStage.LOADING_MODEL, JobStage.TRANSCRIBING)
}

/** Result of handling shared files. */
sealed interface IncomingResult {
    data class Started(val jobIds: List<String>) : IncomingResult
    /** Files are kept and transcribed as soon as a model is installed. */
    data class NeedsModel(val count: Int) : IncomingResult
    data class Failed(val message: String) : IncomingResult
}

/**
 * App-wide transcription queue. Jobs survive screen changes and rotation; they run one after
 * another, so only one model is ever active. When the queue is empty the model is unloaded.
 */
class TranscriptionManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val importer: AudioImporter,
    private val decoder: AudioDecoder,
    private val engines: EngineManager,
    private val store: ModelStore,
    private val settings: SettingsRepository,
    private val history: TranscriptionRepository,
    private val dictionary: DictionaryRepository,
) {
    private val _jobs = MutableStateFlow<List<TranscriptionJob>>(emptyList())
    val jobs: StateFlow<List<TranscriptionJob>> = _jobs.asStateFlow()

    private val _pending = MutableStateFlow<List<ImportedAudio>>(emptyList())
    /** Files that arrived while no model was installed. */
    val pending: StateFlow<List<ImportedAudio>> = _pending.asStateFlow()

    private val queue = Channel<String>(Channel.UNLIMITED)
    private val cancelled = ConcurrentHashMap.newKeySet<String>()

    init {
        scope.launch(Dispatchers.Default) {
            for (id in queue) {
                runJob(id)
                if (_jobs.value.none { it.stage == JobStage.QUEUED }) engines.unload()
            }
        }
    }

    fun job(id: String): Flow<TranscriptionJob?> = jobs.map { list -> list.firstOrNull { it.id == id } }

    val isBusy: Boolean get() = _jobs.value.any { it.isActive }

    /** Imports shared/picked files and starts transcription with the automatically selected model. */
    suspend fun handleIncoming(uris: List<Uri>): IncomingResult {
        val imported = ArrayList<ImportedAudio>()
        val errors = ArrayList<String>()
        for (uri in uris) {
            try { imported.add(importer.import(uri)) } catch (e: Exception) { errors.add(e.message ?: "Import fehlgeschlagen") }
        }
        if (imported.isEmpty()) return IncomingResult.Failed(errors.firstOrNull() ?: "Keine Audiodatei empfangen.")
        return enqueueAuto(imported)
    }

    suspend fun enqueueAuto(files: List<ImportedAudio>): IncomingResult {
        val spec = selectModel(settings.current())
        if (spec == null) {
            _pending.update { it + files }
            return IncomingResult.NeedsModel(_pending.value.size)
        }
        return IncomingResult.Started(files.map { enqueue(it, spec) })
    }

    /** Starts the files that were waiting for a model. */
    suspend fun startPending(): IncomingResult {
        val files = _pending.value
        if (files.isEmpty()) return IncomingResult.Started(emptyList())
        val spec = selectModel(settings.current()) ?: return IncomingResult.NeedsModel(files.size)
        _pending.value = emptyList()
        return IncomingResult.Started(files.map { enqueue(it, spec) })
    }

    fun discardPending() { _pending.value = emptyList() }

    fun selectModel(s: AppSettings): ModelSpec? =
        ModelSelector.select(s.selectionMode, store.installedModels(), s.manualModelId, s.lastUsedModelId)

    fun enqueue(audio: ImportedAudio, spec: ModelSpec): String {
        val id = UUID.randomUUID().toString()
        _jobs.update { it + TranscriptionJob(id, audio, spec) }
        queue.trySend(id)
        return id
    }

    /** Transcribes the same audio again, optionally with another model. Returns the new job id. */
    fun retranscribe(jobId: String, spec: ModelSpec): String? {
        val old = _jobs.value.firstOrNull { it.id == jobId } ?: return null
        if (!old.audio.file.exists()) return null
        return enqueue(old.audio, spec)
    }

    fun cancel(jobId: String) {
        cancelled.add(jobId)
        update(jobId) { if (it.stage == JobStage.QUEUED) it.copy(stage = JobStage.CANCELLED) else it }
    }

    fun clearFinished() = _jobs.update { list -> list.filter { it.isActive } }

    private fun update(id: String, f: (TranscriptionJob) -> TranscriptionJob) =
        _jobs.update { list -> list.map { if (it.id == id) f(it) else it } }

    private suspend fun runJob(id: String) {
        val job = _jobs.value.firstOrNull { it.id == id } ?: return
        if (job.stage == JobStage.CANCELLED || id in cancelled) return
        val isCancelled = { id in cancelled }
        try {
            val s = settings.current()
            update(id) { it.copy(stage = JobStage.DECODING, progress = 0f) }
            val info = withContext(Dispatchers.IO) { decoder.probe(job.audio.file) }
            update(id) { it.copy(info = info) }
            val samples = withContext(Dispatchers.IO) {
                decoder.decode(job.audio.file, onProgress = { p -> update(id) { it.copy(progress = p * 0.2f) } }, isCancelled = isCancelled)
            }
            val corrector = if (s.dictionaryEnabled) dictionary.terms().takeIf { it.isNotEmpty() }?.let { DictionaryCorrector(it) } else null
            val options = EngineOptions(language = s.language, numThreads = if (s.numThreads > 0) s.numThreads else engines.recommendedThreads())
            update(id) { it.copy(stage = JobStage.LOADING_MODEL, progress = 0.2f) }
            val (result, loadMs) = engines.use(job.spec, options) { loaded ->
                update(id) { it.copy(stage = JobStage.TRANSCRIBING, progress = 0.25f) }
                val r: PipelineResult = withContext(Dispatchers.Default) {
                    TranscriptionPipeline(corrector).run(
                        samples, AudioDecoder.TARGET_RATE, loaded.engine,
                        onProgress = { p -> update(id) { it.copy(progress = 0.25f + 0.75f * p) } },
                        isCancelled = isCancelled,
                    )
                }
                r to loaded.loadMs
            }
            val jr = JobResult(result.text, result.rawText, result.corrections, result.recognitionMs, loadMs,
                result.audioDurationMs, result.segmentCount)
            settings.setLastUsedModel(job.spec.id)
            val historyId = if (s.autoSaveHistory) saveToHistory(job, jr, s) else null
            update(id) { it.copy(stage = JobStage.DONE, progress = 1f, result = jr, historyId = historyId) }
        } catch (e: TranscriptionCancelledException) {
            update(id) { it.copy(stage = JobStage.CANCELLED) }
        } catch (e: AudioDecodeException) {
            update(id) { it.copy(stage = JobStage.FAILED, error = e.message) }
        } catch (e: EngineException) {
            update(id) { it.copy(stage = JobStage.FAILED, error = e.message) }
        } catch (e: OutOfMemoryError) {
            engines.unload()
            update(id) { it.copy(stage = JobStage.FAILED, error = "Nicht genügend Arbeitsspeicher. Bitte ein kleineres Modell wählen.") }
        } catch (e: Exception) {
            update(id) { it.copy(stage = JobStage.FAILED, error = "Unerwarteter Fehler: ${e.message ?: e.javaClass.simpleName}") }
        }
    }

    /** Saves a finished job (also used by the "Speichern" button when auto-save is off). */
    suspend fun saveToHistory(jobId: String): Long? {
        val job = _jobs.value.firstOrNull { it.id == jobId } ?: return null
        job.historyId?.let { return it }
        val r = job.result ?: return null
        val idSaved = saveToHistory(job, r, settings.current())
        update(jobId) { it.copy(historyId = idSaved) }
        return idSaved
    }

    private suspend fun saveToHistory(job: TranscriptionJob, r: JobResult, s: AppSettings): Long = withContext(Dispatchers.IO) {
        val audioCopy = if (s.keepOriginalAudio) {
            val dir = File(context.filesDir, "audio").apply { mkdirs() }
            val ext = job.audio.file.extension.ifBlank { "bin" }
            File(dir, "${UUID.randomUUID()}.$ext").also { job.audio.file.copyTo(it, overwrite = true) }.absolutePath
        } else null
        history.insert(
            TranscriptionEntity(
                fileName = job.audio.displayName,
                text = r.text,
                rawText = r.rawText,
                correctionsJson = CorrectionsJson.encode(r.corrections),
                createdAt = System.currentTimeMillis(),
                audioDurationMs = r.audioDurationMs,
                modelId = job.spec.id,
                modelName = job.spec.name,
                processingMs = r.recognitionMs,
                modelLoadMs = r.loadMs,
                language = s.language,
                audioPath = audioCopy,
            )
        )
    }

    /** Wraps a history entry's stored audio so it can be transcribed again. */
    fun audioFromHistory(entity: TranscriptionEntity): ImportedAudio? {
        val path = entity.audioPath ?: return null
        val f = File(path)
        return if (f.exists()) importer.fromLocalFile(f, entity.fileName) else null
    }

    fun modelById(id: String) = ModelCatalog.byId(id)
}
