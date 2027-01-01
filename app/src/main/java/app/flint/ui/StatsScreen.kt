package app.flint.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.flint.app
import app.flint.data.Bucket
import app.flint.data.PlayStats
import app.flint.data.StatsKind
import app.flint.data.Verdict
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

enum class Period(val title: String, val days: Long) { Week("近 7 天", 7), Month("近 30 天", 30), Year("近一年", 365), All("全部", 0) }

/** 从那天零点算起；0 表示不限。 */
fun periodStart(period: Period, today: LocalDate = LocalDate.now()): Long =
    if (period.days == 0L) 0 else today.minusDays(period.days - 1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

/** 图上的一根柱子。 */
data class Bar(val name: String, val value: Long, val plays: Long)

/** 没听歌的日子也要占一格。天数太多时按月合并，柱子才不会挤成一片。 */
fun dayBars(period: Period, days: List<Bucket>, today: LocalDate = LocalDate.now()): List<Bar> {
    val byDay = days.associateBy { it.key }
    if (period == Period.Week || period == Period.Month) {
        return (period.days - 1 downTo 0).map { today.minusDays(it) }.map { day ->
            val b = byDay[day.toString()]
            Bar("${day.monthValue}月${day.dayOfMonth}日", b?.playedMs ?: 0, b?.plays ?: 0)
        }
    }
    val byMonth = days.groupBy { it.key.take(7) }
    return (11L downTo 0).map { today.withDayOfMonth(1).minusMonths(it) }.map { month ->
        val all = byMonth[month.toString().take(7)].orEmpty()
        Bar("${month.year}年${month.monthValue}月", all.sumOf { it.playedMs }, all.sumOf { it.plays })
    }
}

fun hourBars(hours: List<Bucket>): List<Bar> {
    val byHour = hours.associateBy { it.key.toIntOrNull() }
    return (0..23).map { h -> Bar("$h 点", byHour[h]?.playedMs ?: 0, byHour[h]?.plays ?: 0) }
}

@Composable
fun StatsScreen() {
    val app = LocalContext.current.app
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    var period by rememberSaveable { mutableStateOf(Period.Month) }
    val from = periodStart(period)
    // 汇总只有一份，借用分页加载来统一处理加载中和出错
    val pager = rememberPager(period, pageSize = 1) { offset, _ ->
        if (offset > 0) return@rememberPager emptyList()
        app.playLog.flush()
        listOf(app.api.playStats(from, ZonedDateTime.now().offset.totalSeconds / 60))
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = BottomSpace), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Txt("分析", T.huge, modifier = Modifier.padding(start = 4.dp, top = 18.dp)) }
        item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Period.entries.forEach { Pill(it.title, selected = it == period) { period = it } } } }
        val stats = pager.items.firstOrNull()
        if (stats == null) {
            item { ListStatus(pager, "") { scope.launch { pager.reload() } } }
        } else {
            item { Totals(stats) }
            item { ReviewCard(stats.review) }
            if (stats.plays > 0) {
                item { KindCards(stats) { nav.open(Screen.StatsSongs(it, from)) } }
                item { Card(if (period.days in 1..31) "每天听多久" else "每月听多久（最近 12 个月）") { BarChart(dayBars(period, stats.byDay)) } }
                item { Card("什么时候听") { BarChart(hourBars(stats.byHour), axis = listOf("0 点", "6 点", "12 点", "18 点", "23 点")) } }
                item { Card("听得最多的歌手") { Artists(stats.topArtists) } }
            }
        }
    }
}

@Composable
fun Card(title: String? = null, content: @Composable () -> Unit) = Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(T.c.card).padding(20.dp)) {
    if (title != null) {
        Txt(title, T.item)
        Spacer(Modifier.height(12.dp))
    }
    content()
}

@Composable
private fun Totals(stats: PlayStats) = Card {
    Txt("听了", T.small, T.c.sub)
    Txt(spokenDuration(stats.playedMs), T.huge)
    Spacer(Modifier.height(14.dp))
    if (stats.plays == 0L) {
        Txt("这段时间还没有播放记录。用 Flint 听几首歌，再回来看看。", color = T.c.sub)
    } else Row(Modifier.fillMaxWidth()) {
        listOf("播放" to stats.plays, "听完" to stats.completions, "跳过" to stats.skips, "不同的歌" to stats.songs).forEach { (name, value) ->
            Column(Modifier.weight(1f)) {
                Txt("$value", T.title)
                Txt(name, T.small, T.c.sub)
            }
        }
    }
}

@Composable
private fun KindCards(stats: PlayStats, onOpen: (StatsKind) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    val nav = LocalNav.current
    val verdicts by LocalContext.current.app.verdicts.collectAsStateWithLifecycle()
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf(Verdict.Disliked to "你标过的，可以一起删", Verdict.Tired to "你标过的，随机播放时先歇着").forEach { (verdict, hint) ->
            KindCard(verdicts.values.count { it.kind == verdict }.toLong(), verdict.title, hint) { nav.open(Screen.Judged(verdict)) }
        }
    }
    StatsKind.entries.chunked(2).forEach { pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            pair.forEach { kind -> KindCard(stats.counts[kind.key] ?: 0, kind.title, kind.hint) { onOpen(kind) } }
        }
    }
}

@Composable
private fun RowScope.KindCard(count: Long, title: String, hint: String, onOpen: () -> Unit) = Column(
    Modifier.weight(1f).clip(RoundedCornerShape(28.dp)).background(T.c.card).clickable(onClick = onOpen).padding(18.dp),
) {
    Txt("$count 首", T.title)
    Spacer(Modifier.height(2.dp))
    Txt(title, T.item)
    Spacer(Modifier.height(4.dp))
    Txt(hint, T.small, T.c.sub, lines = 2)
}

/** 单色柱状图。点一根柱子看具体数值，没点时显示最高的那根。 */
@Composable
private fun BarChart(bars: List<Bar>, axis: List<String> = listOf(bars.first().name, bars.last().name)) {
    val max = bars.maxOf { it.value }.coerceAtLeast(1)
    var picked by remember(bars) { mutableStateOf<Int?>(null) }
    val shown = picked ?: bars.indices.maxBy { bars[it].value }
    val bar = bars[shown]
    Txt("${bar.name}  ${spokenDuration(bar.value)}，播放 ${bar.plays} 次", T.small, T.c.sub)
    Spacer(Modifier.height(12.dp))
    Row(Modifier.fillMaxWidth().height(120.dp), Arrangement.spacedBy(2.dp), Alignment.Bottom) {
        bars.forEachIndexed { i, it ->
            // 整列都能点，不用瞄准细柱子
            Box(
                Modifier.weight(1f).fillMaxHeight()
                    .semantics { contentDescription = "${it.name} ${spokenDuration(it.value)}" }
                    .clickable(remember { MutableInteractionSource() }, indication = null) { picked = i },
                Alignment.BottomCenter,
            ) {
                val fraction = it.value.toFloat() / max
                Box(
                    Modifier.fillMaxWidth(if (bars.size > 12) 1f else 0.55f)
                        .then(if (it.value == 0L) Modifier.height(2.dp) else Modifier.fillMaxHeight(fraction.coerceAtLeast(0.03f)))
                        .background(
                            if (it.value == 0L) T.c.line else if (i == shown) T.c.spark else T.c.spark.copy(alpha = 0.55f),
                            RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp),
                        ),
                )
            }
        }
    }
    Spacer(Modifier.height(6.dp))
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { axis.forEach { Txt(it, T.small, T.c.sub) } }
}

@Composable
private fun Artists(artists: List<Bucket>) {
    val max = artists.maxOfOrNull { it.playedMs }?.coerceAtLeast(1) ?: return
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        artists.forEach {
            Column {
                Row {
                    Txt(it.key.ifEmpty { "未知歌手" }, T.body, modifier = Modifier.weight(1f), lines = 1)
                    Txt(spokenDuration(it.playedMs), T.small, T.c.sub)
                }
                Spacer(Modifier.height(5.dp))
                Box(Modifier.fillMaxWidth((it.playedMs.toFloat() / max).coerceAtLeast(0.02f)).height(6.dp).background(T.c.spark, CircleShape))
            }
        }
    }
}
