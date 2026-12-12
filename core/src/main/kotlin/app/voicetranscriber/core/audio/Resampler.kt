package app.voicetranscriber.core.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * High quality band-limited resampler (windowed sinc, Kaiser window).
 *
 * Works for arbitrary rate ratios (48 kHz -> 16 kHz, 44.1 kHz -> 16 kHz, 8 kHz -> 16 kHz ...).
 * When downsampling, the cutoff is lowered to avoid aliasing.
 * The filter is tabulated with [PHASES] sub-sample positions and linearly interpolated,
 * so the cost per output sample is about 2 * [ZERO_CROSSINGS] / cutoff multiply-adds.
 */
object Resampler {

    private const val ZERO_CROSSINGS = 16
    private const val PHASES = 512
    private const val KAISER_BETA = 8.6

    fun resample(input: FloatArray, inRate: Int, outRate: Int): FloatArray {
        require(inRate > 0 && outRate > 0) { "Sample rates must be positive" }
        if (inRate == outRate || input.isEmpty()) return input.copyOf()
        val outLength = floor(input.size * (outRate.toDouble() / inRate)).toInt().coerceAtLeast(1)
        return resampleRange(input, inRate, outRate, 0L, 0L, outLength.toLong())
    }

    private class Filter(val inRate: Int, val outRate: Int, val halfWidth: Double, val table: DoubleArray)

    @Volatile private var cached: Filter? = null

    private fun filter(inRate: Int, outRate: Int): Filter {
        cached?.let { if (it.inRate == inRate && it.outRate == outRate) return it }
        val ratio = outRate.toDouble() / inRate
        // Cutoff relative to the input Nyquist frequency, with 5 % guard band.
        val cutoff = min(1.0, ratio) * 0.95
        val halfWidth = ZERO_CROSSINGS / cutoff // in input samples
        return Filter(inRate, outRate, halfWidth, buildTable(cutoff, halfWidth)).also { cached = it }
    }

    /**
     * Computes output samples [outFrom, outTo) (absolute output indices) from a window of the input
     * whose first sample has absolute index [windowStart]. Input outside the window counts as zero,
     * so callers must provide enough context (see [StreamingResampler]).
     */
    fun resampleRange(
        window: FloatArray, inRate: Int, outRate: Int,
        windowStart: Long, outFrom: Long, outTo: Long,
    ): FloatArray {
        val f = filter(inRate, outRate)
        val table = f.table
        val halfWidth = f.halfWidth
        val step = inRate.toDouble() / outRate
        val count = (outTo - outFrom).toInt().coerceAtLeast(0)
        val output = FloatArray(count)
        val tableSize = table.size
        for (o in 0 until count) {
            val t = (outFrom + o) * step - windowStart // position inside the window
            val first = ceil(t - halfWidth).toInt().coerceAtLeast(0)
            val last = floor(t + halfWidth).toInt().coerceAtMost(window.size - 1)
            var acc = 0.0
            var k = first
            while (k <= last) {
                val pos = abs(t - k) * PHASES
                val idx = pos.toInt()
                if (idx + 1 < tableSize) {
                    val frac = pos - idx
                    acc += window[k] * (table[idx] + (table[idx + 1] - table[idx]) * frac)
                }
                k++
            }
            output[o] = acc.toFloat()
        }
        return output
    }

    /** Filter values h(x) for x = 0 .. halfWidth in steps of 1/PHASES input samples. */
    private fun buildTable(cutoff: Double, halfWidth: Double): DoubleArray {
        val size = ceil(halfWidth * PHASES).toInt() + 2
        val table = DoubleArray(size)
        val i0Beta = besselI0(KAISER_BETA)
        for (i in 0 until size) {
            val x = i.toDouble() / PHASES
            if (x > halfWidth) {
                table[i] = 0.0
                continue
            }
            val arg = PI * cutoff * x
            val sinc = if (x == 0.0) 1.0 else sin(arg) / arg
            val r = x / halfWidth
            val window = besselI0(KAISER_BETA * sqrt(1.0 - r * r)) / i0Beta
            table[i] = cutoff * sinc * window
        }
        return table
    }

    private fun besselI0(x: Double): Double {
        var sum = 1.0
        var term = 1.0
        val halfX = x / 2.0
        var k = 1
        while (k < 50) {
            term *= (halfX / k) * (halfX / k)
            sum += term
            if (term < sum * 1e-12) break
            k++
        }
        return sum
    }
}

object AudioMath {

    /** Averages interleaved channels to mono. */
    fun downmix(interleaved: FloatArray, channels: Int): FloatArray {
        require(channels >= 1)
        if (channels == 1) return interleaved
        val frames = interleaved.size / channels
        val out = FloatArray(frames)
        for (f in 0 until frames) {
            var s = 0f
            val base = f * channels
            for (c in 0 until channels) s += interleaved[base + c]
            out[f] = s / channels
        }
        return out
    }

    /** Converts signed 16-bit PCM to floats in -1..1. */
    fun pcm16ToFloat(pcm: ShortArray): FloatArray = FloatArray(pcm.size) { pcm[it] / 32768f }

    fun floatToPcm16(samples: FloatArray): ShortArray = ShortArray(samples.size) {
        (samples[it].coerceIn(-1f, 1f) * 32767f).toInt().toShort()
    }

    /** RMS level per frame of [frameSize] samples. */
    fun frameRms(samples: FloatArray, frameSize: Int): FloatArray {
        val frames = (samples.size + frameSize - 1) / frameSize
        return FloatArray(frames) { f ->
            val start = f * frameSize
            val end = min(start + frameSize, samples.size)
            var sum = 0.0
            for (i in start until end) sum += samples[i] * samples[i]
            sqrt(sum / (end - start).coerceAtLeast(1)).toFloat()
        }
    }

    fun peak(samples: FloatArray): Float {
        var p = 0f
        for (s in samples) { val a = abs(s); if (a > p) p = a }
        return p
    }
}
