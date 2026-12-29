package com.liskovsoft.bilibili

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindow
import androidx.compose.ui.window.rememberDialogState
import com.liskovsoft.mediaserviceinterfaces.data.CommentItem
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun <T : Any> Remote(key: Any, load: () -> T, body: @Composable (T) -> Unit) {
    var result by remember(key) { mutableStateOf<T?>(null) }
    var error by remember(key) { mutableStateOf("") }
    var retry by remember(key) { mutableIntStateOf(0) }
    LaunchedEffect(key, retry) {
        error = ""
        try {
            result = withContext(Dispatchers.IO) { load() }
        } catch (failure: Exception) {
            error = failure.displayMessage()
        }
    }
    val value = result
    when {
        value != null -> body(value)
        error.isNotEmpty() -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(error, color = palette.muted)
            Chip("再試一次") { retry++ }
        }
        else -> CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
    }
}

@Composable
internal fun OverlayWindow(app: AppState, mode: Overlay) = key(mode) {
    val wide = mode is Overlay.Thread || mode is Overlay.Detail || mode === Overlay.Tags
    val size = rememberDialogState(width = if (wide) 760.dp else 510.dp, height = when {
        wide -> 710.dp
        mode === Overlay.Qr || mode === Overlay.Pairing -> 565.dp
        mode is Overlay.Link -> 615.dp
        mode === Overlay.Login || mode === Overlay.Web -> 340.dp
        mode is Overlay.Prompt && mode.initial == null -> 270.dp
        else -> 500.dp
    })
    DialogWindow(onCloseRequest = { app.dismiss() }, state = size, title = "SmartTube · Bilibili",
        onPreviewKeyEvent = { event ->
            if (event.key == Key.Escape && event.type == KeyEventType.KeyDown) {
                app.dismiss()
                true
            } else false
        }) {
        DesktopTheme(themes[app.settings.theme]) {
            val scroll = rememberScrollState()
            val ownScroll = mode is Overlay.Thread || mode is Overlay.Detail
            BoxWithConstraints(Modifier.fillMaxSize().background(palette.canvas)) {
                val viewport = maxHeight
                Column(Modifier.fillMaxSize().then(if (ownScroll) Modifier else Modifier.verticalScroll(scroll)).padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    when (mode) {
                        Overlay.Accounts -> AccountPanel(app)
                        Overlay.Pairing -> PairingPanel(app)
                        is Overlay.Link -> OfficialLink(app, mode)
                        Overlay.Login, Overlay.Qr, Overlay.Web -> LoginPanel(app, mode)
                        is Overlay.Prompt -> PromptPanel(app, mode)
                        is Overlay.Save -> SavePanel(app, mode.id)
                        is Overlay.Thread -> Box(Modifier.weight(1f)) { CommentPanel(app, mode.key) }
                        is Overlay.Detail -> Box(Modifier.weight(1f)) { DetailPanel(app, mode.id, mode.title) }
                        Overlay.Tags -> TagsPanel(app, viewport)
                    }
                    if (app.updating) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (app.notice.isNotEmpty()) Text(app.notice, color = palette.focus)
                }
                if (!ownScroll) VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
            }
        }
    }
}

@Composable
private fun PromptPanel(app: AppState, dialog: Overlay.Prompt) {
    var input by remember(dialog) { mutableStateOf(dialog.initial.orEmpty()) }
    Text(dialog.title, fontSize = 21.sp, fontWeight = FontWeight.Bold)
    Text(dialog.details, color = palette.muted)
    if (dialog.initial != null) OutlinedTextField(input, { input = it.take(1000) },
        Modifier.fillMaxWidth(), shape = palette.small, minLines = 2, maxLines = 8)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Primary(dialog.button, !app.updating && (dialog.initial == null || input.isNotBlank())) {
            app.dismiss()
            dialog.submit(input.trim())
        }
        TextButton(onClick = app::dismiss) { Text("取消") }
    }
}

internal fun AppState.newFolder(id: String?) {
    if (!signIn.isSigned) { login(); return }
    overlay = Overlay.Prompt("新增收藏夾", if (id == null) "請輸入收藏夾名稱" else "建立收藏夾並收藏目前影片", "建立", "") { name ->
        edit(true) {
            BiliFavorites().create(name, id)
            "已建立收藏夾"
        }
    }
}

@Composable
private fun SavePanel(app: AppState, id: String) {
    var revision by remember { mutableIntStateOf(0) }
    Text("收藏與稍後再看", fontSize = 21.sp, fontWeight = FontWeight.Bold)
    Remote(id to revision, { BiliFavorites().list(id) }) { folders ->
        folders.forEach { folder ->
            Row(Modifier.fillMaxWidth().actionSurface(folder.isSelected) {
                app.edit(reload = true, done = { revision++ }) {
                    BiliFavorites().change(folder.playlistId, id, !folder.isSelected)
                    if (folder.isSelected) "已移除收藏" else "已加入「${folder.title}」"
                }
            }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Glyph(if (folder.isSelected) 0xE73D else 0xE739, tint = palette.focus)
                Text(folder.title, Modifier.padding(start = 12.dp).weight(1f))
                if (folder.size >= 0) Text(folder.size.toString(), color = palette.muted)
            }
        }
        Chip("新增收藏夾", icon = 0xE710) { app.newFolder(id) }
    }
}

@Composable
internal fun FollowButton(app: AppState, id: String, season: Boolean) {
    if (!signIn.isSigned) {
        Chip(if (season) "追番" else "關注", icon = 0xE710) { app.login() }
        return
    }
    if (id == signIn.mid()) return
    var revision by remember { mutableIntStateOf(0) }
    Remote(id to revision, {
        if (season) BiliSeries.isFollowing(id)
        else {
            val relation = BiliActions.relation(id, BiliHttp.get(BiliVideoDetails.API + "relation?fid=" + id).optJSONObject("data"))
            check(relation == 0 || relation == 2 || relation == 6) { "無法判斷關注狀態" }
            relation != 0
        }
    }) { following ->
        val label = (if (following) "取消" else "") + if (season) "追番" else "關注"
        Chip(label, following) {
            app.edit(done = { revision++ }) {
                BiliActions().follow(id, !following)
                "已$label"
            }
        }
    }
}

@Composable
internal fun DetailPanel(app: AppState, id: String, fallback: String, includeComments: Boolean = true,
                         onDetails: (BiliMetadata) -> Unit = {}) {
    Remote(id, { BiliMetadata.load(id) }) { details ->
        LaunchedEffect(details) { onDetails(details) }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val viewport = maxHeight
            val comments = details.commentsKey
            if (includeComments && comments != null) {
                CommentPanel(app, comments) { VideoInfo(app, details, id, fallback, true, viewport) }
            } else {
                val scroll = rememberScrollState()
                Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(end = 10.dp)) {
                    VideoInfo(app, details, id, fallback, includeComments, viewport)
                }
                VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
            }
        }
    }
}

@Composable
private fun VideoInfo(app: AppState, details: BiliMetadata, id: String, fallback: String,
                      includeComments: Boolean, viewport: Dp) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(fallback.ifBlank { details.title.orEmpty() }, fontSize = 19.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
        val author = details.author.orEmpty()
        val mid = details.channelId
        if (mid.isNullOrEmpty() && BiliItem.isArchive(id)) {
            TextButton(onClick = { app.openUploader(id) }) { Text("UP 主空間") }
        } else if (!mid.isNullOrEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (BiliItem.numeric(mid)) {
                    TextButton(onClick = { app.go(Page(Section.CHANNEL, mid, author.ifBlank { "UP 主空間 · $mid" })) }) {
                        Text(author.ifBlank { "UP 主空間" })
                    }
                    FollowButton(app, mid, false)
                } else if (mid.startsWith("pgc:")) FollowButton(app, mid, true)
            }
        }
        val counts = listOfNotNull(details.viewCount?.let { "$it 次觀看" }, details.likeCount?.let { "$it 讚" },
            details.publishedDate).filter { it.isNotBlank() }
        if (counts.isNotEmpty()) Text(counts.joinToString("  ·  "), fontSize = 13.sp, color = palette.muted)
        if (includeComments) Primary("播放") { app.play(PlayRequest(id, fallback)) }
        if (id.startsWith("BV")) {
            var liked by remember(id) { mutableStateOf(details.likeStatus == MediaItemMetadata.LIKE_STATUS_LIKE) }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip(if (liked) "取消讚" else "按讚", liked) {
                    val value = !liked
                    app.edit(done = { liked = value }) {
                        BiliActions().like(id, value)
                        if (value) "已按讚" else "已取消讚"
                    }
                }
                Chip("收藏") { if (signIn.isSigned) app.overlay = Overlay.Save(id) else app.login() }
                Chip("投幣") {
                    app.confirm("投幣", "將為「$fallback」花費 1 枚硬幣。", "投 1 枚") { BiliInteraction().coin(id, 1) }
                }
                Chip("三連") {
                    app.confirm("一鍵三連", "將為「$fallback」按讚、收藏並消耗硬幣。", "確認三連") { BiliInteraction().triple(id) }
                }
            }
        }
        details.description?.takeIf { it.isNotBlank() }?.let {
            SelectionContainer { Text(it, color = palette.muted, fontSize = 14.sp, lineHeight = 22.sp) }
        }
        details.suggestions.orEmpty().forEach { group ->
            if (!group.mediaItems.isNullOrEmpty()) {
                Text(group.title.orEmpty(), fontWeight = FontWeight.Bold, color = palette.focus)
                val entries = group.mediaItems.orEmpty()
                val selected = entries.firstOrNull()?.videoId?.takeIf { it.startsWith("$id:") } ?: id
                val start = remember(group, selected) { entries.indexOfFirst { it.videoId == selected }.coerceAtLeast(0) }
                val followedByContent = includeComments || group !== details.suggestions.orEmpty().lastOrNull()
                LocalList(entries, Modifier.heightIn(max = if (followedByContent) viewport * 0.6f else viewport), start) { entry ->
                    Row(Modifier.fillMaxWidth().actionSurface(entry.videoId == selected, palette.surface) { app.open(entry) }
                        .padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Glyph(0xE768, 14, palette.focus)
                        Text(entry.title.orEmpty(), fontSize = 14.sp, maxLines = 2)
                    }
                }
            }
        }
    }
}

@Composable
internal fun CommentPanel(app: AppState, rootKey: String, info: (@Composable () -> Unit)? = null) {
    var thread by remember(rootKey) { mutableStateOf<String?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    val main = remember(rootKey, revision) { PageItems<CommentItem> { it.id } }
    val mainScroll = key(rootKey, revision) { rememberLazyListState() }
    fun compose(quote: String, selected: String?) {
        if (!signIn.isSigned) { app.login(); return }
        val root = thread ?: selected ?: rootKey
        app.overlay = Overlay.Prompt(if (selected == null) "發表留言" else "回覆留言", "將以 ${app.account?.name} 的身分公開發表\n$quote", "公開發表", "") { text ->
            app.edit(done = { revision++ }) { BiliInteraction().comment(root, selected, text) }
        }
    }
    val toolbar: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (thread == null) "留言" else "回覆", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            if (thread == null) Chip("寫留言") { compose("", null) }
            else Chip("返回留言") { thread = null }
            Tool(0xE72C, "重新整理留言") { revision++ }
        }
    }
    val header: (@Composable () -> Unit)? = if (thread != null || info == null) null else {
        { Column(verticalArrangement = Arrangement.spacedBy(14.dp)) { info(); toolbar() } }
    }
    key(rootKey, thread, revision) {
        val pages = if (thread == null) main else remember { PageItems<CommentItem> { it.id } }
        val scroll = if (thread == null) mainScroll else rememberLazyListState()
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (header == null) toolbar()
            PagedColumn(pages, thread ?: rootKey, { cursor ->
                BiliCommentPage.load(cursor).let { it.comments.orEmpty() to it.nextCommentsKey }
            }, scroll, "目前沒有留言", header) { comment ->
                val target = comment.nestedCommentsKey
                Column(Modifier.fillMaxWidth().background(palette.surface, palette.small).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text(comment.authorName.orEmpty(), fontSize = 14.sp, color = palette.focus, fontWeight = FontWeight.SemiBold)
                    SelectionContainer { Text(comment.message.orEmpty(), fontSize = 14.sp, lineHeight = 22.sp) }
                    if (target != null) Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        Chip("讚 " + comment.likeCount.orEmpty(), comment.isLiked) {
                            app.edit(done = { revision++ }) {
                                BiliActions().toggleCommentLike(target)
                                "已更新留言按讚狀態"
                            }
                        }
                        Chip("回覆") { compose(comment.authorName.orEmpty() + "：" + comment.message.orEmpty().take(100), target) }
                        if (thread == null && comment.replyCount != null) Chip("查看 ${comment.replyCount} 則") { thread = target }
                    }
                }
            }
        }
    }
}
