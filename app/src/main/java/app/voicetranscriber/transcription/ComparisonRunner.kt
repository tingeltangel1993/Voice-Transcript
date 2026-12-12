package app.voicetranscriber.transcription

import app.voicetranscriber.audio.AudioDecoder
import app.voicetranscriber.core.engine.EngineOptions
import app.voicetranscriber.core.model.ModelSpec
import app.voicetranscriber.core.pipeline.TranscriptionPipeline
import app.voicetranscriber.data.settings.SettingsRepository
import app.voicetranscriber.engine.EngineManager
import app.voicetranscriber.importer.ImportedAudio
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

enum class CompareStatus { WAITING, LOADING, RUNNING, DONE, FAILED }

data class ComparisonEntry(
    val spec: ModelSpec,
    val status: CompareStatus = CompareStatus.WAITING,
    val progress: Float = 0f,
    val text: String = "",
    /** Measured recognition time (wall clock, model loading excluded). */
    val recognitionMs: Long = 0,
    /** Measured model loading time. */
    val loadMs: Long = 0,
    val audioDurationMs: Long = 0,
    val error: String? = null,
)

/**
 * Transcribes the same audio with several installed models, strictly one after another.
 * Every model is unloaded before the next one is loaded (EngineManager), so RAM usage stays
 * bounded. All times are real measurements on this device. The dictionary is NOT applied,
 * so the raw model output is compared.
 */
class ComparisonRunner(
    private val decoder: AudioDecoder,
    private val engines: EngineManager,
    private val settings: SettingsRepository,
) {
    suspend fun run(
        audio: ImportedAudio,
        specs: List<ModelSpec>,
        onDecodeProgress: (Float) -> Unit,
        onUpdate: (List<ComparisonEntry>) -> Unit,
    ) {
        var entries = specs.map { ComparisonEntry(it) }
        onUpdate(entries)
        fun set(i: Int, f: (ComparisonEntry) -> ComparisonEntry) {
            entries = entries.mapIndexed { idx, e -> if (idx == i) f(e) else e }
            onUpdate(entries)
        }
        val samples = withContext(Dispatchers.IO) { decoder.decode(audio.file, onDecodeProgress) }
        val s = settings.current()
        val options = EngineOptions(language = s.language, numThreads = if (s.numThreads > 0) s.numThreads else engines.recommendedThreads())
        try {
            for ((i, spec) in specs.withIndex()) {
                coroutineContext.ensureActive()
                set(i) { it.copy(status = CompareStatus.LOADING) }
                try {
                    engines.use(spec, options) { loaded ->
                        set(i) { it.copy(status = CompareStatus.RUNNING, loadMs = loaded.loadMs) }
                        val r = withContext(Dispatchers.Default) {
                            TranscriptionPipeline(null).run(
                                samples, AudioDecoder.TARGET_RATE, loaded.engine,
                                onProgress = { p -> set(i) { it.copy(progress = p) } },
                                isCancelled = { !coroutineContextIsActive() },
                            )
                        }
                        set(i) {
                            it.copy(status = CompareStatus.DONE, progress = 1f, text = r.text,
                                recognitionMs = r.recognitionMs, audioDurationMs = r.audioDurationMs)
                        }
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    set(i) { it.copy(status = CompareStatus.FAILED, error = e.message ?: e.javaClass.simpleName) }
                }
                engines.unload()
            }
        } finally {
            withContext(NonCancellable) { engines.unload() }
        }
    }

    @Volatile private var active = true
    private fun coroutineContextIsActive() = active
    fun stop() { active = false }
    fun reset() { active = true }
}
