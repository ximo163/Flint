package app.flint.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.flint.app
import app.flint.data.Api
import app.flint.data.ApiError
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 一页一页加载的列表。 */
class Pager<T>(private val pageSize: Int, private val load: suspend (offset: Int, limit: Int) -> List<T>) {
    val items = mutableStateListOf<T>()
    var loading by mutableStateOf(true)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    private var end = false
    private val lock = Mutex()

    suspend fun reload() = lock.withLock {
        loading = true
        // 重新加载时先留着旧内容，拿到新的再换，列表不闪
        fetch(0) { page ->
            items.clear()
            items.addAll(page)
        }
    }

    suspend fun more() = lock.withLock {
        if (end || error != null) return@withLock
        loading = true
        fetch(items.size) { items.addAll(it) }
    }

    private suspend fun fetch(offset: Int, apply: (List<T>) -> Unit) {
        try {
            val page = load(offset, pageSize)
            error = null
            end = page.size < pageSize
            apply(page)
        } catch (e: ApiError) {
            error = e.message
        } finally {
            loading = false
        }
    }
}

/** keys 或曲库内容变化时重新加载。 */
@Composable
fun <T> rememberPager(vararg keys: Any?, pageSize: Int = Api.PAGE, load: suspend (offset: Int, limit: Int) -> List<T>): Pager<T> {
    val version by LocalContext.current.app.libraryVersion.collectAsStateWithLifecycle()
    val pager = remember(*keys) { Pager(pageSize, load) }
    LaunchedEffect(pager, version) { pager.reload() }
    return pager
}

@Composable
fun LoadMore(list: LazyListState, pager: Pager<*>) {
    LaunchedEffect(list, pager) {
        snapshotFlow {
            val last = list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            // 带上条数：加载完一页后，即使还停在末尾也要再触发一次
            (pager.items.isNotEmpty() && last >= list.layoutInfo.totalItemsCount - 8) to pager.items.size
        }
            .distinctUntilChanged()
            .collect { (nearEnd, _) -> if (nearEnd) pager.more() }
    }
}
