package app.voicetranscriber.core.engine

/**
 * Common interface for every local speech recognition engine.
 *
 * Implementations must run fully on-device. They receive mono PCM samples
 * (float, range -1..1) at [requiredSampleRate] and return plain text.
 * Every engine is used through this interface only, so new model families
 * (for example whisper.cpp) can be added without touching the UI or pipeline.
 */
interface TranscriptionEngine : AutoCloseable {

    /** Catalog id of the loaded model, e.g. "whisper-small". */
    val modelId: String

    /** Sample rate the engine expects. All bundled engines use 16 kHz. */
    val requiredSampleRate: Int get() = 16_000

    /**
     * Longest audio segment (seconds) the engine can process in one call.
     * Longer recordings are split by the pipeline at quiet points.
     */
    val maxSegmentSeconds: Float

    /**
     * Transcribes one segment. Must not be called concurrently on the same
     * instance. Throws [EngineException] on failure.
     */
    fun transcribe(samples: FloatArray): String

    /** Frees native memory. The instance must not be used afterwards. */
    override fun close()
}

/** Options shared by all engines. */
data class EngineOptions(
    /** ISO 639-1 language code ("de", "en", ...) or "auto" for detection where supported. */
    val language: String = "de",
    /** Number of CPU threads used by the native runtime. */
    val numThreads: Int = 4,
)

/** Creates engines for installed models. */
fun interface EngineFactory {
    fun create(modelId: String, modelDir: java.io.File, options: EngineOptions): TranscriptionEngine
}

class EngineException(message: String, cause: Throwable? = null) : Exception(message, cause)
