package com.liskovsoft.bilibili

import androidx.compose.runtime.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.swing.Swing
import java.awt.Canvas
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

private val streamLookups = Dispatchers.IO.limitedParallelism(3)

internal fun PlayRequest.startPosition(duration: Double, saved: Double, rememberShortVideos: Boolean = true): Double {
    if (live || handoff != null) return 0.0
    val start = resume ?: saved.takeIf {
        it in 1.0..(duration - 4) && BiliPlayback.canResumePosition((duration * 1000).toLong(), rememberShortVideos)
    } ?: 0.0
    return start.takeIf { it.isFinite() && it >= 0 && it < duration } ?: 0.0
}

internal class AudioOutputMonitor {
    private var missingSince: Long? = null
    private var devices: Int? = null

    fun sample(now: Long, missingTrack: Boolean, fallbackDevices: Int?): Boolean {
        val since = missingSince
        if (!missingTrack) missingSince = null
        else if (since == null) missingSince = now
        else check(now - since < 4_000_000_000L) { "音訊輸出失敗，請檢查裝置或重新播放" }
        val previous = devices
        devices = fallbackDevices
        return previous != null && fallbackDevices != null && fallbackDevices > previous
    }
}

internal class PlaybackSession(val app: AppState, val request: PlayRequest) {
    val attached = CompletableDeferred<Canvas>()
    private val commands = Channel<(Mpv) -> Unit>(64)
    private val pendingSeek = AtomicReference<Double?>(null)
    @Volatile private var audioChanged = false
    private val bullets = BulletScreen()
    private val settings = app.settings
    private val account = signIn.currentSession()
    private val reporter = if (!request.incognito && request.handoff == null && account != null &&
        request.id.startsWith("BV")) BiliActions() else null
    private var lastReportJob: Job? = null
    private val initialVolume = settings.volume
    private var volumeBeforeZero = 5
    private var localEntry: org.json.JSONObject? = null
    private var advancing = false
    private var lastReport = -1.0
    private var hasPlayed = false
    var plan by mutableStateOf<StreamPlan?>(null)
    var id by request::resolvedId
    var position by mutableDoubleStateOf(0.0)
    var length by mutableDoubleStateOf(0.0)
    var buffering by mutableStateOf(true)
    var paused by mutableStateOf(false)
    var muted by mutableStateOf(false)
    var brightness = 0
        private set
    var audioUnavailable by mutableStateOf(false)
        private set
    var ready by mutableStateOf(false)
    var ended by mutableStateOf(false)
    var error by mutableStateOf("")
    var message by mutableStateOf("")
    var quality by mutableIntStateOf(0)
    var subtitle by mutableIntStateOf(-1)
    var decoder by mutableStateOf("")
    var nextItem by mutableStateOf<com.liskovsoft.mediaserviceinterfaces.data.MediaItem?>(null)
    val live get() = request.live
    val canAdvance get() = !live || app.queue.any { it.videoId != id }
    val title get() = (if (request.incognito) "無痕播放 · " else "") +
        request.title.ifBlank { plan?.info?.title.orEmpty().ifBlank { request.id } }
    val publishedMs get() = if (live) 0L else (plan?.info as? BiliPlayback)?.publishedMs?.takeIf { it > 0 }
        ?: request.item?.takeIf { it.videoId == id }?.publishedDate ?: 0L
    val danmaku get() = settings.danmaku && Danmaku.supports(id)

    suspend fun run(canvas: Canvas) {
        try {
            val lookup = app.scope.async(streamLookups) {
                val target = request.resolveId()
                ensureActive()
                target to StreamPlan(BiliPlayback.resolve(target))
            }
            val (target, source) = try { lookup.await() } finally { lookup.cancel() }
            id = target
            check(account === signIn.currentSession()) { "登入狀態已變更" }
            request.firstPartAlias = (source.info as? BiliPlayback)?.firstPartAlias
            if (app.playing === request && request.firstPartAlias != null && app.queue.any { it.videoId == id }) {
                app.queue.removeAll { it.videoId == request.firstPartAlias }
            }
            plan = source
            quality = source.select(settings.resolution)
            length = (source.info.mediaDurationMs / 1000.0).coerceAtLeast(0.0)
            val saved = if (request.handoff == null && !live && account == null && settings.localProgress) {
                try {
                    withContext(Dispatchers.IO) {
                        if (!request.incognito) localEntry = GuestHistory.entry(id, source, request.item).apply {
                            if (publishedMs > 0) put(if (BiliSeries.isEpisode(id)) "pub_time" else "pubdate", publishedMs / 1000)
                        }
                        GuestHistory.position(id, request.firstPartAlias)
                    }
                } catch (failure: Exception) {
                    message = failure.displayMessage()
                    0.0
                }
            } else if (account != null && request.handoff == null) {
                val server = (source.info as? BiliPlayback)?.accountResumeMs
                if (server != null) server / 1000.0 else request.item?.startTimeSeconds?.toDouble() ?: 0.0
            } else 0.0
            position = request.startPosition(length, saved, settings.rememberShortVideos)
            withContext(Dispatchers.IO) {
                Mpv(canvas, settings.hardware).use { player ->
                    player.set("volume", settings.volume)
                    if (!live) player.set("speed", settings.speed)
                    player.load(source, quality, position)
                    process(player)
                }
            }
        } catch (unavailable: LinkageError) {
            error = "無法載入 Windows 播放器，請確認已安裝 x64 版原生元件。"
        } catch (failure: Exception) {
            error = failure.displayMessage()
        } finally {
            ready = false
            commands.close()
            withContext(NonCancellable) {
                if (settings.volume != initialVolume) app.persist("volume", settings.volume)
                report(position, true)
                if (localEntry != null) {
                    lastReportJob?.join()
                    if (app.shelf.page.section == Section.HISTORY && account === signIn.currentSession()) app.refresh()
                }
            }
        }
    }

    private fun report(at: Double, final: Boolean) {
        val target = reporter
        val entry = localEntry
        if (request.incognito || !hasPlayed || !at.isFinite() || account !== signIn.currentSession() ||
            at < 2 || at == lastReport) return
        if (account == null && (!settings.localProgress || entry == null)) return
        if (account != null && (!settings.reportProgress || target == null)) return
        if (!final && lastReport >= 0 && kotlin.math.abs(at - lastReport) < 20) return
        lastReport = at
        val video = id
        lastReportJob = app.writeProgress {
            try {
                if (account !== signIn.currentSession()) return@writeProgress
                if (entry != null && settings.localProgress) GuestHistory.save(entry, at.toInt(), request.firstPartAlias)
                else if (target != null && settings.reportProgress) target.history(video, at.toFloat())
            } catch (failure: Exception) {
                app.scope.launch {
                    if (account === signIn.currentSession()) message = failure.displayMessage()
                }
            }
        }
    }

    private suspend fun process(mpv: Mpv) {
        var sampled = 0L
        var hadBullets = false
        var playing = false
        var fileReady = false
        var finished = false
        var lastPosition = position
        var audioSampled = 0L
        val audio = AudioOutputMonitor()
        while (currentCoroutineContext().isActive) {
            if (audioChanged) {
                audioChanged = false
                mpv.set("volume", settings.volume)
                mpv.set("mute", if (muted) "yes" else "no")
            }
            while (true) {
                val command = commands.tryReceive().getOrNull() ?: break
                command(mpv)
            }
            if (mpv.loading) {
                fileReady = false
                playing = false
                finished = false
            }
            for (event in mpv.poll()) {
                when (event) {
                    Mpv.Event.LOADED -> {
                        fileReady = true
                        playing = false
                        finished = false
                        if (subtitle >= 0) applyCaption(mpv, subtitle, restoring = true)
                        audioSampled = 0L
                    }
                    Mpv.Event.PLAYING -> if (fileReady) { playing = true; hasPlayed = true }
                    Mpv.Event.FAILED -> error("無法播放此串流，請重新載入或切換畫質")
                    Mpv.Event.FINISHED -> {
                        fileReady = false
                        playing = false
                        finished = true
                        withContext(Dispatchers.Swing) {
                            ended = true
                            ready = false
                            buffering = false
                            if (!live && length > 0) {
                                position = length
                                report(length, true)
                                if (settings.autoplay) next()
                            }
                        }
                    }
                }
            }
            val now = System.nanoTime()
            val show = fileReady && danmaku
            val sample = now - sampled >= 180_000_000L
            val seek = if (fileReady) pendingSeek.getAndSet(null) else null
            if (seek != null) {
                mpv.command("seek", seek.toString(), "absolute+exact")
                lastPosition = seek
            } else if (fileReady && (show || sample)) {
                lastPosition = mpv.get("time-pos")?.toDoubleOrNull() ?: lastPosition
            }
            if (show) {
                val time = if (live) TimeUnit.NANOSECONDS.toMillis(now) else (lastPosition * 1000).toLong()
                mpv.overlay(bullets.render(time))
            } else if (hadBullets) {
                bullets.clear()
                mpv.overlay("")
            }
            hadBullets = show
            if (sample && !finished) {
                sampled = now
                val pausedNow = mpv.get("pause") == "yes"
                val waiting = !fileReady || (!playing && !pausedNow) || mpv.get("paused-for-cache") == "yes"
                val fallback = if (now - audioSampled >= 1_000_000_000L) {
                    audioSampled = now
                    val missing = !waiting && !pausedNow && plan?.audio != null && mpv.get("audio-out-params/samplerate") == null
                    val silent = fileReady && mpv.get("current-ao") == "null"
                    val devices = if (silent) mpv.get("audio-device-list/count")?.toIntOrNull() else null
                    if (audio.sample(now, missing, devices)) reconnectAudio(mpv)
                    silent
                } else null
                val hardware = if (fileReady && decoder.isEmpty()) mpv.get("hwdec-current") else null
                withContext(Dispatchers.Swing) {
                    ready = fileReady
                    buffering = waiting
                    paused = pausedNow
                    if (fallback != null) audioUnavailable = fallback
                    if (fileReady && pendingSeek.get() == null) {
                        position = lastPosition.coerceAtLeast(0.0)
                        if (!waiting && !pausedNow) report(position, false)
                    }
                    if (!hardware.isNullOrBlank()) decoder = if (hardware == "no") "軟體解碼" else hardware.uppercase()
                }
            }
            delay(if (show && bullets.animating && !paused) 33 else 80)
        }
    }

    fun offerDanmaku(item: Danmaku) = bullets.receive(item)

    suspend fun loadDanmaku(segment: Long) {
        bullets.segment = null
        if (!danmaku || live || !ready) return
        try {
            bullets.segment = withContext(Dispatchers.IO) { DanmakuSegment.load(id, segment) }
        } catch (failure: Exception) {
            message = "彈幕：" + failure.displayMessage()
        }
    }

    private fun enqueue(command: (Mpv) -> Unit): Boolean {
        if (commands.trySend(command).isSuccess) return true
        message = "播放器忙碌中，請稍後再試"
        return false
    }

    fun requestPause(value: Boolean) {
        if (ready) enqueue { it.set("pause", if (value) "yes" else "no") }
    }

    fun pause() {
        if (ended) {
            if (live) app.play(request.copy(attempt = request.attempt + 1)) else changeQuality(quality, 0.0)
            return
        }
        if (ready) enqueue { it.command("cycle", "pause") }
    }

    fun retryRequest() = request.copy(
        resume = if (hasPlayed && !live && request.handoff == null) position else request.resume,
        attempt = request.attempt + 1
    )

    fun seek(seconds: Double) {
        if (live || !ready || !seconds.isFinite() || length <= 0.0) return
        val target = seconds.coerceIn(0.0, (length - 0.1).coerceAtLeast(0.0))
        pendingSeek.set(target)
        position = target
    }

    fun setVideoBrightness(value: Int) {
        val level = value.coerceIn(-100, 100)
        if (brightness == level) return
        if (enqueue {
            try {
                it.set("brightness", level)
            } catch (_: IllegalStateException) {
                message = "目前無法調整影片亮度"
            }
        }) {
            brightness = level
            message = "影片亮度 ${if (level > 0) "+" else ""}$level"
        }
    }

    fun volume(value: Int) {
        val next = value.coerceIn(0, 100)
        if (next == 0 && settings.volume > 0) volumeBeforeZero = settings.volume
        settings.volume = next
        muted = false
        audioChanged = true
        message = "音量 $next%"
    }

    fun mute() {
        if (settings.volume == 0) return volume(volumeBeforeZero)
        muted = !muted
        audioChanged = true
    }

    fun retryAudio() {
        message = "正在重新連接音訊裝置…"
        enqueue(::reconnectAudio)
    }

    private fun reconnectAudio(mpv: Mpv) {
        try {
            mpv.command("ao-reload")
        } catch (_: IllegalStateException) {
            message = "無法重新連接音訊裝置，請重新播放"
        }
    }

    fun speed(value: Double) {
        if (live || value !in speeds || !enqueue { it.set("speed", value) }) return
        settings.speed = value
        app.persist("speed", value)
    }

    fun changeQuality(index: Int, at: Double = position) {
        val source = plan ?: return
        if (live || index !in source.videos.indices || (!ready && !ended)) return
        if (!enqueue { it.load(source, index, at) }) return
        quality = index
        buffering = true
        ended = false
        ready = false
        decoder = ""
        pendingSeek.set(null)
    }

    fun captions(index: Int) {
        val source = plan ?: return
        if (!ready || index !in -1..source.captions.lastIndex) return
        enqueue { applyCaption(it, index) }
    }

    private fun applyCaption(mpv: Mpv, index: Int, restoring: Boolean = false) {
        try {
            mpv.caption(if (index < 0) null else checkNotNull(plan).captions[index])
            subtitle = index
        } catch (_: Exception) {
            if (restoring) subtitle = -1
            message = if (index < 0) "無法關閉字幕，請再試一次" else "字幕載入失敗，請重新選擇字幕"
        }
    }

    fun toggleDanmaku() {
        if (!Danmaku.supports(id)) { message = "此影片不支援彈幕"; return }
        settings.danmaku = !settings.danmaku
        app.persist("danmaku", settings.danmaku)
        message = if (settings.danmaku) "彈幕已開啟" else "彈幕已關閉"
    }

    fun next() {
        if (advancing || !canAdvance || request.handoff != null && ended ||
            app.playing !== request || account !== signIn.currentSession()) return
        app.queue.removeAll { request.matches(it.videoId) }
        (app.queue.firstOrNull() ?: nextItem)?.let { app.open(it); return }
        advancing = true
        app.scope.launch {
            try {
                val item = withContext(Dispatchers.IO) { BiliMetadata.load(id).nextVideo }
                if (app.playing !== request || account !== signIn.currentSession()) return@launch
                val next = app.queue.firstOrNull() ?: item ?: app.shelf.items.asSequence()
                    .dropWhile { !request.matches(it.videoId) }.drop(1)
                    .firstOrNull { !it.videoId.isNullOrBlank() && !it.isLive && !request.matches(it.videoId) }
                if (next == null) message = "已到播放清單結尾" else app.open(next)
            } catch (failure: Exception) {
                message = failure.displayMessage()
            } finally {
                advancing = false
            }
        }
    }
}
