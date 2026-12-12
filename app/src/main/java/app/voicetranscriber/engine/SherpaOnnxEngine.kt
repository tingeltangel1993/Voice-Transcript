package app.voicetranscriber.engine

import app.voicetranscriber.core.engine.EngineException
import app.voicetranscriber.core.engine.EngineFactory
import app.voicetranscriber.core.engine.EngineOptions
import app.voicetranscriber.core.engine.TranscriptionEngine
import app.voicetranscriber.core.model.EngineKind
import app.voicetranscriber.core.model.FileRole
import app.voicetranscriber.core.model.ModelCatalog
import app.voicetranscriber.core.model.ModelSpec
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineCanaryModelConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import java.io.File

/**
 * [TranscriptionEngine] backed by sherpa-onnx (ONNX Runtime). Runs entirely on the CPU of the
 * device; the native library has no network code path. Supports Whisper, NeMo transducer
 * (Parakeet) and NeMo Canary models from [ModelCatalog].
 *
 * Note: this file deliberately has no android.* imports so the exact same code can be
 * exercised on a desktop JVM with real models (see tools/jvm-engine-test).
 */
class SherpaOnnxEngine private constructor(
    override val modelId: String,
    override val maxSegmentSeconds: Float,
    private var recognizer: OfflineRecognizer?,
) : TranscriptionEngine {

    override fun transcribe(samples: FloatArray): String {
        val rec = recognizer ?: throw EngineException("Modell ist nicht geladen")
        val stream = rec.createStream()
        try {
            stream.acceptWaveform(samples, requiredSampleRate)
            rec.decode(stream)
            return rec.getResult(stream).text.trim()
        } catch (e: Throwable) {
            throw EngineException("Spracherkennung fehlgeschlagen: ${e.message}", e)
        } finally {
            stream.release()
        }
    }

    override fun close() {
        recognizer?.release()
        recognizer = null
    }

    companion object : EngineFactory {

        override fun create(modelId: String, modelDir: File, options: EngineOptions): TranscriptionEngine {
            val spec = ModelCatalog.byId(modelId) ?: throw EngineException("Unbekanntes Modell: $modelId")
            val config = buildConfig(spec, modelDir, options)
            val recognizer = try {
                OfflineRecognizer(assetManager = null, config = config)
            } catch (e: Throwable) {
                throw EngineException("Modell ${spec.name} konnte nicht geladen werden: ${e.message}", e)
            }
            return SherpaOnnxEngine(spec.id, spec.maxSegmentSeconds, recognizer)
        }

        fun buildConfig(spec: ModelSpec, modelDir: File, options: EngineOptions): OfflineRecognizerConfig {
            fun path(role: FileRole): String {
                val f = spec.file(role) ?: throw EngineException("Modell ${spec.name}: Datei $role fehlt im Katalog")
                val file = File(modelDir, f.fileName)
                if (!file.isFile) throw EngineException("Modelldatei fehlt: ${file.name}. Bitte Modell neu installieren.")
                return file.absolutePath
            }
            val lang = options.language.lowercase()
            val modelConfig = when (spec.engine) {
                EngineKind.WHISPER -> OfflineModelConfig(
                    whisper = OfflineWhisperModelConfig(
                        encoder = path(FileRole.ENCODER),
                        decoder = path(FileRole.DECODER),
                        // Empty language = automatic language detection by Whisper.
                        language = if (lang == "auto") "" else lang,
                        task = "transcribe",
                    ),
                    tokens = path(FileRole.TOKENS),
                )
                EngineKind.NEMO_TRANSDUCER -> OfflineModelConfig(
                    transducer = OfflineTransducerModelConfig(
                        encoder = path(FileRole.ENCODER),
                        decoder = path(FileRole.DECODER),
                        joiner = path(FileRole.JOINER),
                    ),
                    tokens = path(FileRole.TOKENS),
                    modelType = "nemo_transducer",
                )
                EngineKind.NEMO_CANARY -> {
                    // Canary needs an explicit language; "auto" falls back to German.
                    val canaryLang = if (lang in spec.languages) lang else "de"
                    OfflineModelConfig(
                        canary = OfflineCanaryModelConfig(
                            encoder = path(FileRole.ENCODER),
                            decoder = path(FileRole.DECODER),
                            srcLang = canaryLang,
                            tgtLang = canaryLang, // same language = transcription, no translation
                            usePnc = true,
                        ),
                        tokens = path(FileRole.TOKENS),
                    )
                }
            }
            modelConfig.numThreads = options.numThreads
            modelConfig.provider = "cpu"
            modelConfig.debug = false
            return OfflineRecognizerConfig(
                // The native runtime reads the real feature dimension (80/128 mel bins) from the model metadata.
                featConfig = FeatureConfig(sampleRate = 16_000, featureDim = 80),
                modelConfig = modelConfig,
                decodingMethod = "greedy_search",
            )
        }
    }
}
