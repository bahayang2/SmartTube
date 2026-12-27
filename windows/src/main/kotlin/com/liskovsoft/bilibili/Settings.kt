package com.liskovsoft.bilibili

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val resolutions = listOf(Choice("最佳畫質"), Choice("最高 2160p", 2160), Choice("最高 1080p", 1080),
    Choice("最高 720p", 720), Choice("最高 480p", 480), Choice("最高 360p", 360))
internal val speeds = listOf(0.5, 0.75, 1.0, 1.25, 1.5, 1.75, 2.0, 2.5, 3.0)

@Composable
private fun Option(label: String, value: Boolean, changed: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().actionSurface { changed(!value) }.padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked = value, onCheckedChange = changed)
    }
}

@Composable
private fun Heading(label: String) {
    Text(label, Modifier.padding(top = 18.dp, bottom = 3.dp), color = palette.focus, fontSize = 17.sp,
        fontWeight = FontWeight.Bold)
}

@Composable
internal fun SettingsPage(app: AppState) {
    val data = app.settings
    val scroll = rememberScrollState()
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(end = 24.dp, bottom = 44.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("設定", fontSize = 25.sp, fontWeight = FontWeight.Bold)
            Heading("桌面主題")
            themes.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { scheme ->
                        val selected = scheme == palette
                        Row(Modifier.weight(1f).height(55.dp)
                            .border(if (selected) 2.dp else 1.dp,
                                if (selected) palette.focus else palette.muted.copy(alpha = 0.18f), palette.small)
                            .actionSurface(idle = scheme.panel) {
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
            Option("使用較小的影片縮圖", data.compact) { data.compact = it; app.persist("compact", it) }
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
            Option("登入後將播放進度同步至 Bilibili", data.reportProgress) {
                data.reportProgress = it
                app.persist("report", it)
            }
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
            Text("Ctrl + K 搜尋　　Alt + ← 返回　　F5 重新整理　　右鍵開啟影片選單\n" +
                "空白鍵 暫停／播放　　← → 快轉倒轉　　↑ ↓ 或滑鼠滾輪調整音量\n" +
                "F 全螢幕　　T 劇院模式　　P 子母畫面　　D 彈幕　　M 靜音　　Esc 離開目前模式",
                color = palette.muted, lineHeight = 27.sp)
            HorizontalDivider(Modifier.padding(vertical = 14.dp), color = palette.muted.copy(alpha = 0.2f))
            Text("SmartTube · Bilibili  /  Windows x64", color = palette.muted, fontSize = 13.sp)
        }
        VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}
