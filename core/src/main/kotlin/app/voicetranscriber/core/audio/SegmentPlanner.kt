package app.voicetranscriber.core.audio

import kotlin.math.max
import kotlin.math.min

/** A contiguous part of the audio, in samples. [silent] segments contain no speech energy. */
data class Segment(val start: Int, val end: Int, val silent: Boolean) {
    val length: Int get() = end - start
}

/**
 * Splits long recordings into segments the recognizer can handle.
 *
 * Cut points are placed at the quietest 300 ms window inside the allowed range,
 * which in natural speech is a pause between words or sentences. Segments do not
 * overlap and cover the whole input in order, so no audio is lost or duplicated.
 * Segments without any speech energy are flagged as silent so the pipeline can
 * skip them (Whisper tends to invent text on pure silence).
 */
object SegmentPlanner {

    private const val FRAME_MS = 10
    private const val QUIET_WINDOW_MS = 300

    fun plan(
        samples: FloatArray,
        sampleRate: Int,
        maxSeconds: Float,
        minSeconds: Float = maxSeconds * 0.5f,
    ): List<Segment> {
        require(maxSeconds > 1f) { "maxSeconds too small" }
        if (samples.isEmpty()) return emptyList()
        val frameSize = sampleRate * FRAME_MS / 1000
        val rms = AudioMath.frameRms(samples, frameSize)
        val smooth = movingAverage(rms, QUIET_WINDOW_MS / FRAME_MS)
        val silenceThreshold = silenceThreshold(rms)

        val maxFrames = (maxSeconds * 1000 / FRAME_MS).toInt()
        val minFrames = (minSeconds * 1000 / FRAME_MS).toInt().coerceIn(1, maxFrames - 1)
        val totalFrames = rms.size

        val cutsInFrames = mutableListOf(0)
        var start = 0
        while (totalFrames - start > maxFrames) {
            val from = start + minFrames
            // Keep at least ~3 s for the last segment so a remainder is never a word fragment.
            val tailFrames = 3000 / FRAME_MS
            var to = min(start + maxFrames, totalFrames - tailFrames)
            if (to < from) to = min(start + maxFrames, totalFrames - 1)
            var best = to
            var bestValue = Float.MAX_VALUE
            for (f in from..to) {
                // "<=" prefers later cut points on ties -> fewer, longer segments.
                if (smooth[f] <= bestValue) { bestValue = smooth[f]; best = f }
            }
            // Refine: inside the quiet window pick the single quietest frame.
            val lo = max(from, best - QUIET_WINDOW_MS / FRAME_MS / 2)
            val hi = min(to, best + QUIET_WINDOW_MS / FRAME_MS / 2)
            var cut = best
            for (f in lo..hi) if (rms[f] < rms[cut]) cut = f
            cutsInFrames.add(cut)
            start = cut
        }

        val segments = ArrayList<Segment>()
        for (i in cutsInFrames.indices) {
            val s = cutsInFrames[i] * frameSize
            val e = if (i + 1 < cutsInFrames.size) cutsInFrames[i + 1] * frameSize else samples.size
            if (e <= s) continue
            val fStart = cutsInFrames[i]
            val fEnd = if (i + 1 < cutsInFrames.size) cutsInFrames[i + 1] else totalFrames
            var peakFrame = 0f
            for (f in fStart until fEnd) peakFrame = max(peakFrame, rms[f])
            segments.add(Segment(s, min(e, samples.size), silent = peakFrame < silenceThreshold))
        }
        return segments
    }

    /**
     * Conservative threshold: a segment is only treated as silent if even its loudest
     * 10 ms frame stays below 3 % of the recording's typical loud level (and below -54 dBFS
     * in absolute terms for very quiet files). Quiet speech is therefore never dropped.
     */
    internal fun silenceThreshold(rms: FloatArray): Float {
        if (rms.isEmpty()) return 0f
        val sorted = rms.copyOf().also { it.sort() }
        val p95 = sorted[((sorted.size - 1) * 0.95).toInt()]
        return max(0.002f, min(0.03f * p95, 0.01f))
    }

    private fun movingAverage(values: FloatArray, window: Int): FloatArray {
        val half = window / 2
        val prefix = DoubleArray(values.size + 1)
        for (i in values.indices) prefix[i + 1] = prefix[i] + values[i]
        return FloatArray(values.size) { i ->
            val a = max(0, i - half)
            val b = min(values.size, i + half + 1)
            ((prefix[b] - prefix[a]) / (b - a)).toFloat()
        }
    }
}
