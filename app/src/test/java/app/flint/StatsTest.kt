package app.flint

import app.flint.data.Bucket
import app.flint.data.Library
import app.flint.data.Source
import app.flint.ui.Period
import app.flint.ui.clock
import app.flint.ui.dayBars
import app.flint.ui.hourBars
import app.flint.ui.spokenDuration
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class StatsTest {
    private val today = LocalDate.of(2027, 1, 2)

    @Test
    fun 没听歌的日子也占一格() {
        val bars = dayBars(Period.Week, listOf(Bucket("2026-12-31", 3, 600_000)), today)
        assertEquals(7, bars.size)
        assertEquals("12月27日", bars.first().name)
        assertEquals("1月2日", bars.last().name)
        assertEquals(listOf(0L, 0L, 0L, 0L, 600_000L, 0L, 0L), bars.map { it.value })
    }

    @Test
    fun 一年按月合并() {
        val bars = dayBars(Period.Year, listOf(Bucket("2026-12-01", 1, 100), Bucket("2026-12-31", 2, 200), Bucket("2025-01-01", 9, 900)), today)
        assertEquals(12, bars.size)
        assertEquals("2026年2月", bars.first().name)
        assertEquals(300L, bars[10].value)
        assertEquals(3L, bars[10].plays)
        assertEquals("超出 12 个月的不画", 300L, bars.sumOf { it.value })
    }

    @Test
    fun 小时补满一整天() {
        val bars = hourBars(listOf(Bucket("07", 1, 5)))
        assertEquals(24, bars.size)
        assertEquals(5L, bars[7].value)
    }

    @Test
    fun 时长说法() {
        assertEquals("3 小时 20 分", spokenDuration(200 * 60_000L))
        assertEquals("2 小时", spokenDuration(120 * 60_000L))
        assertEquals("不到 1 分钟", spokenDuration(5_000))
        assertEquals("1:02:03", clock(3_723_000))
        assertEquals("0:05", clock(5_999))
    }

    @Test
    fun 管理员默认也看不到别人的个人库() {
        val libraries = listOf(Library(1, "公共"), Library(2, "我的", personal = true, mine = true), Library(3, "别人的", personal = true))
        assertEquals(listOf(1, 2), Source.All.pick(libraries))
        assertEquals(listOf(2), Source.Mine.pick(libraries))
        assertEquals(listOf(1), Source.Public.pick(libraries))
    }
}
