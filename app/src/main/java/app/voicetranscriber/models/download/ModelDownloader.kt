package app.voicetranscriber.models.download

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL

/**
 * THE ONLY CLASS OF THE APP THAT OPENS NETWORK CONNECTIONS.
 *
 * It downloads model archives that the user explicitly requested. It sends nothing except a plain
 * HTTPS GET (optionally with a Range header to resume). It never uploads data. Hosts are restricted
 * to GitHub's release download hosts; any other host (also via redirect) is refused.
 * This is verified by the unit test NetworkIsolationTest.
 */
class ModelDownloader {

    companion object {
        val ALLOWED_HOSTS = setOf(
            "github.com",
            "objects.githubusercontent.com",
            "release-assets.githubusercontent.com",
        )
        private const val MAX_REDIRECTS = 5
        private const val USER_AGENT = "VoiceTranscriber-ModelDownloader"
    }

    class DownloadException(message: String, cause: Throwable? = null) : IOException(message, cause)

    /**
     * Downloads [url] into [target], resuming from the current length of [target] if the server
     * supports HTTP range requests. [onProgress] receives (downloadedBytes, totalBytes).
     * Returns normally when the file is complete; throws if [isStopped] becomes true.
     */
    fun download(
        url: String,
        target: File,
        expectedBytes: Long,
        onProgress: (Long, Long) -> Unit,
        isStopped: () -> Boolean,
    ) {
        target.parentFile?.mkdirs()
        var existing = if (target.exists()) target.length() else 0L
        if (existing > expectedBytes) { target.delete(); existing = 0 }
        if (existing == expectedBytes) { onProgress(existing, expectedBytes); return }

        val connection = open(url, existing)
        try {
            val code = connection.responseCode
            val append = when (code) {
                HttpURLConnection.HTTP_PARTIAL -> true
                HttpURLConnection.HTTP_OK -> false // server ignored Range: start over
                416 -> { target.delete(); throw DownloadException("Download konnte nicht fortgesetzt werden. Bitte erneut starten.") }
                else -> throw DownloadException("Server antwortet mit HTTP $code")
            }
            var downloaded = if (append) existing else 0L
            RandomAccessFile(target, "rw").use { raf ->
                if (!append) raf.setLength(0)
                raf.seek(downloaded)
                connection.inputStream.buffered(1 shl 16).use { input ->
                    val buf = ByteArray(1 shl 16)
                    var lastReport = 0L
                    while (true) {
                        if (isStopped()) throw DownloadException("Download angehalten")
                        val n = input.read(buf)
                        if (n < 0) break
                        raf.write(buf, 0, n)
                        downloaded += n
                        if (downloaded - lastReport >= 512 * 1024) {
                            onProgress(downloaded, expectedBytes)
                            lastReport = downloaded
                        }
                    }
                }
            }
            onProgress(downloaded, expectedBytes)
            if (downloaded != expectedBytes) {
                throw DownloadException("Download unvollständig ($downloaded von $expectedBytes Bytes). Wird beim nächsten Start fortgesetzt.")
            }
        } finally {
            connection.disconnect()
        }
    }

    /** Opens a GET connection, following redirects manually so the host allow-list and Range header apply to every hop. */
    private fun open(startUrl: String, rangeStart: Long): HttpURLConnection {
        var current = URL(startUrl)
        repeat(MAX_REDIRECTS + 1) {
            if (current.protocol != "https") throw DownloadException("Nur HTTPS-Downloads sind erlaubt.")
            if (current.host !in ALLOWED_HOSTS) throw DownloadException("Download-Host nicht erlaubt: ${current.host}")
            val c = current.openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 20_000
            c.readTimeout = 60_000
            c.setRequestProperty("User-Agent", USER_AGENT)
            c.setRequestProperty("Accept-Encoding", "identity")
            if (rangeStart > 0) c.setRequestProperty("Range", "bytes=$rangeStart-")
            val code = c.responseCode
            if (code in 300..399) {
                val location = c.getHeaderField("Location") ?: throw DownloadException("Weiterleitung ohne Ziel")
                c.disconnect()
                current = URL(current, location)
            } else {
                return c
            }
        }
        throw DownloadException("Zu viele Weiterleitungen")
    }
}
