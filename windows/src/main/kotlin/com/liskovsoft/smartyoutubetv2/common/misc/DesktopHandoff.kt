package com.liskovsoft.smartyoutubetv2.common.misc

import androidx.compose.runtime.*
import com.liskovsoft.bilibili.AppState
import com.liskovsoft.bilibili.Overlay
import com.liskovsoft.bilibili.PlayRequest
import com.liskovsoft.bilibili.PlaybackSession
import com.liskovsoft.smartyoutubetv2.common.misc.BiliHandoffProtocol.Control
import com.liskovsoft.smartyoutubetv2.common.misc.BiliHandoffProtocol.Status
import kotlinx.coroutines.*
import kotlinx.coroutines.swing.Swing
import java.awt.EventQueue
import java.awt.Window
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InterfaceAddress
import java.net.NetworkInterface
import java.util.concurrent.TimeUnit

internal class DesktopHandoff(private val app: AppState) {
    data class Link(val name: String, val binding: InterfaceAddress)

    fun networks(): List<Link> = NetworkInterface.networkInterfaces().use { interfaces ->
        interfaces.filter { it.isUp && !it.isLoopback && !it.isVirtual && !it.isPointToPoint }
            .toList().flatMap { device ->
                device.interfaceAddresses.filter {
                    it.address is Inet4Address && it.address.isSiteLocalAddress && it.networkPrefixLength.toInt() in 8..31
                }.map { Link(device.displayName, it) }
            }
    }

    var player: PlaybackSession? = null
    var code by mutableStateOf("")
        private set
    var peer by mutableStateOf("")
        private set
    var paired by mutableStateOf(false)
        private set
    var starting by mutableStateOf(false)
        private set
    private var server: BiliHandoffServer? = null
    private var protocol: BiliHandoffProtocol? = null
    private var listener: Job? = null
    private var monitor: Job? = null
    private var selection: PlayRequest? = null
    private var deadline = 0L

    private fun now() = TimeUnit.NANOSECONDS.toMillis(System.nanoTime())

    private fun foreground() = Window.getWindows().any { it.isActive && it.isShowing }

    private val receiver = object : BiliHandoffProtocol.Receiver {
        override fun confirm(phone: InetAddress) {
            if (app.overlay !== Overlay.Pairing || !foreground()) { stop(); return }
            code = ""
            peer = phone.hostAddress
        }

        override fun play(bvid: String): Boolean {
            if (!paired || app.overlay != null || !foreground()) return false
            val request = PlayRequest(bvid, handoff = Any())
            selection = request
            deadline = now() + 30_000
            app.play(request)
            return true
        }

        override fun control(action: Control): Boolean {
            val session = player ?: return false
            if (!paired || !session.ready || session.request !== selection || app.playing !== selection ||
                app.overlay != null || !foreground()) return false
            when (action) {
                Control.RESUME -> session.requestPause(false)
                Control.PAUSE -> session.requestPause(true)
                Control.BACK_10 -> session.seek(session.position - 10)
                Control.FORWARD_10 -> session.seek(session.position + 10)
            }
            return true
        }
    }

    fun start(link: Link) {
        if (protocol != null || app.overlay !== Overlay.Pairing) return
        val state = BiliHandoffProtocol(receiver, ::now)
        protocol = state
        starting = true
        listener = app.scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    BiliHandoffServer(state, EventQueue::invokeLater, BiliHandoffTls()).use { socket ->
                        val offer = socket.bind(link.binding.address as Inet4Address)
                        withContext(Dispatchers.Swing) {
                            if (state !== protocol) throw CancellationException()
                            server = socket
                            code = offer
                            starting = false
                        }
                        socket.listen(link.binding.networkPrefixLength.toInt())
                    }
                }
            } catch (failure: Exception) {
                if (state === protocol) stop("無法維持區域網路連線，請檢查電腦的網路與權限。")
            }
        }
        monitor = app.scope.launch {
            var scan = 0
            while (isActive && state === protocol) {
                delay(500)
                if (state.remaining() <= 0 || (!paired && app.overlay !== Overlay.Pairing)) {
                    stop("手機配對已結束")
                    break
                }
                if (++scan == 6) {
                    scan = 0
                    val linked = withContext(Dispatchers.IO) { runCatching { link in networks() }.getOrDefault(false) }
                    if (!linked) { stop("網路已變更，請重新配對"); break }
                }
                val current = player
                if (selection == null || deadline == 0L) continue
                val status = when {
                    app.playing !== selection -> Status.REPLACED
                    now() >= deadline -> Status.FAILED
                    current == null || current.request !== selection -> continue
                    current.error.isNotBlank() -> Status.FAILED
                    current.ready && !current.buffering && !current.paused -> Status.PLAYING
                    else -> continue
                }
                state.complete(status)
                deadline = 0L
            }
        }
    }

    fun approve() {
        if (app.overlay !== Overlay.Pairing || peer.isBlank() || protocol?.approve() != true) {
            stop("配對已逾時")
            return
        }
        paired = true
        app.dismiss()
        app.notify("手機已配對。可從工具列中斷。")
    }

    fun stop(message: String? = null) {
        protocol?.close()
        protocol = null
        listener?.cancel()
        monitor?.cancel()
        server?.close()
        server = null
        listener = null
        monitor = null
        paired = false
        code = ""
        peer = ""
        starting = false
        deadline = 0
        selection = null
        if (app.overlay === Overlay.Pairing) app.overlay = null
        if (message != null) app.notify(message)
    }
}
