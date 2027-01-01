package app.flint.player

import android.content.ComponentName
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import app.flint.App
import app.flint.data.Song
import app.flint.data.Verdict
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString

data class PlayerState(
    val queue: List<Song> = emptyList(),
    val index: Int = 0,
    val playing: Boolean = false,
    val loading: Boolean = false,
    val shuffle: Boolean = false,
    val repeat: Int = Player.REPEAT_MODE_OFF,
) {
    val song get() = queue.getOrNull(index)
}

/** 界面这一侧的播放器。所有方法都要在主线程调用。 */
class PlayerConn(private val app: App) {
    private val ready = CompletableDeferred<MediaController>()
    private var controller: MediaController? = null
    private val mutable = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = mutable

    init {
        app.scope.launch {
            val token = SessionToken(app, ComponentName(app, PlayerService::class.java))
            val controller = MediaController.Builder(app, token).buildAsync().await()
            this@PlayerConn.controller = controller
            controller.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) = publish(player)
            })
            publish(controller)
            ready.complete(controller)
        }
    }

    private fun publish(player: Player) {
        val old = mutable.value
        val ids = List(player.mediaItemCount) { player.getMediaItemAt(it) }
        mutable.value = PlayerState(
            // 队列没变就沿用旧对象，不用每次重新解析
            queue = if (ids.size == old.queue.size && ids.indices.all { ids[it].mediaMetadata.extras?.getInt(HASH) == old.queue[it].hashCode() }) old.queue
            else ids.mapNotNull(::songOf),
            index = player.currentMediaItemIndex,
            playing = player.isPlaying,
            loading = player.playbackState == Player.STATE_BUFFERING && player.playWhenReady,
            shuffle = player.shuffleModeEnabled,
            repeat = player.repeatMode,
        )
    }

    private fun run(block: MediaController.() -> Unit) {
        app.scope.launch { ready.await().block() }
    }

    val positionMs get() = controller?.currentPosition ?: 0L

    val durationMs: Long
        get() {
            val exact = controller?.duration ?: 0L
            return if (exact > 0) exact else mutable.value.song?.durationMs ?: 0L
        }

    /**
     * start 是用户点的那首，没点具体哪首就不传。标了不喜欢的歌不自动放；
     * random 表示歌是应用替用户挑的，这时听烦了的也先歇着。
     */
    fun play(songs: List<Song>, start: Int? = null, shuffle: Boolean = false, random: Boolean = shuffle) = run {
        if (songs.isEmpty()) return@run
        val (queue, at) = buildQueue(songs, start, unwanted(random))
        shuffleModeEnabled = shuffle
        setMediaItems(queue.map(::itemOf), if (shuffle) queue.indices.random() else at, 0)
        prepare()
        play()
    }

    private fun unwanted(random: Boolean): Set<String> =
        app.verdicts.value.filterValues { it.kind == Verdict.Disliked || (random && it.isResting()) }.keys

    /** 标记变了，或开始随机播放时，把后面不该放的歌拿掉。正在放的不打断。 */
    fun dropUnwanted() = run {
        val unwanted = unwanted(shuffleModeEnabled)
        for (i in mediaItemCount - 1 downTo 0) {
            if (i != currentMediaItemIndex && getMediaItemAt(i).mediaId in unwanted) removeMediaItem(i)
        }
    }

    fun pause() = run { pause() }

    fun playNext(songs: List<Song>) = run {
        val at = if (mediaItemCount == 0) 0 else currentMediaItemIndex + 1
        addMediaItems(at, songs.map(::itemOf))
        prepare()
    }

    fun toggle() = run {
        when {
            isPlaying -> pause()
            playbackState == Player.STATE_ENDED -> {
                seekToDefaultPosition(0)
                play()
            }
            else -> {
                prepare() // 出错停下后要重新准备
                play()
            }
        }
    }

    fun next() = run { seekToNextMediaItem() }
    fun previous() = run { seekToPrevious() }
    fun jumpTo(index: Int) = run { seekToDefaultPosition(index); prepare(); play() }
    fun seekTo(ms: Long) = run { seekTo(ms) }
    fun setShuffle(on: Boolean) {
        run { shuffleModeEnabled = on }
        if (on) dropUnwanted()
    }
    fun removeAt(index: Int) = run { removeMediaItem(index) }
    fun clear() = run { clearMediaItems() }

    fun cycleRepeat() = run {
        repeatMode = when (repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun remove(songIds: Set<String>) = run {
        for (i in mediaItemCount - 1 downTo 0) if (getMediaItemAt(i).mediaId in songIds) removeMediaItem(i)
    }

    /** 从队列去掉这些文件，以及这些文件夹里的歌。 */
    fun removeFiles(libraryId: Int, paths: List<String>) = remove(
        state.value.queue.filter { song -> song.libraryId == libraryId && paths.any { song.path == it || song.path.startsWith("$it/") } }
            .map { it.id }.toSet(),
    )

    /** 改过信息的歌，队列里也要显示新的。 */
    fun update(song: Song) = run {
        for (i in 0 until mediaItemCount) if (getMediaItemAt(i).mediaId == song.id) replaceMediaItem(i, itemOf(song))
    }

    private fun itemOf(song: Song) = MediaItem.Builder()
        .setMediaId(song.id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(song.title)
                .setArtist(song.artist)
                .setAlbumTitle(song.album)
                .setArtworkUri(Uri.parse("flint://cover/mf-${song.id}"))
                .setExtras(Bundle().apply {
                    putString(SONG, app.api.json.encodeToString(song))
                    putInt(HASH, song.hashCode())
                })
                .build(),
        )
        .build()

    private fun songOf(item: MediaItem): Song? =
        item.mediaMetadata.extras?.getString(SONG)?.let { app.api.json.decodeFromString<Song>(it) }

    private companion object {
        const val SONG = "song"
        const val HASH = "hash"
    }
}
