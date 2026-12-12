package app.voicetranscriber.core.audio

import java.io.DataInputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Decoded PCM audio: interleaved float samples in -1..1. */
class PcmAudio(val samples: FloatArray, val sampleRate: Int, val channels: Int) {
    val frameCount: Int get() = samples.size / channels
    val durationMs: Long get() = frameCount * 1000L / sampleRate
}

/** Minimal RIFF/WAVE reader and writer (PCM 8/16/24/32 bit and IEEE float 32). */
object WavIO {

    fun read(file: File): PcmAudio = file.inputStream().buffered().use { read(it) }

    fun read(stream: InputStream): PcmAudio {
        val input = DataInputStream(stream)
        val header = ByteArray(12)
        input.readFully(header)
        val riff = String(header, 0, 4, Charsets.US_ASCII)
        val wave = String(header, 8, 4, Charsets.US_ASCII)
        if (riff != "RIFF" || wave != "WAVE") throw IllegalArgumentException("Keine WAV-Datei")

        var format = -1
        var channels = 0
        var sampleRate = 0
        var bits = 0
        while (true) {
            val chunkHeader = ByteArray(8)
            try { input.readFully(chunkHeader) } catch (e: java.io.EOFException) {
                throw IllegalArgumentException("WAV-Datei ohne Datenblock")
            }
            val id = String(chunkHeader, 0, 4, Charsets.US_ASCII)
            val size = ByteBuffer.wrap(chunkHeader, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xffffffffL
            when (id) {
                "fmt " -> {
                    val fmt = ByteArray(size.toInt())
                    input.readFully(fmt)
                    val bb = ByteBuffer.wrap(fmt).order(ByteOrder.LITTLE_ENDIAN)
                    format = bb.short.toInt() and 0xffff
                    channels = bb.short.toInt()
                    sampleRate = bb.int
                    bb.int; bb.short
                    bits = bb.short.toInt()
                    if (format == 0xFFFE && fmt.size >= 26) { // WAVE_FORMAT_EXTENSIBLE
                        format = ByteBuffer.wrap(fmt, 24, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt()
                    }
                    if (size % 2 == 1L) input.skipBytes(1)
                }
                "data" -> {
                    require(format == 1 || format == 3) { "Nicht unterstütztes WAV-Format $format" }
                    require(channels > 0 && sampleRate > 0) { "Ungültiger WAV-Header" }
                    val bytes = if (size == 0xffffffffL || size == 0L) input.readBytes() else ByteArray(size.toInt()).also { input.readFully(it) }
                    return PcmAudio(decode(bytes, format, bits), sampleRate, channels)
                }
                else -> {
                    var remaining = size + (size % 2)
                    while (remaining > 0) {
                        val skipped = input.skip(remaining)
                        if (skipped <= 0) throw IllegalArgumentException("WAV-Datei abgeschnitten")
                        remaining -= skipped
                    }
                }
            }
        }
    }

    private fun decode(bytes: ByteArray, format: Int, bits: Int): FloatArray {
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        return when {
            format == 3 && bits == 32 -> FloatArray(bytes.size / 4) { bb.float }
            format == 1 && bits == 16 -> FloatArray(bytes.size / 2) { bb.short / 32768f }
            format == 1 && bits == 8 -> FloatArray(bytes.size) { ((bytes[it].toInt() and 0xff) - 128) / 128f }
            format == 1 && bits == 24 -> FloatArray(bytes.size / 3) {
                val i = it * 3
                val v = (bytes[i].toInt() and 0xff) or ((bytes[i + 1].toInt() and 0xff) shl 8) or (bytes[i + 2].toInt() shl 16)
                v / 8388608f
            }
            format == 1 && bits == 32 -> FloatArray(bytes.size / 4) { bb.int / 2147483648f }
            else -> throw IllegalArgumentException("Nicht unterstützte Bittiefe $bits")
        }
    }

    /** Writes 16-bit PCM WAV. */
    fun writePcm16(file: File, samples: FloatArray, sampleRate: Int, channels: Int = 1) {
        file.outputStream().buffered().use { out ->
            writeHeader(out, samples.size * 2L, sampleRate, channels)
            val buf = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            for (s in samples) buf.putShort((s.coerceIn(-1f, 1f) * 32767f).toInt().toShort())
            out.write(buf.array())
        }
    }

    fun writeHeader(out: OutputStream, dataBytes: Long, sampleRate: Int, channels: Int) {
        val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray(Charsets.US_ASCII))
        h.putInt((36 + dataBytes).toInt())
        h.put("WAVE".toByteArray(Charsets.US_ASCII))
        h.put("fmt ".toByteArray(Charsets.US_ASCII))
        h.putInt(16)
        h.putShort(1)
        h.putShort(channels.toShort())
        h.putInt(sampleRate)
        h.putInt(sampleRate * channels * 2)
        h.putShort((channels * 2).toShort())
        h.putShort(16)
        h.put("data".toByteArray(Charsets.US_ASCII))
        h.putInt(dataBytes.toInt())
        out.write(h.array())
    }

    /** Fixes the size fields of a streamed WAV file (used by the recorder). */
    fun patchHeader(file: File) {
        RandomAccessFile(file, "rw").use { raf ->
            val dataBytes = raf.length() - 44
            val bb = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
            raf.seek(4); raf.write(bb.putInt((36 + dataBytes).toInt()).array())
            bb.clear(); raf.seek(40); raf.write(bb.putInt(dataBytes.toInt()).array())
        }
    }
}
