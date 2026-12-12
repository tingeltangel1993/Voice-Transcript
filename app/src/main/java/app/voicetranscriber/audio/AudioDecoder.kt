package app.voicetranscriber.audio

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import app.voicetranscriber.core.audio.AudioContainer
import app.voicetranscriber.core.audio.FormatSniffer
import app.voicetranscriber.core.audio.StreamingResampler
import app.voicetranscriber.core.audio.WavIO
import java.io.File
import java.nio.ByteOrder

/** Technical properties shown to the user before/while transcribing. */
data class AudioInfo(
    val container: AudioContainer,
    val codec: String,
    val durationMs: Long,
    val sampleRate: Int,
    val channels: Int,
    val sizeBytes: Long,
)

class AudioDecodeException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Decodes any Android-supported audio (OGG/Opus from WhatsApp, M4A/AAC, MP3, WAV, WebM, MP4 audio track)
 * to 16 kHz mono float PCM, entirely on the device with the platform's MediaCodec decoders.
 * The source file is only read, never modified.
 */
class AudioDecoder {

    companion object {
        const val TARGET_RATE = 16_000
        /** Upper bound to keep memory predictable (16 kHz float: ~3.8 MB per minute). */
        const val MAX_DURATION_MS = 3L * 60 * 60 * 1000
    }

    fun probe(file: File): AudioInfo {
        val container = sniff(file)
        if (container == AudioContainer.WAV) {
            runCatching { wavInfo(file) }.getOrNull()?.let { return it }
        }
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            val track = findAudioTrack(extractor) ?: throw AudioDecodeException("Keine Audiospur gefunden.")
            val format = extractor.getTrackFormat(track)
            return AudioInfo(
                container = container,
                codec = format.getString(MediaFormat.KEY_MIME)?.removePrefix("audio/") ?: "?",
                durationMs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) / 1000 else 0,
                sampleRate = format.getIntegerOrNull(MediaFormat.KEY_SAMPLE_RATE) ?: 0,
                channels = format.getIntegerOrNull(MediaFormat.KEY_CHANNEL_COUNT) ?: 0,
                sizeBytes = file.length(),
            )
        } catch (e: AudioDecodeException) {
            throw e
        } catch (e: Exception) {
            throw AudioDecodeException("Audioformat wird nicht unterstützt oder Datei ist beschädigt (${container.label}).", e)
        } finally {
            extractor.release()
        }
    }

    /** Returns 16 kHz mono samples. [onProgress] receives 0..1. */
    fun decode(file: File, onProgress: (Float) -> Unit = {}, isCancelled: () -> Boolean = { false }): FloatArray {
        if (sniff(file) == AudioContainer.WAV) {
            val wav = runCatching { WavIO.read(file) }.getOrNull()
            if (wav != null) {
                val resampler = StreamingResampler(wav.sampleRate, TARGET_RATE)
                resampler.push(app.voicetranscriber.core.audio.AudioMath.downmix(wav.samples, wav.channels))
                onProgress(1f)
                return resampler.finish()
            }
        }
        return decodeWithMediaCodec(file, onProgress, isCancelled)
    }

    private fun decodeWithMediaCodec(file: File, onProgress: (Float) -> Unit, isCancelled: () -> Boolean): FloatArray {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            try {
                extractor.setDataSource(file.absolutePath)
            } catch (e: Exception) {
                throw AudioDecodeException("Datei kann nicht gelesen werden – Format nicht unterstützt oder beschädigt.", e)
            }
            val track = findAudioTrack(extractor) ?: throw AudioDecodeException("Keine Audiospur in der Datei gefunden.")
            extractor.selectTrack(track)
            val inputFormat = extractor.getTrackFormat(track)
            val mime = inputFormat.getString(MediaFormat.KEY_MIME) ?: throw AudioDecodeException("Unbekannter Codec.")
            val durationUs = if (inputFormat.containsKey(MediaFormat.KEY_DURATION)) inputFormat.getLong(MediaFormat.KEY_DURATION) else 0L
            if (durationUs / 1000 > MAX_DURATION_MS) {
                throw AudioDecodeException("Die Aufnahme ist länger als 3 Stunden und wird nicht unterstützt.")
            }
            codec = try {
                MediaCodec.createDecoderByType(mime)
            } catch (e: Exception) {
                throw AudioDecodeException("Für den Codec \"$mime\" ist auf diesem Gerät kein Decoder verfügbar.", e)
            }
            codec.configure(inputFormat, null, null, 0)
            codec.start()

            var sampleRate = inputFormat.getIntegerOrNull(MediaFormat.KEY_SAMPLE_RATE) ?: 48_000
            var channels = inputFormat.getIntegerOrNull(MediaFormat.KEY_CHANNEL_COUNT) ?: 1
            var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT
            val resamplers = ArrayList<StreamingResampler>()
            var resampler = StreamingResampler(sampleRate, TARGET_RATE).also { resamplers.add(it) }
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var mono = FloatArray(0)
            var producedFrames = 0L
            var idleLoops = 0

            while (!outputDone) {
                if (isCancelled()) throw app.voicetranscriber.core.pipeline.TranscriptionCancelledException()
                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(10_000)
                    if (inIndex >= 0) {
                        val buffer = codec.getInputBuffer(inIndex)!!
                        val size = extractor.readSampleData(buffer, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIndex = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val f = codec.outputFormat
                        val newRate = f.getIntegerOrNull(MediaFormat.KEY_SAMPLE_RATE) ?: sampleRate
                        channels = f.getIntegerOrNull(MediaFormat.KEY_CHANNEL_COUNT) ?: channels
                        pcmEncoding = f.getIntegerOrNull(MediaFormat.KEY_PCM_ENCODING) ?: AudioFormat.ENCODING_PCM_16BIT
                        if (newRate != sampleRate) {
                            if (resampler.outputSize > 0 || producedFrames > 0) {
                                resampler = StreamingResampler(newRate, TARGET_RATE).also { resamplers.add(it) }
                            } else {
                                resampler = StreamingResampler(newRate, TARGET_RATE).also { resamplers[resamplers.lastIndex] = it }
                            }
                            sampleRate = newRate
                        }
                    }
                    outIndex >= 0 -> {
                        idleLoops = 0
                        if (info.size > 0) {
                            val buf = codec.getOutputBuffer(outIndex)!!
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            buf.order(ByteOrder.nativeOrder())
                            val frames: Int
                            if (pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT) {
                                val fb = buf.asFloatBuffer()
                                frames = fb.remaining() / channels
                                if (mono.size < frames) mono = FloatArray(frames)
                                for (i in 0 until frames) {
                                    var s = 0f
                                    for (c in 0 until channels) s += fb.get()
                                    mono[i] = s / channels
                                }
                            } else {
                                val sb = buf.asShortBuffer()
                                frames = sb.remaining() / channels
                                if (mono.size < frames) mono = FloatArray(frames)
                                for (i in 0 until frames) {
                                    var s = 0
                                    for (c in 0 until channels) s += sb.get()
                                    mono[i] = s / (32768f * channels)
                                }
                            }
                            resampler.push(mono, frames)
                            producedFrames += frames
                            if (durationUs > 0) onProgress((info.presentationTimeUs.toFloat() / durationUs).coerceIn(0f, 1f))
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    }
                    else -> {
                        if (inputDone && ++idleLoops > 500) outputDone = true // decoder stalled after EOS (5 s)
                    }
                }
            }
            if (producedFrames == 0L) throw AudioDecodeException("Die Datei enthält keine dekodierbaren Audiodaten.")
            onProgress(1f)
            // Concatenate the output of all resamplers (more than one only if the rate changed mid-stream).
            val parts = resamplers.map { it.finish() }
            val total = parts.sumOf { it.size }
            val out = FloatArray(total)
            var pos = 0
            for (p in parts) { System.arraycopy(p, 0, out, pos, p.size); pos += p.size }
            return out
        } catch (e: AudioDecodeException) {
            throw e
        } catch (e: app.voicetranscriber.core.pipeline.TranscriptionCancelledException) {
            throw e
        } catch (e: OutOfMemoryError) {
            throw AudioDecodeException("Nicht genug Arbeitsspeicher zum Dekodieren der Datei.", e)
        } catch (e: Exception) {
            throw AudioDecodeException("Fehler beim Dekodieren: ${e.message ?: e.javaClass.simpleName}", e)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            extractor.release()
        }
    }

    private fun findAudioTrack(extractor: MediaExtractor): Int? {
        for (i in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith("audio/")) return i
        }
        return null
    }

    private fun sniff(file: File): AudioContainer =
        runCatching { file.inputStream().use { s -> ByteArray(64).also { s.read(it) } } }
            .map { FormatSniffer.sniff(it) }.getOrDefault(AudioContainer.UNKNOWN)

    private fun wavInfo(file: File): AudioInfo {
        val wav = WavIO.read(file)
        return AudioInfo(AudioContainer.WAV, "pcm", wav.durationMs, wav.sampleRate, wav.channels, file.length())
    }

    private fun MediaFormat.getIntegerOrNull(key: String): Int? =
        if (containsKey(key)) runCatching { getInteger(key) }.getOrNull() else null
}
