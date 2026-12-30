package app.flint.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.flint.R
import app.flint.app
import app.flint.data.Song
import coil.compose.AsyncImage
import coil.request.ImageRequest

@Composable
fun Txt(
    text: String, style: TextStyle = T.body, color: Color = T.c.ink, modifier: Modifier = Modifier,
    lines: Int = Int.MAX_VALUE, align: TextAlign? = null,
) = Text(text, modifier, color, style = style, maxLines = lines, overflow = TextOverflow.Ellipsis, textAlign = align)

@Composable
fun Ico(@DrawableRes id: Int, label: String?, tint: Color = T.c.ink, size: Dp = 24.dp, modifier: Modifier = Modifier) =
    Icon(painterResource(id), label, modifier.size(size), tint)

/** 圆形图标按钮，点击区域不小于 44dp。 */
@Composable
fun RoundButton(
    @DrawableRes icon: Int, label: String, modifier: Modifier = Modifier, size: Dp = 44.dp, iconSize: Dp = 22.dp,
    bg: Color = T.c.card, tint: Color = T.c.ink, onClick: () -> Unit,
) = Box(
    modifier.size(size).clip(CircleShape).background(bg).clickable(role = Role.Button, onClick = onClick),
    contentAlignment = Alignment.Center,
) { Ico(icon, label, tint, iconSize) }

@Composable
fun Pill(
    text: String, modifier: Modifier = Modifier, @DrawableRes icon: Int? = null, selected: Boolean = false,
    bg: Color = if (selected) T.c.ink else T.c.card, fg: Color = if (selected) T.c.bg else T.c.ink, onClick: () -> Unit,
) = Row(
    modifier.height(40.dp).clip(CircleShape).background(bg).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
) {
    icon?.let {
        Ico(it, null, fg, 18.dp)
        Spacer(Modifier.width(6.dp))
    }
    Txt(text, T.small.copy(fontWeight = FontWeight.SemiBold), fg, lines = 1)
}

@Composable
fun BigButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, busy: Boolean = false, onClick: () -> Unit) = Box(
    modifier.fillMaxWidth().height(54.dp).clip(CircleShape)
        .background(if (enabled) T.c.ink else T.c.line)
        .clickable(enabled = enabled && !busy, role = Role.Button, onClick = onClick),
    contentAlignment = Alignment.Center,
) {
    if (busy) CircularProgressIndicator(Modifier.size(22.dp), T.c.bg, 2.dp)
    else Txt(text, T.item, if (enabled) T.c.bg else T.c.sub)
}

/** 封面。id 带前缀：al- 专辑、mf- 歌曲、ar- 歌手、pl- 歌单。没有封面时露出底色。 */
@Composable
fun Cover(id: String, modifier: Modifier, corner: Dp = 14.dp, size: Int = 200, description: String? = null) {
    val context = LocalContext.current
    val url = remember(id, size) { context.app.api.coverUrl(id, size) }
    val request = remember(url) {
        // 网址里带登录凭证，重新登录后会变，所以缓存按封面 id 存
        ImageRequest.Builder(context).data(url).memoryCacheKey("$id@$size").diskCacheKey("$id@$size").build()
    }
    AsyncImage(request, description, modifier.clip(RoundedCornerShape(corner)).background(T.c.line), contentScale = ContentScale.Crop)
}

val Song.cover get() = "mf-$id"

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SongRow(
    song: Song, modifier: Modifier = Modifier, detail: String = song.artist, checked: Boolean? = null,
    onLongClick: (() -> Unit)? = null, onClick: () -> Unit,
) {
    val app = LocalContext.current.app
    val nav = LocalNav.current
    val player by app.player.state.collectAsStateWithLifecycle()
    val current = player.song?.id == song.id
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick ?: { nav.sheet = Sheet.SongMenu(song) })
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(song.cover, Modifier.size(52.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (current) {
                    Bars(player.playing)
                    Spacer(Modifier.width(6.dp))
                }
                Txt(song.title, T.item, if (current) T.c.sparkText else T.c.ink, lines = 1)
            }
            Spacer(Modifier.height(2.dp))
            Txt(detail, T.small, T.c.sub, lines = 1)
        }
        if (checked == null) {
            RoundButton(R.drawable.ic_more, "${song.title} 的更多操作", bg = Color.Transparent, tint = T.c.sub) { nav.sheet = Sheet.SongMenu(song) }
        } else {
            CheckDot(checked, Modifier.padding(10.dp))
        }
    }
}

@Composable
fun CheckDot(checked: Boolean, modifier: Modifier = Modifier) = Box(
    modifier.size(24.dp).clip(CircleShape).background(if (checked) T.c.spark else T.c.line),
    contentAlignment = Alignment.Center,
) { if (checked) Ico(R.drawable.ic_check, "已选", Color.White, 16.dp) }

/** 正在播放的跳动小条。 */
@Composable
fun Bars(playing: Boolean, color: Color = T.c.spark) {
    val transition = rememberInfiniteTransition(label = "bars")
    Row(Modifier.height(12.dp), Arrangement.spacedBy(2.dp), Alignment.Bottom) {
        listOf(420, 300, 510).forEach { ms ->
            val scale by transition.animateFloat(0.3f, 1f, infiniteRepeatable(tween(ms, easing = LinearEasing), RepeatMode.Reverse), label = "bar")
            Box(
                Modifier.width(3.dp).fillMaxHeight()
                    .graphicsLayer {
                        scaleY = if (playing) scale else 0.4f
                        transformOrigin = TransformOrigin(0.5f, 1f)
                    }
                    .background(color, CircleShape),
            )
        }
    }
}

@Composable
fun TopBar(title: String, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}) {
    val nav = LocalNav.current
    Row(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundButton(R.drawable.ic_back, "返回", onClick = nav::back)
        Spacer(Modifier.width(12.dp))
        Txt(title, T.title, modifier = Modifier.weight(1f), lines = 1)
        actions()
    }
}

/** 列表空着时，说清楚是在加载、出错了，还是真的没有。 */
@Composable
fun ListStatus(pager: Pager<*>, empty: String, retry: () -> Unit) {
    val error = pager.error
    when {
        error != null -> Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Txt(error, color = T.c.sub, align = TextAlign.Center)
            Spacer(Modifier.height(14.dp))
            Pill("重试", onClick = retry)
        }
        pager.loading -> Box(Modifier.fillMaxWidth().padding(28.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(26.dp), T.c.spark, 2.dp) }
        pager.items.isEmpty() -> Txt(empty, color = T.c.sub, modifier = Modifier.fillMaxWidth().padding(40.dp), align = TextAlign.Center)
    }
}

@Composable
fun Field(
    label: String, value: String, modifier: Modifier = Modifier, keyboard: androidx.compose.foundation.text.KeyboardOptions = androidx.compose.foundation.text.KeyboardOptions.Default,
    secret: Boolean = false, onChange: (String) -> Unit,
) = OutlinedTextField(
    value, onChange, modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true, keyboardOptions = keyboard,
    visualTransformation = if (secret) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
    shape = RoundedCornerShape(18.dp),
    colors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = T.c.card, unfocusedContainerColor = T.c.card,
        focusedBorderColor = T.c.ink, unfocusedBorderColor = T.c.line, focusedLabelColor = T.c.ink, cursorColor = T.c.spark,
    ),
)

@Composable
fun Confirm(title: String, text: String, action: String, onDismiss: () -> Unit, onConfirm: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Txt(title, T.title) },
    text = { Txt(text, color = T.c.sub) },
    confirmButton = { TextButton({ onDismiss(); onConfirm() }) { Txt(action, T.item, T.c.sparkText) } },
    dismissButton = { TextButton(onDismiss) { Txt("取消", T.item, T.c.sub) } },
    containerColor = T.c.card,
)

@Composable
fun Prompt(title: String, label: String, initial: String = "", action: String = "确定", onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Txt(title, T.title) },
        text = { Field(label, text) { text = it } },
        confirmButton = {
            TextButton({ onDismiss(); onConfirm(text.trim()) }, enabled = text.isNotBlank()) {
                Txt(action, T.item, if (text.isBlank()) T.c.sub else T.c.sparkText)
            }
        },
        dismissButton = { TextButton(onDismiss) { Txt("取消", T.item, T.c.sub) } },
        containerColor = T.c.card,
    )
}

fun clock(ms: Long): String {
    val s = ms.coerceAtLeast(0) / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

/** 给人看的时长：3 小时 20 分。 */
fun spokenDuration(ms: Long): String {
    val minutes = ms / 60_000
    return when {
        minutes >= 60 -> "${minutes / 60} 小时" + if (minutes % 60 > 0) " ${minutes % 60} 分" else ""
        minutes > 0 -> "$minutes 分钟"
        ms > 0 -> "不到 1 分钟"
        else -> "0 分钟"
    }
}
