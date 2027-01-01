package app.flint.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.flint.R
import app.flint.app
import app.flint.data.ApiError
import app.flint.data.Library
import app.flint.data.Song
import app.flint.data.SongQuery
import kotlinx.coroutines.launch
import java.time.ZonedDateTime

/** 按设置里选的范围（全部 / 我的 / 公共）得出要查询的音乐库。还没取到时为 null。 */
@Composable
fun libraryIds(): List<Int>? {
    val app = LocalContext.current.app
    val version by app.libraryVersion.collectAsStateWithLifecycle()
    val source by app.settings.source.collectAsStateWithLifecycle()
    var libraries by remember { mutableStateOf<List<Library>?>(null) }
    LaunchedEffect(version) {
        // 第一次上传后才会有个人库，所以曲库变化时要重取。取不到就不筛选，由列表自己报错
        libraries = try {
            app.api.libraries()
        } catch (e: ApiError) {
            libraries ?: emptyList()
        }
    }
    return libraries?.let { all ->
        // 选了「我的」却还没有个人库：用不存在的编号，结果为空，而不是变成不筛选
        source.pick(all).ifEmpty { if (all.isEmpty()) emptyList() else listOf(-1) }
    }
}

@Composable
fun HomeScreen() {
    val app = LocalContext.current.app
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val ids = libraryIds()
    val added = rememberPager(ids, pageSize = 12) { offset, limit ->
        if (ids == null) emptyList()
        else app.api.songs(SongQuery(libraryIds = ids, sort = "recently_added", descending = true), offset, limit)
    }
    val played = rememberPager(ids, pageSize = 6) { offset, limit ->
        if (ids == null) emptyList()
        else app.api.songs(SongQuery(libraryIds = ids, sort = "play_date", descending = true), offset, limit).filter { it.playCount > 0 }
    }
    val labels = rememberPager("labels") { offset, _ -> if (offset == 0) app.api.labels() else emptyList() }
    val account by app.session.account.collectAsStateWithLifecycle()
    // 开车时切过的歌，停下来打开应用就能看到
    val review = rememberPager("review count", pageSize = 1) { offset, _ ->
        if (offset > 0) return@rememberPager emptyList()
        app.playLog.flush()
        listOf(app.api.playStats(System.currentTimeMillis(), ZonedDateTime.now().offset.totalSeconds / 60).review)
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = BottomSpace)) {
        item {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Txt("今天听什么", T.huge, modifier = Modifier.weight(1f))
                Box(
                    Modifier.size(46.dp).clip(CircleShape).background(T.c.card).clickable(onClickLabel = "我的") { nav.select(Tab.Me) },
                    Alignment.Center,
                ) { Txt(account?.username.orEmpty().take(1).uppercase(), T.item) }
            }
        }
        val hero = played.items.firstOrNull() ?: added.items.firstOrNull()
        if (hero != null) item {
            Hero(hero, if (played.items.isEmpty()) "刚加进来" else "继续听") {
                app.player.play(played.items.toList().ifEmpty { added.items.toList() }, 0)
            }
        }
        item {
            review.items.firstOrNull()?.takeIf { it > 0 }?.let { ReviewCard(it, Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 16.dp), Arrangement.spacedBy(8.dp)) {
                Pill("随便听听", icon = R.drawable.ic_shuffle, bg = T.c.ink, fg = T.c.bg) {
                    app.act { app.player.play(app.api.songs(SongQuery(libraryIds = ids.orEmpty(), sort = "random"), limit = 100), random = true) }
                }
                labels.items.forEach { Pill("${it.name}  ${it.songCount}") { nav.open(Screen.LabelSongs(it.name)) } }
            }
        }
        item { Txt("最近添加", T.title, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) }
        item {
            Column(Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(T.c.card).padding(8.dp)) {
                added.items.forEachIndexed { i, song -> SongRow(song) { app.player.play(added.items.toList(), i) } }
                ListStatus(added, "曲库还是空的。到「我的 → 上传歌曲」加几首吧") { scope.launch { added.reload() } }
            }
        }
    }
}

@Composable
private fun Hero(song: Song, caption: String, onPlay: () -> Unit) {
    val app = LocalContext.current.app
    val stars by app.stars.collectAsStateWithLifecycle()
    val starred = stars[song.id] ?: song.starred
    Box(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth().aspectRatio(1.08f).clip(RoundedCornerShape(36.dp))
            .clickable(onClickLabel = "播放", onClick = onPlay),
    ) {
        Cover(song.cover, Modifier.fillMaxSize(), corner = 36.dp, size = 800)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color(0xD9000000))))
        Box(Modifier.align(Alignment.Center).size(76.dp).clip(CircleShape).background(Color(0x4DFFFFFF)), Alignment.Center) {
            Box(Modifier.size(58.dp).clip(CircleShape).background(T.c.spark), Alignment.Center) { Ico(R.drawable.ic_play, null, Color.White, 28.dp) }
        }
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Txt(caption, T.small, Color(0xCCFFFFFF))
                Txt(song.title, T.title, Color.White, lines = 1)
                Txt(song.artist, T.small, Color(0xCCFFFFFF), lines = 1)
            }
            Spacer(Modifier.width(12.dp))
            Pill(
                if (starred) "已收藏" else "收藏", icon = if (starred) R.drawable.ic_heart else R.drawable.ic_heart_outline,
                bg = Color(0x4DFFFFFF), fg = Color.White,
            ) { app.toggleStar(song) }
        }
    }
}
