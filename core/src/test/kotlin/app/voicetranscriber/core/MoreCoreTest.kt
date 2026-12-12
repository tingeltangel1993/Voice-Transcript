package app.voicetranscriber.core

import app.voicetranscriber.core.audio.AudioContainer
import app.voicetranscriber.core.audio.Format
import app.voicetranscriber.core.audio.FormatSniffer
import app.voicetranscriber.core.audio.Resampler
import app.voicetranscriber.core.audio.StreamingResampler
import app.voicetranscriber.core.audio.WavIO
import app.voicetranscriber.core.engine.TranscriptionEngine
import app.voicetranscriber.core.model.EngineKind
import app.voicetranscriber.core.model.FileRole
import app.voicetranscriber.core.model.ModelCatalog
import app.voicetranscriber.core.model.ModelSelector
import app.voicetranscriber.core.model.SelectionMode
import app.voicetranscriber.core.pipeline.TranscriptionCancelledException
import app.voicetranscriber.core.pipeline.TranscriptionPipeline
import app.voicetranscriber.core.text.DictionaryCorrector
import app.voicetranscriber.core.text.DictionaryTerm
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MoreCoreTest {

    private fun resource(name: String): ByteArray =
        javaClass.getResourceAsStream("/audio/$name")?.use { it.readBytes() }
            ?: java.io.File("src/test/resources/audio/$name").readBytes()

    @Test fun sniffsRealFiles() {
        assertEquals(AudioContainer.OGG_OPUS, FormatSniffer.sniff(resource("mensch_de.ogg").copyOf(64)))
        assertEquals(AudioContainer.OGG_OPUS, FormatSniffer.sniff(resource("whatsapp_kurz.opus").copyOf(64)))
        assertEquals(AudioContainer.WEBM, FormatSniffer.sniff(resource("kurz.webm").copyOf(64)))
        assertEquals(AudioContainer.MP4, FormatSniffer.sniff(resource("kurz_stereo.m4a").copyOf(64)))
        assertEquals(AudioContainer.MP3, FormatSniffer.sniff(resource("mensch_de.mp3").copyOf(64)))
        assertEquals(AudioContainer.AAC_ADTS, FormatSniffer.sniff(resource("mensch_de.aac").copyOf(64)))
        assertEquals(AudioContainer.WAV, FormatSniffer.sniff(resource("mensch_de.wav").copyOf(64)))
        assertEquals(AudioContainer.UNKNOWN, FormatSniffer.sniff(byteArrayOf(1, 2, 3)))
    }

    @Test fun realWavReadsCorrectly() {
        val wav = WavIO.read(resource("mensch_de.wav").inputStream())
        assertEquals(22_050, wav.sampleRate)
        assertEquals(1, wav.channels)
        assertEquals(2751.0, wav.durationMs.toDouble(), 2.0)
    }

    @Test fun streamingResamplerEqualsBatch() {
        val rnd = Random(3)
        val input = FloatArray(48_000 * 23 + 777) { (sin(2 * PI * 440 * it / 48_000) * 0.3 + (rnd.nextFloat() - 0.5) * 0.1).toFloat() }
        val batch = Resampler.resample(input, 48_000, 16_000)
        val sr = StreamingResampler(48_000, 16_000, blockSeconds = 2)
        var pos = 0
        while (pos < input.size) {
            val n = minOf(rnd.nextInt(1, 9000), input.size - pos)
            sr.push(input.copyOfRange(pos, pos + n))
            pos += n
        }
        val streamed = sr.finish()
        assertEquals(batch.size, streamed.size)
        var maxDiff = 0f
        for (i in batch.indices) maxDiff = maxOf(maxDiff, kotlin.math.abs(batch[i] - streamed[i]))
        assertTrue(maxDiff < 1e-5f, "maxDiff=$maxDiff")
    }

    @Test fun streamingResamplerSameRatePassesThrough() {
        val sr = StreamingResampler(16_000, 16_000, blockSeconds = 1)
        val x = FloatArray(50_000) { it.toFloat() }
        sr.push(x.copyOfRange(0, 20_000)); sr.push(x.copyOfRange(20_000, 50_000))
        assertTrue(x.contentEquals(sr.finish()))
    }

    /** Fake engine: returns the segment index so order and coverage can be checked. */
    private class FakeEngine(override val maxSegmentSeconds: Float = 10f) : TranscriptionEngine {
        override val modelId = "fake"
        val calls = mutableListOf<Int>()
        override fun transcribe(samples: FloatArray): String { calls.add(samples.size); return "teil${calls.size}" }
        override fun close() {}
    }

    private fun speech(seconds: Int): FloatArray {
        val rnd = Random(1)
        val out = FloatArray(seconds * 16_000)
        var p = 0
        while (p < out.size) {
            val burst = rnd.nextInt(16_000, 48_000)
            for (i in p until minOf(out.size, p + burst)) out[i] = (rnd.nextFloat() - 0.5f) * 0.3f
            p += burst + rnd.nextInt(4_000, 9_000)
        }
        return out
    }

    @Test fun pipelineKeepsOrderAndCoversAllAudio() {
        val engine = FakeEngine()
        val audio = speech(45)
        val r = TranscriptionPipeline().run(audio, 16_000, engine)
        assertTrue(r.segmentCount >= 5)
        assertEquals(audio.size, engine.calls.sum())
        assertEquals((1..engine.calls.size).joinToString(" ") { "teil$it" }, r.rawText)
        assertEquals(45_000, r.audioDurationMs)
    }

    @Test fun pipelineSkipsSilenceAndResamples() {
        val engine = FakeEngine(maxSegmentSeconds = 28f)
        val silence48k = FloatArray(48_000 * 60)
        val r = TranscriptionPipeline().run(silence48k, 48_000, engine)
        assertEquals("", r.rawText)
        assertEquals(r.segmentCount, r.skippedSilentSegments)
        assertEquals(60_000, r.audioDurationMs)
    }

    @Test fun pipelineAppliesDictionaryAndKeepsRaw() {
        val engine = object : TranscriptionEngine {
            override val modelId = "x"; override val maxSegmentSeconds = 28f
            override fun transcribe(samples: FloatArray) = "Herr Meier kommt."
            override fun close() {}
        }
        val r = TranscriptionPipeline(DictionaryCorrector(listOf(DictionaryTerm("Meyer")))).run(speech(5), 16_000, engine)
        assertEquals("Herr Meier kommt.", r.rawText)
        assertEquals("Herr Meyer kommt.", r.text)
        assertEquals(1, r.corrections.size)
    }

    @Test fun pipelineCanBeCancelled() {
        assertFailsWith<TranscriptionCancelledException> {
            TranscriptionPipeline().run(speech(30), 16_000, FakeEngine(), isCancelled = { true })
        }
    }

    @Test fun catalogIsConsistent() {
        val ids = ModelCatalog.models.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        for (m in ModelCatalog.models) {
            assertTrue(m.supportsGerman, "${m.id} must support German")
            assertTrue(m.archiveUrl.startsWith("https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/"), m.id)
            assertTrue(m.archiveSha256.matches(Regex("[0-9a-f]{64}")), m.id)
            assertTrue(m.archiveBytes > 10_000_000)
            assertTrue(m.files.isNotEmpty() && m.files.all { it.bytes > 0 && it.archivePath.startsWith(m.archiveUrl.substringAfterLast('/').removeSuffix(".tar.bz2") + "/") }, m.id)
            assertTrue(m.file(FileRole.ENCODER) != null && m.file(FileRole.DECODER) != null && m.file(FileRole.TOKENS) != null)
            if (m.engine == EngineKind.NEMO_TRANSDUCER) assertTrue(m.file(FileRole.JOINER) != null)
            assertTrue(m.quality in 1..5 && m.speed in 1..5)
            assertTrue(m.license.isNotBlank() && m.licenseUrl.startsWith("https://"))
            assertTrue(m.requiredFreeBytesForInstall > m.installedBytes)
        }
        val whisper = ModelCatalog.models.filter { it.family == "Whisper" }.map { it.id }
        assertEquals(listOf("whisper-tiny", "whisper-base", "whisper-small", "whisper-medium", "whisper-turbo"), whisper)
    }

    @Test fun selectorOnlyUsesInstalledModels() {
        val tiny = ModelCatalog.byId("whisper-tiny")!!
        val small = ModelCatalog.byId("whisper-small")!!
        val parakeet = ModelCatalog.byId("parakeet-tdt-0.6b-v3")!!
        assertNull(ModelSelector.select(SelectionMode.QUALITY, emptyList(), "whisper-small", null))
        val installed = listOf(tiny, small)
        assertEquals(tiny, ModelSelector.select(SelectionMode.FASTEST, installed, null, null))
        assertEquals(small, ModelSelector.select(SelectionMode.QUALITY, installed, null, null))
        assertEquals(small, ModelSelector.select(SelectionMode.MANUAL, installed, "whisper-small", "whisper-tiny"))
        assertEquals(tiny, ModelSelector.select(SelectionMode.LAST_USED, installed, "whisper-small", "whisper-tiny"))
        // Manual choice that is not installed falls back to an installed model, never to a missing one.
        val r = ModelSelector.select(SelectionMode.MANUAL, installed, parakeet.id, null)
        assertTrue(r in installed)
    }

    @Test fun formatting() {
        assertEquals("1:05", Format.duration(65_000))
        assertEquals("1:01:01", Format.duration(3_661_000))
        assertEquals("12,4 s", Format.seconds(12_400))
        assertEquals("639 MB", Format.bytes(639_387_718))
        assertEquals("0,50× Echtzeit", Format.realTimeFactor(30_000, 60_000))
    }
}
