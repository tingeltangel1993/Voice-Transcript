package app.voicetranscriber.core.audio

/** Container/codec families recognised from the first bytes of a file. */
enum class AudioContainer(val label: String) {
    OGG_OPUS("OGG/Opus"),
    OGG_VORBIS("OGG/Vorbis"),
    OGG("OGG"),
    WAV("WAV"),
    MP3("MP3"),
    MP4("MP4/M4A"),
    WEBM("WebM/Matroska"),
    AAC_ADTS("AAC"),
    FLAC("FLAC"),
    AMR("AMR"),
    UNKNOWN("Unbekannt"),
}

object FormatSniffer {

    /** Inspects up to the first 64 bytes. Never trusts file names or MIME types alone. */
    fun sniff(head: ByteArray): AudioContainer {
        fun at(offset: Int, ascii: String): Boolean =
            head.size >= offset + ascii.length && ascii.indices.all { head[offset + it] == ascii[it].code.toByte() }
        fun u(i: Int) = if (i < head.size) head[i].toInt() and 0xff else -1

        return when {
            at(0, "OggS") -> when {
                containsAscii(head, "OpusHead") -> AudioContainer.OGG_OPUS
                containsAscii(head, "vorbis") -> AudioContainer.OGG_VORBIS
                else -> AudioContainer.OGG
            }
            at(0, "RIFF") && at(8, "WAVE") -> AudioContainer.WAV
            at(4, "ftyp") -> AudioContainer.MP4
            u(0) == 0x1A && u(1) == 0x45 && u(2) == 0xDF && u(3) == 0xA3 -> AudioContainer.WEBM
            at(0, "fLaC") -> AudioContainer.FLAC
            at(0, "#!AMR") -> AudioContainer.AMR
            at(0, "ID3") -> AudioContainer.MP3
            u(0) == 0xFF && (u(1) and 0xF6) == 0xF0 -> AudioContainer.AAC_ADTS // ADTS sync, layer 0
            u(0) == 0xFF && (u(1) and 0xE0) == 0xE0 -> AudioContainer.MP3     // MPEG audio frame sync
            else -> AudioContainer.UNKNOWN
        }
    }

    private fun containsAscii(data: ByteArray, needle: String): Boolean {
        val n = needle.toByteArray(Charsets.US_ASCII)
        outer@ for (i in 0..data.size - n.size) {
            for (j in n.indices) if (data[i + j] != n[j]) continue@outer
            return true
        }
        return false
    }
}

object Format {
    fun duration(ms: Long): String {
        val totalSec = (ms + 500) / 1000
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    /** Human readable processing time, e.g. "12,4 s". */
    fun seconds(ms: Long): String = "%.1f s".format(java.util.Locale.GERMANY, ms / 1000.0)

    fun bytes(b: Long): String = when {
        b >= 1_000_000_000L -> "%.2f GB".format(java.util.Locale.GERMANY, b / 1e9)
        b >= 1_000_000L -> "%.0f MB".format(java.util.Locale.GERMANY, b / 1e6)
        b >= 1_000L -> "%.0f kB".format(java.util.Locale.GERMANY, b / 1e3)
        else -> "$b B"
    }

    /** "0,42× Echtzeit" – processing time relative to audio length. */
    fun realTimeFactor(processingMs: Long, audioMs: Long): String =
        if (audioMs <= 0) "–" else "%.2f× Echtzeit".format(java.util.Locale.GERMANY, processingMs.toDouble() / audioMs)
}
