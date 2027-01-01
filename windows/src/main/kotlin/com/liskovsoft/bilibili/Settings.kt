package com.liskovsoft.bilibili

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

internal val resolutions = listOf(Choice("最佳畫質"), Choice("最高 2160p", 2160), Choice("最高 1080p", 1080),
    Choice("最高 720p", 720), Choice("最高 480p", 480), Choice("最高 360p", 360))
internal val speeds = (1..80).map { it / 20.0 }

@Composable
private fun Option(label: String, value: Boolean, changed: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().actionSurface { changed(!value) }.padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked = value, onCheckedChange = changed)
    }
}

@Composable
private fun ScaleSlider(label: String, percent: Int, change: (Int) -> Unit, range: IntRange = 75..200, save: () -> Unit) {
    fun adjust(delta: Int) {
        change((percent + delta).coerceIn(range))
        save()
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.width(86.dp))
        Tool(0xE738, "縮小$label 5%") { adjust(-5) }
        Slider(value = percent.toFloat(), onValueChange = { change(it.roundToInt()) },
            onValueChangeFinished = save, valueRange = range.first.toFloat()..range.last.toFloat(),
            modifier = Modifier.weight(1f).semantics { contentDescription = label })
        Tool(0xE710, "放大$label 5%") { adjust(5) }
        Text("$percent%", Modifier.width(52.dp), color = palette.focus, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun Heading(label: String) {
    Text(label, Modifier.padding(top = 18.dp, bottom = 3.dp), color = palette.focus, fontSize = 17.sp,
        fontWeight = FontWeight.Bold)
}

@Composable
private fun VideoFilterSettings(app: AppState) {
    val filters = app.settings.videoFilters
    Heading("影片篩選")
    Text("套用於瀏覽、搜尋與觀看紀錄，不影響播放佇列。", color = palette.muted)
    var min by remember(filters.minMinutes) { mutableStateOf(filters.minMinutes.toString()) }
    var max by remember(filters.maxMinutes) { mutableStateOf(filters.maxMinutes.toString()) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(min, { min = it }, Modifier.weight(1f), singleLine = true,
            label = { Text("最短片長（分鐘）") }, shape = palette.small)
        OutlinedTextField(max, { max = it }, Modifier.weight(1f), singleLine = true,
            label = { Text("最長片長（分鐘）") }, shape = palette.small)
        Primary("套用片長", min != filters.minMinutes.toString() || max != filters.maxMinutes.toString()) {
            val updated = filters.withMinutes(min, max)
            if (updated == null) app.notify("請輸入非負整數，最短片長不可大於已設定的最長片長。")
            else {
                app.setVideoFilters(updated)
                min = updated.minMinutes.toString()
                max = updated.maxMinutes.toString()
            }
        }
    }
    Text("填 0 表示不限。直播和片長不明的影片只比對標題。", color = palette.muted)
    var word by remember { mutableStateOf("") }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(word, { word = it }, Modifier.weight(1f), singleLine = true,
            label = { Text("標題關鍵字黑名單（不分大小寫）") }, shape = palette.small)
        Primary("新增", word.isNotBlank()) {
            val updated = filters.add(word)
            if (updated == null) app.notify("這個關鍵字已在黑名單中")
            else {
                app.setVideoFilters(updated)
                word = ""
            }
        }
    }
    filters.keywords.forEach { keyword ->
        Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(keyword, Modifier.weight(1f))
            Tool(0xE74D, "移除關鍵字：$keyword") {
                app.overlay = Overlay.Prompt("移除關鍵字", "從黑名單移除「$keyword」？", "移除") {
                    app.setVideoFilters(app.settings.videoFilters.remove(keyword))
                }
            }
        }
    }
}

internal val shortcutManager = Page(Section.SETTINGS, "search_shortcuts", "管理自訂搜尋")

@Composable
private fun ShortcutSettings(app: AppState) {
    val shortcuts = app.shortcuts
    fun edit(index: Int, initial: String) {
        val title = if (index == -1) "新增關鍵字" else "編輯關鍵字"
        app.overlay = Overlay.Prompt(title, "輸入搜尋關鍵字（單行，最多 100 個字元）", "儲存", initial) { input ->
            try {
                app.saveShortcuts(shortcuts, shortcuts.edit(index, input))
            } catch (invalid: IllegalArgumentException) {
                app.notify(invalid.displayMessage())
                edit(index, input)
            }
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(shortcutManager.title, Modifier.weight(1f), fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Primary("新增關鍵字") { edit(-1, "") }
    }
    Text("儲存在這台電腦，僅供目前帳號使用。從側欄開啟時不會加入搜尋紀錄。", color = palette.muted)
    shortcuts.queries.forEachIndexed { index, query ->
        key(query) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(query, Modifier.weight(1f))
                TextButton(onClick = { edit(index, query) }) { Text("編輯") }
                if (index > 0) Tool(0xE70E, "上移：$query") {
                    app.saveShortcuts(shortcuts, shortcuts.move(index, index - 1))
                }
                if (index < shortcuts.queries.lastIndex) Tool(0xE70D, "下移：$query") {
                    app.saveShortcuts(shortcuts, shortcuts.move(index, index + 1))
                }
                Tool(0xE74D, "刪除：$query") {
                    app.overlay = Overlay.Prompt("刪除關鍵字", "從自訂搜尋刪除「$query」？", "刪除") {
                        app.saveShortcuts(shortcuts, shortcuts.queries - query)
                    }
                }
            }
        }
    }
}

@Composable
internal fun SettingsPage(app: AppState) {
    val data = app.settings
    val scroll = rememberScrollState()
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(end = 24.dp, bottom = 44.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (app.shelf.page == shortcutManager) {
                ShortcutSettings(app)
                return@Column
            }
            Text("設定", fontSize = 25.sp, fontWeight = FontWeight.Bold)
            Heading("桌面主題")
            themes.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { scheme ->
                        val selected = scheme == palette
                        Row(Modifier.weight(1f).height(55.dp)
                            .border(if (selected) 2.dp else 1.dp,
                                if (selected) palette.focus else palette.muted.copy(alpha = 0.18f), palette.small)
                            .background(scheme.panel, palette.small)
                            .actionSurface {
                                data.theme = themes.indexOf(scheme)
                                app.persist("theme", data.theme)
                            }.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            Box(Modifier.size(17.dp).clip(CircleShape).background(scheme.action))
                            Text(scheme.name, color = scheme.ink, maxLines = 1, fontSize = 14.sp)
                            if (selected) Glyph(0xE73E, 13, scheme.focus)
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("影片卡片", Modifier.weight(1f), color = palette.focus, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                fun applySize(thumbnail: Int, text: Int) {
                    data.thumbnailPercent = thumbnail
                    data.cardTextPercent = text
                    app.persist("thumbnailPercent", thumbnail)
                    app.persist("cardTextPercent", text)
                }
                Chip("標準 100%", data.thumbnailPercent == 100 && data.cardTextPercent == 100) { applySize(100, 100) }
                Chip("大螢幕", data.thumbnailPercent == 150 && data.cardTextPercent == 135) { applySize(150, 135) }
            }
            ScaleSlider("縮圖大小", data.thumbnailPercent, { data.thumbnailPercent = it }) {
                app.persist("thumbnailPercent", data.thumbnailPercent)
            }
            ScaleSlider("文字大小", data.cardTextPercent, { data.cardTextPercent = it }) {
                app.persist("cardTextPercent", data.cardTextPercent)
            }
            Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("標題行數", Modifier.width(86.dp))
                for (lines in 1..4) {
                    Chip("$lines 行", data.titleLines == lines) {
                        data.titleLines = lines
                        app.persist("titleLines", lines)
                    }
                }
            }
            val sample = remember(app.shelf) { app.previewVideo() }
            val scale = data.cardTextPercent / 100f
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Artwork(sample?.cardImageUrl, Modifier.width((1.28f * data.thumbnailPercent).dp)
                    .aspectRatio(16f / 9f).clip(palette.small), icon = 0xE768)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("縮放預覽", color = palette.focus, fontSize = 13.sp)
                    CardTitle(sample?.title ?: "一起去山上看星空", scale, data.titleLines)
                    CardAuthor(sample?.author ?: "影片作者", scale)
                    if (sample != null && !sample.isLive) PublicationTime(sample.publishedDate, scale)
                }
            }
            ScaleSlider("焦點放大", data.focusPercent, { data.focusPercent = it }, 100..130) {
                app.persist("focusPercent", data.focusPercent)
            }
            Option("滑鼠停留或鍵盤聚焦時顯示影片資訊", data.focusInfo) {
                data.focusInfo = it
                app.persist("focusInfo", it)
            }
            Option("調暗已觀看 90% 以上的影片卡片", data.dimWatched) {
                data.dimWatched = it
                app.persist("dimWatched", it)
            }
            Heading("側欄")
            Option("隱藏「主題與服務」", app.channelGroupHidden, app::hideChannelGroup)
            Option("放大側欄文字與圖示", data.largeSidebar) {
                data.largeSidebar = it
                app.persist("largeSidebar", it)
            }
            VideoFilterSettings(app)
            Heading("播放")
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("預設畫質", Modifier.weight(1f))
                ChoiceMenu(resolutions, resolutions.indexOfFirst { it.value == data.resolution }.coerceAtLeast(0)) {
                    data.resolution = resolutions[it].value
                    app.persist("resolution", data.resolution)
                }
            }
            Option("啟用硬體解碼（下次啟動播放器生效）", data.hardware) { data.hardware = it; app.persist("hardware", it) }
            Option("顯示彈幕", data.danmaku) { data.danmaku = it; app.persist("danmaku", it) }
            Option("自動播放下一部", data.autoplay) { data.autoplay = it; app.persist("autoplay", it) }
            Option("記住短片（少於 5 分鐘）的播放位置", data.rememberShortVideos) {
                data.rememberShortVideos = it
                app.persist("rememberShortVideos", it)
            }
            Heading("帳號與隱私")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(app.account?.name ?: "訪客", icon = 0xE77B) { app.overlay = Overlay.Accounts }
                Chip("登入其他帳號") { app.login() }
            }
            Option("在此電腦記住搜尋紀錄", data.history) {
                data.history = it
                BiliSearch.setHistoryEnabled(it)
                app.persist("history", it)
            }
            Option("在此電腦記住最近 100 筆訪客觀看紀錄與進度", data.localProgress) {
                data.localProgress = it
                app.persist("guest_progress", it)
            }
            Option("登入後將播放進度同步至 Bilibili", data.reportProgress, app::setReportProgress)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("清除此帳號的本機搜尋紀錄") {
                    app.overlay = Overlay.Prompt("清除搜尋紀錄", "只清除目前帳號在這台電腦上的搜尋紀錄。", "清除") {
                        app.removeSearch(null) { app.notify("已清除搜尋紀錄") }
                    }
                }
                Chip("清除縮圖快取") { clearCovers(); app.notify("已清除記憶體中的縮圖快取") }
            }
            Chip("清除訪客觀看紀錄") { app.clearGuestHistory() }
            Heading("鍵盤與滑鼠")
            Text("Ctrl + K／F／L 搜尋　　Alt + ← 返回　　F5 重新整理　　Home 回到清單頂端\n" +
                "空白鍵或 K 播放／暫停　　Shift + P 上一部　　N 下一部　　M 靜音\n" +
                "↑ ↓ 或滑鼠滾輪調整音量　　全螢幕時 Shift + ↑ ↓ 調整影片亮度\n" +
                "← → 前後跳 5 秒　　Shift + ← → 跳 30 秒　　J／L 跳 10 秒　　0–9 跳至 0%–90%\n" +
                "F 或 F11 全螢幕　　T 劇院模式　　P 子母畫面　　D 彈幕　　Esc 離開目前模式",
                color = palette.muted, lineHeight = 27.sp)
            HorizontalDivider(Modifier.padding(vertical = 14.dp), color = palette.muted.copy(alpha = 0.2f))
            Text("SmartTube · Bilibili  /  Windows x64", color = palette.muted, fontSize = 13.sp)
        }
        VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}
