package app.voicetranscriber.data

import app.voicetranscriber.core.text.Correction
import app.voicetranscriber.core.text.CorrectionKind
import app.voicetranscriber.core.text.DictionaryTerm
import app.voicetranscriber.data.db.DictionaryDao
import app.voicetranscriber.data.db.DictionaryEntity
import app.voicetranscriber.data.db.TranscriptionDao
import app.voicetranscriber.data.db.TranscriptionEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class TranscriptionRepository(private val dao: TranscriptionDao) {
    fun observeAll(query: String = ""): Flow<List<TranscriptionEntity>> =
        if (query.isBlank()) dao.observeAll() else dao.search(query.trim())

    fun observeLatest() = dao.observeLatest()
    fun observe(id: Long) = dao.observe(id)
    fun observeCount() = dao.observeCount()
    suspend fun get(id: Long) = dao.get(id)
    suspend fun insert(entity: TranscriptionEntity): Long = dao.insert(entity)
    suspend fun update(entity: TranscriptionEntity) = dao.update(entity)

    /** Deletes the entry and, if present, its stored copy of the original audio. */
    suspend fun delete(id: Long) = withContext(Dispatchers.IO) {
        dao.get(id)?.audioPath?.let { File(it).delete() }
        dao.delete(id)
    }

    suspend fun deleteAll() = withContext(Dispatchers.IO) {
        dao.audioPaths().forEach { File(it).delete() }
        dao.deleteAll()
    }
}

object CorrectionsJson {
    fun encode(list: List<Correction>): String = JSONArray().apply {
        list.forEach {
            put(
                JSONObject()
                    .put("start", it.start).put("end", it.end)
                    .put("original", it.original).put("replacement", it.replacement)
                    .put("kind", it.kind.name)
            )
        }
    }.toString()

    fun decode(json: String): List<Correction> = runCatching {
        val arr = JSONArray(json)
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Correction(
                o.getInt("start"), o.getInt("end"), o.getString("original"), o.getString("replacement"),
                runCatching { CorrectionKind.valueOf(o.getString("kind")) }.getOrDefault(CorrectionKind.PHONETIC),
            )
        }
    }.getOrDefault(emptyList())
}

class DictionaryRepository(private val dao: DictionaryDao) {
    fun observeAll() = dao.observeAll()

    suspend fun terms(): List<DictionaryTerm> = dao.getAll().map {
        DictionaryTerm(it.term, it.variants.lines().map(String::trim).filter(String::isNotEmpty))
    }

    suspend fun save(entity: DictionaryEntity) = dao.upsert(entity.copy(term = entity.term.trim()))
    suspend fun delete(id: Long) = dao.delete(id)

    companion object {
        val CATEGORIES = listOf("Person", "Firma", "Ort", "Fachbegriff", "Abkürzung", "Fremdwort", "Sonstiges")
    }
}
