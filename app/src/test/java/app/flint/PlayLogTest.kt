package app.flint

import app.flint.data.ApiError
import app.flint.data.PlayEvent
import app.flint.player.PlayLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PlayLogTest {
    @get:Rule val dir = TemporaryFolder()
    private val scope = CoroutineScope(Dispatchers.Default + Job())
    private val sent = mutableListOf<String>()
    private var failure: ApiError? = null

    private fun log() = PlayLog(dir.root.resolve("events"), scope) { events ->
        failure?.let { throw it }
        sent += events.map { it.id }
    }

    private fun event(id: String) = PlayEvent(id, "song", 1, 1_000)
    private fun settle() = runBlocking { scope.coroutineContext.job.children.toList().joinAll() }

    @Test
    fun 没网时留着重启后补发() {
        failure = ApiError("连不上")
        log().add(event("1"))
        settle()
        assertEquals(emptyList<String>(), sent)

        failure = null
        runBlocking { log().flush() }
        assertEquals(listOf("1"), sent)

        runBlocking { log().flush() }
        assertEquals("发过的不再发", listOf("1"), sent)
    }

    @Test
    fun 服务端不认的记录不会卡住后面的() {
        failure = ApiError("记录有问题", 400)
        log().add(event("坏的"))
        settle()
        failure = null
        log().add(event("好的"))
        settle()
        assertEquals(listOf("好的"), sent)
    }

    @Test
    fun 写坏的一行不影响其他记录() {
        failure = ApiError("连不上")
        log().add(event("1"))
        settle()
        dir.root.resolve("events").appendText("{\"id\":\"半")
        failure = null
        runBlocking { log().flush() }
        assertEquals(listOf("1"), sent)
    }
}
