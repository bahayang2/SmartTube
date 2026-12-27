package com.liskovsoft.bilibili

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem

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

@Composable
private fun PageHeader(app: AppState, page: Page) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(page.title, Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 25.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        when (page.section) {
            Section.SAVED -> Chip("新增收藏夾", icon = 0xE710) { app.newFolder(null) }
            Section.FOLLOWING -> Chip("關注分組", icon = 0xE716) { app.overlay = Overlay.Tags }
            Section.HISTORY -> Chip(if (signIn.isSigned) "清除雲端紀錄" else "清除訪客紀錄", icon = 0xE74D) {
                if (!signIn.isSigned) app.clearGuestHistory()
                else app.confirm("清除觀看紀錄", "將清除這個帳號在 Bilibili 的所有觀看紀錄。此操作無法復原。", "清除", true) {
                    BiliActions().clearHistory()
                    "已清除觀看紀錄"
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
        Tool(0xE72C, "重新整理") { app.refresh() }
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
        }
    }
}

@Composable
internal fun Browse(app: AppState) {
    val state = app.shelf
    val page = state.page
    val queued = page.section == Section.QUEUE
    val entries = if (queued) app.queue else state.items
    LaunchedEffect(state, state.revision) {
        if (!queued) app.load()
    }
    Column(Modifier.fillMaxSize()) {
        PageHeader(app, page)
        Spacer(Modifier.height(17.dp))
        when {
            state.groups.size > 1 -> Categories(app, state)
            entries.isEmpty() && state.loading -> Status("")
            entries.isEmpty() && state.error.isNotEmpty() -> Status(state.error) { app.refresh() }
            entries.isEmpty() && !state.more -> Status(when {
                queued -> "在影片上按右鍵，即可加入播放佇列。"
                page.section == Section.HISTORY && !signIn.isSigned -> "沒有訪客觀看紀錄。登入後可查看 Bilibili 帳號紀錄。"
                page.section == Section.SEARCH -> "找不到符合條件的結果，請換個關鍵字或篩選條件。"
                else -> "目前沒有內容"
            })
            else -> Box(Modifier.fillMaxSize()) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(if (app.settings.compact) 203.dp else 254.dp),
                    state = state.grid, contentPadding = PaddingValues(end = 16.dp, bottom = 30.dp),
                    horizontalArrangement = Arrangement.spacedBy(17.dp), verticalArrangement = Arrangement.spacedBy(22.dp)
                ) {
                    itemsIndexed(entries, key = { i, entry -> "$i-" + entry.identity() }) { _, entry ->
                        VideoCard(app, entry)
                    }
                    if (state.more || state.loading || state.error.isNotBlank()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically) {
                                if (state.loading) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                                else {
                                    if (state.error.isNotBlank()) Text(state.error, Modifier.weight(1f), color = palette.muted)
                                    Chip(if (state.error.isBlank()) "載入更多" else "再試一次", icon = 0xE70D) {
                                        if (state.more) app.load(true) else app.refresh()
                                    }
                                }
                            }
                        }
                    }
                }
                VerticalScrollbar(rememberScrollbarAdapter(state.grid), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
            }
        }
    }
}

@Composable
private fun Categories(app: AppState, shelf: Shelf) {
    Box {
        LazyVerticalGrid(GridCells.Adaptive(165.dp), state = shelf.grid,
            contentPadding = PaddingValues(end = 16.dp, bottom = 26.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            shelf.groups.forEach { group ->
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(group.title, fontSize = 16.sp, color = palette.muted, fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
                }
                items(group.mediaItems.orEmpty()) { item ->
                    Row(Modifier.fillMaxWidth().height(66.dp).actionSurface(idle = palette.surface) { app.open(item) }
                        .padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(item.title, Modifier.weight(1f), fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Glyph(0xE76C, 13, palette.focus)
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
        if (queue.any { it.videoId == id }) option("從播放佇列移除") { queue.removeAll { it.videoId == id } }
        else option("加入播放佇列") { enqueue(item) }
        if (!item.isLive) {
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
        go(Page(Section.CHANNEL, mid, item.author?.takeIf { it.isNotBlank() } ?: item.title))
    }
}

@Composable
private fun VideoCard(app: AppState, item: MediaItem) {
    var menuOpen by remember { mutableStateOf(false) }
    val isCollection = item.videoId.isNullOrEmpty()
    val actions = { app.menu(item) }
    ContextMenuArea(items = actions) {
        Column(Modifier.fillMaxWidth().actionSurface(shape = palette.corners) { app.open(item) }) {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(palette.corners)) {
                Artwork(item.cardImageUrl, Modifier.fillMaxSize(), icon = if (isCollection) 0xE8B7 else 0xE768)
                val badge = when {
                    item.isLive -> "直播中"
                    item.durationMs > 0 -> clockText(item.durationMs / 1000)
                    else -> item.badgeText.orEmpty()
                }
                if (badge.isNotEmpty()) {
                    Text(badge, Modifier.align(Alignment.BottomEnd).padding(8.dp).clip(RoundedCornerShape(5.dp))
                        .background(if (item.isLive) Color(0xffc82058) else Color.Black.copy(alpha = 0.76f))
                        .padding(horizontal = 7.dp, vertical = 2.dp), color = Color.White, fontSize = 12.sp,
                        lineHeight = 17.sp, maxLines = 1, fontWeight = FontWeight.Medium)
                }
                if (item.percentWatched > 0 && !item.isLive) {
                    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(item.percentWatched.coerceAtMost(100) / 100f)
                        .height(4.dp).background(Color(0xffff538e)))
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp, start = 3.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(item.title.orEmpty(), maxLines = 2, minLines = if (isCollection) 1 else 2, fontSize = 15.sp,
                        lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, overflow = TextOverflow.Ellipsis)
                    val author = item.author?.takeIf { it.isNotBlank() } ?: item.secondTitle?.toString().orEmpty()
                    if (author.isNotBlank()) Text(author, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = palette.muted.copy(alpha = 0.86f), fontSize = 13.sp,
                        modifier = Modifier.padding(top = 4.dp))
                }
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
        }
    }
}
