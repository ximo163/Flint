package app.flint.player

import app.flint.data.PlayEvent
import java.util.UUID

/** 一首歌为什么停下。 */
enum class EndReason {
    /** 放到了结尾 */
    Ended,

    /** 没放完，用户就切到了别的歌 */
    Skipped,

    /** 没放完，但不是用户不想听：退出应用、清空队列等 */
    Stopped,
}

/**
 * 量一首歌实际听了多久。暂停的时间不算，拖动进度条跳过的部分也不算。
 * 只依赖外面传进来的时钟，所以能单独测试。
 */
class PlayMeter(
    private val clock: () -> Long,
    private val wallClock: () -> Long,
    private val onEvent: (PlayEvent) -> Unit,
) {
    private var songId: String? = null
    private var startedAt = 0L
    private var playedMs = 0L
    private var playingSince: Long? = null

    val active get() = songId != null

    /** 换歌。同一首歌单曲循环时也要调用，每一遍算一次播放。 */
    fun start(newSongId: String?, previousEnd: EndReason, playing: Boolean) {
        finish(previousEnd)
        songId = newSongId
        startedAt = wallClock()
        playedMs = 0
        playingSince = if (playing && newSongId != null) clock() else null
    }

    fun setPlaying(playing: Boolean) {
        if (songId == null) return
        val since = playingSince
        if (playing && since == null) {
            if (playedMs == 0L) startedAt = wallClock()
            playingSince = clock()
        } else if (!playing && since != null) {
            playedMs += clock() - since
            playingSince = null
        }
    }

    fun finish(reason: EndReason) {
        val id = songId ?: return
        setPlaying(false)
        songId = null
        // 恢复队列、连续点下一首时经过的歌，没有真正播放过
        if (playedMs < MIN_PLAYED_MS) return
        onEvent(
            PlayEvent(
                id = UUID.randomUUID().toString(),
                songId = id,
                startedAt = startedAt,
                playedMs = playedMs,
                ended = reason == EndReason.Ended,
                skipped = reason == EndReason.Skipped,
            ),
        )
    }

    companion object {
        const val MIN_PLAYED_MS = 500L
    }
}
