package app.voicetranscriber

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.voicetranscriber.audio.AudioDecodeException
import app.voicetranscriber.audio.AudioDecoder
import app.voicetranscriber.core.audio.AudioContainer
import app.voicetranscriber.core.audio.AudioMath
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.sqrt
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Decodes real files with the device's MediaCodec (TEST 2-4, 13). */
@RunWith(AndroidJUnit4::class)
class AudioDecoderTest {
    private val decoder = AudioDecoder()

    private fun check(name: String, expectedMs: Long, container: AudioContainer) {
        val f = TestAssets.file(name)
        val info = decoder.probe(f)
        assertEquals(container, info.container, "container of $name")
        val samples = decoder.decode(f)
        val ms = samples.size * 1000L / AudioDecoder.TARGET_RATE
        assertTrue(kotlin.math.abs(ms - expectedMs) < 200, "$name: decoded $ms ms, expected $expectedMs ms")
        var sum = 0.0; for (s in samples) sum += s * s
        val rms = sqrt(sum / samples.size)
        assertTrue(rms > 0.01, "$name: audio is silent (rms=$rms)")
        assertTrue(AudioMath.peak(samples) <= 1.5f)
    }

    @Test fun whatsappOggOpus() = check("whatsapp_kurz.opus", 11_807, AudioContainer.OGG_OPUS)
    @Test fun oggOpusHumanVoice() = check("mensch_de.ogg", 2_751, AudioContainer.OGG_OPUS)
    @Test fun m4aStereoAac() = check("kurz_stereo.m4a", 11_807, AudioContainer.MP4)
    @Test fun mp3() = check("mensch_de.mp3", 2_751, AudioContainer.MP3)
    @Test fun aacAdts() = check("mensch_de.aac", 2_751, AudioContainer.AAC_ADTS)
    @Test fun webmOpus() = check("kurz.webm", 11_807, AudioContainer.WEBM)
    @Test fun wav() = check("mensch_de.wav", 2_751, AudioContainer.WAV)

    @Test fun corruptedFileFailsGracefully() {
        assertFailsWith<AudioDecodeException> { decoder.decode(TestAssets.file("kaputt.ogg")) }
        assertFailsWith<AudioDecodeException> { decoder.decode(TestAssets.file("kaputt2.ogg")) }
    }
}
