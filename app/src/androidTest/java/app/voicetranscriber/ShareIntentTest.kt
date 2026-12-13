package app.voicetranscriber

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.voicetranscriber.core.audio.AudioContainer
import app.voicetranscriber.importer.AudioImporter
import app.voicetranscriber.importer.SharedIntentParser
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** TEST 1: WhatsApp-like share intents and ContentResolver import. */
@RunWith(AndroidJUnit4::class)
class ShareIntentTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val a = Uri.parse("content://com.whatsapp.provider.media/item/123")
    private val b = Uri.parse("content://com.whatsapp.provider.media/item/456")

    @Test fun actionSend() {
        val i = Intent(Intent.ACTION_SEND).setType("audio/ogg").putExtra(Intent.EXTRA_STREAM, a)
        assertEquals(listOf(a), SharedIntentParser.extractUris(i))
        assertTrue(SharedIntentParser.isAudioIntent(i))
    }

    @Test fun actionSendMultiple() {
        val i = Intent(Intent.ACTION_SEND_MULTIPLE).setType("audio/*")
            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(a, b))
        assertEquals(listOf(a, b), SharedIntentParser.extractUris(i))
    }

    @Test fun clipDataOnly() {
        val i = Intent(Intent.ACTION_SEND).setType("audio/ogg")
        i.clipData = ClipData.newRawUri("audio", a)
        assertEquals(listOf(a), SharedIntentParser.extractUris(i))
    }

    @Test fun actionView() {
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(a, "audio/ogg")
        assertEquals(listOf(a), SharedIntentParser.extractUris(i))
    }

    @Test fun otherIntentsAreIgnored() {
        assertFalse(SharedIntentParser.isAudioIntent(Intent(Intent.ACTION_MAIN)))
        assertFalse(SharedIntentParser.isAudioIntent(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, "hi")))
    }

    @Test fun manifestReceivesWhatsappAudioShares() {
        val pm = context.packageManager
        for (mime in listOf("audio/ogg", "audio/ogg; codecs=opus", "audio/opus", "audio/mpeg", "audio/mp4", "audio/aac", "audio/wav", "video/mp4", "application/ogg")) {
            val i = Intent(Intent.ACTION_SEND).setType(mime).setPackage(context.packageName)
            assertTrue(pm.queryIntentActivities(i, 0).isNotEmpty(), "No share target for $mime")
        }
        val multi = Intent(Intent.ACTION_SEND_MULTIPLE).setType("audio/ogg").setPackage(context.packageName)
        assertTrue(pm.queryIntentActivities(multi, 0).isNotEmpty())
    }

    @Test fun importerCopiesViaContentResolver(): Unit = runBlocking {
        val src = TestAssets.file("whatsapp_kurz.opus")
        val imported = AudioImporter(context).import(Uri.fromFile(src))
        assertTrue(imported.file.exists())
        assertEquals(src.length(), imported.sizeBytes)
        assertEquals(AudioContainer.OGG_OPUS, imported.container)
        assertTrue(src.exists(), "original must stay untouched")
        assertTrue(imported.file.absolutePath.startsWith(context.cacheDir.absolutePath))
    }
}
