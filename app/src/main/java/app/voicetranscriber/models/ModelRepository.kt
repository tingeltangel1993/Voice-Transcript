package app.voicetranscriber.models

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import app.voicetranscriber.core.model.ModelCatalog
import app.voicetranscriber.core.model.ModelSpec
import app.voicetranscriber.models.download.ModelDownloadWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class ModelStatus { NOT_INSTALLED, WAITING, DOWNLOADING, VERIFYING, EXTRACTING, PAUSED, FAILED, INSTALLED }

data class ModelState(
    val spec: ModelSpec,
    val status: ModelStatus,
    val downloadedBytes: Long = 0,
    /** 0..1 progress of the current stage. */
    val fraction: Float = 0f,
    val error: String? = null,
) {
    val isBusy: Boolean get() = status in setOf(ModelStatus.WAITING, ModelStatus.DOWNLOADING, ModelStatus.VERIFYING, ModelStatus.EXTRACTING)
}

/** UI-facing state of all catalog models (installation status + running downloads). */
class ModelRepository(
    private val context: Context,
    val store: ModelStore,
    private val scope: CoroutineScope,
) {
    private val workManager get() = WorkManager.getInstance(context)
    private val partialTick = MutableStateFlow(0)

    val states: Flow<List<ModelState>> = combine(
        workManager.getWorkInfosByTagFlow(ModelDownloadWorker.TAG),
        store.installedIds,
        partialTick,
    ) { infos, installed, _ ->
        // Newest work info per model.
        val byModel = infos.groupBy { info -> info.tags.firstOrNull { it.startsWith("model:") }?.removePrefix("model:") }
        ModelCatalog.models.map { spec ->
            val info = byModel[spec.id]?.let { list -> list.firstOrNull { !it.state.isFinished } ?: list.lastOrNull() }
            stateFor(spec, info, spec.id in installed)
        }
    }

    private fun stateFor(spec: ModelSpec, info: WorkInfo?, installed: Boolean): ModelState {
        if (installed && (info == null || info.state.isFinished)) return ModelState(spec, ModelStatus.INSTALLED, fraction = 1f)
        val partial = store.partialBytes(spec)
        if (info != null && !info.state.isFinished) {
            val p = info.progress
            val stage = p.getString(ModelDownloadWorker.KEY_STAGE)
            val fraction = p.getFloat(ModelDownloadWorker.KEY_FRACTION, partial.toFloat() / spec.archiveBytes)
            val done = p.getLong(ModelDownloadWorker.KEY_DONE, partial)
            val status = when {
                info.state == WorkInfo.State.ENQUEUED || info.state == WorkInfo.State.BLOCKED -> ModelStatus.WAITING
                stage == ModelDownloadWorker.STAGE_VERIFY -> ModelStatus.VERIFYING
                stage == ModelDownloadWorker.STAGE_EXTRACT -> ModelStatus.EXTRACTING
                else -> ModelStatus.DOWNLOADING
            }
            return ModelState(spec, status, done, fraction)
        }
        val error = info?.takeIf { it.state == WorkInfo.State.FAILED }?.outputData?.getString(ModelDownloadWorker.KEY_ERROR)
        return when {
            error != null -> ModelState(spec, ModelStatus.FAILED, partial, partial.toFloat() / spec.archiveBytes, error)
            partial > 0 -> ModelState(spec, ModelStatus.PAUSED, partial, partial.toFloat() / spec.archiveBytes)
            else -> ModelState(spec, ModelStatus.NOT_INSTALLED)
        }
    }

    /** Starts (or resumes) the download. Only ever triggered by an explicit user action. */
    fun startDownload(spec: ModelSpec) {
        val request = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
            .setInputData(workDataOf(ModelDownloadWorker.KEY_MODEL_ID to spec.id))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .addTag(ModelDownloadWorker.TAG)
            .addTag("model:${spec.id}")
            .build()
        workManager.enqueueUniqueWork(ModelDownloadWorker.uniqueName(spec.id), ExistingWorkPolicy.KEEP, request)
    }

    /** Stops the download and keeps the partial file for resuming. */
    fun pause(spec: ModelSpec) {
        workManager.cancelUniqueWork(ModelDownloadWorker.uniqueName(spec.id))
        scope.launch { delay(1500); partialTick.value++ }
    }

    /** Stops the download and removes all partial data. */
    fun cancel(spec: ModelSpec) {
        workManager.cancelUniqueWork(ModelDownloadWorker.uniqueName(spec.id))
        scope.launch(Dispatchers.IO) {
            // Give the worker time to close the file before deleting it.
            for (attempt in 0 until 40) {
                val running = workManager.getWorkInfosForUniqueWork(ModelDownloadWorker.uniqueName(spec.id)).get()
                    .any { !it.state.isFinished }
                if (!running) break
                delay(250)
            }
            store.partialFile(spec).delete()
            File(store.root, "${spec.id}.tmp").deleteRecursively()
            workManager.pruneWork()
            partialTick.value++
        }
    }

    /** Deletes an installed model. Transcripts are not affected. */
    suspend fun delete(spec: ModelSpec) = withContext(Dispatchers.IO) {
        workManager.cancelUniqueWork(ModelDownloadWorker.uniqueName(spec.id))
        store.delete(spec)
        partialTick.value++
    }
}
