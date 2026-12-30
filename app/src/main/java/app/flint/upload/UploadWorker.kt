package app.flint.upload

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.flint.R
import app.flint.app
import app.flint.data.ApiError
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okio.BufferedSink
import okio.source
import java.io.IOException

/** 上传一个文件。失败也算任务成功结束，原因放在结果里：否则排在后面的文件会被一起取消。 */
class UploadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val uri = Uri.parse(inputData.getString(URI))
        val name = inputData.getString(NAME).orEmpty()
        // 安卓 12 起，后台启动的任务可能拿不到前台资格，那就在后台传
        runCatching { setForeground(foreground(name)) }
        val readable = runCatching { applicationContext.contentResolver.openInputStream(uri)?.close() != null }.getOrDefault(false)
        if (!readable) return Result.success(workDataOf(ERROR to "读不到这个文件，可能已被移动或删除"))
        return try {
            val res = applicationContext.app.api.upload(name, UriBody(uri), inputData.getBoolean(PERSONAL, true))
            applicationContext.app.libraryChanged()
            Result.success(workDataOf(DUPLICATE to (res.status == "duplicate")))
        } catch (e: ApiError) {
            if (e.code == 0 && runAttemptCount < MAX_RETRIES) Result.retry() else Result.success(workDataOf(ERROR to e.message))
        }
    }

    override suspend fun getForegroundInfo() = foreground(inputData.getString(NAME).orEmpty())

    private fun foreground(name: String): ForegroundInfo {
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "上传", NotificationManager.IMPORTANCE_LOW))
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_upload)
            .setContentTitle("正在上传")
            .setContentText(name)
            .setProgress(0, 0, true)
            .setOngoing(true)
            .build()
        return if (android.os.Build.VERSION.SDK_INT >= 29) ForegroundInfo(NOTIFICATION, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(NOTIFICATION, notification)
    }

    /** 边读边传，不把整首歌读进内存。 */
    private inner class UriBody(private val uri: Uri) : RequestBody() {
        private val resolver = applicationContext.contentResolver
        private val size = runCatching { resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } }.getOrNull() ?: -1L

        override fun contentType() = (resolver.getType(uri) ?: "application/octet-stream").toMediaType()
        override fun contentLength() = size

        override fun writeTo(sink: BufferedSink) {
            val input = resolver.openInputStream(uri) ?: throw IOException("读不到文件")
            var sent = 0L
            var reportedAt = 0L
            input.source().use { source ->
                while (true) {
                    val read = source.read(sink.buffer, 64 * 1024L)
                    if (read == -1L) break
                    sink.emitCompleteSegments()
                    sent += read
                    val now = SystemClock.elapsedRealtime()
                    if (size > 0 && now - reportedAt > 300) {
                        reportedAt = now
                        setProgressAsync(workDataOf(PROGRESS to sent.toFloat() / size))
                    }
                }
            }
        }
    }

    companion object {
        const val URI = "uri"
        const val NAME = "name"
        const val PERSONAL = "personal"
        const val PROGRESS = "progress"
        const val DUPLICATE = "duplicate"
        const val ERROR = "error"
        private const val CHANNEL = "upload"
        private const val NOTIFICATION = 7
        private const val MAX_RETRIES = 3
    }
}
