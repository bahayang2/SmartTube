package com.liskovsoft.bilibili

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class PageItems<T>(private val identity: (T) -> String?) {
    val items = mutableStateListOf<T>()
    private val seen = HashSet<String>()
    private val cursors = HashSet<String>()
    private var stalled = 0
    var next by mutableStateOf<String?>(null)
        private set
    var loading by mutableStateOf(false)
    var error by mutableStateOf("")
    var initialized by mutableStateOf(false)
        private set
    val automatic get() = next?.takeIf { !loading && error.isEmpty() }

    fun accept(rows: List<T>, continuation: String?, append: Boolean, allowEmpty: Boolean = false) {
        if (!append) {
            items.clear()
            seen.clear()
            cursors.clear()
            stalled = 0
        }
        val fresh = rows.filter { identity(it)?.takeIf(String::isNotBlank)?.let(seen::add) ?: true }
        items.addAll(fresh)
        stalled = if (fresh.isEmpty() && !(allowEmpty && rows.isEmpty())) stalled + 1 else 0
        next = continuation?.takeIf { it.isNotBlank() && stalled < 3 && cursors.add(it) }
        initialized = true
    }
}

// Ignore the previous layout while Compose is measuring newly appended items.
// Fill partial rows, then prefetch one row on scroll or one screen on pointer approach.
internal fun needsPage(count: Int, measured: Int, viewport: Int, first: Int, last: Int, bottom: Int,
                       columns: Int, scrolled: Boolean, pointer: Boolean): Boolean {
    if (viewport <= 0 || measured != count || columns < 1) return false
    if (count == 0) return true
    if (last !in first until count) return false
    val remaining = count - 1 - last
    return remaining == 0 && (bottom <= viewport || count % columns != 0) ||
        scrolled && (remaining == 0 || remaining <= columns && bottom - viewport <= viewport / 6) ||
        pointer && remaining <= last - first + 1
}

internal fun LazyGridState.nearEnd(count: Int, pointer: Boolean): Boolean {
    val info = layoutInfo
    val visible = info.visibleItemsInfo
    val last = visible.lastOrNull()
    return needsPage(count, info.totalItemsCount, info.viewportEndOffset, visible.firstOrNull()?.index ?: 0,
        last?.index ?: -1, if (last == null) 0 else last.offset.y + last.size.height,
        info.maxSpan, canScrollBackward, pointer)
}

private fun LazyListState.nearEnd(count: Int, pointer: Boolean): Boolean {
    val info = layoutInfo
    val visible = info.visibleItemsInfo
    val last = visible.lastOrNull()
    return needsPage(count, info.totalItemsCount, info.viewportEndOffset, visible.firstOrNull()?.index ?: 0,
        last?.index ?: -1, if (last == null) 0 else last.offset + last.size, 1, canScrollBackward, pointer)
}

@Composable
internal fun Modifier.autoPage(token: String?, nearEnd: (Boolean) -> Boolean, load: () -> Unit): Modifier {
    val near by rememberUpdatedState(nearEnd)
    val request by rememberUpdatedState(load)
    val available by rememberUpdatedState(token)
    LaunchedEffect(token) {
        if (token != null) {
            snapshotFlow { near(false) }.first { it }
            if (available == token) request()
        }
    }
    return pointerInput(Unit) {
        awaitPointerEventScope {
            var atEdge = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type == PointerEventType.Exit) atEdge = false
                if (event.type != PointerEventType.Move && event.type != PointerEventType.Enter) continue
                val change = event.changes.firstOrNull() ?: continue
                val bottom = change.position.y >= size.height - minOf(80.dp.toPx(), size.height / 6f)
                if (bottom && !atEdge && !change.pressed && available != null && near(true)) request()
                atEdge = bottom
            }
        }
    }
}

@Composable
internal fun PageError(message: String, retry: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(message, Modifier.weight(1f), color = palette.muted)
        Chip("再試一次", icon = 0xE72C, click = retry)
    }
}

@Composable
internal fun <T> LocalList(entries: List<T>, modifier: Modifier = Modifier, start: Int = 0, row: @Composable (T) -> Unit) {
    if (entries.isEmpty()) return
    val scroll = rememberLazyListState(start)
    Box(modifier.fillMaxWidth()) {
        LazyColumn(Modifier.fillMaxWidth().padding(end = 12.dp), state = scroll,
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(entries) { row(it) }
        }
        Box(Modifier.matchParentSize()) {
            VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
        }
    }
}

@Composable
internal fun <T> PagedColumn(
    pages: PageItems<T>, first: String, read: (String) -> Pair<List<T>, String?>,
    scroll: LazyListState = rememberLazyListState(), empty: String = "目前沒有內容",
    header: (@Composable () -> Unit)? = null, row: @Composable (T) -> Unit
) {
    val scope = rememberCoroutineScope()
    fun load() {
        if (pages.loading || (pages.initialized && pages.next == null)) return
        val cursor = pages.next
        pages.loading = true
        pages.error = ""
        scope.launch {
            try {
                val (items, next) = withContext(Dispatchers.IO) { read(cursor ?: first) }
                pages.accept(items, next, cursor != null)
            } catch (failure: Exception) {
                pages.error = failure.displayMessage()
            } finally {
                pages.loading = false
            }
        }
    }
    LaunchedEffect(pages) {
        if (!pages.initialized && pages.error.isEmpty()) load()
    }
    val count = pages.items.size + if (header == null) 0 else 1
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            LazyColumn(Modifier.fillMaxSize().padding(end = 15.dp)
                .autoPage(pages.automatic, { scroll.nearEnd(count, it) }, ::load),
                state = scroll, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (header != null) item { header() }
                items(pages.items.size) { row(pages.items[it]) }
                if (pages.items.isEmpty() && pages.initialized && pages.next == null) {
                    item { Text(empty, color = palette.muted) }
                }
            }
            VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
            if (pages.loading) LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.BottomCenter))
        }
        if (pages.error.isNotEmpty()) PageError(pages.error, ::load)
    }
}
