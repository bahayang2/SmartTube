package com.liskovsoft.bilibili

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem
import com.liskovsoft.mediaserviceinterfaces.data.SearchOptions.*
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLDecoder
import java.util.concurrent.CancellationException

internal val signIn: BiliSignInService = BiliSignInService.instance()
internal val content = BiliContentService()

internal enum class Section(val label: String, val icon: Int, val personal: Boolean = false) {
    HOME("首頁", 0xE80F), POPULAR("熱門", 0xE8AA), REGIONS("分區", 0xECA5), RANKS("排行榜", 0xE9D2),
    SERIES("番劇與影劇", 0xE8B2), LIVE("直播", 0xE714), SHORTS("短片", 0xE768),
    POSTS("動態", 0xE8F2, true), FEED("關注更新", 0xE77B, true), FOLLOWING("我的關注", 0xE716, true),
    SAVED("收藏夾", 0xE734, true), LATER("稍後再看", 0xE823, true), HISTORY("觀看紀錄", 0xE81C),
    UPLOADS("我的投稿", 0xE898, true), INBOX("訊息", 0xE715, true),
    SERVICES("更多服務", 0xE712), ARTICLES("專欄", 0xE8A5), QUEUE("播放佇列", 0xE8FD), SETTINGS("設定", 0xE713),
    SEARCH("搜尋結果", 0xE721), GROUP("內容", 0xE838), CHANNEL("UP 主空間", 0xE77B)
}

internal data class Choice(val name: String, val value: Int = 0)
internal val liveAreas = listOf(Choice("全部直播"), Choice("網路遊戲", 2), Choice("手遊", 3), Choice("單機遊戲", 6),
    Choice("娛樂", 1), Choice("電台", 5), Choice("虛擬主播", 9), Choice("生活", 10), Choice("知識", 11),
    Choice("賽事", 13), Choice("聊天室", 14), Choice("互動玩法", 15), Choice("購物", 16))
internal val searchKinds = listOf(Choice("影片"), Choice("UP 主", TYPE_CHANNEL), Choice("直播", FEATURE_LIVE),
    Choice("番劇", BiliSearch.TYPE_ANIME), Choice("影劇", TYPE_MOVIE), Choice("收藏夾", TYPE_PLAYLIST))
internal val searchOrders = listOf(Choice("綜合排序"), Choice("最新發布", SORT_BY_UPLOAD_DATE),
    Choice("最多播放", SORT_BY_VIEW_COUNT), Choice("最多收藏", SORT_BY_RATING))
internal val searchDates = listOf(Choice("不限日期"), Choice("一小時內", UPLOAD_DATE_LAST_HOUR), Choice("今天", UPLOAD_DATE_TODAY),
    Choice("本週", UPLOAD_DATE_THIS_WEEK), Choice("本月", UPLOAD_DATE_THIS_MONTH), Choice("今年", UPLOAD_DATE_THIS_YEAR))
internal val searchDurations = listOf(Choice("不限時長"), Choice("短於 4 分鐘", DURATION_UNDER_4),
    Choice("4 到 20 分鐘", DURATION_BETWEEN_4_20), Choice("超過 20 分鐘", DURATION_OVER_20))

internal data class Page(
    val section: Section = Section.HOME,
    val key: String = "",
    val title: String = section.label,
    val tab: Int = 0,
    val order: Int = 0,
    val date: Int = 0,
    val duration: Int = 0,
    val filter: String = ""
) {
    val tabs: List<String> get() = when (section) {
        Section.SEARCH -> searchKinds.map { it.name }
        Section.SERIES -> listOf("番劇", "國創", "電影", "電視劇", "紀錄片") +
            if (signIn.isSigned) listOf("我的追番", "我的追劇") else emptyList()
        Section.LIVE -> liveAreas.map { it.name }
        Section.FOLLOWING -> listOf("關注時間", "最近更新", "名稱", "最近瀏覽")
        Section.CHANNEL -> listOf("最新發布", "最多播放", "最多收藏", "合集與系列")
        else -> emptyList()
    }

    val loginRequired get() = section.personal || section == Section.GROUP && BiliItem.numeric(key) ||
        section == Section.SEARCH && searchKinds[tab].value == TYPE_PLAYLIST

    fun load(): List<MediaGroup> {
        if (loginRequired && !signIn.isSigned) throw IllegalStateException("請先登入 Bilibili")
        val result = when (section) {
            Section.HOME -> content.recommended
            Section.POPULAR -> content.getGroup("popular")
            Section.REGIONS -> return BiliDiscovery.regions().blockingFirst()
            Section.RANKS -> return BiliDiscovery.rankings().blockingFirst()
            Section.SHORTS -> content.getGroup("shorts")
            Section.SERIES -> content.getGroup(listOf("pgc:index:1", "pgc:index:4", "pgc:index:2", "pgc:index:5",
                "pgc:index:3", "pgc:follow:1", "pgc:follow:2")[tab])
            Section.LIVE -> content.getGroup("live-area:" + liveAreas[tab].value)
            Section.FEED -> content.subscriptions
            Section.FOLLOWING -> when (tab) {
                1 -> content.subscribedChannelsByNewContent
                2 -> content.subscribedChannelsByName
                3 -> content.subscribedChannelsByLastViewed
                else -> content.subscribedChannels
            }
            Section.SAVED -> BiliLibrary.folders()
            Section.LATER -> content.getGroup(BiliLibrary.LATER)
            Section.HISTORY -> if (signIn.isSigned) content.history else GuestHistory.group()
            Section.UPLOADS -> BiliChannels.myUploads()
            Section.GROUP -> content.getGroup(key)
            Section.CHANNEL -> if (tab == 3) content.getGroup("space:$key")
                else BiliChannels.uploads(key, listOf("pubdate", "click", "stow")[tab], filter, 1)
            Section.SEARCH -> {
                val options = if (tab != 0) searchKinds[tab].value
                    else searchOrders[order].value or searchDates[date].value or searchDurations[duration].value
                return BiliSearch(key, options).search(true)
            }
            else -> error("此頁有獨立的資料來源")
        }
        return listOfNotNull(result)
    }
}

internal fun MediaItem.page(): Page? {
    if (!videoId.isNullOrEmpty()) return null
    val key = reloadPageKey ?: playlistId ?: channelId?.let { "channel:$it" } ?: return null
    return when {
        key.startsWith("channel:") -> Page(Section.CHANNEL, key.substringAfter(":"), title)
        else -> Page(Section.GROUP, key, title)
    }
}

internal fun MediaItem.identity(): String = videoId ?: reloadPageKey ?: playlistId ?: channelId ?: title

internal fun Throwable.displayMessage(): String {
    if (this is CancellationException) throw this
    val message = message.orEmpty()
    return when {
        this is BiliSignInService.StorageException -> "無法安全儲存帳號，請檢查 Windows 使用者及資料目錄權限。"
        message.contains("://") || message.length > 180 -> "連線失敗，請稍後重試"
        message.any { it in '\u3400'..'\u9fff' } || message.startsWith("Bilibili HTTP") -> message
        else -> "操作失敗，請稍後再試（${javaClass.simpleName}）"
    }
}

internal data class PlayRequest(val id: String, val title: String = "", val item: MediaItem? = null, val part: Int = 1,
                                val resume: Double? = null, val attempt: Int = 0, val handoff: Any? = null) {
    val live get() = id.startsWith("live:")
    var resolvedId by mutableStateOf(id)
    var firstPartAlias by mutableStateOf<String?>(null)
    val queueId get() = resolvedId.takeUnless { part > 1 && it == id }
    fun matches(candidate: String?) = candidate != null && (candidate == queueId || candidate == firstPartAlias)

    fun resolveId(): String {
        if (part <= 1) return id
        val pages = BiliVideoDetails.load(id).pages
        val cid = pages?.optJSONObject(part - 1)?.optLong("cid") ?: 0
        require(cid > 0) { "找不到指定的分 P" }
        return "$id:$cid"
    }

    companion object {
        private val bv = Regex("BV[A-Za-z0-9]{10}")
        private val number = Regex("[1-9][0-9]{0,17}")
        fun parse(text: String): PlayRequest? {
            if (bv.matches(text)) return PlayRequest(text)
            val uri = shareUri(text) ?: return null
            val path = uri.path.trim('/').split('/')
            val id = path.last()
            val time = uri.parameter("t")?.let { value ->
                value.takeIf { it.matches(Regex("[0-9]{1,9}")) }?.toDouble() ?: return null
            }
            return when (uri.host.lowercase()) {
                "live.bilibili.com" -> if (path.size == 1 && number.matches(id)) PlayRequest("live:$id") else null
                "www.bilibili.com", "bilibili.com", "m.bilibili.com" -> when {
                    path.size == 2 && path.first() == "video" && bv.matches(id) -> {
                        val cid = uri.parameter("cid")
                        val part = uri.parameter("p")
                        when {
                            cid != null -> if (number.matches(cid)) PlayRequest("$id:$cid", resume = time) else null
                            part == null -> PlayRequest(id, resume = time)
                            part.matches(Regex("[1-9][0-9]{0,5}")) -> PlayRequest(id, part = part.toInt(), resume = time)
                            else -> null
                        }
                    }
                    path.take(2) == listOf("bangumi", "play") && path.size == 3 && id.startsWith("ep") &&
                        number.matches(id.drop(2)) -> PlayRequest("ep:" + id.drop(2), resume = time)
                    else -> null
                }
                else -> null
            }
        }
    }
}

private val sharePattern = Regex("""https?://[^\s<>"，。】]+""", RegexOption.IGNORE_CASE)

internal fun shareUri(text: String): URI? {
    val url = sharePattern.find(text)?.value?.trimEnd(')', '）', ']', '！', '、') ?: return null
    val uri = runCatching { URI(url) }.getOrNull() ?: return null
    return uri.takeIf { it.host != null && it.rawUserInfo == null && it.port == -1 }
}
private fun URI.parameter(key: String): String? {
    val value = rawQuery?.split('&')?.firstOrNull { it.substringBefore('=') == key } ?: return null
    return URLDecoder.decode(value.substringAfter('=', ""), Charsets.UTF_8)
}

internal fun URI.page(): Page? {
    val route = path.trim('/')
    val number = Regex("[1-9][0-9]{0,17}")
    val last = route.substringAfterLast('/')
    return when (host.lowercase()) {
        "space.bilibili.com" -> route.substringBefore('/').takeIf { number.matches(it) }
            ?.let { Page(Section.CHANNEL, it, "UP 主空間 · $it") }
        "t.bilibili.com" -> if (route.isEmpty()) Page(Section.FEED) else null
        "search.bilibili.com" -> parameter("keyword")?.trim()?.takeIf { it.length in 1..150 }
            ?.let { Page(Section.SEARCH, it, "搜尋「$it」") }
        "www.bilibili.com", "m.bilibili.com", "bilibili.com" -> when {
            route.isEmpty() -> Page()
            route == "account/history" -> Page(Section.HISTORY)
            route == "watchlater" || route == "list/watchlater" -> Page(Section.LATER)
            route.startsWith("list/ml") && number.matches(route.removePrefix("list/ml")) ->
                Page(Section.GROUP, last.drop(2), "收藏夾")
            route.startsWith("bangumi/play/ss") && number.matches(route.removePrefix("bangumi/play/ss")) ->
                Page(Section.GROUP, "pgc:" + last.drop(2), "番劇與影劇")
            else -> null
        }
        else -> null
    }
}

internal fun URI.expandShortLink(): String {
    require(host.equals("b23.tv", true) && rawPath.matches(Regex("/[a-zA-Z0-9]{3,32}/?"))) { "短連結格式有誤" }
    val connection = URI("https://b23.tv$rawPath").toURL().openConnection() as HttpURLConnection
    return try {
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 8000
        connection.readTimeout = 8000
        connection.setRequestProperty("User-Agent", BiliHttp.USER_AGENT)
        check(connection.responseCode in setOf(301, 302, 303, 307, 308)) { "無法開啟此短連結" }
        val location = connection.getHeaderField("Location").orEmpty()
        check(location.length in 1..4096 && location.startsWith("https://")) { "短連結目的地無效" }
        location
    } finally {
        connection.disconnect()
    }
}

internal fun clockText(seconds: Long): String {
    val s = seconds.coerceAtLeast(0)
    val mm = s / 60 % 60
    val ss = (s % 60).toString().padStart(2, '0')
    return if (s < 3600) "$mm:$ss" else "${s / 3600}:${mm.toString().padStart(2, '0')}:$ss"
}
