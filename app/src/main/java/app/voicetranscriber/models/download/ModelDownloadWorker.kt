package app.voicetranscriber.models.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.voicetranscriber.R
import app.voicetranscriber.VoiceTranscriberApp
import app.voicetranscriber.core.audio.Format
import app.voicetranscriber.core.model.ModelCatalog
import app.voicetranscriber.models.ModelInstallException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Background job for one model: download (resumable) -> SHA-256 check -> extract -> install.
 * Started only by an explicit tap on "Herunterladen". Pausing cancels the job but keeps the
 * partial file, so the next start continues where it stopped.
 */
class ModelDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    companion object {
        const val KEY_MODEL_ID = "modelId"
        const val KEY_STAGE = "stage"
        const val KEY_DONE = "done"
        const val KEY_TOTAL = "total"
        const val KEY_FRACTION = "fraction"
        const val KEY_ERROR = "error"
        const val STAGE_DOWNLOAD = "download"
        const val STAGE_VERIFY = "verify"
        const val STAGE_EXTRACT = "extract"
        const val TAG = "model-download"
        private const val CHANNEL_ID = "model_downloads"
        fun uniqueName(modelId: String) = "download-$modelId"
    }

    private val modelId = inputData.getString(KEY_MODEL_ID).orEmpty()
    private val notificationId = 1000 + modelId.hashCode().and(0xffff)

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val spec = ModelCatalog.byId(modelId) ?: return@withContext Result.failure(workDataOf(KEY_ERROR to "Unbekanntes Modell"))
        val store = (applicationContext as VoiceTranscriberApp).container.modelStore
        val part = store.partialFile(spec)
        try {
            runCatching { setForeground(foregroundInfo(spec.name, "Wird vorbereitet …", 0)) }

            val needed = spec.requiredFreeBytesForInstall - store.partialBytes(spec)
            if (store.freeBytes() < needed + 100_000_000) {
                return@withContext Result.failure(workDataOf(KEY_ERROR to
                    "Nicht genug Speicher: benötigt ${Format.bytes(needed)}, frei ${Format.bytes(store.freeBytes())}."))
            }

            // 1. Download
            var lastNotify = 0L
            ModelDownloader().download(
                url = spec.archiveUrl,
                target = part,
                expectedBytes = spec.archiveBytes,
                onProgress = { done, total ->
                    setProgressAsync(workDataOf(KEY_STAGE to STAGE_DOWNLOAD, KEY_DONE to done, KEY_TOTAL to total,
                        KEY_FRACTION to done.toFloat() / total))
                    val now = System.currentTimeMillis()
                    if (now - lastNotify > 1000) {
                        lastNotify = now
                        runCatching {
                            setForegroundAsync(foregroundInfo(spec.name, "${Format.bytes(done)} von ${Format.bytes(total)}",
                                (done * 100 / total).toInt()))
                        }
                    }
                },
                isStopped = { isStopped },
            )

            // 2. Integrity check
            setProgress(workDataOf(KEY_STAGE to STAGE_VERIFY, KEY_FRACTION to 0f))
            runCatching { setForeground(foregroundInfo(spec.name, "Prüfsumme wird geprüft …", -1)) }
            val sha = store.sha256(part, onProgress = { f ->
                setProgressAsync(workDataOf(KEY_STAGE to STAGE_VERIFY, KEY_FRACTION to f))
            }, isStopped = { isStopped })
            if (!sha.equals(spec.archiveSha256, ignoreCase = true)) {
                part.delete()
                return@withContext Result.failure(workDataOf(KEY_ERROR to
                    "Integritätsprüfung fehlgeschlagen (SHA-256 stimmt nicht). Die Datei wurde verworfen."))
            }

            // 3. Extract the runtime files
            setProgress(workDataOf(KEY_STAGE to STAGE_EXTRACT, KEY_FRACTION to 0f))
            runCatching { setForeground(foregroundInfo(spec.name, "Wird installiert …", -1)) }
            store.installFromArchive(spec, part, onProgress = { f ->
                setProgressAsync(workDataOf(KEY_STAGE to STAGE_EXTRACT, KEY_FRACTION to f))
            }, isStopped = { isStopped })
            part.delete()
            Result.success()
        } catch (e: Exception) {
            if (isStopped) {
                Result.failure() // paused/cancelled by the user; partial file is kept for resuming
            } else {
                val msg = when (e) {
                    is ModelInstallException -> e.message
                    is ModelDownloader.DownloadException -> e.message
                    is java.net.UnknownHostException -> "Keine Internetverbindung. Download wird fortgesetzt, sobald du ihn erneut startest."
                    is java.io.IOException -> "Netzwerkfehler: ${e.message}. Der Download kann fortgesetzt werden."
                    else -> "Fehler: ${e.message ?: e.javaClass.simpleName}"
                }
                Result.failure(workDataOf(KEY_ERROR to msg))
            }
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo(modelId, "Wird vorbereitet …", 0)

    private fun foregroundInfo(title: String, text: String, percent: Int): ForegroundInfo {
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, applicationContext.getString(R.string.download_channel_name),
                    NotificationManager.IMPORTANCE_LOW).apply {
                    description = applicationContext.getString(R.string.download_channel_description)
                }
            )
        }
        val cancel = androidx.work.WorkManager.getInstance(applicationContext).createCancelPendingIntent(id)
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Modell: $title")
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setProgress(100, percent.coerceAtLeast(0), percent < 0)
            .addAction(android.R.drawable.ic_media_pause, "Pausieren", cancel)
            .build()
        return ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }
}
