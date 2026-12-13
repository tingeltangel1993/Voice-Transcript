package app.voicetranscriber

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.voicetranscriber.audio.AudioDecoder
import app.voicetranscriber.core.engine.EngineOptions
import app.voicetranscriber.core.model.ModelCatalog
import app.voicetranscriber.core.pipeline.TranscriptionPipeline
import app.voicetranscriber.core.text.DictionaryCorrector
import app.voicetranscriber.core.text.DictionaryTerm
import app.voicetranscriber.core.text.Tokens
import app.voicetranscriber.engine.SherpaOnnxEngine
import app.voicetranscriber.models.ModelStore
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.test.assertTrue

/**
 * TEST 5 / 10: real German speech recognition with Whisper Tiny on the device,
 * using exactly the app's decoder, pipeline and engine. The CI pushes the model files and
 * switches the emulator to airplane mode first, so this also proves offline operation.
 * Skipped when the model files were not provided.
 */
@RunWith(AndroidJUnit4::class)
class RealTranscriptionTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val spec = ModelCatalog.byId("whisper-tiny")!!

    private fun prepareModel(): ModelStore {
        val store = ModelStore(context)
        val dir = store.dir(spec)
        val complete = spec.files.all { File(dir, it.fileName).let { f -> f.isFile && f.length() == it.bytes } }
        Assume.assumeTrue("Whisper Tiny not provided (CI pushes it)", complete)
        File(dir, ModelStore.MARKER).writeText("id=${spec.id}\nsource=ci\n")
        store.refresh()
        assertTrue(store.isInstalled(spec))
        return store
    }

    private fun wer(ref: String, hyp: String): Double {
        val a = Tokens.words(ref).map { Tokens.normalize(it.text) }
        val b = Tokens.words(hyp).map { Tokens.normalize(it.text) }
        val d = Array(a.size + 1) { IntArray(b.size + 1) }
        for (i in 0..a.size) d[i][0] = i
        for (j in 0..b.size) d[0][j] = j
        for (i in 1..a.size) for (j in 1..b.size)
            d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
        return d[a.size][b.size].toDouble() / a.size
    }

    @Test fun transcribesGermanWhatsappVoiceMessageOffline() {
        val store = prepareModel()
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val online = cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        android.util.Log.i("RealTranscriptionTest", "network available during test: $online")
        val requireOffline = InstrumentationRegistry.getArguments().getString("requireOffline") == "true"
        if (requireOffline) assertTrue(!online && cm.activeNetwork == null, "Test must run without any network, but a network is active")

        val samples = AudioDecoder().decode(TestAssets.file("whatsapp_kurz.opus"))
        val engine = SherpaOnnxEngine.create(spec.id, store.dir(spec), EngineOptions(language = "de", numThreads = 2))
        val t0 = System.nanoTime()
        val result = engine.use { TranscriptionPipeline(DictionaryCorrector(listOf(DictionaryTerm("Anna")))).run(samples, 16_000, it) }
        val ms = (System.nanoTime() - t0) / 1_000_000
        val reference = "Hallo Anna, ich bin gerade noch im Büro und schaffe es heute leider erst um halb acht. " +
            "Kannst du bitte schon mal beim Bäcker Brötchen holen? Danke dir, bis später!"
        val w = wer(reference, result.text)
        android.util.Log.i("RealTranscriptionTest", "text='${result.text}' wer=$w time=${ms}ms rtf=${result.realTimeFactor} online=$online")
        assertTrue(w < 0.4, "WER too high: $w, text='${result.text}'")
        assertTrue(result.text.contains("Anna") && result.text.contains("Büro"), result.text)
    }

    @Test fun humanVoiceSample() {
        val store = prepareModel()
        val samples = AudioDecoder().decode(TestAssets.file("mensch_de.ogg"))
        val text = SherpaOnnxEngine.create(spec.id, store.dir(spec), EngineOptions("de", 2)).use {
            TranscriptionPipeline().run(samples, 16_000, it).text
        }
        assertTrue(wer("Alles hat ein Ende, nur die Wurst hat zwei.", text) < 0.3, text)
    }
}
