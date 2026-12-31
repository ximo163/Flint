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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.flint.R
import app.flint.app
import app.flint.data.Album
import app.flint.data.SongQuery
import app.flint.data.Source
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class Section(val title: String) { Songs("歌曲"), Albums("专辑"), Artists("歌手"), Folders("文件夹"), Labels("标签"), Starred("收藏"), Playlists("歌单") }

@Composable
fun LibraryScreen() {
    val app = LocalContext.current.app
    var section by rememberSaveable { mutableStateOf(Section.Songs) }
    var typed by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(typed) {
        // 停下打字再搜
        if (typed != search) delay(300)
        search = typed
    }
    val source by app.settings.source.collectAsStateWithLifecycle()
    val ids = libraryIds()

    Column(Modifier.fillMaxSize()) {
        Txt("曲库", T.huge, modifier = Modifier.padding(start = 20.dp, top = 18.dp, bottom = 12.dp))
        Row(
            Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(52.dp).clip(CircleShape).background(T.c.card).padding(start = 18.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Ico(R.drawable.ic_search, null, T.c.sub, 20.dp)
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) {
                if (typed.isEmpty()) Txt("搜索${section.title}", color = T.c.sub)
                BasicTextField(
                    typed, { typed = it }, Modifier.fillMaxWidth().semantics { contentDescription = "搜索" }, singleLine = true,
                    textStyle = T.body.copy(color = T.c.ink), cursorBrush = SolidColor(T.c.spark),
                )
            }
            if (typed.isNotEmpty()) RoundButton(R.drawable.ic_close, "清空搜索", size = 40.dp, iconSize = 18.dp, tint = T.c.sub) { typed = "" }
            // 在全部、我的、公共之间切换
            Pill(source.title, bg = T.c.bg) { app.settings.setSource(Source.entries[(source.ordinal + 1) % Source.entries.size]) }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(8.dp)) {
            Section.entries.forEach { Pill(it.title, selected = it == section) { section = it } }
        }
        when (section) {
            Section.Songs -> SongSection(ids, search, starred = false)
            Section.Starred -> SongSection(ids, search, starred = true)
            Section.Albums -> AlbumSection(ids, search)
            Section.Artists -> ArtistSection(ids, search)
            Section.Folders -> FolderSection(ids, search)
            Section.Labels -> LabelSection(search)
            Section.Playlists -> PlaylistSection(search)
        }
    }
}

@Composable
private fun SongSection(ids: List<Int>?, search: String, starred: Boolean) {
    val app = LocalContext.current.app
    val scope = rememberCoroutineScope()
    val pager = rememberPager(ids, search, starred) { offset, limit ->
        if (ids == null) emptyList()
        else app.api.songs(
            SongQuery(search, ids, starred = starred, sort = if (starred) "starred_at" else "title", descending = starred), offset, limit,
        )
    }
    val list = rememberLazyListState()
    LoadMore(list, pager)
    LazyColumn(state = list, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = BottomSpace)) {
        itemsIndexed(pager.items, key = { _, it -> it.id }) { i, song -> SongRow(song) { app.player.play(pager.items.toList(), i) } }
        item {
            val empty = if (search.isNotBlank()) "没有找到「$search」" else if (starred) "还没有收藏的歌" else "这里还没有歌"
            ListStatus(pager, empty) { scope.launch { pager.reload() } }
        }
    }
}

@Composable
private fun AlbumSection(ids: List<Int>?, search: String) {
    val app = LocalContext.current.app
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val pager = rememberPager(ids, search) { offset, limit ->
        if (ids == null) emptyList() else app.api.albums(search, ids, offset = offset, limit = limit)
    }
    val list = rememberLazyListState()
    LoadMore(list, pager)
    LazyColumn(state = list, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = BottomSpace), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        itemsIndexed(pager.items.chunked(2), key = { _, it -> it.first().id }) { _, pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                pair.forEach { AlbumCard(it, Modifier.weight(1f)) { nav.open(Screen.AlbumSongs(it)) } }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        item { ListStatus(pager, if (search.isNotBlank()) "没有找到「$search」" else "这里还没有专辑") { scope.launch { pager.reload() } } }
    }
}

@Composable
private fun AlbumCard(album: Album, modifier: Modifier, onClick: () -> Unit) = Column(modifier.clip(RoundedCornerShape(24.dp)).clickable(onClick = onClick)) {
    Cover("al-${album.id}", Modifier.fillMaxWidth().aspectRatio(1f), corner = 24.dp, size = 400)
    Column(Modifier.padding(horizontal = 6.dp, vertical = 8.dp)) {
        Txt(album.name, T.item, lines = 1)
        Txt(album.albumArtist, T.small, T.c.sub, lines = 1)
    }
}

/** 图、标题、说明，点进去。歌手、标签、歌单、分析共用。 */
@Composable
fun EntryRow(title: String, detail: String, onClick: () -> Unit, lead: @Composable () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    lead()
    Spacer(Modifier.width(14.dp))
    Column(Modifier.weight(1f)) {
        Txt(title, T.item, lines = 1)
        if (detail.isNotEmpty()) Txt(detail, T.small, T.c.sub, lines = 1)
    }
}

@Composable
fun LeadIcon(icon: Int, bg: Color = T.c.card, tint: Color = T.c.ink, size: Dp = 52.dp) =
    Box(Modifier.size(size).clip(RoundedCornerShape(16.dp)).background(bg), Alignment.Center) { Ico(icon, null, tint, 22.dp) }

@Composable
private fun ArtistSection(ids: List<Int>?, search: String) {
    val app = LocalContext.current.app
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val pager = rememberPager(ids, search) { offset, limit -> if (ids == null) emptyList() else app.api.artists(search, ids, offset, limit) }
    val list = rememberLazyListState()
    LoadMore(list, pager)
    LazyColumn(state = list, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = BottomSpace)) {
        itemsIndexed(pager.items, key = { _, it -> it.id }) { _, artist ->
            EntryRow(artist.name, "", { nav.open(Screen.ArtistSongs(artist)) }) { Cover("ar-${artist.id}", Modifier.size(52.dp), corner = 26.dp) }
        }
        item { ListStatus(pager, if (search.isNotBlank()) "没有找到「$search」" else "这里还没有歌手") { scope.launch { pager.reload() } } }
    }
}

@Composable
private fun LabelSection(search: String) {
    val app = LocalContext.current.app
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val pager = rememberPager("labels") { offset, _ -> if (offset == 0) app.api.labels() else emptyList() }
    LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = BottomSpace)) {
        itemsIndexed(pager.items.filter { it.name.contains(search.trim(), ignoreCase = true) }, key = { _, it -> it.name }) { _, label ->
            EntryRow(label.name, "${label.songCount} 首", { nav.open(Screen.LabelSongs(label.name)) }) { LeadIcon(R.drawable.ic_label, tint = T.c.spark) }
        }
        item { ListStatus(pager, "还没有标签。点歌曲右边的「···」就能加") { scope.launch { pager.reload() } } }
    }
}

@Composable
private fun PlaylistSection(search: String) {
    val app = LocalContext.current.app
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val pager = rememberPager("playlists") { offset, _ -> if (offset == 0) app.api.playlists() else emptyList() }
    LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = BottomSpace)) {
        itemsIndexed(pager.items.filter { it.name.contains(search.trim(), ignoreCase = true) }, key = { _, it -> it.id }) { _, playlist ->
            EntryRow(playlist.name, "${playlist.songCount} 首", { nav.open(Screen.PlaylistSongs(playlist)) }) { Cover("pl-${playlist.id}", Modifier.size(52.dp)) }
        }
        item { ListStatus(pager, "还没有歌单") { scope.launch { pager.reload() } } }
    }
}
