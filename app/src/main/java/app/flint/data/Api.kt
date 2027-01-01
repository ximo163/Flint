package app.flint.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.time.ZonedDateTime

/** 能直接给用户看的错误。 */
class ApiError(message: String, val code: Int = 0) : IOException(message)

/** 歌曲列表的筛选条件，全部可省略。 */
data class SongQuery(
    val search: String = "",
    val libraryIds: List<Int> = emptyList(),
    val albumId: String? = null,
    val artistId: String? = null,
    val starred: Boolean = false,
    val sort: String = "title",
    val descending: Boolean = false,
)

class Api(private val session: Session, private val http: OkHttpClient) {
    val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }
    private val loginLock = Mutex()

    // ---- 登录 ----

    suspend fun login(server: String, username: String, password: String) {
        val base = normalizeServer(server) ?: throw ApiError("服务器地址不对，例如 http://192.168.1.10:4533")
        session.set(authenticate(base, username.trim(), password))
    }

    private suspend fun authenticate(server: String, username: String, password: String): Account {
        val body = json.encodeToString(mapOf("username" to username, "password" to password))
        val request = Request.Builder().url("$server/auth/login").post(body.toRequestBody(JSON)).build()
        val text = send(request) { code -> if (code == 401) "用户名或密码不对" else null }
        val res = decode<LoginResponse>(text)
        return Account(server, res.username, password, res.id, res.isAdmin, res.token, res.subsonicSalt, res.subsonicToken)
    }

    // ---- 曲库 ----

    suspend fun libraries(): List<Library> = get("mylibrary")

    suspend fun songs(query: SongQuery, offset: Int = 0, limit: Int = PAGE): List<Song> = get("song") {
        page(offset, limit, query.sort, query.descending)
        addQueryParameter("missing", "false")
        query.libraryIds.forEach { addQueryParameter("library_id", it.toString()) }
        if (query.search.isNotBlank()) addQueryParameter("title", query.search.trim())
        query.albumId?.let { addQueryParameter("album_id", it) }
        query.artistId?.let { addQueryParameter("artists_id", it) }
        if (query.starred) addQueryParameter("starred", "true")
    }

    suspend fun albums(search: String, libraryIds: List<Int>, sort: String = "name", descending: Boolean = false, offset: Int = 0, limit: Int = PAGE): List<Album> = get("album") {
        page(offset, limit, sort, descending)
        addQueryParameter("missing", "false")
        libraryIds.forEach { addQueryParameter("library_id", it.toString()) }
        if (search.isNotBlank()) addQueryParameter("name", search.trim())
    }

    suspend fun artists(search: String, libraryIds: List<Int>, offset: Int = 0, limit: Int = PAGE): List<Artist> = get("artist") {
        page(offset, limit, "name", false)
        addQueryParameter("missing", "false")
        addQueryParameter("role", "artist")
        libraryIds.forEach { addQueryParameter("library_id", it.toString()) }
        if (search.isNotBlank()) addQueryParameter("name", search.trim())
    }

    suspend fun setStar(songId: String, starred: Boolean) {
        subsonic(if (starred) "star" else "unstar") { addQueryParameter("id", songId) }
    }

    suspend fun lyrics(songId: String): Lyrics? =
        subsonic("getLyricsBySongId") { addQueryParameter("id", songId) }.lyricsList?.structuredLyrics
            ?.let { all -> all.firstOrNull { it.synced } ?: all.firstOrNull() }

    // ---- 歌单 ----

    suspend fun playlists(): List<Playlist> = get("playlist") { page(0, 500, "name", false) }

    suspend fun playlistSongs(id: String): List<Song> {
        // 歌单里的 id 是序号，歌曲的 id 在 mediaFileId
        val tracks = get<List<JsonObject>>("playlist/$id/tracks") { page(0, 0, "id", false) }
        return tracks.map { json.decodeFromJsonElement(Song.serializer(), JsonObject(it + ("id" to it.getValue("mediaFileId")))) }
    }

    suspend fun addToPlaylist(playlistId: String, songIds: List<String>) {
        call("POST", "playlist/$playlistId/tracks", json.encodeToString(mapOf("ids" to songIds)))
    }

    suspend fun createPlaylist(name: String): String {
        val res = call("POST", "playlist", json.encodeToString(mapOf("name" to name)))
        return (decode<JsonObject>(res)["id"] as JsonPrimitive).content
    }

    // ---- 标签 ----

    suspend fun labels(): List<Label> = get("label")

    suspend fun labelSongs(name: String, offset: Int = 0, limit: Int = PAGE): List<Song> = get("label/songs") {
        addQueryParameter("name", name)
        addQueryParameter("offset", offset.toString())
        addQueryParameter("limit", limit.toString())
    }

    suspend fun songLabels(songId: String): List<String> = get("song/$songId/labels")

    suspend fun changeLabel(name: String, add: List<String> = emptyList(), remove: List<String> = emptyList()) {
        val body = JsonObject(
            mapOf(
                "name" to JsonPrimitive(name),
                "add" to json.encodeToJsonElement(STRINGS, add),
                "remove" to json.encodeToJsonElement(STRINGS, remove),
            ),
        )
        call("POST", "label", body.toString())
    }

    suspend fun renameLabel(name: String, newName: String) {
        call("PUT", "label", json.encodeToString(mapOf("name" to name, "newName" to newName)))
    }

    suspend fun deleteLabel(name: String) {
        call("DELETE", "label") { addQueryParameter("name", name) }
    }

    // ---- 管理歌曲文件 ----

    suspend fun access(songId: String): Access = get("song/$songId/access")

    suspend fun edit(songId: String, edit: SongEdit): Song = decode(call("PUT", "song/$songId/tags", json.encodeToString(edit)))

    suspend fun moveToTrash(songIds: List<String>) {
        call("POST", "trash", json.encodeToString(mapOf("songIds" to songIds)))
    }

    suspend fun trash(): List<TrashItem> = get("trash")

    suspend fun restore(trashId: String) {
        call("POST", "trash/$trashId/restore", "")
    }

    /** 彻底删除一项，不给 id 就清空回收站。 */
    suspend fun purge(trashId: String? = null) {
        call("DELETE", if (trashId == null) "trash" else "trash/$trashId")
    }

    suspend fun upload(fileName: String, body: RequestBody, personal: Boolean): UploadResult {
        val form = MultipartBody.Builder().setType(MultipartBody.FORM).addFormDataPart("file", fileName, body).build()
        val text = request("upload") { url ->
            Request.Builder().url(url.newBuilder().addQueryParameter("target", if (personal) "personal" else "public").build()).post(form)
        }
        return decode(text)
    }

    // ---- 像文件管理器一样整理 ----

    suspend fun files(libraryId: Int, path: String): Folder = get("files") {
        addQueryParameter("libraryId", libraryId.toString())
        addQueryParameter("path", path)
    }

    suspend fun createFolder(libraryId: Int, parent: String, name: String) =
        changeFiles("POST", "files/folder", libraryId, "path" to JsonPrimitive(parent), "name" to JsonPrimitive(name))

    suspend fun renameFile(libraryId: Int, path: String, name: String) =
        changeFiles("PUT", "files", libraryId, "path" to JsonPrimitive(path), "name" to JsonPrimitive(name))

    suspend fun moveFiles(libraryId: Int, paths: List<String>, folder: String) =
        changeFiles("POST", "files/move", libraryId, "paths" to json.encodeToJsonElement(STRINGS, paths), "to" to JsonPrimitive(folder))

    suspend fun deleteFiles(libraryId: Int, paths: List<String>) =
        changeFiles("POST", "files/delete", libraryId, "paths" to json.encodeToJsonElement(STRINGS, paths))

    private suspend fun changeFiles(method: String, path: String, libraryId: Int, vararg fields: Pair<String, JsonElement>) {
        call(method, path, JsonObject(mapOf("libraryId" to JsonPrimitive(libraryId)) + fields).toString())
    }

    // ---- 播放分析 ----

    suspend fun sendPlayEvents(events: List<PlayEvent>) {
        val body = JsonObject(
            mapOf(
                "client" to JsonPrimitive(CLIENT),
                "events" to json.encodeToJsonElement(kotlinx.serialization.builtins.ListSerializer(PlayEvent.serializer()), events),
            ),
        )
        call("POST", "playevent", body.toString())
    }

    suspend fun playStats(from: Long, utcOffsetMinutes: Int): PlayStats = get("playstats") {
        addQueryParameter("from", from.toString())
        addQueryParameter("utcOffset", utcOffsetMinutes.toString())
    }

    suspend fun songStats(kind: StatsKind, from: Long, offset: Int = 0, limit: Int = PAGE): List<SongStats> = get("playstats/songs") {
        addQueryParameter("kind", kind.key)
        addQueryParameter("from", from.toString())
        addQueryParameter("offset", offset.toString())
        addQueryParameter("limit", limit.toString())
    }

    suspend fun review(offset: Int = 0, limit: Int = PAGE): List<SongReview> = get("playstats/review") {
        addQueryParameter("utcOffset", (ZonedDateTime.now().offset.totalSeconds / 60).toString())
        addQueryParameter("offset", offset.toString())
        addQueryParameter("limit", limit.toString())
    }

    suspend fun verdicts(): List<JudgedSong> = get("verdict")

    /** verdict 为 null 表示取消标记。 */
    suspend fun setVerdict(songIds: List<String>, verdict: Verdict?) {
        val body = JsonObject(mapOf("songIds" to json.encodeToJsonElement(STRINGS, songIds), "verdict" to JsonPrimitive(verdict?.key.orEmpty())))
        call("PUT", "verdict", body.toString())
    }

    // ---- 播放器和图片直接访问的地址 ----

    fun streamUrl(songId: String, maxBitRate: Int): String? = subsonicUrl("stream") {
        addQueryParameter("id", songId)
        if (maxBitRate > 0) addQueryParameter("maxBitRate", maxBitRate.toString()).addQueryParameter("format", "mp3")
    }?.toString()

    fun coverUrl(id: String, size: Int): String? = subsonicUrl("getCoverArt") {
        addQueryParameter("id", id)
        addQueryParameter("size", size.toString())
    }?.toString()

    // ---- 内部 ----

    private fun HttpUrl.Builder.page(offset: Int, limit: Int, sort: String, descending: Boolean) {
        addQueryParameter("_start", offset.toString())
        // _end 为 0 表示不分页
        addQueryParameter("_end", (if (limit == 0) 0 else offset + limit).toString())
        addQueryParameter("_sort", sort)
        addQueryParameter("_order", if (descending) "DESC" else "ASC")
    }

    private suspend inline fun <reified T> get(path: String, crossinline params: HttpUrl.Builder.() -> Unit = {}): T =
        decode(request(path) { url -> Request.Builder().url(url.newBuilder().apply(params).build()) })

    private suspend fun call(method: String, path: String, body: String? = null, params: HttpUrl.Builder.() -> Unit = {}): String =
        request(path) { url -> Request.Builder().url(url.newBuilder().apply(params).build()).method(method, body?.toRequestBody(JSON)) }

    /** 带令牌访问原生接口。令牌过期就用保存的密码重新登录一次。 */
    private suspend fun request(path: String, build: (HttpUrl) -> Request.Builder): String {
        val account = session.account.value ?: throw ApiError("还没有登录", 401)
        try {
            return sendWithToken(account, path, build)
        } catch (e: ApiError) {
            if (e.code != 401) throw e
        }
        val renewed = loginLock.withLock {
            // 别的请求可能刚刚已经续过
            session.account.value?.takeIf { it.token != account.token && it.username == account.username }
                ?: try {
                    authenticate(account.server, account.username, account.password).also(session::set)
                } catch (e: ApiError) {
                    if (e.code == 401) session.set(null)
                    throw e
                }
        }
        return sendWithToken(renewed, path, build)
    }

    private suspend fun sendWithToken(account: Account, path: String, build: (HttpUrl) -> Request.Builder): String {
        val url = "${account.server}/api/$path".toHttpUrlOrNull() ?: throw ApiError("服务器地址不对")
        val request = build(url).header(TOKEN_HEADER, "Bearer ${account.token}").build()
        return send(request, onToken = { session.refreshToken(it, account.server, account.username) })
    }

    private suspend fun send(request: Request, onToken: (String) -> Unit = {}, message: (Int) -> String? = { null }): String =
        withContext(Dispatchers.IO) {
            val response = try {
                http.newCall(request).execute()
            } catch (e: IOException) {
                throw ApiError("连不上服务器，请检查网络和地址")
            }
            response.use {
                val text = try {
                    it.body?.string().orEmpty()
                } catch (e: IOException) {
                    throw ApiError("连接中断，请重试")
                }
                if (!it.isSuccessful) throw ApiError(message(it.code) ?: explain(it.code, text), it.code)
                it.header(TOKEN_HEADER)?.let(onToken)
                text
            }
        }

    private fun explain(code: Int, body: String): String {
        val server = runCatching { (json.parseToJsonElement(body).jsonObject["error"] as JsonPrimitive).content }.getOrDefault("")
        return SERVER_ERRORS.entries.firstOrNull { server.contains(it.key) }?.value ?: when (code) {
            401 -> "登录已失效"
            403 -> "没有权限"
            404 -> "找不到，可能已被删除，或服务端不支持这个功能"
            413 -> "文件太大"
            else -> "服务器出错（$code）"
        }
    }

    private inline fun <reified T> decode(text: String): T = try {
        json.decodeFromString<T>(text)
    } catch (e: IllegalArgumentException) {
        throw ApiError("服务器返回的内容看不懂，请确认它是带 Flint 功能的 Navidrome")
    }

    private suspend fun subsonic(method: String, params: HttpUrl.Builder.() -> Unit): SubsonicResponse {
        val url = subsonicUrl(method, params) ?: throw ApiError("还没有登录", 401)
        val response = decode<SubsonicEnvelope>(send(Request.Builder().url(url).build())).response
        if (response.status != "ok") throw ApiError(response.error?.message ?: "操作失败")
        return response
    }

    private fun subsonicUrl(method: String, params: HttpUrl.Builder.() -> Unit): HttpUrl? {
        val account = session.account.value ?: return null
        return "${account.server}/rest/$method".toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter("u", account.username)
            ?.addQueryParameter("t", account.subsonicToken)
            ?.addQueryParameter("s", account.subsonicSalt)
            ?.addQueryParameter("v", "1.16.1")
            ?.addQueryParameter("c", CLIENT)
            ?.addQueryParameter("f", "json")
            ?.apply(params)
            ?.build()
    }

    companion object {
        const val PAGE = 60
        const val CLIENT = "Flint"
        private const val TOKEN_HEADER = "X-ND-Authorization"
        private val JSON = "application/json; charset=utf-8".toMediaType()
        private val STRINGS = kotlinx.serialization.builtins.ListSerializer(kotlinx.serialization.serializer<String>())

        private val SERVER_ERRORS = mapOf(
            "uploads are disabled" to "服务器关闭了上传",
            "file is too large" to "文件太大",
            "not a supported audio file" to "不是能识别的音频文件",
            "cannot write to this library folder" to "服务器没有写这个音乐目录的权限",
            "a file with this name already exists" to "同名文件已存在",
            "library scan is running" to "服务器正在扫描曲库，请稍后再试",
            "cannot be moved to another disk" to "文件夹不能移到另一块硬盘，可以改为移动里面的文件",
            "without losing other information" to "这个文件改信息会弄丢里面的其他内容，所以没有改",
            "permission denied" to "没有权限",
        )

        /** 补全协议、去掉末尾斜杠；不像网址就返回 null。 */
        fun normalizeServer(input: String): String? {
            val text = input.trim()
            if (text.isEmpty()) return null
            val url = (if (text.contains("://")) text else "http://$text").toHttpUrlOrNull() ?: return null
            return url.newBuilder().query(null).fragment(null).build().toString().trimEnd('/')
        }
    }
}
