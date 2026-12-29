package com.liskovsoft.bilibili

import com.liskovsoft.mediaserviceinterfaces.data.MediaFormat
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo
import com.liskovsoft.mediaserviceinterfaces.data.MediaSubtitle
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.StringArray
import java.awt.Canvas
import java.nio.file.Files
import java.nio.file.Path
import java.util.Base64

internal val nativeDirectory: Path by lazy {
    System.getProperty("smarttube.native")?.let { Path.of(it) }
        ?: Path.of(Mpv::class.java.protectionDomain.codeSource.location.toURI()).parent
}

private interface MpvApi : Library {
    fun mpv_create(): Pointer?
    fun mpv_initialize(handle: Pointer): Int
    fun mpv_set_option_string(handle: Pointer, name: String, value: String): Int
    fun mpv_set_property_string(handle: Pointer, name: String, value: String): Int
    fun mpv_get_property_string(handle: Pointer, name: String): Pointer?
    fun mpv_command(handle: Pointer, args: Pointer): Int
    fun mpv_wait_event(handle: Pointer, timeout: Double): Pointer
    fun mpv_free(value: Pointer)
    fun mpv_error_string(error: Int): String
    fun mpv_terminate_destroy(handle: Pointer)
}

private val api by lazy {
    val path = nativeDirectory.resolve("libmpv-2.dll").toAbsolutePath()
    check(Files.isRegularFile(path)) { "找不到 libmpv-2.dll，請重新安裝 SmartTube" }
    Native.load(path.toString(), MpvApi::class.java, mapOf(Library.OPTION_STRING_ENCODING to "UTF-8"))
}

internal class StreamPlan(val info: MediaItemFormatInfo) {
    val videos: List<MediaFormat> = info.adaptiveFormats.orEmpty().filter { it.format.startsWith("video/") }
        .sortedWith(compareByDescending<MediaFormat> { it.height }.thenByDescending { it.fps.toDoubleOrNull() ?: 0.0 }
            .thenByDescending { it.mimeType.contains("avc") }.thenByDescending { it.bitrate.toIntOrNull() ?: 0 })
    val audio = info.adaptiveFormats.orEmpty().filter { it.format.startsWith("audio/") }
        .maxWithOrNull(compareBy<MediaFormat> { it.mimeType.contains("mp4a") }.thenBy { it.bitrate.toIntOrNull() ?: 0 })
    val captions = info.subtitles.orEmpty()
    val live = info.isLive
    val labels = videos.map { it.qualityLabel + " · " + it.mimeType.substringAfter("codecs=\"").substringBefore('.').trim('"').uppercase() }

    init {
        require(if (live) !info.hlsManifestUrl.isNullOrEmpty() else videos.isNotEmpty()) { "沒有可用的影片來源" }
    }

    fun select(maxHeight: Int) = if (live || maxHeight <= 0) 0 else videos.indexOfFirst { it.height <= maxHeight }
        .takeIf { it >= 0 } ?: videos.lastIndex

    fun url(index: Int): String = if (live) info.hlsManifestUrl else videos[index].url
}

internal class Mpv(canvas: Canvas, hardware: Boolean) : AutoCloseable {
    private val handle = checkNotNull(api.mpv_create()) { "無法建立播放器" }
    private var closed = false
    private val captionFiles = mutableMapOf<String, Path>()
    private var lastOverlay = ""
    private val remaining = ArrayDeque<String>()
    private var audioSources: List<String> = emptyList()
    private var startPosition = 0.0
    private var started = false
    var loading = false
        private set

    init {
        try {
            val window = Pointer.nativeValue(Native.getComponentPointer(canvas))
            require(window != 0L) { "播放視窗尚未就緒" }
            mapOf(
                "config" to "no", "load-scripts" to "no", "ytdl" to "no", "osc" to "no",
                "input-default-bindings" to "no", "input-vo-keyboard" to "no",
                "sub-auto" to "no", "audio-file-auto" to "no", "autoload-files" to "no",
                "wid" to window.toString(), "vo" to "gpu-next", "gpu-api" to "d3d11",
                "hwdec" to if (hardware) "auto-safe" else "no",
                "audio-fallback-to-null" to "yes",
                "user-agent" to BiliHttp.USER_AGENT, "referrer" to "https://www.bilibili.com/",
                "network-timeout" to "15", "cache" to "yes", "demuxer-max-bytes" to "48MiB",
                "demuxer-max-back-bytes" to "12MiB", "osd-level" to "0", "idle" to "yes",
                "sub-font" to "Microsoft JhengHei UI", "sub-font-size" to "40"
            ).forEach { (name, value) -> verify(api.mpv_set_option_string(handle, name, value), name) }
            verify(api.mpv_initialize(handle), "啟動")
        } catch (failure: Throwable) {
            close()
            throw failure
        }
    }

    private fun verify(code: Int, operation: String) {
        if (code < 0) throw IllegalStateException("播放器 $operation 失敗（${api.mpv_error_string(code)}）")
    }

    fun get(name: String): String? {
        check(!closed)
        val result = api.mpv_get_property_string(handle, name) ?: return null
        return try { result.getString(0, "UTF-8") } finally { api.mpv_free(result) }
    }

    fun set(name: String, value: Any) {
        check(!closed)
        verify(api.mpv_set_property_string(handle, name, value.toString()), name)
    }

    fun command(vararg args: String) {
        check(!closed)
        StringArray(arrayOf(*args), "UTF-8").use { verify(api.mpv_command(handle, it), args.first()) }
    }

    fun load(plan: StreamPlan, index: Int, position: Double) {
        remaining.clear()
        remaining.addAll(if (plan.live) listOf(plan.url(index)) else sources(plan.videos[index]))
        audioSources = plan.audio?.let(::sources).orEmpty()
        startPosition = if (plan.live || !position.isFinite()) 0.0 else position.coerceAtLeast(0.0)
        loadNext()
    }

    private fun sources(format: MediaFormat): List<String> =
        (format as? BiliDashFormat)?.sources ?: listOf(format.url)

    private fun loadNext() {
        loading = true
        started = false
        val url = requireNotNull(BiliPlayback.mediaUrl(remaining.removeFirst())) { "播放網址無效" }
        if (startPosition == 0.0) command("loadfile", url, "replace")
        else command("loadfile", url, "replace", "-1", "start=$startPosition")
    }

    private fun attachAudio() {
        for (source in audioSources) {
            val url = requireNotNull(BiliPlayback.mediaUrl(source)) { "音訊網址無效" }
            try {
                command("audio-add", url, "select")
                return
            } catch (failure: IllegalStateException) {
                if (source == audioSources.last()) throw IllegalStateException("無法載入音訊軌，請重新播放")
            }
        }
    }

    fun caption(track: MediaSubtitle?) {
        if (track == null) {
            set("sid", "no")
            return
        }
        val data = track.baseUrl
        val prefix = "data:text/vtt;base64,"
        require(data.startsWith(prefix) && data.length < 12_000_000) { "字幕格式無效" }
        val file = captionFiles[data]?.takeUnless { Files.notExists(it) } ?: run {
            val bytes = Base64.getDecoder().decode(data.substring(prefix.length))
            require(bytes.decodeToString(0, minOf(6, bytes.size)) == "WEBVTT") { "字幕格式無效" }
            val directory = Files.createDirectories(BiliPlatform.DATA.resolve("captions"))
            val path = Files.createTempFile(directory, "sub-", ".vtt")
            try {
                Files.write(path, bytes)
            } catch (error: Exception) {
                Files.deleteIfExists(path)
                throw error
            }
        }.also { captionFiles[data] = it }
        try {
            command("sub-add", file.toString(), "cached", track.name, track.languageCode)
        } catch (failure: IllegalStateException) {
            Files.deleteIfExists(file)
            captionFiles.remove(data)
            throw failure
        }
    }

    fun overlay(events: String) {
        if (events == lastOverlay) return
        if (events.isNotEmpty()) command("osd-overlay", "1", "ass-events", events, "1280", "720")
        else command("osd-overlay", "1", "none", "")
        lastOverlay = events
    }

    enum class Event { LOADED, PLAYING, FINISHED, FAILED }

    fun poll(): List<Event> {
        check(!closed)
        val events = mutableListOf<Event>()
        while (true) {
            val event = api.mpv_wait_event(handle, 0.0)
            when (event.getInt(0)) {
                0 -> return events
                1, 24 -> events.add(Event.FAILED)
                7 -> when (event.getPointer(16)?.getInt(0)) {
                    0 -> events.add(Event.FINISHED)
                    4 -> if (!started && remaining.isNotEmpty()) loadNext() else events.add(Event.FAILED)
                }
                8 -> {
                    attachAudio()
                    loading = false
                    events.add(Event.LOADED)
                }
                21 -> {
                    started = true
                    events.add(Event.PLAYING)
                }
            }
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        api.mpv_terminate_destroy(handle)
        captionFiles.values.forEach { runCatching { Files.deleteIfExists(it) } }
        captionFiles.clear()
    }
}
