package app.voicetranscriber.core.pipeline

import app.voicetranscriber.core.audio.Resampler
import app.voicetranscriber.core.audio.SegmentPlanner
import app.voicetranscriber.core.engine.TranscriptionEngine
import app.voicetranscriber.core.text.Correction
import app.voicetranscriber.core.text.DictionaryCorrector
import app.voicetranscriber.core.text.Tokens

data class PipelineResult(
    /** Text exactly as produced by the model (segments joined). */
    val rawText: String,
    /** Text after personal-dictionary correction (equal to [rawText] if nothing changed). */
    val text: String,
    val corrections: List<Correction>,
    val segmentCount: Int,
    val skippedSilentSegments: Int,
    /** Wall-clock time spent in the recognizer, in ms (model loading excluded). */
    val recognitionMs: Long,
    val audioDurationMs: Long,
) {
    /** Real-time factor: recognition time / audio duration (0.5 = twice as fast as real time). */
    val realTimeFactor: Double get() = if (audioDurationMs == 0L) 0.0 else recognitionMs.toDouble() / audioDurationMs
}

class TranscriptionCancelledException : Exception("Transkription abgebrochen")

/**
 * Engine independent processing: resample -> split at quiet points -> recognize
 * each segment in order -> join -> optional dictionary correction.
 */
class TranscriptionPipeline(
    private val corrector: DictionaryCorrector? = null,
    private val clock: () -> Long = System::nanoTime,
) {

    fun run(
        monoSamples: FloatArray,
        sampleRate: Int,
        engine: TranscriptionEngine,
        onProgress: (Float) -> Unit = {},
        isCancelled: () -> Boolean = { false },
    ): PipelineResult {
        val target = engine.requiredSampleRate
        val samples = if (sampleRate == target) monoSamples else Resampler.resample(monoSamples, sampleRate, target)
        val audioMs = samples.size * 1000L / target
        val segments = SegmentPlanner.plan(samples, target, engine.maxSegmentSeconds)
        val texts = ArrayList<String>(segments.size)
        var skipped = 0
        var recognitionNs = 0L
        onProgress(0f)
        segments.forEachIndexed { index, seg ->
            if (isCancelled()) throw TranscriptionCancelledException()
            if (seg.silent) {
                skipped++
            } else {
                val part = samples.copyOfRange(seg.start, seg.end)
                val t0 = clock()
                texts.add(engine.transcribe(part))
                recognitionNs += clock() - t0
            }
            onProgress((index + 1).toFloat() / segments.size)
        }
        val raw = Tokens.joinSegments(texts)
        val corrected = corrector?.correct(raw)
        return PipelineResult(
            rawText = raw,
            text = corrected?.correctedText ?: raw,
            corrections = corrected?.corrections ?: emptyList(),
            segmentCount = segments.size,
            skippedSilentSegments = skipped,
            recognitionMs = recognitionNs / 1_000_000,
            audioDurationMs = audioMs,
        )
    }
}
