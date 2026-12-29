package com.liskovsoft.bilibili

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.StringReader
import javax.swing.text.MutableAttributeSet
import javax.swing.text.html.HTML
import javax.swing.text.html.HTMLEditorKit
import javax.swing.text.html.parser.ParserDelegator

private fun articleText(html: String): String {
    val result = StringBuilder()
    ParserDelegator().parse(StringReader(html), object : HTMLEditorKit.ParserCallback() {
        override fun handleText(data: CharArray, pos: Int) { result.append(data) }
        override fun handleEndTag(tag: HTML.Tag, pos: Int) { if (tag.isBlock) result.appendLine() }
        override fun handleSimpleTag(tag: HTML.Tag, attr: MutableAttributeSet, pos: Int) {
            if (tag == HTML.Tag.BR) result.appendLine()
        }
    }, true)
    return result.toString().trim()
}

@Composable
private fun <T> ReadingList(entries: List<T>, scroll: LazyListState = rememberLazyListState(),
                            body: @Composable (T) -> Unit) {
    if (entries.isEmpty()) { Status("目前沒有內容"); return }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = scroll, modifier = Modifier.fillMaxSize().padding(end = 22.dp),
            contentPadding = PaddingValues(bottom = 30.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(entries) { entry ->
                Column(Modifier.fillMaxWidth().background(palette.surface, palette.corners).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) { body(entry) }
            }
        }
        VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}

@Composable
private fun Attachment(url: String) {
    if (url.isNotEmpty()) Artwork(url, Modifier.widthIn(max = 700.dp).fillMaxWidth().height(350.dp).clip(palette.small),
        fullSize = true)
}

@Composable
private fun Post(app: AppState, post: BiliSocialFeed.Post, read: (BiliSocialArticle) -> Unit) {
    Text(post.author, fontWeight = FontWeight.Bold, color = palette.focus)
    if (post.title.isNotBlank()) Text(post.title, fontWeight = FontWeight.SemiBold)
    if (post.body.isNotBlank()) SelectionContainer { Text(post.body, lineHeight = 25.sp) }
    post.images.forEach { Attachment(it) }
    if (post.opus || post.article.isNotEmpty()) Chip("閱讀全文") { read(BiliSocialArticle(post)) }
    post.original?.let { original ->
        Column(Modifier.fillMaxWidth().background(palette.canvas, palette.small).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) { Post(app, original, read) }
    }
    if (post.id.isNotEmpty()) Chip("轉發動態") {
        app.confirm("轉發動態", "將公開轉發「${post.label()}」。", "轉發") {
            BiliSocialAccount().forward(BiliSocialAccount.PostTarget(post))
            "已轉發"
        }
    }
}

internal sealed class SocialDetail {
    class Article(val story: BiliSocialArticle) : SocialDetail()
    class Conversation(val talker: String) : SocialDetail()
    var revision by mutableIntStateOf(0)
}

@Composable
internal fun SocialScreen(app: AppState, section: Section) {
    val revision = app.shelf.revision
    val detail = app.socialDetail
    val article = (detail as? SocialDetail.Article)?.story
    val thread = (detail as? SocialDetail.Conversation)?.talker
    var kind by remember { mutableIntStateOf(0) }
    val listScroll = key(revision, kind) { rememberLazyListState() }
    val posts = remember(revision) { PageItems<BiliSocialFeed.Post> { it.id } }
    val ranking = remember(revision) { lazy { BiliSocialArticle.rank() } }
    Column(Modifier.fillMaxSize().padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (detail != null) Tool(0xE72B, "返回清單") { app.back() }
            Text(article?.title ?: if (thread != null) "對話紀錄" else section.label,
                Modifier.weight(1f), fontSize = 23.sp, fontWeight = FontWeight.Bold, maxLines = 2)
            Tool(0xE72C, "重新整理") { app.refresh() }
        }
        when {
            detail is SocialDetail.Article -> Remote(detail to detail.revision, {
                detail.story.read().map { part -> (if (part.html) articleText(part.text) else part.text) to part.image }
            }) { parts ->
                ReadingList(parts) { (text, image) ->
                    if (text.isNotBlank()) SelectionContainer { Text(text, fontSize = 17.sp, lineHeight = 29.sp) }
                    Attachment(image)
                }
            }
            section == Section.ARTICLES -> Remote(revision, { ranking.value }) { articles ->
                ReadingList(articles, listScroll) { story ->
                    Row(Modifier.fillMaxWidth().actionSurface { app.socialDetail = SocialDetail.Article(story) }.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(story.title, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                        Glyph(0xE76C, 15, palette.focus)
                    }
                }
            }
            section == Section.POSTS -> key(revision) {
                PagedColumn(posts, "", { cursor ->
                    BiliSocialFeed.load(cursor).let { it.posts to it.next }
                }, listScroll) { post ->
                    Column(Modifier.fillMaxWidth().background(palette.surface, palette.corners).padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Post(app, post) { app.socialDetail = SocialDetail.Article(it) }
                    }
                }
            }
            else -> {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (listOf("私訊") + BiliSocialInbox.Kind.values().map { it.title }).forEachIndexed { index, label ->
                        Chip(label, index == kind) { kind = index; app.socialDetail = null }
                    }
                }
                val selected = kind
                val sessions = remember(revision, selected) { lazy { BiliSocialInbox.sessions(BiliSocialAccount()) } }
                Remote(Triple(thread, selected, detail?.revision ?: revision), {
                    when {
                        thread != null -> BiliSocialInbox.messages(BiliSocialAccount(), thread)
                        selected == 0 -> sessions.value
                        else -> BiliSocialInbox.notifications(BiliSocialAccount(), BiliSocialInbox.Kind.values()[selected - 1])
                    }
                }) { entries ->
                    ReadingList(entries, if (thread == null) listScroll else rememberLazyListState()) { entry ->
                        Text(entry.title, fontWeight = FontWeight.Bold, color = palette.focus)
                        SelectionContainer { Text(entry.body) }
                        Attachment(entry.image.orEmpty())
                        if (thread == null && selected == 0 && BiliItem.numeric(entry.talker))
                            Chip("開啟對話") { app.socialDetail = SocialDetail.Conversation(entry.talker) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun TagsPanel(app: AppState, viewport: Dp) {
    Text("管理關注分組", fontSize = 21.sp, fontWeight = FontWeight.Bold)
    var revision by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<String?>(null) }
    Remote(revision, {
        val tags = BiliFollowTags()
        Triple(tags, tags.list(), tags.following())
    }) { (tags, groups, following) ->
        val mid = selected
        if (mid == null) {
            fun rename(id: String?) {
                app.overlay = Overlay.Prompt(if (id == null) "新增關注分組" else "重新命名分組",
                    "請輸入分組名稱", "儲存", groups.names[id].orEmpty()) { name ->
                    app.edit(done = { app.overlay = Overlay.Tags }) {
                        tags.save(groups, id, name)
                        "分組已更新"
                    }
                }
            }
            Chip("新增分組", icon = 0xE710) { rename(null) }
            groups.names.forEach { (id, name) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("$name（${groups.counts[id]}）", Modifier.weight(1f))
                    if (groups.editable(id)) Chip("重新命名") { rename(id) }
                }
            }
            HorizontalDivider()
            Text("選擇要調整分組的 UP 主")
            var filter by remember { mutableStateOf("") }
            OutlinedTextField(filter, { filter = it }, singleLine = true, placeholder = { Text("篩選 UP 主") })
            key(filter) {
                val results = remember(following) { following.filter { it.title.contains(filter, true) } }
                LocalList(results, Modifier.heightIn(max = viewport)) { user -> Chip(user.title) { selected = user.channelId } }
            }
        } else {
            Chip("返回分組", icon = 0xE72B) { selected = null }
            Text(following.firstOrNull { it.channelId == mid }?.title ?: mid, fontWeight = FontWeight.Bold)
            Remote(mid, { tags.member(groups, mid) }) { member ->
                var selection by remember(member) { mutableStateOf(member.selected.toSet()) }
                groups.names.filterKeys { groups.editable(it) }.forEach { (id, name) ->
                    Chip(name, id in selection) { selection = if (id in selection) selection - id else selection + id }
                }
                Primary("儲存分組", selection != member.selected) {
                    app.edit(done = { selected = null; revision++ }) {
                        tags.assign(member, selection)
                        "已儲存關注分組"
                    }
                }
            }
        }
    }
}
