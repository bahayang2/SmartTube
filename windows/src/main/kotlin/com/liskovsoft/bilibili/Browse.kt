package com.liskovsoft.bilibili

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem
import com.liskovsoft.smartyoutubetv2.common.misc.DiscoveryArtwork
import com.liskovsoft.smartyoutubetv2.common.misc.PublicationTime as PublicationClock
import java.time.ZoneId
import kotlinx.coroutines.delay

internal fun publicationLabel(millis: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String? {
    return PublicationClock.format(millis, now, zone)
}

@Composable
internal fun PublicationTime(millis: Long, scale: Float = 1f) {
    if (millis <= 0) return
    var now by remember(millis) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(millis) {
        while (true) {
            delay(60_000)
            now = System.currentTimeMillis()
        }
    }
    val label = publicationLabel(millis, now) ?: return
    Text(label, color = palette.muted, fontSize = (13 * scale).sp, lineHeight = (19 * scale).sp)
}

@Composable
internal fun ChoiceMenu(choices: List<Choice>, index: Int, change: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Chip(choices[index].name, index != 0, 0xE70D) { open = true }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            choices.forEachIndexed { i, option ->
                DropdownMenuItem(text = { Text(option.name) }, onClick = { open = false; change(i) })
            }
        }
    }
}

private fun AppState.historyToggle(): ContextMenuItem? {
    val owner = signIn.currentSession() ?: return null
    val enabled = settings.reportProgress
    return ContextMenuItem(if (enabled) "暫停進度同步" else "恢復進度同步") {
        if (owner === signIn.currentSession()) setReportProgress(!enabled)
        else notify("登入狀態已變更，請重新開啟選單")
    }
}

@Composable
private fun PageHeader(app: AppState, page: Page) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(page.title, Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 25.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        when (page.section) {
            Section.SAVED -> Chip("新增收藏夾", icon = 0xE710) { app.newFolder(null) }
            Section.FOLLOWING -> Chip("關注分組", icon = 0xE716) { app.overlay = Overlay.Tags }
            Section.HISTORY -> {
                app.historyToggle()?.let { Chip(it.label, click = it.onClick) }
                Chip(if (signIn.isSigned) "清除雲端紀錄" else "清除訪客紀錄", icon = 0xE74D) {
                    if (!signIn.isSigned) app.clearGuestHistory()
                    else app.confirm("清除觀看紀錄", "將清除這個帳號在 Bilibili 的所有觀看紀錄。此操作無法復原。", "清除", true) {
                        BiliActions().clearHistory()
                        "已清除觀看紀錄"
                    }
                }
            }
            Section.QUEUE -> if (app.queue.isNotEmpty()) Chip("清空佇列") { app.queue.clear() }
            Section.CHANNEL -> {
                if (page.tab != 3) {
                    var input by remember(page.key, page.filter) { mutableStateOf(page.filter) }
                    fun submit() = app.go(page.copy(filter = input.trim()), true)
                    OutlinedTextField(input, { input = it.take(100) }, Modifier.width(208.dp).onPreviewKeyEvent {
                        if (it.type == KeyEventType.KeyDown && it.key == Key.Enter) { submit(); true } else false
                    }, singleLine = true, placeholder = { Text("搜尋投稿") },
                        trailingIcon = { Tool(0xE721, "搜尋投稿") { submit() } }, shape = palette.small)
                }
                FollowButton(app, page.key, false)
            }
            Section.GROUP -> if (page.key.matches(Regex("pgc:[0-9]+"))) FollowButton(app, page.key, true)
            else -> Unit
        }
        if (app.shelf.grid.canScrollBackward) {
            if (page.section == Section.CHANNEL) {
                Tool(0xE70E, "回到頂端 (Home)") { app.scrollToTop() }
            } else {
                Chip("回到頂端", icon = 0xE70E) { app.scrollToTop() }
            }
        }
        val shelf = app.shelf
        if (shelf.pages.loading) {
            val status = when {
                shelf.cursor != null -> "載入更多…"
                shelf.items.isNotEmpty() || shelf.groups.isNotEmpty() -> "更新中…"
                else -> "載入中…"
            }
            Text(status, color = palette.muted, fontSize = 14.sp)
        }
        Tool(0xE72C, "重新整理 (F5)") { app.refresh() }
    }
    if (page.tabs.isNotEmpty()) {
        val tabs = page.tabs
        LazyRow(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            items(tabs.size) { index ->
                Chip(tabs[index], index == page.tab) {
                    app.go(page.copy(tab = index), replace = true)
                }
            }
        }
    }
    if (page.section == Section.SEARCH && page.tab == 0) {
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceMenu(searchOrders, page.order) { app.go(page.copy(order = it), true) }
            ChoiceMenu(searchDates, page.date) { app.go(page.copy(date = it), true) }
            ChoiceMenu(searchDurations, page.duration) { app.go(page.copy(duration = it), true) }
            if (page.order != 0 || page.date != 0 || page.duration != 0) {
                Chip("清除篩選", icon = 0xE711) {
                    app.go(page.copy(order = 0, date = 0, duration = 0), replace = true)
                }
            }
        }
    }
}

@Composable
internal fun Browse(app: AppState) {
    val state = app.shelf
    val page = state.page
    val queued = page.section == Section.QUEUE
    val entries = if (queued) app.queue else state.items
    var lastPreview by remember(state) { mutableStateOf<MediaItem?>(null) }
    val pages = state.pages
    fun retry() {
        if (state.cursor != null) app.load(state, true) else app.refresh()
    }
    LaunchedEffect(state, state.revision) {
        if (!queued) app.load(state)
    }
    val automatic = pages.automatic?.takeIf { state.started && !state.paused }
    Column(Modifier.fillMaxSize()) {
        PageHeader(app, page)
        Spacer(Modifier.height(17.dp))
        when {
            state.groups.size > 1 -> Categories(app, state)
            entries.isEmpty() && !queued && (!state.started || pages.loading) -> Status("")
            entries.isEmpty() && pages.error.isNotEmpty() -> Status(pages.error, action = ::retry)
            entries.isEmpty() && state.paused -> Status(
                if (state.filteredEmpty) "已載入的影片都被篩除。" else "這幾頁沒有可顯示的影片。", "繼續載入", ::retry)
            entries.isEmpty() && automatic != null -> {
                LaunchedEffect(state, automatic) { app.load(state, true) }
                Status("")
            }
            entries.isEmpty() && !state.more -> Status(when {
                queued -> "在影片上按右鍵，即可加入播放佇列。"
                state.filteredEmpty -> "已載入的影片都被篩除。可在「設定 → 影片篩選」調整條件。"
                page.section == Section.HISTORY && !signIn.isSigned -> "沒有訪客觀看紀錄。登入後可查看 Bilibili 帳號紀錄。"
                page.section == Section.SEARCH -> "找不到符合條件的結果，請換個關鍵字或篩選條件。"
                page.section == Section.CHANNEL && page.tab != page.tabs.lastIndex && page.filter.isNotEmpty() ->
                    "找不到符合關鍵字的投稿，請換個關鍵字或清空搜尋欄。"
                else -> "目前沒有內容"
            })
            else -> Box(Modifier.weight(1f)) {
                val count = entries.size
                LazyVerticalGrid(
                    modifier = Modifier.fillMaxSize().autoPage(automatic,
                        { state.grid.nearEnd(count, it) }) { app.load(state, true) },
                    columns = GridCells.Adaptive((254 * app.settings.thumbnailPercent / 100f).dp),
                    state = state.grid, contentPadding = PaddingValues(end = 16.dp, bottom = 30.dp),
                    horizontalArrangement = Arrangement.spacedBy(17.dp), verticalArrangement = Arrangement.spacedBy(22.dp)
                ) {
                    items(entries, key = { it.identity() }) { entry ->
                        VideoCard(app, entry) { lastPreview = entry }
                    }
                }
                VerticalScrollbar(rememberScrollbarAdapter(state.grid), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
                if (pages.loading) LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.BottomCenter))
            }
        }
        if (app.settings.focusInfo && entries.isNotEmpty()) {
            val item = lastPreview?.takeIf { it in entries }
            val video = item as? BiliItem
            Column(Modifier.fillMaxWidth().height(102.dp).background(palette.panel).padding(10.dp)
                .verticalScroll(key(item) { rememberScrollState() })) {
                Text(item?.title ?: "將滑鼠移到影片上，或按 Tab 選取影片", fontWeight = FontWeight.Bold)
                if (item != null) {
                    val details = listOfNotNull(item.author, video?.viewCount?.let { "$it 次觀看" },
                        video?.likeCount?.let { "$it 讚" }).filter { it.isNotBlank() }
                    if (details.isNotEmpty()) Text(details.joinToString(" · "), color = palette.muted)
                    video?.description?.takeIf { it.isNotBlank() }?.let { Text(it) }
                }
            }
        }
        if (entries.isNotEmpty() && pages.error.isNotEmpty()) PageError(pages.error, ::retry)
        if (entries.isNotEmpty() && state.paused && pages.automatic != null) {
            Chip(if (page.section == Section.SEARCH) "後續頁面沒有可顯示的影片，繼續載入" else "後續影片已被篩除，繼續載入",
                click = ::retry)
        }
    }
}

@Composable
private fun Categories(app: AppState, shelf: Shelf) {
    val textScale = app.settings.cardTextPercent / 100f
    val cardWidth = maxOf(165 * app.settings.thumbnailPercent / 100f, 24 + 110 * textScale)
    Box {
        LazyVerticalGrid(GridCells.Adaptive(cardWidth.dp), state = shelf.grid,
            contentPadding = PaddingValues(end = 16.dp, bottom = 26.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            shelf.groups.forEach { group ->
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(group.title, fontSize = 16.sp, color = palette.muted, fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
                }
                items(group.mediaItems.orEmpty()) { item ->
                    val art = remember(item.playlistId, item.title, group.title) {
                        DiscoveryArtwork.forFolder(item.playlistId, item.title, group.title)
                    }
                    Column(Modifier.fillMaxWidth().actionSurface(idle = palette.surface, shape = palette.corners) {
                        app.open(item)
                    }) {
                        if (art != null) DiscoveryCover(art)
                        CardTitle(item.title, textScale, lines = 1,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp))
                    }
                }
            }
        }
        VerticalScrollbar(rememberScrollbarAdapter(shelf.grid), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}

private fun AppState.menu(item: MediaItem): List<ContextMenuItem> = buildList {
    val id = item.videoId
    val folder = item.playlistId
    val mid = item.channelId
    fun option(title: String, action: () -> Unit) { add(ContextMenuItem(title, action)) }
    option(if (id == null) "開啟" else "播放") { open(item) }
    if (!id.isNullOrEmpty()) {
        if (!item.isLive && !item.isUpcoming && BiliItem.isOnDemand(id)) {
            option("從頭播放") {
                play(PlayRequest(id, item.title, item, resume = 0.0, attempt = (playing?.attempt ?: -1) + 1))
            }
        }
        option("無痕播放") { play(PlayRequest(id, item.title, item, incognito = true)) }
        val current = playing
        if (current?.matches(id) != true && (current != null || queue.isNotEmpty()) &&
            queue.firstOrNull { current?.matches(it.videoId) != true }?.videoId != id) {
            option(if (playing == null) "移到佇列最前面" else "排在下一部") { enqueue(item, next = true) }
        }
        val queued = queuedItem(id)
        if (queued != null) option("從播放佇列移除") { queue.remove(queued) }
        else option("加入播放佇列") { enqueue(item) }
        if (shelf.page.section == Section.HISTORY && account == null) {
            option("移除這筆訪客紀錄") { removeGuestHistory(item) }
        }
        historyToggle()?.let { add(it) }
        if (!item.isLive) {
            if (BiliItem.isArchive(id)) option("標記為已觀看") { markWatched(item) }
            option("影片詳情與留言") { overlay = Overlay.Detail(id, item.title) }
            option("收藏與稍後再看") { if (signIn.isSigned) overlay = Overlay.Save(id) else login() }
            if (folder != null && (folder == BiliLibrary.LATER || BiliItem.numeric(folder))) {
                option("從此清單移除") {
                    confirm("從清單移除", item.title, "移除", true) {
                        BiliFavorites().change(folder, id, false)
                        "已從清單移除"
                    }
                }
            }
        }
        option("複製連結") { copyLink(id) }
        if (!item.feedbackToken.isNullOrBlank()) option("不感興趣") {
            confirm("不感興趣", item.title, "送出", true) { BiliInteraction().notInterested(id, item.feedbackToken) }
        }
    } else if (BiliItem.numeric(folder) && shelf.page.section == Section.SAVED) {
        option("重新命名") {
            overlay = Overlay.Prompt("重新命名收藏夾", "輸入新的名稱", "儲存", item.title) { name ->
                edit(true) { BiliFavorites().rename(folder, name); "已儲存名稱" }
            }
        }
        option("刪除收藏夾") {
            confirm("刪除收藏夾", "要刪除「${item.title}」及內含的所有收藏紀錄嗎？此操作無法復原。", "刪除", true) {
                BiliFavorites().delete(folder)
                "已刪除收藏夾"
            }
        }
    }
    if (BiliItem.numeric(mid)) option("開啟 UP 主空間") {
        val name = item.author?.takeIf { it.isNotBlank() } ?: if (id == null) item.title else "UP 主空間 · $mid"
        go(Page(Section.CHANNEL, mid, name))
    } else if (id != null && BiliItem.isArchive(id)) option("開啟 UP 主空間") {
        openUploader(id)
    }
}

@Composable
internal fun CardTitle(title: String, scale: Float, lines: Int, minLines: Int = 1, modifier: Modifier = Modifier) {
    Text(title, modifier, maxLines = lines, minLines = minLines, fontSize = (15 * scale).sp,
        lineHeight = (21 * scale).sp, fontWeight = FontWeight.SemiBold, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun CardMetadata(author: String, published: Long, scale: Float) {
    if (author.isBlank() && published <= 0) return
    Column(Modifier.padding(start = 16.dp, end = 12.dp, top = 4.dp, bottom = 10.dp)) {
        if (author.isNotBlank()) Text(author, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = palette.muted, fontSize = (14 * scale).sp, lineHeight = (20 * scale).sp)
        PublicationTime(published, scale)
    }
}

internal fun MediaItem.shouldDim(enabled: Boolean) = enabled && videoId != null && percentWatched >= 90

@Composable
private fun VideoCard(app: AppState, item: MediaItem, preview: () -> Unit) {
    val scale = app.settings.cardTextPercent / 100f
    var menuOpen by remember { mutableStateOf(false) }
    val isCollection = item.videoId.isNullOrEmpty()
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }
    val active = hovered || focused || menuOpen
    if (app.settings.focusInfo && active) {
        LaunchedEffect(item, hovered, focused) { preview() }
    }
    val actions = { app.menu(item) }
    ContextMenuArea(items = actions) {
        Column(Modifier.fillMaxWidth().hoverable(interaction).onFocusChanged { focused = it.hasFocus }
            .alpha(if (!active && item.shouldDim(app.settings.dimWatched)) 0.55f else 1f)
            .actionSurface(shape = palette.corners) { app.open(item) }) {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(palette.corners)) {
                val zoom = if (active && !isCollection) app.settings.focusPercent / 100f else 1f
                val art = Modifier.fillMaxSize().scale(zoom)
                val part = BiliItem.partLabel(item.videoId, item.title, item.cardImageUrl)
                if (part == null) Artwork(item.cardImageUrl, art, icon = if (isCollection) 0xE8B7 else 0xE768)
                else Box(art.background(palette.highlight), contentAlignment = Alignment.Center) {
                    Text(part, color = palette.focus, fontSize = 28.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
                val badge = when {
                    item.isLive -> "直播中"
                    item.durationMs > 0 -> clockText(item.durationMs / 1000)
                    else -> item.badgeText.orEmpty()
                }
                if (badge.isNotEmpty()) {
                    Text(badge, Modifier.align(Alignment.BottomEnd).padding(8.dp).clip(RoundedCornerShape(5.dp))
                        .background(if (item.isLive) Color(0xffc82058) else Color.Black.copy(alpha = 0.76f))
                        .padding(horizontal = 7.dp, vertical = 2.dp), color = Color.White, fontSize = (12 * scale).sp,
                        lineHeight = (17 * scale).sp, maxLines = 1, fontWeight = FontWeight.Medium)
                }
                if (item.percentWatched > 0 && !item.isLive) {
                    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(item.percentWatched.coerceAtMost(100) / 100f)
                        .height(4.dp).background(Color(0xffff538e)))
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp, start = 3.dp)) {
                val lines = app.settings.titleLines
                CardTitle(item.title.orEmpty(), scale, lines, if (isCollection) 1 else minOf(2, lines), Modifier.weight(1f))
                Box {
                    Tool(0xE712, "更多操作") { menuOpen = true }
                    DropdownMenu(menuOpen, onDismissRequest = { menuOpen = false }) {
                        actions().forEach { command ->
                            DropdownMenuItem(text = { Text(command.label) }, onClick = {
                                menuOpen = false
                                command.onClick()
                            })
                        }
                    }
                }
            }
            val published = if (isCollection || item.isLive) 0L else item.publishedDate
            CardMetadata(item.author?.takeIf { it.isNotBlank() }
                ?: if (published > 0) "" else item.secondTitle?.toString().orEmpty(), published, scale)
        }
    }
}
