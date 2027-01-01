package app.flint

import app.flint.data.JudgedSong
import app.flint.data.Song
import app.flint.data.SongReview
import app.flint.player.buildQueue
import app.flint.ui.explain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class VerdictTest {
    private val songs = listOf("a", "b", "c", "d").map { Song(it) }
    private fun queue(start: Int?, vararg skip: String) = buildQueue(songs, start, skip.toSet()).let { (queue, at) -> queue.joinToString("") { it.id } to at }

    @Test
    fun 不喜欢的歌不进队列但点了就放() {
        assertEquals("bd" to 0, queue(null, "a", "c"))
        assertEquals("bcd" to 1, queue(2, "a", "c"))
        assertEquals("bd" to 1, queue(3, "a", "c"))
        assertEquals("abcd" to 2, queue(2))
        assertEquals("全都不喜欢时照常放", "abcd" to 0, queue(null, "a", "b", "c", "d"))
    }

    @Test
    fun 听烦了的歌只歇到期限() {
        val song = JudgedSong("tired", "2027-01-31T08:00:00.123+08:00", songs[0])
        assertTrue(song.isResting(Instant.parse("2027-01-30T23:59:59Z")))
        assertFalse(song.isResting(Instant.parse("2027-01-31T00:00:01Z")))
        assertFalse(JudgedSong("disliked", null, songs[0]).isResting())
    }

    @Test
    fun 说明猜测的理由() {
        fun text(guess: String, completions: Int, earlier: Int, skips: Int, days: Int) = explain(SongReview(guess, completions, earlier, skips, days, songs[0]))
        assertEquals("像听烦了：听完过 25 次，最近常切", text("tired", 5, 20, 3, 3))
        assertEquals("像听烦了：收藏过，最近常切", text("tired", 0, 0, 3, 3))
        assertEquals("像不喜欢：5 天里切了 6 次，从没听完", text("disliked", 0, 0, 6, 5))
        assertEquals("像不喜欢：3 天里切了 4 次，只听完 2 次", text("disliked", 2, 0, 4, 3))
        assertEquals("说不准：切了 3 次，听完 0 次", text("unsure", 0, 0, 3, 1))
        assertEquals("切了 1 次，听完 8 次", text("", 8, 0, 1, 1))
    }
}
