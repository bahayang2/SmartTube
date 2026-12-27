package com.liskovsoft.bilibili

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.*
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem
import com.liskovsoft.mediaserviceinterfaces.oauth.Account
import com.liskovsoft.smartyoutubetv2.common.misc.DesktopHandoff
import kotlinx.coroutines.*
import kotlinx.coroutines.swing.Swing
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection

internal class DeskSettings {
    private val prefs = BiliPlatform("desktop")
    private fun read(key: String, fallback: Boolean) = prefs.getString(key, fallback.toString()).toBoolean()
    var theme by mutableIntStateOf(prefs.getString("theme", "0").toIntOrNull()?.coerceIn(themes.indices) ?: 0)
    var history by mutableStateOf(read("history", true))
    var localProgress by mutableStateOf(read("guest_progress", true))
    var reportProgress by mutableStateOf(read("report", true))
    var hardware by mutableStateOf(read("hardware", true))
    var danmaku by mutableStateOf(read("danmaku", true))
    var autoplay by mutableStateOf(read("autoplay", false))
    var compact by mutableStateOf(read("compact", false))
    var volume by mutableIntStateOf(prefs.getString("volume", "50").toIntOrNull()?.coerceIn(0, 100) ?: 50)
    var resolution by mutableIntStateOf(prefs.getString("resolution", "1080").toIntOrNull() ?: 1080)
    var speed by mutableStateOf(prefs.getString("speed", "1").toDoubleOrNull()?.takeIf { it in 0.25..3.0 } ?: 1.0)

    init {
        BiliSearch.setHistoryEnabled(history)
    }

    fun save(key: String, value: Any) {
        prefs.putString(key, value.toString())
    }
}

internal sealed interface Overlay {
    data object Accounts : Overlay
    data object Pairing : Overlay
    data class Link(val title: String, val url: String) : Overlay
    data object Login : Overlay
    data object Qr : Overlay
    data object Web : Overlay
    data class Save(val id: String) : Overlay
    data class Thread(val key: String, val title: String) : Overlay
    data class Detail(val id: String, val title: String) : Overlay
    data class Prompt(val title: String, val details: String, val button: String, val initial: String? = null,
                      val submit: (String) -> Unit) : Overlay
    data object Tags : Overlay
}

internal class Shelf(val page: Page) {
    val grid = LazyGridState()
    var groups by mutableStateOf<List<MediaGroup>>(emptyList())
    var items by mutableStateOf<List<MediaItem>>(emptyList())
    var cursor by mutableStateOf<MediaGroup?>(null)
    var error by mutableStateOf("")
    var loading by mutableStateOf(false)
    var started = false
    var revision by mutableIntStateOf(0)
    val more get() = cursor?.nextPageKey != null

    fun accept(blocks: List<MediaGroup>, append: Boolean) {
        if (!append) groups = blocks
        val group = blocks.singleOrNull()
        val added = group?.mediaItems.orEmpty()
        items = if (append) {
            val keys = items.mapTo(HashSet()) { it.identity() }
            items + added.filter { keys.add(it.identity()) }
        } else added
        cursor = group?.takeUnless { append && it.nextPageKey == cursor?.nextPageKey }
    }
}

internal class AppState {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Swing)
    private val writes = Dispatchers.IO.limitedParallelism(1)
    private val progressWrites = Dispatchers.IO.limitedParallelism(1)
    private var lastProgress: Job? = null
    val settings = DeskSettings()
    val handoff = DesktopHandoff(this)
    val queue = mutableStateListOf<MediaItem>()
    private val backstack = ArrayDeque<Shelf>()
    var shelf by mutableStateOf(Shelf(Page()))
        private set
    var canGoBack by mutableStateOf(false)
    var search by mutableStateOf("")
    var overlay by mutableStateOf<Overlay?>(null)
    var playing by mutableStateOf<PlayRequest?>(null)
    var account by mutableStateOf<Account?>(signIn.selectedAccount, referentialEqualityPolicy())
    var accountEpoch by mutableIntStateOf(0)
    var notice by mutableStateOf("")
    var updating by mutableStateOf(false)
    private var noticeJob: Job? = null
    private var loading: Job? = null
    private var pendingPage: Page? = null
    private var resolvingLink: Job? = null

    private var lastWrite: Job? = null
    private var expiry: Job? = null

    init {
        signIn.addOnAccountChange(::accountChanged)
        watchExpiration()
    }

    private fun watchExpiration() {
        expiry?.cancel()
        if (account == null) return
        expiry = scope.launch {
            while (isActive) {
                val session = signIn.currentSession() ?: break
                delay((session.expiresAt - System.currentTimeMillis()).coerceIn(1L, 30_000L))
            }
            if (isActive) accountChanged(null)
        }
    }

    private fun accountChanged(selected: Account?) {
        handoff.stop()
        BiliHttp.clear()
        clearCovers()
        account = selected
        watchExpiration()
        accountEpoch++
        overlay = null
        playing = null
        queue.clear()
        search = ""
        backstack.clear()
        val resume = if (selected != null) pendingPage else null
        pendingPage = null
        switch(Shelf(resume ?: Page()))
        notify(if (selected == null) "已切換至訪客模式" else "正在使用 ${selected.name}")
    }

    fun notify(text: String) {
        noticeJob?.cancel()
        notice = text
        noticeJob = scope.launch {
            delay(4200)
            notice = ""
        }
    }

    fun persist(key: String, value: Any) = writeLocal { settings.save(key, value) }

    private fun writeLocal(done: (() -> Unit)? = null, write: () -> Unit) {
        lastWrite = scope.launch(writes) {
            try {
                write()
                if (done != null) withContext(Dispatchers.Swing) { done() }
            } catch (failure: Exception) {
                withContext(Dispatchers.Swing) { notify(failure.displayMessage()) }
            }
        }
    }

    fun writeProgress(write: () -> Unit): Job =
        scope.launch(progressWrites) { write() }.also { lastProgress = it }

    suspend fun shutdown() {
        handoff.stop()
        dismiss()
        lastWrite?.join()
        withTimeoutOrNull(2_000L) { lastProgress?.join() }
        scope.cancel()
    }

    fun removeSearch(value: String?, done: () -> Unit) {
        val owner = signIn.mid()
        writeLocal({ if (owner == signIn.mid()) done() }) { BiliSearch.update(owner, value, false) }
    }

    fun clearGuestHistory() {
        overlay = Overlay.Prompt("清除訪客觀看紀錄", "只清除此電腦的訪客紀錄。正在播放的影片可能再次加入紀錄。", "清除") {
            writeLocal({
                if (shelf.page.section == Section.HISTORY && account == null) refresh()
                notify("已清除訪客觀看紀錄")
            }, GuestHistory::clear)
        }
    }

    fun login(target: Page? = null) {
        pendingPage = target
        overlay = Overlay.Login
    }

    fun dismiss() {
        if (overlay === Overlay.Pairing && !handoff.paired) handoff.stop()
        pendingPage = null
        overlay = null
    }

    fun go(page: Page, replace: Boolean = false) {
        if (page.loginRequired && !signIn.isSigned) {
            login(page)
            return
        }
        if (page == shelf.page) {
            refresh()
            return
        }
        if (!replace) {
            if (backstack.size >= 12) backstack.removeFirst()
            backstack.addLast(shelf)
        }
        switch(Shelf(page))
    }

    private fun switch(next: Shelf) {
        if (shelf.loading) {
            shelf.loading = false
            if (shelf.items.isEmpty()) shelf.started = false
        }
        loading?.cancel()
        resolvingLink?.cancel()
        shelf = next
        if (next.page.section == Section.HISTORY && account == null) next.started = false
        canGoBack = backstack.isNotEmpty()
        overlay = null
        if (shelf.page.section == Section.SEARCH) search = shelf.page.key
    }

    fun back() {
        when {
            overlay != null -> dismiss()
            backstack.isNotEmpty() -> switch(backstack.removeLast())
            shelf.page.section != Section.HOME -> switch(Shelf(Page()))
        }
    }

    fun refresh() {
        val current = shelf
        loading?.cancel()
        current.started = false
        current.loading = false
        current.revision++
    }

    fun load(append: Boolean = false) {
        val current = shelf
        if (current.loading || (append && !current.more) || (!append && current.started)) return
        val owner = signIn.currentSession()
        current.started = true
        current.loading = true
        current.error = ""
        val last = current.cursor
        loading = scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    if (append) listOfNotNull(content.continueGroup(last)) else current.page.load()
                }
                if (current !== shelf || signIn.currentSession() !== owner) return@launch
                current.accept(result, append)
                if (!append) current.grid.scrollToItem(0)
            } catch (failure: Exception) {
                current.error = failure.displayMessage()
            } finally {
                if (isActive) current.loading = false
            }
        }
    }

    fun search() {
        resolvingLink?.cancel()
        val input = search.trim()
        if (input.isEmpty()) return
        val uri = shareUri(input)
        when {
            uri?.host.equals("b23.tv", true) -> {
                resolvingLink = scope.launch {
                    try {
                        val location = withContext(Dispatchers.IO) { requireNotNull(uri).expandShortLink() }
                        if (search.trim() == input) openLink(location)
                    } catch (failure: Exception) {
                        notify(failure.displayMessage())
                    }
                }
            }
            input.contains("://") || PlayRequest.parse(input) != null -> openLink(input)
            else -> go(Page(Section.SEARCH, input, "搜尋「$input」"))
        }
    }

    private fun openLink(input: String) {
        PlayRequest.parse(input)?.let { play(it); return }
        shareUri(input)?.page()?.let { go(it); return }
        notify("無法辨識此連結，請貼上 Bilibili 的影片或頁面網址。")
    }

    fun open(item: MediaItem) {
        item.page()?.let { go(it); return }
        val id = item.videoId
        if (id.isNullOrBlank()) notify("找不到可開啟的項目")
        else play(PlayRequest(id, item.title, item))
    }

    fun play(request: PlayRequest) {
        resolvingLink?.cancel()
        overlay = null
        playing = request
    }

    fun enqueue(item: MediaItem) {
        if (queue.none { it.videoId == item.videoId }) {
            queue.add(item)
            notify("已加入播放佇列")
        } else notify("已在播放佇列中")
    }

    fun next() {
        val current = playing ?: return
        queue.removeAll { it.videoId == current.id }
        val next = queue.firstOrNull() ?: shelf.items.dropWhile { it.videoId != current.id }.drop(1)
            .firstOrNull { !it.videoId.isNullOrBlank() && !it.isLive }
        if (next == null) notify("已到播放清單結尾") else open(next)
    }

    fun copyLink(id: String) = scope.launch {
        val url = try {
            withContext(Dispatchers.IO) { shareUrl(id) }
        } catch (failure: Exception) {
            notify(failure.displayMessage())
            return@launch
        }
        try {
            Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(url), null)
            notify("已複製連結")
        } catch (error: IllegalStateException) {
            notify("剪貼簿暫時無法使用")
        }
    }

    internal fun shareUrl(id: String): String = when {
            id.startsWith("live:") -> "https://live.bilibili.com/" + id.substringAfter(':')
            id.startsWith("ep:") -> "https://www.bilibili.com/bangumi/play/ep" + id.substringAfter(':')
            else -> {
                val part = if (':' in id) BiliVideoDetails.load(id).index + 1 else 1
                check(part > 0) { "無法確認影片分 P" }
                "https://www.bilibili.com/video/" + BiliVideoDetails.bvid(id) + if (part > 1) "?p=$part" else ""
            }
        }

    fun changeAccount(task: () -> Unit) {
        if (updating) return
        updating = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) { task() }
                overlay = null
            } catch (error: Exception) {
                notify(error.displayMessage())
            } finally {
                updating = false
            }
        }
    }

    fun edit(reload: Boolean = false, done: () -> Unit = {}, operation: () -> String) {
        val login = signIn.currentSession()
        if (login == null) { this.login(); return }
        if (updating) { notify("請等候上一個操作完成"); return }
        updating = true
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    check(login === signIn.currentSession()) { "登入狀態已變更" }
                    operation()
                }
                if (login === signIn.currentSession()) {
                    notify(result)
                    if (reload) refresh()
                    done()
                }
            } catch (error: Exception) {
                notify(error.displayMessage())
            } finally {
                updating = false
            }
        }
    }

    fun confirm(title: String, text: String, button: String = "確認", reload: Boolean = false, action: () -> String) {
        if (!signIn.isSigned) { login(); return }
        overlay = Overlay.Prompt(title, "帳號 ${account?.name}（UID ${signIn.mid()}）\n$text", button) {
            edit(reload, operation = action)
        }
    }
}
