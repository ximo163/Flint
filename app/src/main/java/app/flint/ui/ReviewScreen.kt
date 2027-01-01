package app.flint.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.flint.R
import app.flint.app
import app.flint.data.Song
import app.flint.data.SongReview
import app.flint.data.Verdict
import app.flint.player.Preview
import kotlinx.coroutines.launch

/** 通往「待处理」的卡片，分析页和首页共用。 */
@Composable
fun ReviewCard(count: Long, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(T.c.card).clickable { nav.open(Screen.Review) }.padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Txt("待处理", T.title)
            Spacer(Modifier.height(2.dp))
            Txt(if (count > 0) "切过的歌，听一下，决定去留" else "最近没有要处理的歌", T.small, T.c.sub)
        }
        Txt("$count 首", T.title, if (count > 0) T.c.sparkText else T.c.sub)
    }
}

/** 切过的歌一首一张卡：试听，再标成不喜欢、听烦了或留着。处理完正在听的那首，自动试听下一首。 */
@Composable
fun ReviewScreen() {
    val app = LocalContext.current.app
    val scope = rememberCoroutineScope()
    val preview = remember { Preview(app) }
    DisposableEffect(preview) { onDispose(preview::stop) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { preview.stop() }

    // 点完马上从列表里拿掉，不等服务器；没存上再放回来
    var done by remember { mutableStateOf(emptySet<String>()) }
    val pager = rememberPager("review") { offset, limit ->
        if (offset == 0) app.playLog.flush()
        app.api.review(offset, limit)
    }
    val reviews = pager.items.filter { it.song.id !in done }
    val list = rememberLazyListState()
    LoadMore(list, pager)

    fun judge(review: SongReview, verdict: Verdict) {
        val id = review.song.id
        if (preview.song?.id == id) {
            val next = reviews.getOrNull(reviews.indexOf(review) + 1)
            if (next != null) preview.start(next.song) else preview.stop()
        }
        done = done + id
        app.judge(listOf(review.song), verdict, quiet = true) { done = done - id }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar("待处理")
        LazyColumn(state = list, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = BottomSpace), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Txt("点封面试听，不计入播放记录。建议是猜的，以你选的为准。", T.small, T.c.sub, Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) }
            items(reviews, key = { it.song.id }) { ReviewItem(it, preview) { verdict -> judge(it, verdict) } }
            item { if (reviews.isEmpty()) ListStatus(pager, "都处理完了") { scope.launch { pager.reload() } } }
        }
    }
}

@Composable
private fun ReviewItem(review: SongReview, preview: Preview, onJudge: (Verdict) -> Unit) {
    val song = review.song
    val active = preview.song?.id == song.id
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(T.c.card).padding(14.dp)) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { preview.toggle(song) }
                .semantics { contentDescription = (if (active && preview.playing) "暂停试听 " else "试听 ") + song.title },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Cover(song.cover, Modifier.size(60.dp), corner = 16.dp)
                Box(Modifier.size(34.dp).background(Color(0x99000000), CircleShape), Alignment.Center) {
                    Ico(if (active && preview.playing) R.drawable.ic_pause else R.drawable.ic_play, null, Color.White, 20.dp)
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Txt(song.title, T.item, lines = 1)
                Txt(song.artist, T.small, T.c.sub, lines = 1)
                Txt(explain(review), T.small, if (review.guessed == null) T.c.sub else T.c.sparkText, lines = 2)
            }
        }
        if (active) {
            Spacer(Modifier.height(8.dp))
            SeekBar(song.id, "试听进度", { preview.positionMs }, { preview.durationMs }, preview::seekTo)
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Verdict.entries.forEach { verdict ->
                val suggested = verdict == review.guessed
                Pill(
                    verdict.title, Modifier.weight(1f).semantics { contentDescription = "把「${song.title}」标为${verdict.title}" },
                    bg = if (suggested) T.c.ink else T.c.bg, fg = if (suggested) T.c.bg else T.c.ink,
                ) { onJudge(verdict) }
            }
        }
    }
}

/** 说明为什么这样猜，让用户能判断猜得对不对。 */
fun explain(review: SongReview): String {
    val finished = review.completions + review.earlierPlays
    val skips = if (review.skipDays > 1) "${review.skipDays} 天里切了 ${review.skips} 次" else "切了 ${review.skips} 次"
    return when {
        review.guessed == Verdict.Tired && finished == 0 -> "像听烦了：收藏过，最近常切"
        review.guessed == Verdict.Tired -> "像听烦了：听完过 $finished 次，最近常切"
        review.guessed == Verdict.Disliked -> if (finished == 0) "像不喜欢：$skips，从没听完" else "像不喜欢：$skips，只听完 $finished 次"
        review.guess == "unsure" -> "说不准：$skips，听完 $finished 次"
        else -> "$skips，听完 $finished 次"
    }
}

/** 给一首歌做标记，或改掉以前的标记。 */
@Composable
fun JudgeSong(song: Song) {
    val app = LocalContext.current.app
    val nav = LocalNav.current
    val verdicts by app.verdicts.collectAsStateWithLifecycle()
    val current = verdicts[song.id]?.kind
    Txt(song.title, T.title, modifier = Modifier.padding(horizontal = 8.dp).padding(bottom = 8.dp), lines = 1)
    Verdict.entries.forEach { verdict ->
        MenuItem(if (verdict == current) R.drawable.ic_check else verdict.icon, verdict.title, verdict.hint) {
            app.judge(listOf(song), verdict)
            nav.sheet = null
        }
    }
    if (current != null) MenuItem(R.drawable.ic_restore, "取消标记") {
        app.judge(listOf(song), null)
        nav.sheet = null
    }
}

private val Verdict.icon
    get() = when (this) {
        Verdict.Disliked -> R.drawable.ic_close
        Verdict.Tired -> R.drawable.ic_pause
        Verdict.Kept -> R.drawable.ic_heart_outline
    }
