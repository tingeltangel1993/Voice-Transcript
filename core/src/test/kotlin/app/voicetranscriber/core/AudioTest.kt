package app.voicetranscriber.core

import app.voicetranscriber.core.audio.AudioMath
import app.voicetranscriber.core.audio.Resampler
import app.voicetranscriber.core.audio.SegmentPlanner
import app.voicetranscriber.core.audio.WavIO
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AudioTest {

    private fun sine(freq: Double, rate: Int, seconds: Double, amp: Float = 0.5f) =
        FloatArray((rate * seconds).toInt()) { (amp * sin(2 * PI * freq * it / rate)).toFloat() }

    private fun rms(x: FloatArray, from: Int = 0, to: Int = x.size): Double {
        var s = 0.0; for (i in from until to) s += x[i] * x[i]; return Math.sqrt(s / (to - from))
    }

    private fun zeroCrossings(x: FloatArray): Int {
        var n = 0; for (i in 1 until x.size) if ((x[i - 1] < 0) != (x[i] < 0)) n++; return n
    }

    @Test fun downsample48kTo16kKeepsSpeechBandTone() {
        val input = sine(1000.0, 48_000, 1.0)
        val out = Resampler.resample(input, 48_000, 16_000)
        assertEquals(16_000, out.size)
        // Amplitude preserved (rms of a 0.5 sine = 0.354), ignoring the edges.
        assertEquals(0.3536, rms(out, 500, 15_500), 0.01)
        // Frequency preserved: 1 kHz -> ~2000 zero crossings per second.
        assertEquals(2000.0, zeroCrossings(out).toDouble(), 4.0)
    }

    @Test fun downsamplingRemovesFrequenciesAboveNewNyquist() {
        val input = sine(10_000.0, 48_000, 1.0)
        val out = Resampler.resample(input, 48_000, 16_000)
        assertTrue(rms(out, 500, 15_500) < 0.005, "10 kHz tone must be filtered, rms=${rms(out, 500, 15_500)}")
    }

    @Test fun nonIntegerRatio44100() {
        val input = sine(440.0, 44_100, 2.0)
        val out = Resampler.resample(input, 44_100, 16_000)
        assertEquals(32_000, out.size)
        assertEquals(0.3536, rms(out, 500, 31_500), 0.01)
        assertEquals(880.0 * 2, zeroCrossings(out).toDouble(), 6.0)
    }

    @Test fun upsample8kTo16k() {
        val input = sine(300.0, 8_000, 1.0)
        val out = Resampler.resample(input, 8_000, 16_000)
        assertEquals(16_000, out.size)
        assertEquals(0.3536, rms(out, 500, 15_500), 0.01)
    }

    @Test fun downmixAveragesChannels() {
        val stereo = floatArrayOf(1f, 0f, 0.5f, 0.5f, -1f, 1f)
        val mono = AudioMath.downmix(stereo, 2)
        assertEquals(listOf(0.5f, 0.5f, 0f), mono.toList())
    }

    @Test fun wavRoundTrip() {
        val f = File.createTempFile("vtwav", ".wav")
        try {
            val x = sine(500.0, 16_000, 0.5)
            WavIO.writePcm16(f, x, 16_000)
            val back = WavIO.read(f)
            assertEquals(16_000, back.sampleRate)
            assertEquals(1, back.channels)
            assertEquals(x.size, back.samples.size)
            for (i in x.indices) assertEquals(x[i], back.samples[i], 1e-4f)
        } finally { f.delete() }
    }

    /** Synthetic "speech": noise bursts of random length separated by short pauses. */
    private fun speechLike(seconds: Int, rate: Int, seed: Int, pauses: MutableList<IntRange>): FloatArray {
        val rnd = Random(seed)
        val out = FloatArray(seconds * rate)
        var pos = 0
        while (pos < out.size) {
            val burst = (rate * (1.0 + rnd.nextDouble() * 4.0)).toInt()
            for (i in pos until minOf(out.size, pos + burst)) out[i] = (rnd.nextFloat() - 0.5f) * 0.4f
            pos += burst
            val pause = (rate * (0.25 + rnd.nextDouble() * 0.3)).toInt()
            pauses.add(pos until minOf(out.size, pos + pause))
            pos += pause
        }
        return out
    }

    @Test fun segmentsCoverAudioInOrderAndCutInPauses() {
        val rate = 16_000
        val pauses = mutableListOf<IntRange>()
        val audio = speechLike(185, rate, 7, pauses)
        val segs = SegmentPlanner.plan(audio, rate, maxSeconds = 28f)
        assertTrue(segs.size >= 7)
        assertEquals(0, segs.first().start)
        assertEquals(audio.size, segs.last().end)
        for (k in 1 until segs.size) assertEquals(segs[k - 1].end, segs[k].start, "segments must be contiguous")
        for (s in segs) assertTrue(s.length <= 28 * rate + rate / 100, "segment too long: ${s.length}")
        for (k in 1 until segs.size) {
            val cut = segs[k].start
            assertTrue(pauses.any { cut in it }, "cut at $cut is not inside a pause")
        }
        assertFalse(segs.any { it.silent })
    }

    @Test fun silenceIsFlaggedButQuietSpeechIsNot() {
        val rate = 16_000
        val silence = FloatArray(40 * rate) { (Random.nextFloat() - 0.5f) * 0.0004f } // -68 dBFS hiss
        val speech = sine(200.0, rate, 20.0, 0.3f)
        val quiet = sine(200.0, rate, 20.0, 0.01f)   // -40 dBFS, still speech
        val audio = silence + speech + quiet
        val segs = SegmentPlanner.plan(audio, rate, maxSeconds = 28f)
        val silentSamples = segs.filter { it.silent }.sumOf { it.length }
        assertTrue(silentSamples > 10 * rate, "long silence should be flagged")
        // No silent segment may overlap the speech parts.
        for (s in segs.filter { it.silent }) assertTrue(s.end <= 40 * rate + rate / 100, "speech flagged silent: $s")
    }

    @Test fun shortAudioIsOneSegment() {
        val segs = SegmentPlanner.plan(sine(300.0, 16_000, 5.0), 16_000, 28f)
        assertEquals(1, segs.size)
        assertEquals(0, segs[0].start)
        assertEquals(80_000, segs[0].end)
    }
}
