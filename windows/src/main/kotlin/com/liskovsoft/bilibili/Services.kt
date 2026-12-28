package com.liskovsoft.bilibili

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.awt.Desktop
import java.net.URI

internal fun BiliCatalog.page(number: Int): Pair<List<Map.Entry<String, String>>, String?> {
    if (this != BiliCatalog.TICKETS) return load().entries.toList() to null
    val url = BiliCatalog.EVENTS.replace("page=1&", "page=$number&") + "&p_type=" + BiliHttp.encode("全部类型")
    val response = BiliHttp.checked(JSONObject(BiliHttp.text(url)))
    val data = BiliContentPages.data(response)
    val rows = BiliContentPages.rows(data, "result")
    val size = data.getInt("pagesize")
    val more = data.getInt("page") == number && size > 0 && rows.length() > 0 &&
        !BiliContentPages.flag(data, "isLastBrush") && number.toLong() * size < data.optLong("total", Long.MAX_VALUE)
    return parse(data).entries.toList() to if (more) (number + 1).toString() else null
}

@Composable
internal fun ServicesPage(app: AppState) {
    val catalogs = BiliCatalog.entries
    var selected by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().padding(end = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("更多服務", fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Chip("手機投放與遙控", app.handoff.paired, 0xE703) { app.overlay = Overlay.Pairing }
            Chip("影片投稿") { app.overlay = Overlay.Link("創作中心 · 影片投稿", "https://member.bilibili.com/platform/upload/video/frame") }
            Chip("編輯個人資料") { app.overlay = Overlay.Link("個人資料", "https://account.bilibili.com/account/setting") }
        }
        HorizontalDivider(color = palette.muted.copy(alpha = 0.2f))
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
            catalogs.forEachIndexed { index, catalog ->
                Chip(catalog.title, selected == index) { selected = index }
            }
            Spacer(Modifier.weight(1f))
            Tool(0xE72C, "重新整理") { app.refresh() }
        }
        Text("選擇作品即可取得官方連結與手機 QR 碼。", color = palette.muted)
        val catalog = catalogs[selected]
        key(catalog, app.shelf.revision) {
            val pages = remember { PageItems<Map.Entry<String, String>> { it.key } }
            PagedColumn(pages, "1", { catalog.page(it.toInt()) }, empty = "目前沒有可顯示的項目") { entry ->
                Row(Modifier.fillMaxWidth().actionSurface(idle = palette.surface) {
                    app.overlay = Overlay.Link(entry.value, entry.key)
                }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(entry.value, Modifier.weight(1f))
                    Glyph(0xE8A7, 16, palette.focus)
                }
            }
        }
    }
}

@Composable
internal fun OfficialLink(app: AppState, link: Overlay.Link) {
    val scope = rememberCoroutineScope()
    Text(link.title, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    SelectionContainer { Text(link.url, color = palette.muted) }
    QrCode(link.url)
    Text("可在瀏覽器開啟，或用手機掃碼。登入與付費均由官方網站處理。", color = palette.muted)
    Primary("在瀏覽器開啟") {
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val uri = URI(link.url)
                    check(uri.scheme == "https" && uri.rawUserInfo == null && uri.port == -1 &&
                        uri.host in setOf("account.bilibili.com", "member.bilibili.com", "show.bilibili.com",
                            "manga.bilibili.com", "www.bilibili.com"))
                    Desktop.getDesktop().browse(uri)
                }
            } catch (_: Exception) {
                app.notify("無法啟動預設瀏覽器，請複製上方連結或掃碼。")
            }
        }
    }
}

@Composable
internal fun PairingPanel(app: AppState) {
    val link = app.handoff
    Text("手機投放與遙控", fontSize = 22.sp, fontWeight = FontWeight.Bold)
    when {
        link.paired -> {
            Text("已配對手機 " + link.peer)
            Text("中斷後需重新配對。只有手機投放的影片能由手機控制。", color = palette.muted)
            Primary("中斷連線") { link.stop("已中斷手機連線") }
        }
        link.peer.isNotBlank() -> {
            Text("允許 " + link.peer + " 投放影片與控制播放嗎？")
            Text("請核對手機的區域網路位址。若不是你剛掃碼的手機，請拒絕。", color = palette.muted)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Primary("拒絕") { link.stop() }
                Chip("允許") { link.approve() }
            }
        }
        link.starting -> CircularProgressIndicator(Modifier.size(28.dp))
        link.code.isNotBlank() -> {
            Text("用 BiliTube 手機版掃描，再回到電腦確認。配對碼三分鐘內有效，請勿分享。")
            QrCode(link.code)
            Chip("取消配對") { link.stop() }
        }
        else -> {
            Text("選擇信任的區域網路，允許同一網段的一支手機選片。遙控需要手機端支援。配對最長兩小時，切換帳號或關閉程式會中斷連線。")
            Text("請使用同一 Wi-Fi 或有線網路。請勿選擇 VPN 或公共網路。", color = palette.muted)
            Remote(Unit, link::networks) { networks ->
                if (networks.isEmpty()) Text("找不到可配對的私人 IPv4 網路。")
                networks.forEach { network ->
                    Row(Modifier.fillMaxWidth().actionSurface(idle = palette.surface) { link.start(network) }.padding(14.dp)) {
                        Text(network.name + "\n" + network.binding.address.hostAddress, Modifier.weight(1f))
                        Text("開始配對", color = palette.focus)
                    }
                }
            }
        }
    }
}
