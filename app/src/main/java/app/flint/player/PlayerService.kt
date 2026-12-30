package app.flint.player

import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import app.flint.App
import app.flint.MainActivity
import app.flint.app
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.guava.future
import java.io.File
import java.io.IOException

@OptIn(UnstableApi::class)
class PlayerService : MediaSessionService() {
    private lateinit var session: MediaSession
    private lateinit var cache: SimpleCache
    private lateinit var meter: PlayMeter

    override fun onCreate() {
        super.onCreate()
        val app = app
        cache = SimpleCache(
            File(cacheDir, "audio"),
            LeastRecentlyUsedCacheEvictor(app.settings.cacheMb.value * 1024L * 1024L),
            StandaloneDatabaseProvider(this),
        )
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(this).setDataSourceFactory(dataSource(app)))
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        meter = PlayMeter(SystemClock::elapsedRealtime, System::currentTimeMillis, app.playLog::add)
        player.addListener(MeterListener(player))
        session = MediaSession.Builder(this, player)
            .setCallback(SongCallback)
            .setBitmapLoader(CacheBitmapLoader(CoverLoader(app)))
            .setSessionActivity(
                PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE),
            )
            .build()
    }

    /** 队列里只存歌曲 id，真正要播放时才换成带凭证的地址，换音质或重新登录后也不会失效。 */
    private fun dataSource(app: App): ResolvingDataSource.Factory {
        val cached = CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(ResolvingDataSource.Factory(OkHttpDataSource.Factory(app.http)) { spec ->
                val url = app.api.streamUrl(spec.uri.lastPathSegment.orEmpty(), app.settings.bitRate.value) ?: throw IOException("还没有登录")
                spec.withUri(Uri.parse(url))
            })
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        return ResolvingDataSource.Factory(cached) { spec: DataSpec ->
            // 同一个服务器地址、同一首歌、同一种音质才能共用缓存
            val server = app.session.account.value?.server.orEmpty()
            spec.buildUpon().setKey("$server|${spec.uri.lastPathSegment}|${app.settings.bitRate.value}").build()
        }
    }

    private inner class MeterListener(private val player: Player) : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val end = when (reason) {
                Player.MEDIA_ITEM_TRANSITION_REASON_AUTO, Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT -> EndReason.Ended
                else -> if (mediaItem == null) EndReason.Stopped else EndReason.Skipped
            }
            meter.start(mediaItem?.mediaId, end, player.isPlaying)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            // 整个队列放完后又从头播放，不会有换歌通知
            if (isPlaying && !meter.active) meter.start(player.currentMediaItem?.mediaId, EndReason.Stopped, true)
            meter.setPlaying(isPlaying)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) meter.finish(EndReason.Ended)
        }

        override fun onPlayerError(error: PlaybackException) {
            meter.finish(EndReason.Stopped)
            app.messages.tryEmit("这首歌放不了，请检查网络")
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!session.player.isPlaying) stopSelf()
    }

    override fun onDestroy() {
        meter.finish(EndReason.Stopped)
        session.player.release()
        session.release()
        cache.release()
        super.onDestroy()
    }

    private object SongCallback : MediaSession.Callback {
        // 媒体项跨进程传递时会丢掉播放地址，在这里按 id 补上
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> =
            Futures.immediateFuture(mediaItems.map { it.buildUpon().setUri("flint://song/${it.mediaId}").build() }.toMutableList())
    }

    /** 通知栏封面。元数据里只放 flint:// 地址，不把带凭证的网址交给其他应用。 */
    private class CoverLoader(private val app: App) : BitmapLoader {
        override fun supportsMimeType(mimeType: String) = true

        override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> =
            app.scope.future(Dispatchers.Default) { decode(data) }

        override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> = app.scope.future(Dispatchers.IO) {
            val url = app.api.coverUrl(uri.lastPathSegment.orEmpty(), 512) ?: throw IOException("还没有登录")
            val request = okhttp3.Request.Builder().url(url).build()
            app.http.newCall(request).execute().use { decode(it.body?.bytes() ?: ByteArray(0)) }
        }

        override fun loadBitmapFromMetadata(metadata: MediaMetadata): ListenableFuture<Bitmap>? = metadata.artworkUri?.let(::loadBitmap)

        private fun decode(data: ByteArray): Bitmap =
            BitmapFactory.decodeByteArray(data, 0, data.size) ?: throw IOException("封面不是图片")
    }
}
