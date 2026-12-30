package app.flint.player

import app.flint.data.ApiError
import app.flint.data.PlayEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/** 把播放记录先写进文件，再发给服务端。没网时留着，下次一起补发。 */
class PlayLog(
    private val file: File,
    private val scope: CoroutineScope,
    private val send: suspend (List<PlayEvent>) -> Unit,
) {
    private val lock = Mutex()

    fun add(event: PlayEvent) {
        scope.launch(Dispatchers.IO) {
            lock.withLock { file.appendText(Json.encodeToString(event) + "\n") }
            flush()
        }
    }

    suspend fun flush() = lock.withLock {
        if (!file.exists()) return@withLock
        // 写到一半被杀掉的那一行读不出来，跳过即可
        var pending = file.readLines().mapNotNull { runCatching { Json.decodeFromString<PlayEvent>(it) }.getOrNull() }
        while (pending.isNotEmpty()) {
            val batch = pending.take(BATCH)
            try {
                send(batch)
            } catch (e: ApiError) {
                // 400 是记录本身有问题，重发也不会成功；其他情况留着下次再发
                if (e.code != 400) break
            }
            pending = pending.drop(BATCH)
        }
        file.writeText(pending.joinToString("") { Json.encodeToString(it) + "\n" })
    }

    /** 退出账号时清掉，免得发到下一个账号名下。 */
    suspend fun clear() = lock.withLock { file.delete() }

    private companion object {
        const val BATCH = 200
    }
}
