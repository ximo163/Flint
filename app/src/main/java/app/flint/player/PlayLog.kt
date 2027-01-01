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

/**
 * 把播放记录先写进文件，再发给服务端。没网时留着，下次一起补发。
 * [currentFile] 是当前账号的文件，每个账号一份，所以退出登录也不会丢，更不会记到别人名下。没登录时为 null。
 */
class PlayLog(
    private val currentFile: () -> File?,
    private val scope: CoroutineScope,
    private val send: suspend (List<PlayEvent>) -> Unit,
) {
    private val lock = Mutex()

    fun add(event: PlayEvent) {
        val file = currentFile() ?: return
        scope.launch(Dispatchers.IO) {
            lock.withLock { file.appendText(Json.encodeToString(event) + "\n") }
            flush()
        }
    }

    suspend fun flush() = lock.withLock {
        val file = currentFile()?.takeIf { it.exists() } ?: return@withLock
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

    private companion object {
        const val BATCH = 200
    }
}
