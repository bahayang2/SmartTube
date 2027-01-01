package com.liskovsoft.bilibili

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.SwingPanel
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.*
import com.sun.jna.Native
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef.HWND
import com.sun.jna.platform.win32.WinDef.RECT
import com.sun.jna.platform.win32.WinUser.*
import io.reactivex.schedulers.Schedulers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.awt.Canvas
import java.awt.Dimension
import java.awt.GraphicsEnvironment
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.event.MouseWheelEvent

private enum class ViewMode { NORMAL, THEATER, FULLSCREEN, MINI }

// AWT's exclusive fullscreen minimizes on deactivation. Keep the same window and mpv canvas.
private fun java.awt.Window.enterBorderlessFullscreen(): (() -> Unit)? {
    val user = User32.INSTANCE
    val hwnd = HWND(Native.getWindowPointer(this))
    val monitor = MONITORINFO()
    val original = RECT()
    if (!user.GetMonitorInfo(user.MonitorFromWindow(hwnd, MONITOR_DEFAULTTONEAREST), monitor).booleanValue() ||
        !user.GetWindowRect(hwnd, original)) return null

    fun resize(rect: RECT) = user.SetWindowPos(hwnd, null, rect.left, rect.top,
        rect.right - rect.left, rect.bottom - rect.top, SWP_FRAMECHANGED or SWP_NOACTIVATE or SWP_NOZORDER)

    val style = user.GetWindowLong(hwnd, GWL_STYLE)
    if (style == 0 || user.SetWindowLong(hwnd, GWL_STYLE, style and (WS_CAPTION or WS_THICKFRAME).inv()) == 0) return null
    fun restore() {
        if (!isDisplayable) return
        user.SetWindowLong(hwnd, GWL_STYLE, style)
        resize(original)
    }
    if (resize(monitor.rcMonitor)) return ::restore
    restore()
    return null
}

internal fun seekDigit(key: Key): Int? = when (key) {
    Key.Zero, Key.NumPad0 -> 0
    Key.One, Key.NumPad1 -> 1
    Key.Two, Key.NumPad2 -> 2
    Key.Three, Key.NumPad3 -> 3
    Key.Four, Key.NumPad4 -> 4
    Key.Five, Key.NumPad5 -> 5
    Key.Six, Key.NumPad6 -> 6
    Key.Seven, Key.NumPad7 -> 7
    Key.Eight, Key.NumPad8 -> 8
    Key.Nine, Key.NumPad9 -> 9
    else -> null
}

@Composable
internal fun ApplicationScope.PlayerWindow(app: AppState, session: PlaybackSession, icon: Painter) {
    val request = session.request
    val available = remember { GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds }
    val state = rememberWindowState(width = minOf(1260, available.width - 20).dp,
        height = minOf(796, available.height - 20).dp, position = WindowPosition(Alignment.Center))
    var mode by remember { mutableStateOf(ViewMode.NORMAL) }
    var savedPlacement by remember { mutableStateOf(WindowPlacement.Floating) }
    var normalBounds by remember { mutableStateOf<java.awt.Rectangle?>(null) }
    var frame by remember { mutableStateOf<java.awt.Window?>(null) }
    val touched = remember { mutableLongStateOf(System.nanoTime()) }
    var visible by remember { mutableStateOf(true) }
    val minimal = mode == ViewMode.MINI
    val picker = remember(session) { mutableStateOf<String?>(null) }
    val dialogOpen = picker.value != null || app.overlay != null

    fun interact() {
        if (mode == ViewMode.FULLSCREEN || mode == ViewMode.MINI) touched.longValue = System.nanoTime()
        visible = true
    }
    fun mode(target: ViewMode) {
        val next = if (mode == target) ViewMode.NORMAL else target
        if (mode == ViewMode.NORMAL || mode == ViewMode.THEATER) {
            savedPlacement = state.placement
            if (savedPlacement == WindowPlacement.Floating) normalBounds = frame?.bounds
        }
        mode = next
        interact()
    }
    fun close() {
        app.playing = null
    }
    val activePlayer by rememberUpdatedState(session)
    fun shortcut(event: KeyEvent): Boolean {
        if (event.type != KeyEventType.KeyDown || app.overlay != null ||
            event.isCtrlPressed || event.isAltPressed || event.isMetaPressed) return false
        val player = activePlayer
        interact()
        when (event.key) {
            Key.Spacebar, Key.K -> player.pause()
            Key.J -> player.seek(player.position - 10)
            Key.L -> player.seek(player.position + 10)
            Key.DirectionLeft -> player.seek(player.position - if (event.isShiftPressed) 30 else 5)
            Key.DirectionRight -> player.seek(player.position + if (event.isShiftPressed) 30 else 5)
            Key.DirectionUp, Key.DirectionDown -> {
                val step = if (event.key == Key.DirectionUp) 5 else -5
                if (event.isShiftPressed && mode == ViewMode.FULLSCREEN) player.setVideoBrightness(player.brightness + step)
                else player.volume(app.settings.volume + step)
            }
            Key.F, Key.F11 -> mode(ViewMode.FULLSCREEN)
            Key.P -> if (event.isShiftPressed) app.previous(player.request) else mode(ViewMode.MINI)
            Key.T -> mode(ViewMode.THEATER)
            Key.M -> player.mute()
            Key.D -> player.toggleDanmaku()
            Key.N -> player.next()
            Key.Escape -> if (mode == ViewMode.NORMAL) close() else mode(ViewMode.NORMAL)
            else -> {
                if (player.live || event.isShiftPressed) return false
                val digit = seekDigit(event.key) ?: return false
                player.seek(player.length * digit / 10)
            }
        }
        return true
    }

    Window(onCloseRequest = ::close, state = state, icon = icon, title = session.title + " · SmartTube",
        alwaysOnTop = minimal, onPreviewKeyEvent = ::shortcut) {
        DisposableEffect(window) {
            frame = window
            onDispose { frame = null }
        }
        if (mode == ViewMode.FULLSCREEN) {
            DisposableEffect(window) {
                val restore = window.enterBorderlessFullscreen()
                if (restore == null) {
                    mode = ViewMode.NORMAL
                    session.message = "無法切換至全螢幕"
                }
                onDispose { restore?.invoke() }
            }
        }
        LaunchedEffect(mode) {
            val target = mode
            window.minimumSize = if (target == ViewMode.MINI) Dimension(340, 220) else Dimension(740, 470)
            if (target != ViewMode.FULLSCREEN) {
                session.setVideoBrightness(0)
                window.placement = if (target == ViewMode.MINI) WindowPlacement.Floating else savedPlacement
                delay(180)
                if (target == ViewMode.MINI) {
                    state.size = DpSize(462.dp, 318.dp)
                    state.position = WindowPosition(Alignment.BottomEnd)
                } else if (savedPlacement == WindowPlacement.Floating) {
                    normalBounds?.let { window.bounds = it }
                    normalBounds = null
                }
            }
            delay(160)
            window.invalidate()
            window.validate()
            window.repaint()
        }
        DesktopTheme(themes[app.settings.theme]) {
            val singleClick = remember(session) {
                val interval = java.awt.Toolkit.getDefaultToolkit().getDesktopProperty("awt.multiClickInterval") as? Int ?: 350
                javax.swing.Timer(interval) { session.pause() }.apply { isRepeats = false }
            }
            DisposableEffect(singleClick) { onDispose { singleClick.stop() } }
            val canvas = remember(session) {
                Canvas().also { surface ->
                    surface.isFocusable = false
                    surface.background = java.awt.Color.BLACK
                    val mouse = object : MouseAdapter() {
                        override fun mouseMoved(event: MouseEvent) = interact()
                        override fun mouseWheelMoved(event: MouseWheelEvent) {
                            interact()
                            session.volume(app.settings.volume - 3 * event.wheelRotation)
                        }
                        override fun mouseClicked(event: MouseEvent) {
                            interact()
                            singleClick.stop()
                            if (event.button == MouseEvent.BUTTON3) mode(ViewMode.THEATER)
                            else if (event.button == MouseEvent.BUTTON1) {
                                if (event.clickCount == 2) mode(ViewMode.FULLSCREEN)
                                else if (event.clickCount == 1) singleClick.start()
                            }
                        }
                    }
                    surface.addMouseMotionListener(mouse)
                    surface.addMouseListener(mouse)
                    surface.addMouseWheelListener(mouse)
                }
            }
            LaunchedEffect(session) {
                while (!canvas.isDisplayable || canvas.width == 0) delay(25)
                session.attached.complete(canvas)
            }
            LaunchedEffect(session, mode, session.paused, session.buffering, dialogOpen) {
                if ((mode == ViewMode.FULLSCREEN || mode == ViewMode.MINI) && !session.paused && !session.buffering && !dialogOpen) {
                    visible = true
                    touched.longValue = System.nanoTime()
                    while (true) {
                        val idle = (System.nanoTime() - touched.longValue) / 1_000_000
                        visible = idle < 3000
                        delay(if (visible) (3000 - idle).coerceAtLeast(1L) else 500L)
                    }
                } else visible = true
            }
            LaunchedEffect(session.message) {
                if (session.message.isNotEmpty()) { delay(4300); session.message = "" }
            }
            val segment = (session.position * 1000).toLong() / DanmakuSegment.LENGTH_MS + 1
            LaunchedEffect(session, segment, session.ready, session.danmaku) { session.loadDanmaku(segment) }
            val chat = remember(session) { mutableStateListOf<Danmaku>() }
            DisposableEffect(session, session.live && session.ready) {
                val subscription = if (session.live && session.ready) {
                    Danmaku.watchLive(session.id).observeOn(Schedulers.from(java.awt.EventQueue::invokeLater)).subscribe({ item ->
                        if (chat.size >= 100) chat.removeRange(0, 20)
                        chat.add(item)
                        if (session.danmaku) session.offerDanmaku(item)
                    }, { session.message = "直播留言連線中斷" })
                } else null
                onDispose { subscription?.dispose() }
            }
            Column(Modifier.fillMaxSize().background(palette.canvas)) {
                if (session.error.isNotBlank()) {
                    Status(session.error, "重新播放") {
                        app.play(session.retryRequest())
                    }
                } else {
                    Row(Modifier.fillMaxWidth().weight(1f)) {
                        key(canvas) {
                            SwingPanel(background = Color.Black, factory = { canvas }, modifier = Modifier.weight(1f).fillMaxHeight())
                        }
                        if (mode == ViewMode.NORMAL && state.size.width >= 1000.dp) {
                            PlaybackSidebar(session, chat)
                        }
                    }
                    Controls(session, mode, visible, state.size.width < 900.dp, picker, ::mode)
                }
            }
            app.overlay?.let { OverlayWindow(app, it) }
        }
    }
}

@Composable
private fun PlaybackSidebar(session: PlaybackSession, chat: List<Danmaku>) {
    var page by remember { mutableIntStateOf(0) }
    var comments by remember(session) { mutableStateOf<String?>(null) }
    LaunchedEffect(session) {
        if (page != 2 || session.live || session.app.queue.isEmpty()) page = 0
    }
    Column(Modifier.width(360.dp).fillMaxHeight().background(palette.panel).padding(13.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!session.live) {
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Chip("簡介與選集", page == 0) { page = 0 }
                if (comments != null) Chip("留言", page == 1) { page = 1 }
                val count = session.app.queue.size
                Chip(if (count == 0) "佇列" else "佇列 ($count)", page == 2) { page = 2 }
            }
        }
        if (session.live) {
            LiveChat(chat)
        } else if (page == 2) {
            val queue = session.app.queue
            if (queue.isEmpty()) Text("播放佇列是空的", color = palette.muted)
            val next = queue.firstOrNull { !session.request.matches(it.videoId) }
            LocalList(queue) { entry ->
                val current = session.request.matches(entry.videoId)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(entry.title, Modifier.weight(1f).actionSurface(current) {
                        session.app.open(entry)
                    }.padding(10.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (!current && entry !== next) Tool(0xE893, "排在下一部") {
                        session.app.enqueue(entry, next = true)
                    }
                    Tool(0xE711, "從佇列移除") { queue.remove(entry) }
                }
            }
        } else if (session.plan != null) {
            key(session) {
                if (page == 0) DetailPanel(session.app, session.id, session.title, false) {
                    comments = it.commentsKey
                    session.nextItem = it.nextVideo
                }
                else comments?.let { CommentPanel(session.app, it) }
            }
        }
    }
}

@Composable
internal fun LiveChat(chat: List<Danmaku>) {
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    Row(Modifier.fillMaxWidth().heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("直播聊天室", Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.Bold)
        if (state.canScrollBackward) Chip("回到最新") { scope.launch { state.scrollToItem(0) } }
    }
    LazyColumn(Modifier.fillMaxWidth(), state = state, reverseLayout = true,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Top)) {
        item("latest") { Spacer(Modifier.height(1.dp)) }
        items(chat.asReversed(), key = { it }) { entry ->
            Text(entry.authorName + "　" + entry.message, color = palette.muted, fontSize = 14.sp)
        }
    }
}

@Composable
private fun Controls(session: PlaybackSession, mode: ViewMode, visible: Boolean, narrow: Boolean,
                     picker: MutableState<String?>, choose: (ViewMode) -> Unit) {
    val app = session.app
    val settings = app.settings
    val plan = session.plan
    val mini = mode == ViewMode.MINI
    var dragging by remember(session) { mutableStateOf<Float?>(null) }
    var previewRequested by remember(session) { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    if ((mode == ViewMode.FULLSCREEN || mini) && !visible && !hovered && dragging == null &&
        picker.value == null && !session.ended && session.message.isEmpty()) return
    val status = when {
        session.message.isNotBlank() -> session.message
        app.notice.isNotBlank() -> app.notice
        session.ended -> "播放完畢"
        session.buffering -> "正在載入…"
        session.live -> "直播中"
        else -> session.decoder
    }
    Column(Modifier.fillMaxWidth().hoverable(interaction).padding(horizontal = 12.dp, vertical = if (mini) 0.dp else 6.dp)) {
        if (previewRequested && !mini) key(session) { SeekPreview(session.id, dragging, session.length) }
        if (!mini || session.buffering || session.audioUnavailable) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(session.title, Modifier.weight(1f), fontWeight = FontWeight.Bold, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, fontSize = 15.sp)
                if (session.buffering) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                if (session.audioUnavailable && !session.buffering && !session.ended &&
                    session.message.isEmpty() && app.notice.isEmpty()) {
                    Chip("找不到音訊裝置，點此重試", icon = 0xE74F) { session.retryAudio() }
                } else {
                    Text(status, Modifier.widthIn(max = 380.dp), color = palette.focus, fontSize = 13.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                }
            }
        }
        PublicationTime(session.publishedMs)
        if (!mini && !session.live) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                Text(clockText((dragging?.toDouble() ?: session.position).toLong()), fontSize = 13.sp)
                Slider(value = dragging ?: session.position.toFloat().coerceIn(0f, session.length.toFloat().coerceAtLeast(1f)),
                    onValueChange = {
                        dragging = it
                        if (session.id.startsWith("BV")) previewRequested = true
                    }, enabled = session.ready, modifier = Modifier.weight(1f).height(34.dp),
                    onValueChangeFinished = { dragging?.let { session.seek(it.toDouble()) }; dragging = null },
                    valueRange = 0f..session.length.toFloat().coerceAtLeast(1f))
                Text(clockText(session.length.toLong()), fontSize = 13.sp)
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Tool(if (session.paused || session.ended) 0xE768 else 0xE769, "播放或暫停") { session.pause() }
            if (session.canAdvance) Tool(0xE893, "下一部") { session.next() }
            val silent = session.muted || settings.volume == 0
            Tool(if (silent) 0xE74F else 0xE767, if (silent) "取消靜音" else "靜音") { session.mute() }
            if (!mini) {
                if (!narrow || plan?.captions.isNullOrEmpty()) {
                    Slider(value = settings.volume.toFloat(), onValueChange = { session.volume(it.toInt()) },
                        modifier = Modifier.width(88.dp), valueRange = 0f..100f)
                }
                if (Danmaku.supports(session.id)) {
                    Chip("彈幕", session.danmaku) { session.toggleDanmaku() }
                    Tool(0xE724, "發送彈幕") { sendBullet(session) }
                }
            }
            Spacer(Modifier.weight(1f))
            if (!mini && plan != null && !session.live) {
                PlayerChoice(picker, "播放速度", speeds.map { it.toString() + "×" }, speeds.indexOf(settings.speed).coerceAtLeast(0)) {
                    session.speed(speeds[it])
                }
                PlayerChoice(picker, "畫質與編碼", plan.labels, session.quality) { session.changeQuality(it) }
                if (plan.captions.isNotEmpty()) PlayerChoice(picker, "字幕", listOf("字幕關閉") + plan.captions.map { it.name },
                    session.subtitle + 1, if (narrow) "字幕" else null) { session.captions(it - 1) }
                Tool(0xE90A, "影片詳情") { app.overlay = Overlay.Detail(session.id, session.title) }
            }
            if (!mini) Tool(0xE7F4, "劇院模式", mode == ViewMode.THEATER) { choose(ViewMode.THEATER) }
            Tool(0xEE49, "子母畫面", mini) { choose(ViewMode.MINI) }
            Tool(0xE740, "全螢幕", mode == ViewMode.FULLSCREEN) { choose(ViewMode.FULLSCREEN) }
        }
    }
}

@Composable
private fun PlayerChoice(picker: MutableState<String?>, title: String, choices: List<String>, selected: Int,
                         label: String? = null, change: (Int) -> Unit) {
    Box(Modifier.widthIn(max = 138.dp)) {
        Chip(label ?: choices[selected], icon = 0xE70D) { picker.value = title }
    }
    if (picker.value == title) DialogWindow(onCloseRequest = { picker.value = null }, title = title,
        state = rememberDialogState(width = 310.dp, height = minOf(600, 104 + 52 * choices.size).dp),
        onPreviewKeyEvent = { event ->
            if (event.key == Key.Escape) { picker.value = null; true } else false
        }) {
        val scroll = rememberScrollState()
        val density = androidx.compose.ui.platform.LocalDensity.current
        LaunchedEffect(selected) {
            scroll.scrollTo(with(density) { ((selected - 3).coerceAtLeast(0) * 48).dp.roundToPx() })
        }
        Column(Modifier.fillMaxSize().background(palette.canvas).verticalScroll(scroll).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            choices.forEachIndexed { index, label ->
                Row(Modifier.fillMaxWidth().actionSurface(index == selected) {
                    picker.value = null
                    if (selected != index) change(index)
                }.padding(12.dp)) {
                    Text(label, Modifier.weight(1f))
                    if (index == selected) Glyph(0xE73E, 16, palette.focus)
                }
            }
        }
    }
}

private fun sendBullet(player: PlaybackSession) {
    val app = player.app
    if (!signIn.isSigned) { app.login(); return }
    try {
        val send = DanmakuSend(player.id, (player.position * 1000).toLong())
        app.overlay = Overlay.Prompt("發送公開彈幕", send.target(), "送出", "") { input ->
            app.edit { send.sendConfirmed(input) }
        }
    } catch (error: Exception) {
        player.message = error.displayMessage()
    }
}
