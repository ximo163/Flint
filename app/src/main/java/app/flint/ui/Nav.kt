package app.flint.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import app.flint.data.Album
import app.flint.data.Artist
import app.flint.data.Playlist
import app.flint.data.Song
import app.flint.data.StatsKind

enum class Tab(val title: String) { Home("今天"), Library("曲库"), Stats("分析"), Me("我的") }

sealed interface Screen {
    data class AlbumSongs(val album: Album) : Screen
    data class ArtistSongs(val artist: Artist) : Screen
    data class LabelSongs(val name: String) : Screen
    data class PlaylistSongs(val playlist: Playlist) : Screen
    data class StatsSongs(val kind: StatsKind, val from: Long) : Screen
    data object Uploads : Screen
    data object Trash : Screen
}

sealed interface Sheet {
    data class SongMenu(val song: Song) : Sheet
    data class Labels(val songs: List<Song>) : Sheet
    data class Playlists(val songs: List<Song>) : Sheet
    data class Edit(val song: Song) : Sheet
    data object Queue : Sheet
}

/** 界面走到哪一页。只有一个 Activity，页面栈自己管。 */
class Nav {
    var tab by mutableStateOf(Tab.Home)
    val stack = mutableStateListOf<Screen>()
    var playerOpen by mutableStateOf(false)
    var sheet by mutableStateOf<Sheet?>(null)

    val canGoBack get() = playerOpen || stack.isNotEmpty() || tab != Tab.Home

    fun open(screen: Screen) {
        playerOpen = false
        sheet = null
        stack.add(screen)
    }

    fun select(newTab: Tab) {
        stack.clear()
        tab = newTab
    }

    fun back() {
        when {
            playerOpen -> playerOpen = false
            stack.isNotEmpty() -> stack.removeAt(stack.lastIndex)
            else -> tab = Tab.Home
        }
    }
}

val LocalNav = staticCompositionLocalOf<Nav> { error("没有 Nav") }
