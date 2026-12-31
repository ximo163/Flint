package app.flint.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Song(
    val id: String,
    val title: String = "",
    val artist: String = "",
    val artistId: String = "",
    val album: String = "",
    val albumId: String = "",
    val albumArtist: String = "",
    val genre: String = "",
    val year: Int = 0,
    val trackNumber: Int = 0,
    val discNumber: Int = 0,
    val duration: Double = 0.0,
    val size: Long = 0,
    val suffix: String = "",
    val bitRate: Int = 0,
    val path: String = "",
    val libraryId: Int = 0,
    val starred: Boolean = false,
    val playCount: Long = 0,
) {
    val durationMs get() = (duration * 1000).toLong()
    val fileName get() = path.substringAfterLast('/')
}

@Serializable
data class Album(
    val id: String,
    val name: String = "",
    val albumArtist: String = "",
    val maxYear: Int = 0,
    val songCount: Int = 0,
    val duration: Double = 0.0,
    val libraryId: Int = 0,
    val starred: Boolean = false,
)

@Serializable
data class Artist(val id: String, val name: String = "")

@Serializable
data class Playlist(
    val id: String,
    val name: String = "",
    val songCount: Int = 0,
    val duration: Double = 0.0,
    val ownerId: String = "",
    val rules: kotlinx.serialization.json.JsonElement? = null,
) {
    /** 智能歌单由规则生成，不能手动加歌 */
    val smart get() = rules != null && rules !is kotlinx.serialization.json.JsonNull
}

@Serializable
data class Library(val id: Int, val name: String = "", val personal: Boolean = false, val mine: Boolean = false)

@Serializable
data class Access(val canEdit: Boolean = false, val canDelete: Boolean = false)

/** 文件夹里的一项。path 相对于音乐库；还没入库的歌没有 song。 */
@Serializable
data class FileEntry(
    val name: String,
    val path: String,
    val kind: String = "other",
    val size: Long = 0,
    val canEdit: Boolean = false,
    val canDelete: Boolean = false,
    val song: Song? = null,
) {
    val isFolder get() = kind == "folder"
}

@Serializable
data class Folder(val canManage: Boolean = false, val entries: List<FileEntry> = emptyList())

@Serializable
data class Label(val name: String, val songCount: Long = 0)

@Serializable
data class TrashItem(val id: String, val songId: String = "", val deletedAt: String = "", val originalPath: String = "", val song: Song)

@Serializable
data class UploadResult(val status: String, val uploadId: String = "", val songId: String = "", val libraryId: Int = 0)

@Serializable
data class SongEdit(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val albumArtist: String? = null,
    val genre: String? = null,
    val year: Int? = null,
    val trackNumber: Int? = null,
    val fileName: String? = null,
)

/** 一次播放。id 由手机生成，重复发送服务端只记一次，所以离线时可以攒着。 */
@Serializable
data class PlayEvent(
    val id: String,
    val songId: String,
    val startedAt: Long,
    val playedMs: Long,
    val ended: Boolean = false,
    val skipped: Boolean = false,
)

@Serializable
data class Bucket(val key: String, val plays: Long = 0, val playedMs: Long = 0)

@Serializable
data class PlayStats(
    val plays: Long = 0,
    val completions: Long = 0,
    val skips: Long = 0,
    val playedMs: Long = 0,
    val songs: Long = 0,
    val byDay: List<Bucket> = emptyList(),
    val byHour: List<Bucket> = emptyList(),
    val topArtists: List<Bucket> = emptyList(),
    val counts: Map<String, Long> = emptyMap(),
)

@Serializable
data class SongStats(
    val plays: Long = 0,
    val completions: Long = 0,
    val skips: Long = 0,
    val playedMs: Long = 0,
    val song: Song,
)

enum class StatsKind(val key: String, val title: String, val hint: String) {
    Disliked("disliked", "可能不喜欢", "多次跳过，也没有收藏"),
    NeverFinished("neverFinished", "从没听完", "播放过，但一遍都没听完"),
    Skipped("skipped", "常跳过", "没听完就切走的次数"),
    Repeated("repeated", "反复听", "完整听了很多遍"),
}

@Serializable
data class LyricLine(val start: Long? = null, val value: String = "")

@Serializable
data class Lyrics(val synced: Boolean = false, val line: List<LyricLine> = emptyList())

@Serializable
internal data class LoginResponse(
    val token: String,
    val id: String = "",
    val name: String = "",
    val username: String,
    val isAdmin: Boolean = false,
    val subsonicSalt: String,
    val subsonicToken: String,
)

@Serializable
internal data class SubsonicEnvelope(@SerialName("subsonic-response") val response: SubsonicResponse)

@Serializable
internal data class SubsonicResponse(val status: String, val error: SubsonicError? = null, val lyricsList: LyricsList? = null)

@Serializable
internal data class SubsonicError(val code: Int = 0, val message: String = "")

@Serializable
internal data class LyricsList(val structuredLyrics: List<Lyrics> = emptyList())
