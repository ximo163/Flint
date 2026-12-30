package app.flint

import android.app.Application
import android.content.Context
import app.flint.data.Api
import app.flint.data.ApiError
import app.flint.data.KeystoreAccountStore
import app.flint.data.Session
import app.flint.data.Settings
import app.flint.data.Song
import app.flint.player.PlayLog
import app.flint.player.PlayerConn
import app.flint.upload.Uploads
import coil.ImageLoader
import coil.ImageLoaderFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

class App : Application(), ImageLoaderFactory {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            // 改歌曲信息要等服务端扫描完，上传大文件也慢
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(90, TimeUnit.SECONDS)
            .build()
    }
    val session by lazy { Session(KeystoreAccountStore(this)) }
    val settings by lazy { Settings(this) }
    val api by lazy { Api(session, http) }
    val playLog by lazy { PlayLog(File(filesDir, "play-events.jsonl"), scope, api::sendPlayEvents) }
    val player by lazy { PlayerConn(this) }
    val uploads by lazy { Uploads(this) }

    /** 曲库内容变了就加一，各个列表据此刷新。 */
    val libraryVersion = MutableStateFlow(0)

    /** 要在屏幕底部提示的话。 */
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 4)

    /** 刚点过的收藏，盖过列表里还没刷新的旧状态。 */
    val stars = MutableStateFlow<Map<String, Boolean>>(emptyMap())

    override fun newImageLoader() = ImageLoader.Builder(this).okHttpClient { http }.crossfade(true).build()

    /** 执行用户触发的操作，出错时提示原因。界面关掉也会做完。 */
    fun act(done: String? = null, block: suspend () -> Unit): Job = scope.launch {
        try {
            block()
            done?.let(messages::tryEmit)
        } catch (e: ApiError) {
            messages.tryEmit(e.message ?: "操作失败")
        }
    }

    fun libraryChanged() = libraryVersion.update { it + 1 }

    fun toggleStar(song: Song) {
        val starred = !isStarred(song)
        stars.update { it + (song.id to starred) }
        scope.launch {
            try {
                api.setStar(song.id, starred)
            } catch (e: ApiError) {
                stars.update { it + (song.id to !starred) }
                messages.tryEmit(e.message ?: "收藏失败")
            }
        }
    }

    fun isStarred(song: Song) = stars.value[song.id] ?: song.starred

    fun trash(songs: List<Song>) = act("已移到回收站") {
        val ids = songs.map { it.id }
        api.moveToTrash(ids)
        player.remove(ids.toSet())
        libraryChanged()
    }

    fun logOut() {
        player.clear()
        uploads.cancelAll()
        scope.launch {
            // 先把没发完的播放记录送出去，送不出去就只能丢掉，不能算到下一个账号头上
            playLog.flush()
            playLog.clear()
            session.set(null)
            stars.value = emptyMap()
        }
    }
}

val Context.app get() = applicationContext as App
