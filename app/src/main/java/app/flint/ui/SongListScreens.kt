package app.flint.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.flint.R
import app.flint.app
import app.flint.data.Album
import app.flint.data.Artist
import app.flint.data.ApiError
import app.flint.data.JudgedSong
import app.flint.data.Library
import app.flint.data.Playlist
import app.flint.data.Song
import app.flint.data.SongQuery
import app.flint.data.SongStats
import app.flint.data.StatsKind
import app.flint.data.Verdict
import kotlinx.coroutines.launch
import java.time.OffsetDateTime
import java.time.ZoneId

/** 专辑、歌手、标签、歌单共用：顶上是说明和播放键，下面是歌曲。 */
@Composable
private fun SongListPage(
    title: String, subtitle: String, pager: Pager<Song>, empty: String, cover: String? = null,
    detail: (Song) -> String = { it.artist }, actions: @Composable RowScope.() -> Unit = {},
) {
    val app = LocalContext.current.app
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    LoadMore(list, pager)
    Column(Modifier.fillMaxSize()) {
        TopBar("", actions = actions)
        LazyColumn(state = list, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = BottomSpace)) {
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (cover != null) {
                        Cover(cover, Modifier.size(112.dp), corner = 24.dp, size = 400)
                        Spacer(Modifier.width(18.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Txt(title, T.huge.copy(fontSize = T.title.fontSize * 1.25f, lineHeight = T.title.lineHeight * 1.25f), lines = 3)
                        Spacer(Modifier.height(4.dp))
                        Txt(subtitle, T.small, T.c.sub, lines = 2)
                    }
                }
            }
            if (pager.items.isNotEmpty()) item {
                Row(Modifier.padding(horizontal = 8.dp, vertical = 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    RoundButton(R.drawable.ic_play, "全部播放", size = 54.dp, iconSize = 28.dp, bg = T.c.spark, tint = Color.White) { app.player.play(pager.items.toList()) }
                    RoundButton(R.drawable.ic_shuffle, "随机播放", size = 54.dp) { app.player.play(pager.items.toList(), shuffle = true) }
                }
            }
            // 同一首歌可以在歌单里出现多次，所以不能只用 id 当 key
            itemsIndexed(pager.items, key = { i, it -> "$i:${it.id}" }) { i, song ->
                SongRow(song, detail = detail(song)) { app.player.play(pager.items.toList(), i) }
            }
            item { ListStatus(pager, empty) { scope.launch { pager.reload() } } }
        }
    }
}

@Composable
fun AlbumScreen(album: Album) {
    val app = LocalContext.current.app
    val pager = rememberPager(album.id, pageSize = 500) { offset, limit -> app.api.songs(SongQuery(albumId = album.id, sort = "album"), offset, limit) }
    val facts = listOfNotNull(album.albumArtist.ifEmpty { null }, album.maxYear.takeIf { it > 0 }?.toString(), "${album.songCount} 首")
    SongListPage(album.name, facts.joinToString(" · "), pager, "这张专辑里没有歌了", "al-${album.id}", detail = {
        listOfNotNull(it.trackNumber.takeIf { n -> n > 0 }?.toString(), it.artist).joinToString(" · ")
    })
}

@Composable
fun ArtistScreen(artist: Artist) {
    val app = LocalContext.current.app
    val ids = libraryIds()
    val pager = rememberPager(artist.id, ids) { offset, limit ->
        if (ids == null) emptyList() else app.api.songs(SongQuery(artistId = artist.id, libraryIds = ids, sort = "album"), offset, limit)
    }
    SongListPage(artist.name, "", pager, "没有这位歌手的歌了", "ar-${artist.id}", detail = { it.album })
}

@Composable
fun PlaylistScreen(playlist: Playlist) {
    val app = LocalContext.current.app
    val pager = rememberPager(playlist.id, pageSize = Int.MAX_VALUE) { _, _ -> app.api.playlistSongs(playlist.id) }
    SongListPage(playlist.name, "${playlist.songCount} 首 · ${spokenDuration((playlist.duration * 1000).toLong())}", pager, "歌单还是空的", "pl-${playlist.id}")
}

@Composable
fun LabelScreen(name: String) {
    val app = LocalContext.current.app
    val nav = LocalNav.current
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val pager = rememberPager(name) { offset, limit -> app.api.labelSongs(name, offset, limit) }
    SongListPage(name, "标签", pager, "这个标签下没有歌了") {
        RoundButton(R.drawable.ic_edit, "改标签名") { renaming = true }
        Spacer(Modifier.width(8.dp))
        RoundButton(R.drawable.ic_trash, "删除标签") { deleting = true }
    }
    if (renaming) Prompt("改标签名", "新名字，和已有标签同名会合并", name, onDismiss = { renaming = false }) { newName ->
        app.act("已改名") {
            app.api.renameLabel(name, newName)
            app.libraryChanged()
            nav.back()
            nav.open(Screen.LabelSongs(newName))
        }
    }
    if (deleting) Confirm("删除标签「$name」？", "只删标签，歌曲不受影响。", "删除", { deleting = false }) {
        app.act("标签已删除") {
            app.api.deleteLabel(name)
            app.libraryChanged()
            nav.back()
        }
    }
}

/** 哪些歌我能删：管理员都能，其他人只能删自己个人库里的。 */
@Composable
fun canDelete(): (Song) -> Boolean {
    val app = LocalContext.current.app
    val account by app.session.account.collectAsStateWithLifecycle()
    var libraries by remember { mutableStateOf<List<Library>>(emptyList()) }
    LaunchedEffect(Unit) {
        try {
            libraries = app.api.libraries()
        } catch (_: ApiError) {
            // 取不到就当作不能删，服务端也会再查一次权限
        }
    }
    val mine = libraries.filter { it.mine }.map { it.id }.toSet()
    return { account?.isAdmin == true || it.libraryId in mine }
}

/** 分析得出的一类歌。 */
@Composable
fun StatsSongsScreen(kind: StatsKind, from: Long) {
    val app = LocalContext.current.app
    val pager = rememberPager(kind, from) { offset, limit -> app.api.songStats(kind, from, offset, limit) }
    PickList(kind.title, kind.hint, "这段时间没有这样的歌", pager, { it.song }) { explain(kind, it) }
}

/** 用户标过的歌，刚标的在前。 */
@Composable
fun JudgedScreen(verdict: Verdict) {
    val app = LocalContext.current.app
    val pager = rememberPager("judged", verdict, pageSize = Int.MAX_VALUE) { _, _ -> app.api.verdicts().filter { it.kind == verdict } }
    PickList(verdict.title, "${verdict.hint}。点「···」可以改标记。", "还没有标过这样的歌", pager, { it.song }) {
        if (it.isResting()) "歇到 ${restDate(it)} · ${it.song.artist}" else it.song.artist
    }
}

private fun restDate(judged: JudgedSong): String =
    OffsetDateTime.parse(judged.restUntil).atZoneSameInstant(ZoneId.systemDefault()).let { "${it.monthValue}月${it.dayOfMonth}日" }

/** 可以勾选后一起移到回收站的歌曲列表。 */
@Composable
private fun <V> PickList(title: String, hint: String, empty: String, pager: Pager<V>, songOf: (V) -> Song, detail: (V) -> String) {
    val app = LocalContext.current.app
    val scope = rememberCoroutineScope()
    val deletable = canDelete()
    var picked by remember { mutableStateOf<Set<String>?>(null) }
    var confirming by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    LoadMore(list, pager)
    val songs = pager.items.map(songOf)

    Column(Modifier.fillMaxSize()) {
        TopBar(if (picked == null) title else "已选 ${picked?.size} 首") {
            val chosen = picked
            if (chosen == null) {
                if (songs.any(deletable)) Pill("选择") { picked = emptySet() }
            } else {
                RoundButton(R.drawable.ic_close, "取消选择") { picked = null }
                Spacer(Modifier.width(8.dp))
                Pill("移到回收站", icon = R.drawable.ic_trash, bg = if (chosen.isEmpty()) T.c.line else T.c.ink, fg = T.c.bg) { if (chosen.isNotEmpty()) confirming = true }
            }
        }
        LazyColumn(state = list, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = BottomSpace)) {
            item { Txt(hint, T.small, T.c.sub, Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) }
            itemsIndexed(pager.items, key = { _, it -> songOf(it).id }) { i, entry ->
                val song = songOf(entry)
                val chosen = picked
                val selectable = chosen != null && deletable(song)
                SongRow(song, detail = detail(entry), checked = if (selectable) song.id in chosen.orEmpty() else null) {
                    if (selectable) picked = chosen.orEmpty().let { if (song.id in it) it - song.id else it + song.id } else app.player.play(songs, i)
                }
            }
            item { ListStatus(pager, empty) { scope.launch { pager.reload() } } }
        }
    }
    val chosen = songs.filter { it.id in picked.orEmpty() }
    if (confirming) Confirm("把 ${chosen.size} 首歌移到回收站？", "可以在「我的 → 回收站」里恢复。", "移到回收站", { confirming = false }) {
        app.trash(chosen)
        picked = null
    }
}

private fun explain(kind: StatsKind, stats: SongStats): String {
    val fact = when (kind) {
        StatsKind.Repeated -> "完整听了 ${stats.completions} 遍"
        StatsKind.NeverFinished -> "放过 ${stats.plays} 次，平均听 ${clock(stats.playedMs / stats.plays.coerceAtLeast(1))}"
        StatsKind.Skipped -> "${stats.plays} 次里跳过 ${stats.skips} 次"
    }
    return "$fact · ${stats.song.artist}"
}
