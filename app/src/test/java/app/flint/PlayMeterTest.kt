package app.flint

import app.flint.data.PlayEvent
import app.flint.player.EndReason
import app.flint.player.PlayMeter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayMeterTest {
    private var now = 0L
    private val events = mutableListOf<PlayEvent>()
    private val meter = PlayMeter({ now }, { 1_000_000 + now }, events::add)

    private fun play(ms: Long) {
        now += ms
    }

    @Test
    fun 暂停的时间不算() {
        meter.start("a", EndReason.Stopped, playing = true)
        play(10_000)
        meter.setPlaying(false)
        play(60_000)
        meter.setPlaying(true)
        play(5_000)
        meter.start("b", EndReason.Skipped, playing = true)

        val e = events.single()
        assertEquals("a", e.songId)
        assertEquals(15_000, e.playedMs)
        assertEquals(1_000_000, e.startedAt)
        assertTrue(e.skipped)
        assertFalse(e.ended)
    }

    @Test
    fun 单曲循环每一遍记一次() {
        meter.start("a", EndReason.Stopped, playing = true)
        play(1_000)
        meter.start("a", EndReason.Ended, playing = true)
        play(2_000)
        meter.finish(EndReason.Ended)

        assertEquals(listOf(1_000L, 2_000L), events.map { it.playedMs })
        assertTrue(events.all { it.ended && !it.skipped })
        assertNotEquals(events[0].id, events[1].id)
    }

    @Test
    fun 退出应用不算跳过() {
        meter.start("a", EndReason.Stopped, playing = true)
        play(3_000)
        meter.finish(EndReason.Stopped)
        assertFalse(events.single().skipped)
        assertFalse(events.single().ended)
    }

    @Test
    fun 没真正播放的歌不记() {
        meter.start("a", EndReason.Stopped, playing = false)
        play(60_000)
        meter.start("b", EndReason.Skipped, playing = true)
        play(PlayMeter.MIN_PLAYED_MS - 1)
        meter.finish(EndReason.Skipped)
        assertEquals(emptyList<PlayEvent>(), events)
    }

    @Test
    fun 开始时间从真正出声算起() {
        meter.start("a", EndReason.Stopped, playing = false)
        play(5_000)
        meter.setPlaying(true)
        play(1_000)
        meter.finish(EndReason.Ended)
        assertEquals(1_005_000, events.single().startedAt)
    }
}
