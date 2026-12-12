package app.voicetranscriber.importer

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import app.voicetranscriber.core.audio.AudioContainer
import app.voicetranscriber.core.audio.FormatSniffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID

/** An audio file copied into the app's private cache. The original is never modified. */
data class ImportedAudio(
    val file: File,
    val displayName: String,
    val sizeBytes: Long,
    val mimeType: String?,
    val container: AudioContainer,
)

class ImportException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Copies shared / picked files via [ContentResolver] into internal storage.
 * No direct file path is assumed: content:// URIs from WhatsApp are only readable through a stream.
 */
class AudioImporter(private val context: Context) {

    private val importDir: File get() = File(context.cacheDir, "imports").apply { mkdirs() }

    suspend fun import(uri: Uri): ImportedAudio = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val (name, declaredSize) = queryNameAndSize(resolver, uri)
        val mime = runCatching { resolver.getType(uri) }.getOrNull()
        val ext = name.substringAfterLast('.', "").lowercase().takeIf { it.length in 2..5 } ?: "bin"
        val target = File(importDir, "${UUID.randomUUID()}.$ext")
        val free = importDir.usableSpace
        if (declaredSize > 0 && declaredSize > free - 50_000_000) {
            throw ImportException("Nicht genug freier Speicher, um die Datei zu übernehmen.")
        }
        try {
            val input = resolver.openInputStream(uri) ?: throw ImportException("Datei konnte nicht geöffnet werden.")
            input.use { inp -> target.outputStream().use { out -> inp.copyTo(out, 1 shl 16) } }
        } catch (e: SecurityException) {
            target.delete()
            throw ImportException("Kein Zugriff auf die geteilte Datei. Bitte erneut teilen.", e)
        } catch (e: IOException) {
            target.delete()
            throw ImportException("Datei konnte nicht gelesen werden: ${e.message}", e)
        }
        if (target.length() == 0L) {
            target.delete()
            throw ImportException("Die Datei ist leer.")
        }
        val head = target.inputStream().use { s -> ByteArray(64).also { s.read(it) } }
        ImportedAudio(target, name, target.length(), mime, FormatSniffer.sniff(head))
    }

    /** Wraps a file the app produced itself (recording) without copying. */
    fun fromLocalFile(file: File, displayName: String): ImportedAudio {
        val head = file.inputStream().use { s -> ByteArray(64).also { s.read(it) } }
        return ImportedAudio(file, displayName, file.length(), "audio/wav", FormatSniffer.sniff(head))
    }

    private fun queryNameAndSize(resolver: ContentResolver, uri: Uri): Pair<String, Long> {
        var name: String? = null
        var size = -1L
        if (uri.scheme == "content") {
            runCatching {
                resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val n = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val s = c.getColumnIndex(OpenableColumns.SIZE)
                        if (n >= 0) name = c.getString(n)
                        if (s >= 0 && !c.isNull(s)) size = c.getLong(s)
                    }
                }
            }
        }
        return (name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Audio") to size
    }

    /** Removes imported copies older than one day (originals are never touched). */
    fun cleanupOldImports(maxAgeMs: Long = 24 * 3600 * 1000L) {
        val now = System.currentTimeMillis()
        importDir.listFiles()?.forEach { if (now - it.lastModified() > maxAgeMs) it.delete() }
    }

    fun cacheBytes(): Long = context.cacheDir.walkBottomUp().filter { it.isFile }.sumOf { it.length() }

    fun clearCache() {
        importDir.listFiles()?.forEach { it.delete() }
    }
}
