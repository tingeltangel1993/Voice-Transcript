package app.voicetranscriber.models

import android.content.Context
import app.voicetranscriber.core.model.ModelCatalog
import app.voicetranscriber.core.model.ModelSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest

class ModelInstallException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Local model storage in app-private internal storage (filesDir/models/<id>/).
 * A model counts as installed only if its marker file exists and every file has the expected size.
 * Deleting a model never touches transcripts (they live in the Room database).
 */
class ModelStore(context: Context) {

    val root: File = File(context.filesDir, "models").apply { mkdirs() }
    private val downloads = File(root, ".downloads").apply { mkdirs() }

    private val _installedIds = MutableStateFlow(scanInstalled())
    val installedIds: StateFlow<Set<String>> = _installedIds.asStateFlow()

    fun dir(spec: ModelSpec) = File(root, spec.id)
    fun partialFile(spec: ModelSpec) = File(downloads, "${spec.id}.tar.bz2.part")
    fun partialBytes(spec: ModelSpec): Long = partialFile(spec).let { if (it.exists()) it.length() else 0L }

    fun isInstalled(spec: ModelSpec): Boolean {
        val dir = dir(spec)
        if (!File(dir, MARKER).isFile) return false
        return spec.files.all { f -> File(dir, f.fileName).let { it.isFile && it.length() == f.bytes } }
    }

    fun installedModels(): List<ModelSpec> = ModelCatalog.models.filter { it.id in _installedIds.value }

    fun refresh() { _installedIds.value = scanInstalled() }

    private fun scanInstalled(): Set<String> = ModelCatalog.models.filter { isInstalled(it) }.map { it.id }.toSet()

    fun freeBytes(): Long = root.usableSpace

    fun installedBytes(): Long = root.walkBottomUp().filter { it.isFile }.sumOf { it.length() }

    fun delete(spec: ModelSpec) {
        dir(spec).deleteRecursively()
        File(root, "${spec.id}.tmp").deleteRecursively()
        partialFile(spec).delete()
        refresh()
    }

    /** SHA-256 of a file as lowercase hex. */
    fun sha256(file: File, onProgress: (Float) -> Unit = {}, isStopped: () -> Boolean = { false }): String {
        val md = MessageDigest.getInstance("SHA-256")
        val total = file.length().coerceAtLeast(1)
        var done = 0L
        var lastReport = 0L
        file.inputStream().buffered(1 shl 20).use { input ->
            val buf = ByteArray(1 shl 20)
            while (true) {
                if (isStopped()) throw ModelInstallException("Abgebrochen")
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
                done += n
                if (done - lastReport > 16 shl 20) { onProgress(done.toFloat() / total); lastReport = done }
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * Extracts only the runtime files listed in the catalog from the .tar.bz2 archive into a
     * temporary directory, checks every size and then atomically moves it into place.
     */
    fun installFromArchive(
        spec: ModelSpec,
        archive: File,
        onProgress: (Float) -> Unit = {},
        isStopped: () -> Boolean = { false },
    ) {
        val wanted = spec.files.associateBy { it.archivePath }
        val tmp = File(root, "${spec.id}.tmp")
        tmp.deleteRecursively()
        tmp.mkdirs()
        try {
            val counting = CountingInputStream(archive.inputStream().buffered(1 shl 20))
            val total = archive.length().coerceAtLeast(1)
            TarArchiveInputStream(BZip2CompressorInputStream(counting, true)).use { tar ->
                var found = 0
                while (found < wanted.size) {
                    if (isStopped()) throw ModelInstallException("Abgebrochen")
                    val entry = tar.nextEntry ?: break
                    val name = entry.name.removePrefix("./")
                    val target = wanted[name] ?: continue
                    val out = File(tmp, target.fileName)
                    out.outputStream().buffered(1 shl 20).use { o ->
                        val buf = ByteArray(1 shl 20)
                        while (true) {
                            if (isStopped()) throw ModelInstallException("Abgebrochen")
                            val n = tar.read(buf)
                            if (n < 0) break
                            o.write(buf, 0, n)
                            onProgress(counting.count.toFloat() / total)
                        }
                    }
                    if (out.length() != target.bytes) {
                        throw ModelInstallException("Datei ${target.fileName} ist unvollständig (${out.length()} statt ${target.bytes} Bytes).")
                    }
                    found++
                }
            }
            val missing = spec.files.filterNot { File(tmp, it.fileName).isFile }
            if (missing.isNotEmpty()) {
                throw ModelInstallException("Archiv enthält nicht alle Modelldateien: ${missing.joinToString { it.fileName }}")
            }
            File(tmp, MARKER).writeText("id=${spec.id}\nsha256=${spec.archiveSha256}\ninstalled=${System.currentTimeMillis()}\n")
            val dir = dir(spec)
            dir.deleteRecursively()
            if (!tmp.renameTo(dir)) throw ModelInstallException("Modell konnte nicht gespeichert werden.")
            onProgress(1f)
        } catch (e: ModelInstallException) {
            tmp.deleteRecursively(); throw e
        } catch (e: IOException) {
            tmp.deleteRecursively(); throw ModelInstallException("Entpacken fehlgeschlagen: ${e.message}", e)
        } finally {
            refresh()
        }
    }

    private class CountingInputStream(private val inner: java.io.InputStream) : java.io.FilterInputStream(inner) {
        var count = 0L
        override fun read(): Int = super.read().also { if (it >= 0) count++ }
        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) count += it }
    }

    companion object {
        const val MARKER = "installed.properties"
    }
}
