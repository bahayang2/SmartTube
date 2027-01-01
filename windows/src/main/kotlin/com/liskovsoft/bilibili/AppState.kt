package com.liskovsoft.bilibili

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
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
    var rememberShortVideos by mutableStateOf(read("rememberShortVideos", true))
    private fun scale(key: String, fallback: Int) =
        prefs.getString(key, "").toIntOrNull()?.coerceIn(75, 200) ?: fallback
    var thumbnailPercent by mutableIntStateOf(scale("thumbnailPercent", if (read("compact", false)) 80 else 100))
    var cardTextPercent by mutableIntStateOf(scale("cardTextPercent", 100))
    var titleLines by mutableIntStateOf(prefs.getString("titleLines", "2").toIntOrNull()?.coerceIn(1, 4) ?: 2)
    var largeSidebar by mutableStateOf(read("largeSidebar", false))
    var dimWatched by mutableStateOf(read("dimWatched", false))
    var focusInfo by mutableStateOf(read("focusInfo", false))
    var focusPercent by mutableIntStateOf(prefs.getString("focusPercent", "100").toIntOrNull()?.coerceIn(100, 130) ?: 100)
    var videoFilters by mutableStateOf(DesktopVideoFilters.decode(prefs.getString("video_filters", "[]")))
    var volume by mutableIntStateOf(prefs.getString("volume", "50").toIntOrNull()?.coerceIn(0, 100) ?: 50)
    var resolution by mutableIntStateOf(prefs.getString("resolution", "1080").toIntOrNull() ?: 1080)
    var speed by mutableStateOf(prefs.getString("speed", "1").toDoubleOrNull()?.takeIf { it in speeds } ?: 1.0)

    init {
        BiliSearch.setHistoryEnabled(history)
    }

    fun save(key: String, value: Any) {
        prefs.putString(key, value.toString())
    }

    fun channelGroupKey(owner: String) = "hideChannelGroup_${owner.ifEmpty { "guest" }}"
    fun channelGroupHidden(owner: String) = read(channelGroupKey(owner), false)

    fun shortcuts(owner: String) = DesktopSearchShortcuts(owner, prefs.getString(DesktopSearchShortcuts.key(owner), ""))

    fun saveShortcuts(before: DesktopSearchShortcuts, queries: List<String>, owner: String) {
        val key = DesktopSearchShortcuts.key(owner)
        // BiliPlatform caches reads per instance. Compare and write under its shared monitor.
        synchronized(BiliPlatform::class.java) {
            check(before.owner == owner && BiliPlatform("desktop").getString(key, "") == before.original) {
                "清單已變更，請再試一次"
            }
            save(key, queries.joinToString("\n"))
        }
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

internal class Shelf(val page: Page, initialFilters: DesktopVideoFilters = DesktopVideoFilters.NONE,
                     val shortcut: Boolean = false) {
    val grid = LazyGridState()
    val pages = PageItems<MediaItem> { it.identity() }
    var groups by mutableStateOf<List<MediaGroup>>(emptyList())
    private var filters by mutableStateOf(initialFilters)
    private val visible = mutableStateListOf<MediaItem>()
    private var filteredPages by mutableIntStateOf(0)
    val items get() = if (filters.enabled) visible else pages.items
    val filteredEmpty get() = items.isEmpty() && pages.items.isNotEmpty()
    val paused get() = more && filteredPages >= 5
    var cursor: MediaGroup? = null
    var started by mutableStateOf(false)
    var revision by mutableIntStateOf(0)
    val more get() = pages.next != null

    fun applyFilters(next: DesktopVideoFilters) {
        if (filters === next) return
        filters = next
        filteredPages = 0
        visible.clear()
        if (filters.enabled) visible.addAll(pages.items.filterNot(filters::hides))
        if (pages.initialized) grid.requestScrollToItem(0)
    }

    fun removeHistory(id: String) {
        pages.items.removeAll { it.videoId == id }
        visible.removeAll { it.videoId == id }
    }

    fun markWatched(id: String) {
        for (rows in listOf(pages.items, visible)) {
            val index = rows.indexOfFirst { it.videoId == id && it.percentWatched != 100 }
            if (index >= 0) rows[index] = object : MediaItem by rows[index] {
                override fun getPercentWatched() = 100
                override fun getStartTimeSeconds() = 0
            }
        }
    }

    fun accept(blocks: List<MediaGroup>, append: Boolean) {
        if (!append) groups = blocks
        val group = blocks.singleOrNull()
        // Deduplicate and detect stuck cursors on raw pages, not on locally filtered results.
        val start = if (append) pages.items.size else 0
        val search = page.section == Section.SEARCH
        pages.accept(group?.mediaItems.orEmpty(), group?.nextPageKey, append, allowEmpty = search)
        cursor = group?.takeIf { more }
        if (!filters.enabled && !search) return
        if (!append) visible.clear()
        val rows = pages.items.subList(start, pages.items.size)
        val fresh = if (filters.enabled) rows.filterNot(filters::hides) else rows
        if (filters.enabled) visible.addAll(fresh)
        // As on Android, try four more pages. Keep the cursor for an explicit continuation.
        filteredPages = if (fresh.isNotEmpty()) 0 else if (!append || filteredPages >= 5) 1 else filteredPages + 1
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
    fun previewVideo() = backstack.asReversed().firstNotNullOfOrNull { shelf ->
        shelf.items.firstOrNull { !it.videoId.isNullOrBlank() }
    } ?: queue.firstOrNull()
    var shelf by mutableStateOf(Shelf(Page(), settings.videoFilters))
        private set
    private var hasPreviousPage by mutableStateOf(false)
    var socialDetail by mutableStateOf<SocialDetail?>(null)
    val canGoBack get() = hasPreviousPage || socialDetail != null
    val searchField = TextFieldState()
    var search: String
        get() = searchField.text.toString()
        set(value) { searchField.setTextAndPlaceCursorAtEnd(value) }
    var overlay by mutableStateOf<Overlay?>(null)
    private val played = ArrayDeque<PlayRequest>()
    private var currentRequest by mutableStateOf<PlayRequest?>(null)
    var playing: PlayRequest?
        get() = currentRequest
        set(value) {
            if (value == null) played.clear()
            currentRequest = value
        }
    var account by mutableStateOf<Account?>(signIn.selectedAccount, referentialEqualityPolicy())
    var accountEpoch by mutableIntStateOf(0)
    var shortcuts by mutableStateOf(settings.shortcuts(signIn.mid()))
        private set
    var channelGroupHidden by mutableStateOf(settings.channelGroupHidden(signIn.mid()))
        private set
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
        val owner = signIn.mid()
        shortcuts = settings.shortcuts(owner)
        channelGroupHidden = settings.channelGroupHidden(owner)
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

    fun hideChannelGroup(hidden: Boolean) {
        channelGroupHidden = hidden
        persist(settings.channelGroupKey(signIn.mid()), hidden)
    }

    fun setReportProgress(enabled: Boolean) {
        settings.reportProgress = enabled
        persist("report", enabled)
    }

    fun saveShortcuts(before: DesktopSearchShortcuts, queries: List<String>) {
        if (before !== shortcuts || before.owner != signIn.mid()) {
            notify("清單已變更，請再試一次")
            return
        }
        writeLocal({
            if (shortcuts.owner == before.owner) shortcuts = settings.shortcuts(before.owner)
        }) { settings.saveShortcuts(before, queries, signIn.mid()) }
    }

    fun setVideoFilters(filters: DesktopVideoFilters) {
        settings.videoFilters = filters
        persist("video_filters", filters.encode())
    }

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

    fun markWatched(item: MediaItem) {
        val id = item.videoId ?: return
        if (item.isLive || !BiliItem.isArchive(id)) return
        val owner = signIn.currentSession()
        if (owner != null) {
            if (!settings.reportProgress) return notify("請先在設定中開啟播放進度同步")
            confirm("標記為已觀看", item.title, "標記", true) {
                check(settings.reportProgress && owner === signIn.currentSession()) { "登入狀態或同步設定已變更" }
                BiliActions(owner).markWatched(id)
                "已標記為已觀看"
            }
        } else {
            if (!settings.localProgress) return notify("請先在設定中開啟訪客觀看紀錄")
            writeLocal({
                if (signIn.currentSession() == null) {
                    shelf.markWatched(id)
                    notify("已在本機標記為已觀看")
                }
            }) {
                check(settings.localProgress && signIn.currentSession() == null) { "登入狀態或紀錄設定已變更" }
                GuestHistory.markWatched(item)
            }
        }
    }

    fun removeGuestHistory(item: MediaItem) {
        val id = item.videoId?.takeIf { it.isNotBlank() } ?: return
        if (account != null || shelf.page.section != Section.HISTORY) return
        val warning = if (playing?.matches(id) == true) "正在播放的影片可能再次加入紀錄。" else ""
        overlay = Overlay.Prompt("移除這筆訪客紀錄", "「${item.title}」\n只會移除此影片在本機的觀看紀錄與進度。$warning", "移除") {
            writeLocal({
                if (account == null && shelf.page.section == Section.HISTORY) {
                    if (shelf.pages.loading) refresh() else shelf.removeHistory(id)
                }
                notify("已移除這筆訪客紀錄")
            }) { GuestHistory.remove(id) }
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

    fun openShortcut(query: String) {
        if (shortcuts.owner != signIn.mid() || query !in shortcuts.queries) return
        resolvingLink?.cancel()
        search = query
        navigate(Page(Section.SEARCH, query, "搜尋「$query」"), replace = false, shortcut = true)
    }

    fun go(page: Page, replace: Boolean = false) {
        val refining = replace && shelf.shortcut && page.section == Section.SEARCH && page.key == shelf.page.key
        navigate(page, replace, shortcut = refining)
    }

    private fun navigate(page: Page, replace: Boolean, shortcut: Boolean) {
        if (page.loginRequired && !signIn.isSigned) {
            login(page)
            return
        }
        if (page == shelf.page && shortcut == shelf.shortcut) {
            refresh()
            return
        }
        if (!replace) {
            if (backstack.size >= 12) backstack.removeFirst()
            backstack.addLast(shelf)
        }
        switch(Shelf(page, shortcut = shortcut))
    }

    private fun switch(next: Shelf) {
        if (shelf.pages.loading) {
            shelf.pages.loading = false
            if (shelf.cursor == null) shelf.started = false
        }
        loading?.cancel()
        resolvingLink?.cancel()
        next.applyFilters(settings.videoFilters)
        shelf = next
        if (next.page.section == Section.HISTORY && account == null) next.started = false
        hasPreviousPage = backstack.isNotEmpty()
        socialDetail = null
        overlay = null
        if (shelf.page.section == Section.SEARCH) search = shelf.page.key
    }

    fun back() {
        when {
            overlay != null -> dismiss()
            socialDetail != null -> socialDetail = null
            backstack.isNotEmpty() -> switch(backstack.removeLast())
            shelf.page.section != Section.HOME -> switch(Shelf(Page()))
        }
    }

    fun scrollToTop(): Boolean {
        val grid = shelf.grid
        if (!grid.canScrollBackward) return false
        scope.launch { grid.scrollToItem(0) }
        return true
    }

    fun refresh() {
        socialDetail?.let { it.revision++; return }
        val current = shelf
        loading?.cancel()
        current.started = false
        current.pages.loading = false
        current.revision++
    }

    fun load(current: Shelf, append: Boolean = false) {
        val pages = current.pages
        if (current !== shelf || pages.loading || (append && (!current.started || current.cursor == null)) ||
            (!append && current.started)) return
        val owner = signIn.currentSession()
        current.started = true
        pages.loading = true
        pages.error = ""
        if (!append) current.cursor = null
        val last = current.cursor
        loading = scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    when {
                        append -> listOfNotNull(content.nextDisplayPage(last))
                        current.shortcut -> with(current.page) {
                            // Match Page.load's tabs and filters, without recording sidebar visits.
                            val options = if (tab != 0) searchKinds[tab].value
                                else searchOrders[order].value or searchDates[date].value or searchDurations[duration].value
                            content.getSearch(key, options)
                        }
                        else -> current.page.load()
                    }
                }
                if (current !== shelf || signIn.currentSession() !== owner) return@launch
                current.accept(result, append)
                if (!append) current.grid.requestScrollToItem(0)
            } catch (failure: Exception) {
                if (isActive && current === shelf && signIn.currentSession() === owner) {
                    pages.error = failure.displayMessage()
                }
            } finally {
                if (isActive) pages.loading = false
            }
        }
    }

    fun search(value: String = search) {
        resolvingLink?.cancel()
        val input = value.trim()
        if (input.isEmpty()) return
        val uri = shareUri(input)
        when {
            uri != null && BiliLinks.needsResolution(uri) -> {
                val originalQuery = search.trim()
                resolvingLink = scope.launch {
                    try {
                        val location = withContext(Dispatchers.IO) { BiliLinks.resolve(uri) }
                        if (search.trim() == originalQuery) openLink(location)
                    } catch (failure: Exception) {
                        notify(failure.displayMessage())
                    }
                }
            }
            BiliLinks.isLinkInput(input) -> openLink(input)
            else -> go(Page(Section.SEARCH, input, "搜尋「$input」"))
        }
    }

    private fun openLink(input: String) {
        PlayRequest.parse(input)?.let { play(it); return }
        shareUri(input)?.page()?.let { go(it); return }
        notify("無法辨識此連結，請貼上 Bilibili 的影片或頁面網址。")
    }

    fun openUploader(id: String) {
        resolvingLink?.cancel()
        val source = overlay
        resolvingLink = scope.launch {
            try {
                val mid = withContext(Dispatchers.IO) { BiliSpace.uploader(id) }
                if (overlay === source) go(Page(Section.CHANNEL, mid, "UP 主空間 · $mid"))
            } catch (failure: Exception) {
                if (isActive && overlay === source) notify(failure.displayMessage())
            }
        }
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
        val guestHistoryPaused = !settings.localProgress && !signIn.isSigned
        val current = playing
        val next = if ((current?.incognito == true || guestHistoryPaused) && !request.incognito && request.handoff == null) {
            request.copy(incognito = true)
        } else request
        if (current == null || current.handoff != null || next.handoff != null || current.incognito != next.incognito) {
            played.clear()
        } else if ((current.id != next.id || current.part != next.part) && !current.matches(next.queueId)) {
            if (played.size >= 50) played.removeFirst()
            played.addLast(current)
        }
        playing = next
    }

    fun previous(request: PlayRequest) {
        if (playing !== request) return
        val previous = played.removeLastOrNull() ?: return notify("沒有上一部影片")
        resolvingLink?.cancel()
        overlay = null
        playing = previous.copy(resume = null, attempt = 0)
    }

    fun queuedItem(id: String): MediaItem? {
        val current = playing?.takeIf { it.matches(id) }
        return queue.firstOrNull { it.videoId == id || current?.matches(it.videoId) == true }
    }

    fun enqueue(item: MediaItem, next: Boolean = false) {
        val id = item.videoId?.takeIf { it.isNotBlank() } ?: return
        if (next) {
            val current = playing
            if (current?.matches(id) == true) { notify("這部影片正在播放"); return }
            queue.removeAll { it.videoId == id }
            queue.add(if (current?.matches(queue.firstOrNull()?.videoId) == true) 1 else 0, item)
            notify(if (playing == null) "已移到佇列最前面" else "已排在下一部")
        } else if (queuedItem(id) == null) {
            queue.add(item)
            notify("已加入播放佇列")
        } else notify("已在播放佇列中")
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
