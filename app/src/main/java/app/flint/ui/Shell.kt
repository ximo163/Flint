package app.flint.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.flint.R
import app.flint.app
import app.flint.player.PlayerState
import kotlinx.coroutines.delay

/** 给列表末尾留出的空间，不被播放栏和标签挡住。 */
val BottomSpace = 170.dp

@Composable
fun Shell() {
    val app = LocalContext.current.app
    val nav = remember { Nav() }
    val player by app.player.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { app.messages.collect { snackbar.showSnackbar(it) } }
    BackHandler(nav.canGoBack, nav::back)

    CompositionLocalProvider(LocalNav provides nav) {
        Box(Modifier.fillMaxSize().background(T.c.bg)) {
            val saved = rememberSaveableStateHolder()
            val page: Any = nav.stack.lastOrNull() ?: nav.tab
            AnimatedContent(page, Modifier.statusBarsPadding(), transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "page") { shown ->
                // 返回上一页时保持滚动位置
                saved.SaveableStateProvider(shown.toString()) {
                    when (shown) {
                        is Screen -> ScreenOf(shown)
                        Tab.Library -> LibraryScreen()
                        Tab.Stats -> StatsScreen()
                        Tab.Me -> MeScreen()
                        else -> HomeScreen()
                    }
                }
            }

            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                if (!nav.playerOpen) SnackbarHost(snackbar)
                // 播放栏浮在渐隐的内容上，导航后面是实底，列表的字不会透上来
                Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(T.c.bg.copy(alpha = 0f), T.c.bg)))) {
                    Spacer(Modifier.height(20.dp))
                    AnimatedVisibility(player.song != null) { MiniPlayer(player) }
                }
                Box(Modifier.background(T.c.bg).navigationBarsPadding()) { TabBar(nav) }
            }

            AnimatedVisibility(nav.playerOpen && player.song != null, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
                NowPlaying(player)
            }
            if (nav.playerOpen) SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
            Sheets()
        }
    }
}

@Composable
private fun ScreenOf(screen: Screen) = when (screen) {
    is Screen.AlbumSongs -> AlbumScreen(screen.album)
    is Screen.ArtistSongs -> ArtistScreen(screen.artist)
    is Screen.LabelSongs -> LabelScreen(screen.name)
    is Screen.PlaylistSongs -> PlaylistScreen(screen.playlist)
    is Screen.StatsSongs -> StatsSongsScreen(screen.kind, screen.from)
    is Screen.Files -> FilesScreen(screen)
    Screen.Review -> ReviewScreen()
    is Screen.Judged -> JudgedScreen(screen.verdict)
    Screen.Uploads -> UploadsScreen()
    Screen.Trash -> TrashScreen()
}

/** 只有文字的导航。选中的字变重，下面亮起一小段火花。 */
@Composable
private fun TabBar(nav: Nav) = Row(
    Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(58.dp),
    horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically,
) {
    Tab.entries.forEach { tab ->
        val selected = nav.tab == tab
        val color by animateColorAsState(if (selected) T.c.ink else T.c.sub, label = "tab")
        val spark by animateDpAsState(if (selected) 18.dp else 0.dp, label = "spark")
        Column(
            Modifier.weight(1f).height(52.dp).semantics { this.selected = selected }
                .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Tab) { nav.select(tab) },
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Txt(tab.title, T.item.copy(fontWeight = if (selected) FontWeight.Black else FontWeight.Medium), color)
            Spacer(Modifier.height(4.dp))
            Box(Modifier.width(spark).height(3.dp).background(T.c.spark, CircleShape))
        }
    }
}

/** 悬浮的播放栏：封面、歌名、带进度圈的播放键、下一首。 */
@Composable
private fun MiniPlayer(state: PlayerState) {
    val app = LocalContext.current.app
    val nav = LocalNav.current
    val song = state.song ?: return
    val progress = playbackProgress(state)
    Row(
        Modifier.padding(horizontal = 14.dp).fillMaxWidth().height(66.dp)
            .shadow(if (T.c.dark) 0.dp else 14.dp, CircleShape, ambientColor = Color(0x33000000), spotColor = Color(0x33000000))
            .clip(CircleShape).background(T.c.card)
            .clickable(onClickLabel = "打开播放页") { nav.playerOpen = true }
            .padding(start = 11.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(song.cover, Modifier.size(44.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Txt(song.title, T.item, lines = 1)
            Txt(song.artist, T.small, T.c.sub, lines = 1)
        }
        Box(Modifier.size(46.dp), Alignment.Center) {
            CircularProgressIndicator({ progress }, Modifier.size(42.dp), T.c.spark, 3.dp, T.c.line)
            PlayPause(state, 38.dp, Color.Transparent, T.c.ink)
        }
        RoundButton(R.drawable.ic_next, "下一首", onClick = app.player::next)
    }
}

@Composable
fun PlayPause(state: PlayerState, size: Dp, bg: Color, tint: Color) {
    val app = LocalContext.current.app
    RoundButton(
        if (state.playing) R.drawable.ic_pause else R.drawable.ic_play, if (state.playing) "暂停" else "播放",
        size = size, iconSize = size * 0.52f, bg = bg, tint = tint, onClick = app.player::toggle,
    )
}

/** 每半秒取一次进度，0 到 1。 */
@Composable
fun playbackProgress(state: PlayerState): Float {
    val app = LocalContext.current.app
    var progress by remember(state.song?.id) { mutableFloatStateOf(0f) }
    LaunchedEffect(state.song?.id) {
        while (true) {
            val duration = app.player.durationMs
            progress = if (duration > 0) (app.player.positionMs.toFloat() / duration).coerceIn(0f, 1f) else 0f
            delay(500)
        }
    }
    return progress
}
