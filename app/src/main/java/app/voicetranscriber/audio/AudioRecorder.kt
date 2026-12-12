package app.voicetranscriber.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import app.voicetranscriber.core.audio.WavIO
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.sqrt

enum class RecorderStatus { IDLE, RECORDING, PAUSED, FINISHED }

data class RecorderState(
    val status: RecorderStatus = RecorderStatus.IDLE,
    val elapsedMs: Long = 0,
    /** 0..1 input level for the meter. */
    val level: Float = 0f,
    val file: File? = null,
    val error: String? = null,
)

/**
 * Records 16 kHz mono 16-bit PCM directly into a WAV file in app-private storage.
 * The recording never leaves the device. Pause simply stops writing samples.
 */
class AudioRecorder(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(RecorderState())
    val state: StateFlow<RecorderState> = _state.asStateFlow()

    private var record: AudioRecord? = null
    private var job: Job? = null
    @Volatile private var paused = false

    @SuppressLint("MissingPermission") // permission is requested by the UI before start()
    fun start() {
        if (_state.value.status == RecorderStatus.RECORDING || _state.value.status == RecorderStatus.PAUSED) return
        val rate = AudioDecoder.TARGET_RATE
        val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minBuf <= 0) {
            _state.value = RecorderState(error = "Mikrofon nicht verfügbar.")
            return
        }
        val rec = try {
            AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, minBuf * 4)
        } catch (e: Exception) {
            _state.value = RecorderState(error = "Mikrofon konnte nicht geöffnet werden: ${e.message}")
            return
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            _state.value = RecorderState(error = "Mikrofon konnte nicht initialisiert werden.")
            return
        }
        // Temporary like imported files; only kept permanently if "Originalaudio speichern" is enabled.
        val dir = File(context.cacheDir, "imports").apply { mkdirs() }
        val name = "Aufnahme_" + SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.GERMANY).format(Date()) + ".wav"
        val file = File(dir, name)
        record = rec
        paused = false
        _state.value = RecorderState(RecorderStatus.RECORDING, 0, 0f, file)
        rec.startRecording()
        job = scope.launch {
            val buffer = ShortArray(rate / 10) // 100 ms
            val bytes = ByteArray(buffer.size * 2)
            var samplesWritten = 0L
            BufferedOutputStream(file.outputStream()).use { out ->
                WavIO.writeHeader(out, 0, rate, 1)
                while (isActive) {
                    val n = rec.read(buffer, 0, buffer.size)
                    if (n <= 0) continue
                    if (paused) {
                        _state.value = _state.value.copy(level = 0f)
                        continue
                    }
                    var sum = 0.0
                    for (i in 0 until n) {
                        val s = buffer[i].toInt()
                        bytes[2 * i] = (s and 0xff).toByte()
                        bytes[2 * i + 1] = ((s shr 8) and 0xff).toByte()
                        sum += (s * s).toDouble()
                    }
                    out.write(bytes, 0, n * 2)
                    samplesWritten += n
                    val rms = sqrt(sum / n) / 32768.0
                    _state.value = _state.value.copy(
                        elapsedMs = samplesWritten * 1000 / rate,
                        level = (rms * 6).toFloat().coerceIn(0f, 1f),
                    )
                }
            }
        }
    }

    fun pause() {
        if (_state.value.status != RecorderStatus.RECORDING) return
        paused = true
        _state.value = _state.value.copy(status = RecorderStatus.PAUSED, level = 0f)
    }

    fun resume() {
        if (_state.value.status != RecorderStatus.PAUSED) return
        paused = false
        _state.value = _state.value.copy(status = RecorderStatus.RECORDING)
    }

    /** Stops and finalises the WAV file. */
    suspend fun stop(): File? {
        val rec = record ?: return _state.value.file
        job?.let { it.cancel(); it.join() }
        runCatching { rec.stop() }
        rec.release()
        record = null
        val file = _state.value.file
        if (file != null && file.exists()) WavIO.patchHeader(file)
        _state.value = _state.value.copy(status = RecorderStatus.FINISHED, level = 0f)
        return file
    }

    /** Discards the current recording. */
    suspend fun discard() {
        stop()?.delete()
        _state.value = RecorderState()
    }

    fun reset() {
        _state.value = RecorderState()
    }
}
