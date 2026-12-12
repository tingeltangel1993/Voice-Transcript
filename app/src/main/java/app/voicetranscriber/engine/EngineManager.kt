package app.voicetranscriber.engine

import android.app.ActivityManager
import android.content.Context
import app.voicetranscriber.core.audio.Format
import app.voicetranscriber.core.engine.EngineException
import app.voicetranscriber.core.engine.EngineFactory
import app.voicetranscriber.core.engine.EngineOptions
import app.voicetranscriber.core.engine.TranscriptionEngine
import app.voicetranscriber.core.model.ModelSpec
import app.voicetranscriber.models.ModelStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Owns the native recognizer. At most ONE model is loaded at a time: loading another model
 * first releases the current one, so two large models never occupy RAM together.
 * Before loading, free memory is checked to fail gracefully instead of being killed.
 */
class EngineManager(
    private val context: Context,
    private val store: ModelStore,
    private val factory: EngineFactory = SherpaOnnxEngine,
) {
    private val mutex = Mutex()
    private var loaded: TranscriptionEngine? = null
    private var loadedKey: String? = null

    data class Loaded(val engine: TranscriptionEngine, val loadMs: Long)

    /** Runs [block] with the engine for [spec], loading it if necessary. Calls are serialised. */
    suspend fun <T> use(spec: ModelSpec, options: EngineOptions, block: suspend (Loaded) -> T): T = mutex.withLock {
        val key = "${spec.id}|${options.language}|${options.numThreads}"
        var loadMs = 0L
        if (loadedKey != key || loaded == null) {
            unloadLocked()
            if (!store.isInstalled(spec)) {
                throw EngineException("Das Modell \"${spec.name}\" ist nicht installiert. Bitte in der Modellverwaltung herunterladen.")
            }
            checkResources(spec)
            val t0 = System.nanoTime()
            loaded = withContext(Dispatchers.Default) {
                try {
                    factory.create(spec.id, store.dir(spec), options)
                } catch (e: OutOfMemoryError) {
                    throw EngineException("Nicht genügend Arbeitsspeicher, um ${spec.name} zu laden. Bitte ein kleineres Modell wählen.", e)
                }
            }
            loadedKey = key
            loadMs = (System.nanoTime() - t0) / 1_000_000
        }
        block(Loaded(loaded!!, loadMs))
    }

    /** Releases the native model memory. */
    suspend fun unload() = mutex.withLock { unloadLocked() }

    private fun unloadLocked() {
        loaded?.close()
        loaded = null
        loadedKey = null
        System.gc()
    }

    fun loadedModelId(): String? = loadedKey?.substringBefore('|')

    /** Throws a friendly error if the device clearly cannot hold the model in RAM right now. */
    fun checkResources(spec: ModelSpec) {
        val am = context.getSystemService(ActivityManager::class.java)
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        // Allow some slack: Android can usually reclaim cached apps beyond "availMem".
        val required = (spec.ramBytes * 0.8).toLong()
        if (info.totalMem in 1 until spec.ramBytes + 1_000_000_000L) {
            throw EngineException(
                "${spec.name} benötigt etwa ${Format.bytes(spec.ramBytes)} RAM; dieses Gerät hat nur ${Format.bytes(info.totalMem)}. " +
                    "Bitte ein kleineres Modell verwenden."
            )
        }
        if (info.availMem < required) {
            throw EngineException(
                "Zu wenig freier Arbeitsspeicher (${Format.bytes(info.availMem)} frei, ${Format.bytes(spec.ramBytes)} benötigt). " +
                    "Bitte andere Apps schließen oder ein kleineres Modell wählen."
            )
        }
    }

    fun recommendedThreads(): Int {
        val cores = Runtime.getRuntime().availableProcessors()
        // Big cores only; using all 8 cores of a Snapdragon heats up the phone without being faster.
        return cores.coerceIn(1, 4)
    }
}
