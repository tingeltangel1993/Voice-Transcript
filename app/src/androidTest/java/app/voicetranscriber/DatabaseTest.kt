package app.voicetranscriber

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.voicetranscriber.data.db.AppDatabase
import app.voicetranscriber.data.db.DictionaryEntity
import app.voicetranscriber.data.db.TranscriptionEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** TEST 12: transcripts persist across a database re-open (= app restart); search and delete. */
@RunWith(AndroidJUnit4::class)
class DatabaseTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun entity(name: String, text: String) = TranscriptionEntity(
        fileName = name, text = text, rawText = text, createdAt = System.currentTimeMillis(),
        audioDurationMs = 1000, modelId = "whisper-tiny", modelName = "Whisper Tiny", processingMs = 100,
    )

    @Test fun persistsAcrossReopenAndSearches(): Unit = runBlocking {
        val name = "test-db-${System.nanoTime()}.db"
        var db = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
        val id = db.transcriptions().insert(entity("PTT-1.opus", "Wir treffen uns am Bahnhof"))
        db.transcriptions().insert(entity("PTT-2.opus", "Bitte Brötchen mitbringen"))
        db.close()

        db = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
        assertEquals("Wir treffen uns am Bahnhof", db.transcriptions().get(id)?.text)
        assertEquals(1, db.transcriptions().search("brötchen").first().size)
        assertEquals(2, db.transcriptions().observeAll().first().size)
        db.transcriptions().delete(id)
        assertNull(db.transcriptions().get(id))
        db.transcriptions().deleteAll()
        assertEquals(0, db.transcriptions().observeCount().first())
        db.close()
        context.deleteDatabase(name)
    }

    @Test fun dictionaryTermsAreUnique(): Unit = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        db.dictionary().upsert(DictionaryEntity(term = "Meyer"))
        val e = db.dictionary().getAll().single()
        db.dictionary().upsert(e.copy(variants = "Meier"))
        assertEquals("Meier", db.dictionary().getAll().single().variants)
        db.close()
    }
}
