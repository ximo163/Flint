package app.flint.ui

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.palette.graphics.Palette
import app.flint.R
import app.flint.app
import app.flint.data.ApiError
import app.flint.data.Lyrics
import app.flint.data.Song
import app.flint.player.PlayerState
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** 播放页。底色取自封面，歌词和封面点一下互换。 */
@Composable
fun NowPlaying(state: PlayerState) {
    val app = LocalContext.current.app
    val nav = LocalNav.current
    val song = state.song ?: return
    val tint by animateColorAsState(coverTint(song), tween(600), label = "tint")
    var showLyrics by rememberSaveable { mutableStateOf(false) }
    val stars by app.stars.collectAsStateWithLifecycle()
    val starred = stars[song.id] ?: song.starred

    Column(
        Modifier.fillMaxSize().background(tint)
            // 挡住下面页面的点击；向下拉收起
            .clickable(remember { MutableInteractionSource() }, indication = null) {}
            .pointerInput(Unit) {
                var pulled = 0f
                detectVerticalDragGestures(onDragStart = { pulled = 0f }) { _, dy ->
                    pulled += dy
                    if (pulled > 120.dp.toPx()) nav.playerOpen = false
                }
            }
            .systemBarsPadding().padding(horizontal = 24.dp),
    ) {
        val glass = T.c.ink.copy(alpha = 0.07f)
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            RoundButton(R.drawable.ic_down, "收起", bg = glass) { nav.playerOpen = false }
            Txt(song.album, T.small, T.c.sub, Modifier.weight(1f).padding(horizontal = 16.dp), lines = 1, align = androidx.compose.ui.text.style.TextAlign.Center)
            RoundButton(R.drawable.ic_more, "更多操作", bg = glass) { nav.sheet = Sheet.SongMenu(song) }
        }

        Crossfade(showLyrics, Modifier.weight(1f).fillMaxWidth(), label = "face") { lyrics ->
            if (lyrics) LyricsView(song) { showLyrics = false }
            else BoxWithConstraints(Modifier.fillMaxSize(), Alignment.Center) {
                val size by animateFloatAsState(if (state.playing) 1f else 0.92f, tween(300), label = "size")
                val side = minOf(maxWidth, maxHeight)
                Cover(
                    song.cover,
                    Modifier.height(side).aspectRatio(1f).scale(size).clickable(onClickLabel = "看歌词") { showLyrics = true },
                    corner = 36.dp, size = 800, description = "封面，点一下看歌词",
                )
            }
        }

        Spacer(Modifier.height(20.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Txt(song.title, T.huge.copy(fontSize = 26.sp, lineHeight = 32.sp), lines = 1)
                Txt(song.artist, T.body, T.c.sub, lines = 1)
            }
            RoundButton(
                if (starred) R.drawable.ic_heart else R.drawable.ic_heart_outline, if (starred) "取消收藏" else "收藏",
                bg = glass, tint = if (starred) T.c.spark else T.c.ink,
            ) { app.toggleStar(song) }
        }
        Spacer(Modifier.height(14.dp))
        SeekBar(song.id, "播放进度", { app.player.positionMs }, { app.player.durationMs }) { app.player.seekTo(it) }
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Toggle(R.drawable.ic_shuffle, if (state.shuffle) "关闭随机播放" else "随机播放", state.shuffle) { app.player.setShuffle(!state.shuffle) }
            RoundButton(R.drawable.ic_prev, "上一首", size = 56.dp, iconSize = 34.dp, bg = Color.Transparent, onClick = app.player::previous)
            PlayPause(state, 76.dp, T.c.ink, tint)
            RoundButton(R.drawable.ic_next, "下一首", size = 56.dp, iconSize = 34.dp, bg = Color.Transparent, onClick = app.player::next)
            Toggle(
                if (state.repeat == Player.REPEAT_MODE_ONE) R.drawable.ic_repeat_one else R.drawable.ic_repeat,
                when (state.repeat) {
                    Player.REPEAT_MODE_ALL -> "列表循环中"
                    Player.REPEAT_MODE_ONE -> "单曲循环中"
                    else -> "不循环"
                },
                state.repeat != Player.REPEAT_MODE_OFF, app.player::cycleRepeat,
            )
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
            Pill(if (showLyrics) "封面" else "歌词", bg = glass) { showLyrics = !showLyrics }
            Pill("播放队列", icon = R.drawable.ic_queue, bg = glass) { nav.sheet = Sheet.Queue }
            Pill("标签", icon = R.drawable.ic_label, bg = glass) { nav.sheet = Sheet.Labels(listOf(song)) }
        }
    }
}

@Composable
private fun Toggle(icon: Int, label: String, on: Boolean, onClick: () -> Unit) =
    RoundButton(icon, label, bg = Color.Transparent, tint = if (on) T.c.sparkText else T.c.sub, onClick = onClick)

/** 能拖动的进度条。播放页和试听共用。 */
@Composable
fun SeekBar(songId: String, label: String, positionMs: () -> Long, durationMs: () -> Long, onSeek: (Long) -> Unit) {
    var position by remember(songId) { mutableLongStateOf(positionMs()) }
    // 拖动时先跟手，松开才真正跳转
    var dragging by remember(songId) { mutableStateOf<Float?>(null) }
    LaunchedEffect(songId) {
        while (true) {
            position = positionMs()
            delay(300)
        }
    }
    val duration = durationMs().coerceAtLeast(1)
    val shown = dragging ?: (position.toFloat() / duration).coerceIn(0f, 1f)
    Slider(
        shown, { dragging = it }, Modifier.fillMaxWidth().height(28.dp).semantics { contentDescription = label },
        onValueChangeFinished = {
            dragging?.let {
                position = (it * duration).toLong()
                onSeek(position)
            }
            dragging = null
        },
        colors = SliderDefaults.colors(thumbColor = T.c.ink, activeTrackColor = T.c.ink, inactiveTrackColor = T.c.ink.copy(alpha = 0.14f)),
        thumb = { Box(Modifier.height(16.dp).aspectRatio(1f).background(T.c.ink, androidx.compose.foundation.shape.CircleShape)) },
        track = { slider ->
            Box(Modifier.fillMaxWidth().height(4.dp).clip(androidx.compose.foundation.shape.CircleShape).background(T.c.ink.copy(alpha = 0.14f))) {
                Box(Modifier.fillMaxWidth(slider.value).height(4.dp).background(T.c.ink))
            }
        },
    )
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        val at = (shown * duration).toLong()
        Txt(clock(at), T.small, T.c.sub)
        Txt("-" + clock(duration - at), T.small, T.c.sub)
    }
}

/** 正在唱的那句最清楚，离得越远越淡越糊。 */
@Composable
private fun LyricsView(song: Song, onTap: () -> Unit) {
    val app = LocalContext.current.app
    var lyrics by remember(song.id) { mutableStateOf<Lyrics?>(null) }
    var status by remember(song.id) { mutableStateOf("正在找歌词…") }
    var current by remember(song.id) { mutableStateOf(0) }
    LaunchedEffect(song.id) {
        try {
            lyrics = app.api.lyrics(song.id)?.takeIf { it.line.isNotEmpty() }
            status = if (lyrics == null) "这首歌没有歌词" else ""
        } catch (e: ApiError) {
            status = e.message.orEmpty()
        }
    }
    val found = lyrics
    if (found == null) {
        Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, indication = null, onClick = onTap), Alignment.Center) { Txt(status, color = T.c.sub) }
        return
    }
    val list = rememberLazyListState()
    if (found.synced) {
        LaunchedEffect(found) {
            while (true) {
                current = found.line.indexOfLast { (it.start ?: 0) <= app.player.positionMs + 200 }.coerceAtLeast(0)
                delay(150)
            }
        }
        LaunchedEffect(current) { if (!list.isScrollInProgress) list.animateScrollToItem(current) }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        LazyColumn(state = list, contentPadding = PaddingValues(vertical = maxHeight * 0.38f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            itemsIndexed(found.line) { i, line ->
                val distance = if (found.synced) kotlin.math.abs(i - current) else 0
                val alpha by animateFloatAsState(if (distance == 0) 1f else (0.55f - distance * 0.07f).coerceAtLeast(0.15f), label = "alpha")
                Txt(
                    line.value, T.title.copy(fontSize = 22.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold),
                    modifier = Modifier.fillMaxWidth().graphicsLayer { this.alpha = alpha }
                        .blur((distance.coerceAtMost(4) * 0.7f).dp)
                        .clickable(remember { MutableInteractionSource() }, indication = null) {
                            // 有时间轴就跳到这一句，没有就回到封面
                            line.start?.takeIf { found.synced }?.let(app.player::seekTo) ?: onTap()
                        },
                )
            }
        }
    }
}

/** 从封面取主色，再和页面底色混合，保证文字看得清。 */
@Composable
private fun coverTint(song: Song): Color {
    val context = LocalContext.current
    val bg = T.c.bg
    val strength = if (T.c.dark) 0.34f else 0.26f
    var tint by remember { mutableStateOf<Color?>(null) }
    LaunchedEffect(song.id) {
        val request = ImageRequest.Builder(context).data(context.app.api.coverUrl(song.cover, 200))
            .memoryCacheKey("${song.cover}@200").diskCacheKey("${song.cover}@200").allowHardware(false).build()
        val bitmap: Bitmap? = ((context.imageLoader.execute(request) as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
        tint = bitmap?.let {
            withContext(Dispatchers.Default) {
                val palette = Palette.from(it).generate()
                (palette.vibrantSwatch ?: palette.dominantSwatch)?.rgb?.let(::Color)
            }
        }
    }
    return tint?.copy(alpha = strength)?.compositeOver(bg) ?: bg
}
