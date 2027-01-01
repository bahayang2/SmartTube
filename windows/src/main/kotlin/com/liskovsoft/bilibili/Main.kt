package com.liskovsoft.bilibili

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.selectAll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest
import java.awt.GraphicsEnvironment
import java.awt.Dimension
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import javax.swing.JOptionPane

fun main(args: Array<String>) {
    val lock = try {
        val directory = Files.createDirectories(BiliPlatform.DATA)
        val channel = FileChannel.open(directory.resolve("running.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE)
        channel.tryLock() ?: run {
            channel.close()
            JOptionPane.showMessageDialog(null, "SmartTube 已開啟，請從工作列切換至原視窗。")
            return
        }
    } catch (_: Exception) {
        JOptionPane.showMessageDialog(null, "無法開啟 SmartTube 資料夾，請檢查 Windows 使用者權限。")
        return
    }
    lock.use {
        BiliSignInService.init()
        val app = try {
            AppState()
        } catch (_: IllegalStateException) {
            JOptionPane.showMessageDialog(null, "無法讀取本機設定，請檢查資料夾和 desktop.properties。\n${BiliPlatform.DATA}")
            return
        }
        args.firstOrNull()?.takeIf { it.length <= 2048 && BiliLinks.isLinkInput(it) }?.let {
            app.search(it)
        }
        application(exitProcessOnExit = false) {
            val available = remember { GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds }
            val windowState = rememberWindowState(width = minOf(1370, available.width - 20).dp,
                height = minOf(866, available.height - 20).dp,
                position = WindowPosition(Alignment.Center))
            var closing by remember { mutableStateOf(false) }
            var active by remember { mutableStateOf<PlaybackSession?>(null) }
            LaunchedEffect(Unit) {
                snapshotFlow { app.playing }.collectLatest { request ->
                    val player = request?.let { PlaybackSession(app, it) }
                    active = player
                    app.handoff.player = player
                    if (player != null) player.run(player.attached.await())
                }
            }
            val icon = remember { BitmapPainter(appIcon) }
            val searchFocus = remember { FocusRequester() }
            Window(
                onCloseRequest = { app.playing = null; closing = true },
                title = "SmartTube · Bilibili", icon = icon, state = windowState,
                onPreviewKeyEvent = { event ->
                    if (event.type != KeyEventType.KeyDown || app.overlay != null) false
                    else when {
                        event.isCtrlPressed && (event.key == Key.F || event.key == Key.L || event.key == Key.K) -> {
                            searchFocus.requestFocus()
                            app.searchField.edit { selectAll() }
                            true
                        }
                        event.key == Key.F5 -> { app.refresh(); true }
                        event.key == Key.DirectionLeft && event.isAltPressed -> { app.back(); true }
                        else -> false
                    }
                },
                onKeyEvent = { event ->
                    app.overlay == null && event.type == KeyEventType.KeyDown && event.key == Key.MoveHome &&
                        !event.isShiftPressed && !event.isAltPressed && !event.isCtrlPressed && app.scrollToTop()
                }
            ) {
                window.minimumSize = Dimension(800, 560)
                DesktopTheme(themes[app.settings.theme]) {
                    MainScreen(app, searchFocus)
                    if (active == null) app.overlay?.let { OverlayWindow(app, it) }
                }
            }
            active?.let { session -> PlayerWindow(app, session, icon) }
            LaunchedEffect(closing, active) {
                if (closing && active == null) {
                    app.shutdown()
                    exitApplication()
                }
            }
        }
    }
}

@Composable
private fun MainScreen(app: AppState, searchFocus: FocusRequester) {
    BoxWithConstraints(Modifier.fillMaxSize().background(palette.canvas)) {
        val compactNav = maxWidth < 1060.dp
        Row(Modifier.fillMaxSize()) {
            Sidebar(app, compactNav)
            Column(Modifier.weight(1f).fillMaxHeight().padding(start = if (compactNav) 18.dp else 28.dp, end = 12.dp)) {
                Toolbar(app, searchFocus)
                Box(Modifier.fillMaxSize().padding(top = 9.dp, bottom = 4.dp)) {
                    val section = app.shelf.page.section
                    key(app.shelf) {
                        when (section) {
                            Section.SETTINGS -> SettingsPage(app)
                            Section.SERVICES -> ServicesPage(app)
                            Section.POSTS, Section.ARTICLES, Section.INBOX -> SocialScreen(app, section)
                            else -> Browse(app)
                        }
                    }
                }
            }
        }
        if (app.notice.isNotEmpty() && app.overlay == null) {
            Surface(Modifier.align(Alignment.BottomCenter).padding(20.dp).widthIn(max = 560.dp),
                shape = palette.small, color = palette.ink, contentColor = palette.canvas, shadowElevation = 6.dp) {
                Text(app.notice, Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
            }
        }
    }
}

private val appVersion = checkNotNull(Palette::class.java.getResource("/smarttube-version.txt")).readText().trim()
private val discover = listOf(Section.HOME, Section.POPULAR, Section.REGIONS, Section.RANKS)
private val channels = listOf(Section.SERIES, Section.LIVE, Section.SHORTS, Section.ARTICLES, Section.SERVICES)
private val library = listOf(Section.FEED, Section.POSTS, Section.FOLLOWING, Section.SAVED, Section.LATER,
    Section.HISTORY, Section.QUEUE, Section.UPLOADS, Section.INBOX)

@Composable
private fun SidebarHeading(title: String, compact: Boolean, large: Boolean) {
    Box(Modifier.fillMaxWidth().padding(start = if (compact) 0.dp else 15.dp, top = 10.dp, bottom = 3.dp),
        contentAlignment = if (compact) Alignment.Center else Alignment.CenterStart) {
        Text(title, color = palette.focus, fontSize = if (large) 16.sp else 13.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Sidebar(app: AppState, compact: Boolean) {
    val large = app.settings.largeSidebar
    val width = if (compact) (if (large) 120 else 100) else (if (large) 224 else 196)
    Column(Modifier.width(width.dp).fillMaxHeight().background(palette.panel)
        .padding(horizontal = if (compact) 7.dp else 13.dp)) {
        Column(Modifier.requiredWidth(width.dp).height(if (compact) 58.dp else 78.dp).actionSurface { app.go(Page()) },
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            if (compact) Image(appIcon, null, Modifier.size(30.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!compact) {
                    Image(appIcon, null, Modifier.size(36.dp))
                    Spacer(Modifier.width(6.dp))
                }
                Text("SmartTube", Modifier.alignByBaseline(), fontWeight = FontWeight.Black,
                    fontSize = if (compact) 12.sp else 19.sp, letterSpacing = (-0.5).sp, maxLines = 1)
                Spacer(Modifier.width(if (compact) 3.dp else 5.dp))
                Text(appVersion, Modifier.alignByBaseline(), color = palette.muted,
                    fontSize = if (compact) 9.sp else 12.sp, letterSpacing = 0.sp, maxLines = 1)
            }
        }
        val scroll = rememberScrollState()
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Column(Modifier.fillMaxSize().verticalScroll(scroll),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SidebarHeading("探索", compact, large)
                discover.forEach { NavItem(app, Page(it), compact, scroll) }
                if (app.shortcuts.queries.isNotEmpty()) {
                    SidebarHeading("自訂搜尋", compact, large)
                    app.shortcuts.queries.forEach { query ->
                        key(query) { NavItem(app, Page(Section.SEARCH, query, query), compact, scroll) }
                    }
                }
                if (!app.channelGroupHidden) {
                    SidebarHeading("主題與服務", compact, large)
                    channels.forEach { NavItem(app, Page(it), compact, scroll) }
                }
                SidebarHeading("我的內容", compact, large)
                library.forEach { NavItem(app, Page(it), compact, scroll) }
            }
            VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(5.dp))
        }
        HorizontalDivider(Modifier.padding(horizontal = 8.dp), color = palette.muted.copy(alpha = 0.16f))
        SidebarHeading("系統", compact, large)
        NavItem(app, shortcutManager, compact)
        NavItem(app, Page(Section.SETTINGS), compact)
        Spacer(Modifier.height(15.dp))
    }
}

@Composable
private fun NavItem(app: AppState, page: Page, compact: Boolean, scroll: ScrollState? = null) {
    val large = app.settings.largeSidebar
    val active = app.shelf.page
    val current = when (page.section) {
        Section.SEARCH -> app.shelf.shortcut && active.key == page.key
        Section.SETTINGS -> active == page
        else -> active.section == page.section
    }
    val icon = if (page == shortcutManager) Section.SEARCH.icon else page.section.icon
    val label = if (compact && page == shortcutManager) "管理搜尋" else page.title
    val tint = if (current) palette.focus else palette.muted
    val reveal = if (current && scroll != null) {
        val requester = remember { BringIntoViewRequester() }
        LaunchedEffect(compact, large, scroll.viewportSize) {
            if (scroll.viewportSize > 0) requester.bringIntoView()
        }
        Modifier.bringIntoViewRequester(requester)
    } else Modifier
    val modifier = reveal.fillMaxWidth().semantics { contentDescription = page.title; selected = current }.actionSurface(current) {
        if (page.section == Section.SEARCH) app.openShortcut(page.key) else app.go(page)
    }
    if (compact) {
        Column(modifier.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Glyph(icon, if (large) 23 else 19, tint)
            Text(label, color = tint, fontSize = if (large) 18.sp else 14.sp,
                lineHeight = if (large) 25.sp else 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                fontWeight = if (current) FontWeight.Bold else FontWeight.Medium)
        }
    } else {
        Row(modifier.height(if (large) 52.dp else 42.dp).padding(horizontal = 15.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(15.dp)) {
            Glyph(icon, if (large) 23 else 17, tint)
            Text(label, color = tint, fontSize = if (large) 20.sp else 15.sp,
                lineHeight = if (large) 28.sp else 22.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                fontWeight = if (current) FontWeight.Bold else FontWeight.Medium)
        }
    }
}

@Composable
private fun Toolbar(app: AppState, requester: FocusRequester) {
    val focus = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    var historyRevision by remember { mutableIntStateOf(0) }
    val composing = app.searchField.composition != null
    var suggestions by remember(focused, app.search, historyRevision, app.accountEpoch, composing) {
        mutableStateOf(emptyList<String>())
    }
    var highlighted by remember(suggestions) { mutableIntStateOf(-1) }
    fun submit(value: String) {
        app.search = value
        focus.clearFocus(force = true)
        app.search()
    }
    LaunchedEffect(focused, app.search, historyRevision, app.accountEpoch, composing) {
        val input = app.search.trim()
        if (!focused || composing || input.length > 75 || input.contains("://")) return@LaunchedEffect
        if (input.isNotEmpty()) delay(320)
        try {
            suggestions = withContext(Dispatchers.IO) { content.getSearchTags(input).take(7) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            suggestions = emptyList()
        }
    }
    Row(Modifier.fillMaxWidth().height(85.dp).padding(end = 15.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (app.canGoBack) Tool(0xE72B, "上一頁") { app.back() }
        BoxWithConstraints(Modifier.weight(1f)) {
            val hint = when {
                maxWidth < 260.dp -> "搜尋"
                maxWidth < 400.dp -> "搜尋或貼上連結"
                else -> "搜尋影片、UP 主、BV／AV 號或貼上連結"
            }
            OutlinedTextField(app.searchField, Modifier.fillMaxWidth().height(54.dp)
                .focusRequester(requester).onFocusChanged { focused = it.isFocused }.onPreviewKeyEvent {
                    when {
                        it.type != KeyEventType.KeyDown || app.searchField.composition != null -> false
                        it.key == Key.Enter || it.key == Key.NumPadEnter -> {
                            submit(suggestions.getOrNull(highlighted) ?: app.search)
                            true
                        }
                        it.key == Key.Escape -> { focus.clearFocus(force = true); true }
                        suggestions.isEmpty() || it.isAltPressed || it.isShiftPressed || it.isCtrlPressed -> false
                        it.key == Key.DirectionDown -> {
                            highlighted = (highlighted + 1) % suggestions.size
                            true
                        }
                        it.key == Key.DirectionUp -> {
                            highlighted = if (highlighted <= 0) suggestions.lastIndex else highlighted - 1
                            true
                        }
                        else -> false
                    }
                }, lineLimits = TextFieldLineLimits.SingleLine, inputTransformation = InputTransformation.maxLength(512),
                placeholder = { Text(hint, fontSize = 14.sp, maxLines = 1) },
                leadingIcon = { Glyph(0xE721, 17, palette.muted) },
                trailingIcon = {
                    if (app.search.isNotEmpty()) Tool(0xE711, "清除搜尋") { app.search = ""; requester.requestFocus() }
                    else Text("Ctrl + K", color = palette.muted, fontSize = 12.sp, modifier = Modifier.padding(end = 16.dp))
                }, shape = palette.corners,
                colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = palette.surface,
                    focusedContainerColor = palette.surface, unfocusedBorderColor = palette.muted.copy(alpha = 0.14f)))
            DropdownMenu(focused && suggestions.isNotEmpty(), onDismissRequest = { suggestions = emptyList() },
                modifier = Modifier.widthIn(min = 320.dp, max = 540.dp), properties = PopupProperties(focusable = false)) {
                suggestions.forEachIndexed { index, value ->
                    val active = index == highlighted
                    DropdownMenuItem(text = {
                        Text(value, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (active) palette.focus else palette.ink)
                    }, modifier = Modifier.background(if (active) palette.highlight else palette.panel)
                        .semantics { selected = active },
                        onClick = { submit(value) },
                        trailingIcon = if (app.search.isBlank()) { {
                            Tool(0xE711, "刪除搜尋紀錄") {
                                app.removeSearch(value) { historyRevision++ }
                            }
                        } } else null)
                }
            }
        }
        Primary("搜尋") { submit(app.search) }
        Spacer(Modifier.width(4.dp))
        Tool(0xE703, "手機投放與遙控", app.handoff.paired) { app.overlay = Overlay.Pairing }
        Tool(0xE8FD, "播放佇列", app.shelf.page.section == Section.QUEUE) { app.go(Page(Section.QUEUE)) }
        val account = app.account
        Row(Modifier.widthIn(max = 162.dp).actionSurface {
            if (account == null && signIn.accounts.isEmpty()) app.login() else app.overlay = Overlay.Accounts
        }.padding(7.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (account == null) Glyph(0xE77B, 19, palette.focus)
            else Artwork(account.avatarImageUrl, Modifier.size(32.dp).clip(CircleShape), account.name)
            Text(account?.name ?: "登入", maxLines = 1, overflow = TextOverflow.Ellipsis,
                fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        }
    }
}
