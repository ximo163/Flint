package app.flint.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import app.flint.data.Album
import app.flint.data.Artist
import app.flint.data.FileEntry
import app.flint.data.Playlist
import app.flint.data.Song
import app.flint.data.StatsKind
import app.flint.data.Verdict

enum class Tab(val title: String) { Home("今天"), Library("曲库"), Stats("分析"), Me("我的") }

sealed interface Screen {
    data class AlbumSongs(val album: Album) : Screen
    data class ArtistSongs(val artist: Artist) : Screen
    data class LabelSongs(val name: String) : Screen
    data class PlaylistSongs(val playlist: Playlist) : Screen
    data class StatsSongs(val kind: StatsKind, val from: Long) : Screen
    data class Files(val libraryId: Int, val libraryName: String, val path: String = "") : Screen
    data object Review : Screen
    data class Judged(val verdict: Verdict) : Screen
    data object Uploads : Screen
    data object Trash : Screen
}

sealed interface Sheet {
    data class SongMenu(val song: Song) : Sheet
    data class Labels(val songs: List<Song>) : Sheet
    data class Playlists(val songs: List<Song>) : Sheet
    data class Edit(val song: Song) : Sheet
    data class Judge(val song: Song) : Sheet
    data class FileMenu(val libraryId: Int, val entry: FileEntry) : Sheet
    data class DeleteFiles(val libraryId: Int, val entries: List<FileEntry>) : Sheet
    data object Queue : Sheet
}

/** 界面走到哪一页。只有一个 Activity，页面栈自己管。 */
class Nav {
    var tab by mutableStateOf(Tab.Home)
    val stack = mutableStateListOf<Screen>()
    var playerOpen by mutableStateOf(false)
    var sheet by mutableStateOf<Sheet?>(null)
    var cut by mutableStateOf<Cut?>(null)

    val canGoBack get() = playerOpen || stack.isNotEmpty() || tab != Tab.Home

    fun open(screen: Screen) {
        playerOpen = false
        sheet = null
        stack.add(screen)
    }

    /** 已经打开过就退回去，否则新开一页。 */
    fun goTo(screen: Screen) {
        val at = stack.indexOf(screen)
        if (at < 0) open(screen) else while (stack.lastIndex > at) stack.removeAt(stack.lastIndex)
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
