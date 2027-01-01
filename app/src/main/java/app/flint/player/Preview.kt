package app.flint.player

import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import app.flint.App
import app.flint.data.Song

/**
 * 试听，用来判断一首歌喜不喜欢。和正常播放分开：不动播放队列，也不计入播放记录，否则试听本身又成了一次“切歌”。
 * 总是放原始音质，因为转码的流不能拖动。
 */
@OptIn(UnstableApi::class)
class Preview(private val app: App) {
    private var player: ExoPlayer? = null
    var song by mutableStateOf<Song?>(null)
        private set
    var playing by mutableStateOf(false)
        private set

    val positionMs get() = player?.currentPosition ?: 0L
    val durationMs get() = player?.duration?.takeIf { it > 0 } ?: song?.durationMs ?: 0L

    /** 点正在试听的歌是暂停或继续，点别的歌就换过去。 */
    fun toggle(next: Song) {
        if (song?.id != next.id) start(next)
        else player?.run { if (isPlaying) pause() else play() }
    }

    fun start(next: Song) {
        val url = app.api.streamUrl(next.id, maxBitRate = 0) ?: return
        app.player.pause()
        song = next
        (player ?: create().also { player = it }).run {
            setMediaItem(MediaItem.fromUri(url))
            prepare()
            play()
        }
    }

    fun seekTo(ms: Long) {
        player?.seekTo(ms)
    }

    fun stop() {
        player?.release()
        player = null
        song = null
        playing = false
    }

    private fun create() = ExoPlayer.Builder(app)
        .setMediaSourceFactory(DefaultMediaSourceFactory(app).setDataSourceFactory(OkHttpDataSource.Factory(app.http)))
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
        .setHandleAudioBecomingNoisy(true)
        .build()
        .apply {
            addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    playing = isPlaying
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    // 放完停在开头，再点就是重听
                    if (playbackState == Player.STATE_ENDED) {
                        pause()
                        seekTo(0)
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    app.messages.tryEmit("这首歌放不了，请检查网络")
                }
            })
        }
}
