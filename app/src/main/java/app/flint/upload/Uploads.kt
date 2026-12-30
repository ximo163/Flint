package app.flint.upload

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import app.flint.App
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class UploadState(
    val id: String,
    val name: String,
    val personal: Boolean,
    val progress: Float,
    val running: Boolean,
    val done: Boolean,
    val duplicate: Boolean,
    val error: String?,
)

/** 上传队列。交给 WorkManager，切到后台或进程被杀也会继续。 */
class Uploads(private val app: App) {
    private val work get() = WorkManager.getInstance(app)

    val states: Flow<List<UploadState>> get() = work.getWorkInfosByTagFlow(TAG).map { infos ->
        infos.map(::stateOf).sortedWith(compareBy({ it.done }, { it.name }))
    }

    fun add(uris: List<Uri>, personal: Boolean) {
        if (uris.isEmpty()) return
        val requests = uris.map { uri ->
            runCatching { app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            val name = displayName(uri)
            OneTimeWorkRequestBuilder<UploadWorker>()
                .addTag(TAG)
                .addTag("$NAME_TAG$name")
                .addTag(if (personal) PERSONAL_TAG else PUBLIC_TAG)
                .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
                .setInputData(workDataOf(UploadWorker.URI to uri.toString(), UploadWorker.NAME to name, UploadWorker.PERSONAL to personal))
                .build()
        }
        // 一首一首传，不同时占满手机和服务器的带宽
        requests.forEach { work.enqueueUniqueWork(TAG, ExistingWorkPolicy.APPEND_OR_REPLACE, it) }
    }

    fun cancelAll() {
        work.cancelUniqueWork(TAG)
        work.pruneWork()
    }

    fun clearFinished() {
        work.pruneWork()
    }

    private fun displayName(uri: Uri): String {
        val fromProvider = runCatching {
            app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        }.getOrNull()
        return fromProvider ?: uri.lastPathSegment?.substringAfterLast('/') ?: "未命名"
    }

    private fun stateOf(info: WorkInfo): UploadState {
        val done = info.state.isFinished
        val error = info.outputData.getString(UploadWorker.ERROR) ?: if (info.state == WorkInfo.State.CANCELLED) "已取消" else null
        return UploadState(
            id = info.id.toString(),
            name = info.tags.first { it.startsWith(NAME_TAG) }.removePrefix(NAME_TAG),
            personal = PERSONAL_TAG in info.tags,
            progress = if (done && error == null) 1f else info.progress.getFloat(UploadWorker.PROGRESS, 0f),
            running = info.state == WorkInfo.State.RUNNING,
            done = done,
            duplicate = info.outputData.getBoolean(UploadWorker.DUPLICATE, false),
            error = error,
        )
    }

    private companion object {
        const val TAG = "upload"
        const val NAME_TAG = "name:"
        const val PERSONAL_TAG = "personal"
        const val PUBLIC_TAG = "public"
    }
}
