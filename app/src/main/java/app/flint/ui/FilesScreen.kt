package app.flint.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.flint.R
import app.flint.app
import app.flint.data.FileEntry
import app.flint.data.Library
import kotlinx.coroutines.launch

/** 剪切后还没粘贴的文件。只能粘贴到同一个音乐库。 */
data class Cut(val libraryId: Int, val paths: List<String>)

val Library.title get() = if (mine) "我的库" else name

/** 曲库里的「文件夹」：每个音乐库一项。 */
@Composable
fun FolderSection(ids: List<Int>?, search: String) {
    val app = LocalContext.current.app
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val pager = rememberPager("folders", ids) { offset, _ ->
        if (offset > 0 || ids == null) emptyList() else app.api.libraries().filter { ids.isEmpty() || it.id in ids }
    }
    LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = BottomSpace)) {
        items(pager.items.filter { it.title.contains(search.trim(), ignoreCase = true) }, key = { it.id }) {
            EntryRow(it.title, if (it.personal) "只有你能看到" else "公共库", { nav.open(Screen.Files(it.id, it.title)) }) { LeadIcon(R.drawable.ic_folder) }
        }
        item { ListStatus(pager, "这里还没有音乐库") { scope.launch { pager.reload() } } }
    }
}

/** 一个文件夹里的内容，按硬盘上的样子显示。 */
@Composable
fun FilesScreen(screen: Screen.Files) {
    val app = LocalContext.current.app
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    var canManage by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<Set<String>?>(null) }
    var creating by remember { mutableStateOf(false) }
    val pager = rememberPager("files", screen, pageSize = Int.MAX_VALUE) { _, _ ->
        app.api.files(screen.libraryId, screen.path).also { canManage = it.canManage }.entries
    }
    // 移走或改名后，选中的可能已经不在了
    LaunchedEffect(pager.items.toList()) { picked = picked?.intersect(pager.items.map { it.path }.toSet()) }
    val chosen = pager.items.filter { it.path in picked.orEmpty() }
    BackHandler(picked != null) { picked = null }

    Column(Modifier.fillMaxSize()) {
        TopBar(if (picked == null) screen.path.substringAfterLast('/').ifEmpty { screen.libraryName } else "已选 ${chosen.size} 项") {
            if (picked == null) {
                if (canManage) RoundButton(R.drawable.ic_add, "新建文件夹") { creating = true }
            } else {
                RoundButton(R.drawable.ic_close, "取消选择") { picked = null }
                Spacer(Modifier.width(8.dp))
                if (chosen.isNotEmpty() && chosen.all { it.canEdit }) {
                    Pill("剪切", icon = R.drawable.ic_cut) {
                        nav.cut = Cut(screen.libraryId, chosen.map { it.path })
                        picked = null
                    }
                }
                if (chosen.isNotEmpty() && chosen.all { it.canDelete }) {
                    Spacer(Modifier.width(8.dp))
                    RoundButton(R.drawable.ic_trash, "删除选中的") { nav.sheet = Sheet.DeleteFiles(screen.libraryId, chosen) }
                }
            }
        }
        Crumbs(screen)
        nav.cut?.let { PasteBar(it, screen) }
        LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = BottomSpace)) {
            items(pager.items, key = { it.path }) { entry ->
                val cut = nav.cut?.let { it.libraryId == screen.libraryId && entry.path in it.paths } == true
                FileRow(
                    entry, checked = picked?.let { entry.path in it }, faded = cut,
                    onMore = { nav.sheet = Sheet.FileMenu(screen.libraryId, entry) },
                    onLongClick = { picked = picked.orEmpty() + entry.path },
                ) {
                    val selection = picked
                    when {
                        selection != null -> picked = if (entry.path in selection) selection - entry.path else selection + entry.path
                        entry.isFolder -> nav.open(screen.copy(path = entry.path))
                        entry.song != null -> {
                            val songs = pager.items.mapNotNull { it.song }
                            app.player.play(songs, songs.indexOf(entry.song))
                        }
                    }
                }
            }
            item { ListStatus(pager, "文件夹是空的") { scope.launch { pager.reload() } } }
        }
    }
    if (creating) Prompt("新建文件夹", "名字", action = "新建", onDismiss = { creating = false }) { name ->
        app.act("已新建「$name」") {
            app.api.createFolder(screen.libraryId, screen.path, name)
            pager.reload()
        }
    }
}

/** 当前位置，点哪一级就回到哪一级。 */
@Composable
private fun Crumbs(screen: Screen.Files) {
    val nav = LocalNav.current
    val parts = screen.path.split('/').filter { it.isNotEmpty() }
    val scroll = rememberScrollState()
    LaunchedEffect(scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
    Row(Modifier.fillMaxWidth().horizontalScroll(scroll).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        for (depth in 0..parts.size) {
            val last = depth == parts.size
            if (depth > 0) Txt("/", T.small, T.c.sub)
            Txt(
                if (depth == 0) screen.libraryName else parts[depth - 1], T.small, if (last) T.c.ink else T.c.sub, lines = 1,
                modifier = Modifier.clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = !last) { nav.goTo(screen.copy(path = parts.take(depth).joinToString("/"))) }
                    .padding(horizontal = 6.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun PasteBar(cut: Cut, screen: Screen.Files) {
    val app = LocalContext.current.app
    val nav = LocalNav.current
    val problem = when {
        cut.libraryId != screen.libraryId -> "只能放到同一个音乐库里"
        cut.paths.any { screen.path == it || screen.path.startsWith("$it/") } -> "不能放进它自己里面"
        cut.paths.any { it.substringBeforeLast('/', "") == screen.path } -> "打开要放的文件夹"
        else -> null
    }
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(T.c.card).padding(start = 16.dp, top = 8.dp, end = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Txt("已剪切 ${cut.paths.size} 项", T.item, lines = 1)
            if (problem != null) Txt(problem, T.small, T.c.sub, lines = 1)
        }
        RoundButton(R.drawable.ic_close, "取消剪切", iconSize = 18.dp, tint = T.c.sub) { nav.cut = null }
        if (problem == null) {
            Spacer(Modifier.width(6.dp))
            Pill("粘贴到这里", bg = T.c.ink, fg = T.c.bg) {
                nav.cut = null
                app.act("已移动 ${cut.paths.size} 项") {
                    try {
                        app.api.moveFiles(cut.libraryId, cut.paths, screen.path)
                    } catch (e: Exception) {
                        nav.cut = cut // 没移成，还能换个地方再粘贴
                        throw e
                    }
                    app.libraryChanged()
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileRow(entry: FileEntry, checked: Boolean?, faded: Boolean, onMore: () -> Unit, onLongClick: () -> Unit, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).combinedClickable(onLongClick = onLongClick, onClick = onClick)
        .padding(horizontal = 8.dp, vertical = 7.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    val song = entry.song
    if (song != null) Cover(song.cover, Modifier.size(44.dp), corner = 12.dp)
    else LeadIcon(if (entry.isFolder) R.drawable.ic_folder else R.drawable.ic_file, tint = if (entry.isFolder) T.c.ink else T.c.sub, size = 44.dp)
    Spacer(Modifier.width(14.dp))
    Column(Modifier.weight(1f)) {
        Txt(entry.name, T.item, if (faded) T.c.sub else T.c.ink, lines = 2)
        val detail = when {
            entry.isFolder -> ""
            song != null -> "${song.title} · ${song.artist} · ${fileSize(entry.size)}"
            entry.kind == "song" -> "等服务器入库 · ${fileSize(entry.size)}"
            else -> fileSize(entry.size)
        }
        if (detail.isNotEmpty()) Txt(detail, T.small, T.c.sub, lines = 1)
    }
    if (checked != null) CheckDot(checked, Modifier.padding(10.dp))
    else if (entry.canEdit || entry.canDelete || song != null) {
        RoundButton(R.drawable.ic_more, "${entry.name} 的更多操作", bg = Color.Transparent, tint = T.c.sub, onClick = onMore)
    }
}

/** 单个文件的操作。 */
@Composable
fun FileMenu(sheet: Sheet.FileMenu) {
    val app = LocalContext.current.app
    val nav = LocalNav.current
    val entry = sheet.entry
    var renaming by remember { mutableStateOf(false) }
    Txt(entry.name, T.title, modifier = Modifier.padding(horizontal = 8.dp).padding(bottom = 8.dp), lines = 2)
    if (entry.canEdit) {
        MenuItem(R.drawable.ic_cut, "剪切", "再打开要放的文件夹，点粘贴") {
            nav.cut = Cut(sheet.libraryId, listOf(entry.path))
            nav.sheet = null
        }
        MenuItem(R.drawable.ic_edit, "改名") { renaming = true }
    }
    entry.song?.let { MenuItem(R.drawable.ic_more, "歌曲操作", "收藏、标签、歌单、改歌曲信息") { nav.sheet = Sheet.SongMenu(it) } }
    if (entry.canDelete) MenuItem(R.drawable.ic_trash, "移到回收站") { nav.sheet = Sheet.DeleteFiles(sheet.libraryId, listOf(entry)) }

    // 扩展名由服务器保留，不让改
    val dot = entry.name.lastIndexOf('.')
    val stem = if (entry.isFolder || dot <= 0) entry.name else entry.name.substring(0, dot)
    if (renaming) Prompt("改名", if (stem == entry.name) "新名字" else "新名字（${entry.name.substring(dot)}）", stem, onDismiss = { renaming = false }) { name ->
        nav.sheet = null
        app.act("已改名") {
            app.api.renameFile(sheet.libraryId, entry.path, name)
            app.libraryChanged()
        }
    }
}

@Composable
fun DeleteFiles(sheet: Sheet.DeleteFiles) {
    val app = LocalContext.current.app
    val nav = LocalNav.current
    val entries = sheet.entries
    val what = entries.singleOrNull()?.let { "「${it.name}」" } ?: " ${entries.size} 项"
    Txt("把${what}移到回收站？", T.title, modifier = Modifier.padding(horizontal = 8.dp))
    Txt(
        (if (entries.any { it.isFolder }) "文件夹里的歌也会一起移走。" else "") + "歌曲可以在「我的 → 回收站」里恢复，封面等其他文件会跟着同一文件夹的歌回来。",
        T.small, T.c.sub, Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
    )
    BigButton("移到回收站") {
        nav.sheet = null
        app.act("已移到回收站") {
            val paths = entries.map { it.path }
            app.api.deleteFiles(sheet.libraryId, paths)
            app.player.removeFiles(sheet.libraryId, paths)
            app.libraryChanged()
        }
    }
}

private fun fileSize(bytes: Long) = when {
    bytes >= 1024 * 1024 -> "%.1f MB".format(bytes / 1024.0 / 1024)
    bytes >= 1024 -> "${bytes / 1024} KB"
    else -> "$bytes 字节"
}
