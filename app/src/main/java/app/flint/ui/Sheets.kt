package app.flint.ui

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.flint.R
import app.flint.app
import app.flint.data.Access
import app.flint.data.Album
import app.flint.data.ApiError
import app.flint.data.Artist
import app.flint.data.Library
import app.flint.data.Song
import app.flint.data.SongEdit
import kotlinx.coroutines.launch

@Composable
fun Sheets() {
    val nav = LocalNav.current
    val sheet = nav.sheet ?: return
    ModalBottomSheet(
        onDismissRequest = { nav.sheet = null },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        containerColor = T.c.bg,
    ) {
        // 弹层有自己的窗口，不关掉的话系统会在它的导航栏后面垫一块白
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { if (Build.VERSION.SDK_INT >= 29) window?.isNavigationBarContrastEnforced = false }
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).navigationBarsPadding().imePadding().padding(bottom = 12.dp)) {
            when (sheet) {
                is Sheet.SongMenu -> SongMenu(sheet.song)
                is Sheet.Labels -> LabelPicker(sheet.songs)
                is Sheet.Playlists -> PlaylistPicker(sheet.songs)
                is Sheet.Edit -> EditSong(sheet.song)
                is Sheet.Judge -> JudgeSong(sheet.song)
                is Sheet.FileMenu -> FileMenu(sheet)
                is Sheet.DeleteFiles -> DeleteFiles(sheet)
                Sheet.Queue -> QueueList()
            }
        }
    }
}

@Composable
fun MenuItem(icon: Int, text: String, detail: String = "", onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 13.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Ico(icon, null, size = 22.dp)
    Spacer(Modifier.width(16.dp))
    Column {
        Txt(text, T.item)
        if (detail.isNotEmpty()) Txt(detail, T.small, T.c.sub)
    }
}

@Composable
private fun SongMenu(song: Song) {
    val app = LocalContext.current.app
    val nav = LocalNav.current
    val stars by app.stars.collectAsStateWithLifecycle()
    val starred = stars[song.id] ?: song.starred
    val verdicts by app.verdicts.collectAsStateWithLifecycle()
    var access by remember(song.id) { mutableStateOf<Access?>(null) }
    var library by remember(song.id) { mutableStateOf<Library?>(null) }
    var deleting by remember { mutableStateOf(false) }
    LaunchedEffect(song.id) {
        access = try {
            app.api.access(song.id)
        } catch (_: ApiError) {
            Access()
        }
        // 歌曲信息可能是从队列来的旧信息，但音乐库不会变
        library = try {
            app.api.libraries().firstOrNull { it.id == song.libraryId }
        } catch (_: ApiError) {
            null
        }
    }

    Column(Modifier.verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(song.cover, Modifier.size(60.dp), corner = 16.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Txt(song.title, T.title, lines = 1)
                Txt(listOf(song.artist, song.album).filter { it.isNotEmpty() }.joinToString(" · "), T.small, T.c.sub, lines = 1)
            }
        }
        MenuItem(if (starred) R.drawable.ic_heart else R.drawable.ic_heart_outline, if (starred) "取消收藏" else "收藏") {
            app.toggleStar(song)
            nav.sheet = null
        }
        MenuItem(R.drawable.ic_play_next, "下一首播放") {
            app.player.playNext(listOf(song))
            app.messages.tryEmit("已加到下一首")
            nav.sheet = null
        }
        MenuItem(R.drawable.ic_label, "标签") { nav.sheet = Sheet.Labels(listOf(song)) }
        MenuItem(R.drawable.ic_playlist, "加到歌单") { nav.sheet = Sheet.Playlists(listOf(song)) }
        MenuItem(R.drawable.ic_close, "不喜欢或听烦了", verdicts[song.id]?.kind?.let { "已标为${it.title}" }.orEmpty()) { nav.sheet = Sheet.Judge(song) }
        if (song.albumId.isNotEmpty()) MenuItem(R.drawable.ic_queue, "看专辑", song.album) {
            nav.open(Screen.AlbumSongs(Album(song.albumId, song.album, song.albumArtist, song.year)))
        }
        if (song.artistId.isNotEmpty()) MenuItem(R.drawable.ic_person, "看歌手", song.artist) { nav.open(Screen.ArtistSongs(Artist(song.artistId, song.artist))) }
        library?.let { lib ->
            val folder = song.path.substringBeforeLast('/', "")
            MenuItem(R.drawable.ic_folder, "看所在文件夹", folder) { nav.open(Screen.Files(lib.id, lib.title, folder)) }
        }
        if (access?.canEdit == true) MenuItem(R.drawable.ic_edit, "改歌曲信息", "别人的收藏和歌单不受影响") { nav.sheet = Sheet.Edit(song) }
        if (access?.canDelete == true) MenuItem(R.drawable.ic_trash, "移到回收站") { deleting = true }
    }
    if (deleting) Confirm("把「${song.title}」移到回收站？", "可以在「我的 → 回收站」里恢复。", "移到回收站", { deleting = false }) {
        app.trash(listOf(song))
        nav.sheet = null
    }
}

/** 点一下加上，再点一下去掉。 */
@Composable
private fun LabelPicker(songs: List<Song>) {
    val app = LocalContext.current.app
    val ids = songs.map { it.id }
    var all by remember { mutableStateOf<List<String>?>(null) }
    var mine by remember { mutableStateOf<Set<String>>(emptySet()) }
    var error by remember { mutableStateOf<String?>(null) }
    var typed by remember { mutableStateOf("") }
    LaunchedEffect(ids) {
        try {
            mine = app.api.songLabels(ids.first()).toSet()
            all = app.api.labels().map { it.name }
        } catch (e: ApiError) {
            error = e.message
        }
    }

    fun toggle(name: String) {
        val adding = name !in mine
        app.act {
            app.api.changeLabel(name, add = if (adding) ids else emptyList(), remove = if (adding) emptyList() else ids)
            mine = if (adding) mine + name else mine - name
            if (name !in all.orEmpty()) all = all.orEmpty() + name
            app.libraryChanged()
        }
    }

    Txt("标签", T.title, modifier = Modifier.padding(horizontal = 8.dp))
    Txt(error ?: "只有你自己能看到。可以在曲库里按标签听歌。", T.small, T.c.sub, Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
    FlowRow(Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
        all.orEmpty().forEach { name -> Pill(name, selected = name in mine, icon = if (name in mine) R.drawable.ic_check else null) { toggle(name) } }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Field("新标签", typed, Modifier.weight(1f)) { typed = it }
        Spacer(Modifier.width(10.dp))
        RoundButton(R.drawable.ic_add, "添加标签", size = 54.dp, bg = T.c.ink, tint = T.c.bg) {
            val name = typed.trim()
            if (name.isNotEmpty() && name !in mine) toggle(name)
            typed = ""
        }
    }
}

@Composable
private fun PlaylistPicker(songs: List<Song>) {
    val app = LocalContext.current.app
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    var creating by remember { mutableStateOf(false) }
    val account by app.session.account.collectAsStateWithLifecycle()
    val pager = rememberPager("own playlists") { offset, _ ->
        if (offset > 0) emptyList() else app.api.playlists().filter { !it.smart && it.ownerId == account?.userId }
    }

    fun add(playlistId: String, name: String) {
        app.act("已加到「$name」") {
            app.api.addToPlaylist(playlistId, songs.map { it.id })
            app.libraryChanged()
        }
        nav.sheet = null
    }

    Txt("加到歌单", T.title, modifier = Modifier.padding(horizontal = 8.dp))
    LazyColumn {
        item { EntryRow("新建歌单", "", { creating = true }) { LeadIcon(R.drawable.ic_add) } }
        items(pager.items, key = { it.id }) { EntryRow(it.name, "${it.songCount} 首", { add(it.id, it.name) }) { Cover("pl-${it.id}", Modifier.size(52.dp)) } }
        if (pager.error != null || pager.loading) item { ListStatus(pager, "") { scope.launch { pager.reload() } } }
    }
    if (creating) Prompt("新建歌单", "歌单名", action = "新建并加入", onDismiss = { creating = false }) { name ->
        app.act { add(app.api.createPlaylist(name), name) }
    }
}

@Composable
private fun EditSong(song: Song) {
    val app = LocalContext.current.app
    val nav = LocalNav.current
    var title by remember { mutableStateOf(song.title) }
    var artist by remember { mutableStateOf(song.artist) }
    var album by remember { mutableStateOf(song.album) }
    var albumArtist by remember { mutableStateOf(song.albumArtist) }
    var genre by remember { mutableStateOf(song.genre) }
    var year by remember { mutableStateOf(song.year.takeIf { it > 0 }?.toString().orEmpty()) }
    val stem = song.fileName.substringBeforeLast('.')
    var fileName by remember { mutableStateOf(stem) }
    var busy by remember { mutableStateOf(false) }

    // 只提交改过的字段，没动的不去碰文件
    val edit = SongEdit(
        title = title.trim().takeIf { it != song.title },
        artist = artist.trim().takeIf { it != song.artist },
        album = album.trim().takeIf { it != song.album },
        albumArtist = albumArtist.trim().takeIf { it != song.albumArtist },
        genre = genre.trim().takeIf { it != song.genre },
        year = (year.toIntOrNull() ?: 0).takeIf { it != song.year },
        fileName = fileName.trim().takeIf { it != stem },
    )
    val number = KeyboardOptions(keyboardType = KeyboardType.Number)
    Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        Txt("改歌曲信息", T.title, modifier = Modifier.padding(horizontal = 8.dp))
        Txt("会直接写进服务器上的文件。大家的收藏、歌单和播放次数都保留。", T.small, T.c.sub, Modifier.padding(horizontal = 8.dp))
        Field("歌名", title) { title = it }
        Field("歌手", artist) { artist = it }
        Field("专辑", album) { album = it }
        Field("专辑歌手", albumArtist) { albumArtist = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field("流派", genre, Modifier.weight(1f)) { genre = it }
            Field("年份", year, Modifier.weight(1f), number) { text -> year = text.filter(Char::isDigit).take(4) }
        }
        Field("文件名（.${song.suffix}）", fileName) { fileName = it }
        Spacer(Modifier.height(4.dp))
        BigButton("保存", enabled = edit != SongEdit() && title.isNotBlank() && fileName.isNotBlank(), busy = busy) {
            busy = true
            app.act("已保存") {
                try {
                    app.player.update(app.api.edit(song.id, edit))
                    app.libraryChanged()
                    nav.sheet = null
                } finally {
                    busy = false
                }
            }
        }
    }
}

@Composable
private fun QueueList() {
    val app = LocalContext.current.app
    val state by app.player.state.collectAsStateWithLifecycle()
    val list = rememberLazyListState(state.index.coerceAtLeast(0))
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Txt("播放队列 · ${state.queue.size} 首", T.title, modifier = Modifier.weight(1f))
    }
    LazyColumn(state = list, modifier = Modifier.padding(top = 8.dp)) {
        itemsIndexed(state.queue, key = { i, it -> "$i:${it.id}" }) { i, song ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).clickable { app.player.jumpTo(i) }.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Cover(song.cover, Modifier.size(44.dp), corner = 12.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Txt(song.title, T.item, if (i == state.index) T.c.sparkText else T.c.ink, lines = 1)
                        Txt(song.artist, T.small, T.c.sub, lines = 1)
                    }
                    if (i == state.index) Bars(state.playing)
                }
                RoundButton(R.drawable.ic_close, "从队列移除 ${song.title}", bg = Color.Transparent, tint = T.c.sub, iconSize = 18.dp) { app.player.removeAt(i) }
            }
        }
    }
}
