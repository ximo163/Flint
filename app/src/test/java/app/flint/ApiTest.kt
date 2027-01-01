package app.flint

import app.flint.data.Account
import app.flint.data.AccountStore
import app.flint.data.Api
import app.flint.data.ApiError
import app.flint.data.Session
import app.flint.data.SongQuery
import app.flint.data.Verdict
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test

class ApiTest {
    @get:Rule val server = MockWebServer()
    private val store = object : AccountStore {
        var saved: Account? = null
        override fun load() = saved
        override fun save(account: Account?) {
            saved = account
        }
    }
    private val session = Session(store)
    private val api = Api(session, OkHttpClient())

    private fun login(token: String) =
        MockResponse().setBody("""{"token":"$token","id":"u","username":"ana","isAdmin":false,"subsonicSalt":"s","subsonicToken":"t"}""")

    private fun signIn() = runBlocking {
        server.enqueue(login("old"))
        api.login(server.url("/").toString(), "ana", "pw")
        server.takeRequest()
    }

    @Test
    fun 令牌过期后自动续登并重发() {
        signIn()
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(login("new"))
        server.enqueue(MockResponse().setBody("[]"))

        assertEquals(emptyList<Any>(), runBlocking { api.labels() })
        assertEquals("Bearer old", server.takeRequest().getHeader("X-ND-Authorization"))
        assertEquals("/auth/login", server.takeRequest().path)
        assertEquals("Bearer new", server.takeRequest().getHeader("X-ND-Authorization"))
        assertEquals("new", store.saved?.token)
    }

    @Test
    fun 整理文件夹() {
        signIn()
        server.enqueue(MockResponse().setBody(
            """{"libraryId":1,"path":"a","canManage":true,"entries":[
                {"name":"b","path":"a/b","kind":"folder","canEdit":true},
                {"name":"c.mp3","path":"a/c.mp3","kind":"song","size":5,"song":{"id":"s1","title":"C"}}]}""",
        ))
        val folder = runBlocking { api.files(1, "a & b/夜") }
        assertEquals("/api/files?libraryId=1&path=a%20%26%20b%2F%E5%A4%9C", server.takeRequest().path)
        assertEquals(listOf(true, false), folder.entries.map { it.isFolder })
        assertEquals("s1", folder.entries[1].song?.id)

        server.enqueue(MockResponse().setResponseCode(204))
        runBlocking { api.moveFiles(1, listOf("a/c.mp3"), "") }
        val move = server.takeRequest()
        assertEquals("POST /api/files/move", "${move.method} ${move.path}")
        assertEquals("""{"libraryId":1,"paths":["a/c.mp3"],"to":""}""", move.body.readUtf8())
    }

    @Test
    fun 标记歌曲() {
        signIn()
        server.enqueue(MockResponse().setBody(
            """[{"verdict":"tired","createdAt":"2027-01-01T00:00:00Z","restUntil":"2027-01-31T00:00:00Z","song":{"id":"s1"}},{"verdict":"以后新增的","song":{"id":"s2"}}]""",
        ))
        assertEquals(listOf(Verdict.Tired, null), runBlocking { api.verdicts() }.map { it.kind })
        server.takeRequest()

        server.enqueue(MockResponse().setResponseCode(204))
        server.enqueue(MockResponse().setResponseCode(204))
        runBlocking {
            api.setVerdict(listOf("s1"), Verdict.Disliked)
            api.setVerdict(listOf("s1"), null)
        }
        assertEquals("""{"songIds":["s1"],"verdict":"disliked"}""", server.takeRequest().body.readUtf8())
        assertEquals("""{"songIds":["s1"],"verdict":""}""", server.takeRequest().body.readUtf8())
    }

    @Test
    fun 密码改了就回到登录页() {
        signIn()
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setResponseCode(401))
        try {
            runBlocking { api.labels() }
            fail("应该报错")
        } catch (e: ApiError) {
            assertEquals("用户名或密码不对", e.message)
        }
        assertNull(session.account.value)
        assertNull(store.saved)
    }

    @Test
    fun 按多个音乐库筛选() {
        signIn()
        server.enqueue(MockResponse().setBody("""[{"id":"1","title":"歌","unknown":1,"artist":null}]"""))
        val songs = runBlocking { api.songs(SongQuery(search = "夜 曲", libraryIds = listOf(1, 3)), offset = 60, limit = 60) }
        assertEquals("歌", songs.single().title)
        val url = server.takeRequest().requestUrl!!
        assertEquals(listOf("1", "3"), url.queryParameterValues("library_id"))
        assertEquals("夜 曲", url.queryParameter("title"))
        assertEquals("60", url.queryParameter("_start"))
        assertEquals("120", url.queryParameter("_end"))
    }

    @Test
    fun 歌单里的歌用真正的歌曲编号() {
        signIn()
        server.enqueue(MockResponse().setBody("""[{"id":"7","mediaFileId":"song-a","playlistId":"p","title":"A"}]"""))
        assertEquals("song-a", runBlocking { api.playlistSongs("p") }.single().id)
    }

    @Test
    fun 服务端的原因翻成中文() {
        signIn()
        server.enqueue(MockResponse().setResponseCode(409).setBody("""{"error":"a file with this name already exists"}"""))
        try {
            runBlocking { api.moveToTrash(listOf("1")) }
            fail("应该报错")
        } catch (e: ApiError) {
            assertEquals("同名文件已存在", e.message)
            assertEquals(409, e.code)
        }
    }

    @Test
    fun 服务器地址可以随手写() {
        assertEquals("http://192.168.1.10:4533", Api.normalizeServer(" 192.168.1.10:4533/ "))
        assertEquals("https://music.example.com/nd", Api.normalizeServer("https://music.example.com/nd/"))
        assertNull(Api.normalizeServer(""))
        assertNull(Api.normalizeServer("http://"))
    }
}
