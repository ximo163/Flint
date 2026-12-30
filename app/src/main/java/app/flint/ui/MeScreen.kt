package app.flint.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.flint.BuildConfig
import app.flint.R
import app.flint.app
import app.flint.data.Source
import app.flint.data.Theme
import app.flint.data.TrashItem
import app.flint.upload.UploadState
import kotlinx.coroutines.launch

@Composable
fun MeScreen() {
    val app = LocalContext.current.app
    val nav = LocalNav.current
    val account by app.session.account.collectAsStateWithLifecycle()
    val theme by app.settings.theme.collectAsStateWithLifecycle()
    val source by app.settings.source.collectAsStateWithLifecycle()
    val bitRate by app.settings.bitRate.collectAsStateWithLifecycle()
    val cacheMb by app.settings.cacheMb.collectAsStateWithLifecycle()
    var leaving by remember { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = BottomSpace), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column(Modifier.padding(start = 4.dp, top = 18.dp, bottom = 4.dp)) {
                Txt(account?.username.orEmpty(), T.huge, lines = 1)
                Txt(account?.server.orEmpty() + if (account?.isAdmin == true) " · 管理员" else "", T.small, T.c.sub, lines = 1)
            }
        }
        item {
            Card {
                EntryRow("上传歌曲", "传到自己的库，或分享到公共库", { nav.open(Screen.Uploads) }) { LeadIcon(R.drawable.ic_upload, T.c.bg) }
                EntryRow("回收站", "恢复，或彻底删除", { nav.open(Screen.Trash) }) { LeadIcon(R.drawable.ic_trash, T.c.bg) }
            }
        }
        item {
            Card("显示哪些歌") {
                Choices(Source.entries, source, { it.title }, app.settings::setSource)
                Spacer(Modifier.height(8.dp))
                Txt("「全部」是公共库加自己的库，不包括别人的个人库。", T.small, T.c.sub)
            }
        }
        item {
            Card("音质") {
                Choices(listOf(0, 320, 192, 128), bitRate, { if (it == 0) "原始" else "$it kbps" }, app.settings::setBitRate)
                Spacer(Modifier.height(8.dp))
                Txt("选 kbps 会让服务器转码，省流量。下一首歌开始生效。", T.small, T.c.sub)
            }
        }
        item {
            Card("边听边存") {
                Choices(listOf(256, 1024, 4096, 16384), cacheMb, { if (it < 1024) "$it MB" else "${it / 1024} GB" }, app.settings::setCacheMb)
                Spacer(Modifier.height(8.dp))
                Txt("听过的歌再听不费流量，满了先删最久没听的。重启应用后生效。", T.small, T.c.sub)
            }
        }
        item { Card("外观") { Choices(Theme.entries, theme, { it.title }, app.settings::setTheme) } }
        item { BigButton("退出登录") { leaving = true } }
        item { Txt("Flint ${BuildConfig.VERSION_NAME}", T.small, T.c.sub, Modifier.padding(start = 4.dp)) }
    }
    if (leaving) Confirm("退出登录？", "没传完的歌会取消上传。", "退出", { leaving = false }) { app.logOut() }
}

@Composable
private fun <V> Choices(options: List<V>, current: V, title: (V) -> String, onPick: (V) -> Unit) =
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        options.forEach { Pill(title(it), selected = it == current, bg = if (it == current) T.c.ink else T.c.bg) { onPick(it) } }
    }

@Composable
fun UploadsScreen() {
    val app = LocalContext.current.app
    var personal by rememberSaveable { mutableStateOf(true) }
    val uploads by app.uploads.states.collectAsStateWithLifecycle(emptyList())
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> -> app.uploads.add(uris, personal) }

    Column(Modifier.fillMaxSize()) {
        TopBar("上传歌曲")
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = BottomSpace), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Card("传到哪里") {
                    Choices(listOf(true, false), personal, { if (it) "我的库" else "公共库" }) { personal = it }
                    Spacer(Modifier.height(10.dp))
                    Txt(
                        if (personal) "只有你自己能听到，随时可以改名和删除。" else "大家都能听到。你可以改名，但只有管理员能删除。",
                        T.small, T.c.sub,
                    )
                    Spacer(Modifier.height(16.dp))
                    BigButton("选择音乐文件") { pick.launch(arrayOf("audio/*", "application/ogg")) }
                }
            }
            if (uploads.any { it.done }) item {
                Row(Modifier.fillMaxWidth(), Arrangement.End) { Pill("清除已完成", onClick = app.uploads::clearFinished) }
            }
            items(uploads, key = { it.id }) { UploadRow(it) }
        }
    }
}

@Composable
private fun UploadRow(upload: UploadState) = Card {
    Txt(upload.name, T.item, lines = 1)
    Spacer(Modifier.height(4.dp))
    val target = if (upload.personal) "我的库" else "公共库"
    val status = when {
        upload.error != null -> upload.error
        upload.duplicate -> "${target}里已经有这首歌，没有重复保存"
        upload.done -> "已传到$target，服务器正在入库"
        upload.running -> "正在传到$target · ${(upload.progress * 100).toInt()}%"
        else -> "排队中，等网络或前面的歌"
    }
    Txt(status, T.small, if (upload.error != null) T.c.sparkText else T.c.sub)
    if (!upload.done) {
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(5.dp).background(T.c.line, CircleShape)) {
            Box(Modifier.fillMaxWidth(upload.progress.coerceIn(0f, 1f)).height(5.dp).background(T.c.spark, CircleShape))
        }
    }
}

@Composable
fun TrashScreen() {
    val app = LocalContext.current.app
    val scope = rememberCoroutineScope()
    var purging by remember { mutableStateOf<TrashItem?>(null) }
    var emptying by remember { mutableStateOf(false) }
    val pager = rememberPager("trash") { offset, _ -> if (offset == 0) app.api.trash() else emptyList() }

    Column(Modifier.fillMaxSize()) {
        TopBar("回收站") { if (pager.items.isNotEmpty()) Pill("清空") { emptying = true } }
        LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = BottomSpace)) {
            items(pager.items, key = { it.id }) { item ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Txt(item.song.title, T.item, lines = 1)
                        Txt("${item.song.artist} · ${item.originalPath}", T.small, T.c.sub, lines = 1)
                    }
                    Spacer(Modifier.width(8.dp))
                    RoundButton(R.drawable.ic_restore, "恢复 ${item.song.title}") {
                        app.act("已恢复") {
                            app.api.restore(item.id)
                            app.libraryChanged()
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    RoundButton(R.drawable.ic_close, "彻底删除 ${item.song.title}", tint = T.c.sub) { purging = item }
                }
            }
            item { ListStatus(pager, "回收站是空的") { scope.launch { pager.reload() } } }
        }
    }
    purging?.let { item ->
        Confirm("彻底删除「${item.song.title}」？", "文件会从服务器上永久删掉，收藏和播放记录也会消失，无法恢复。", "彻底删除", { purging = null }) {
            app.act("已彻底删除") {
                app.api.purge(item.id)
                app.libraryChanged()
            }
        }
    }
    if (emptying) Confirm("清空回收站？", "里面的 ${pager.items.size} 首歌会从服务器上永久删掉，无法恢复。", "清空", { emptying = false }) {
        app.act("回收站已清空") {
            app.api.purge()
            app.libraryChanged()
        }
    }
}
