package com.liskovsoft.bilibili

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import io.reactivex.disposables.Disposable
import kotlinx.coroutines.*
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit

internal object WebLogin {
    suspend fun open(): List<String>? = withContext(Dispatchers.IO) {
        val exe = nativeDirectory.resolve("SmartTubeLogin.exe")
        check(Files.isRegularFile(exe)) { "登入元件遺失，請重新安裝 SmartTube" }
        val profile = Files.createTempDirectory(Files.createDirectories(BiliPlatform.DATA), "login-")
        try {
            val child = ProcessBuilder(exe.toString()).directory(nativeDirectory.toFile()).apply {
                environment()["SMARTTUBE_LOGIN_PROFILE"] = profile.toString()
                redirectError(ProcessBuilder.Redirect.DISCARD)
            }.start()
            try {
                child.outputStream.write("SmartTube-SignIn\n".toByteArray())
                child.outputStream.flush()
                val headers = mutableListOf<String>()
                child.inputStream.bufferedReader().use { input ->
                    withTimeout(10 * 60_000L) {
                        while (child.isAlive) {
                            while (input.ready()) readHeader(input.readLine() ?: break, headers)
                            delay(120)
                        }
                    }
                    while (true) readHeader(input.readLine() ?: break, headers)
                }
                when (child.exitValue()) {
                    1 -> null
                    0 -> headers.also { check(it.size == 3) { "未取得完整登入狀態" } }
                    else -> error("無法開啟 Bilibili 登入視窗，請確認 WebView2 已安裝")
                }
            } finally {
                runCatching { child.outputStream.close() }
                if (!child.waitFor(2, TimeUnit.SECONDS)) child.destroyForcibly()
            }
        } finally {
            withContext(NonCancellable) { removeProfile(profile) }
        }
    }

    private fun readHeader(value: String, headers: MutableList<String>) {
        check(headers.size < 3 && value.length in 1..4600 && value.substringBefore('=') in
            setOf("bili_jct", "DedeUserID", "SESSDATA")) { "登入回應格式無效" }
        headers.add(value)
    }

    private suspend fun removeProfile(dir: Path) {
        repeat(8) {
            try {
                Files.walk(dir).use { files -> files.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) } }
                return
            } catch (_: java.io.IOException) {
                delay(250)
            }
        }
        BiliPlatform.warn("Login", "WebView2 暫存資料夾仍由瀏覽器使用")
    }
}

@Composable
internal fun QrCode(value: String) {
    val matrix = remember(value) { QRCodeWriter().encode(value, BarcodeFormat.QR_CODE, 1, 1) }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(256.dp).background(Color.White)) {
            val side = (size.minDimension / matrix.width).toInt().coerceAtLeast(1).toFloat()
            val origin = ((size.minDimension - matrix.width * side) / 2).toInt().toFloat()
            for (y in 0 until matrix.height) for (x in 0 until matrix.width) {
                if (matrix[x, y]) drawRect(Color.Black, Offset(origin + x * side, origin + y * side), Size(side, side))
            }
        }
    }
}

@Composable
internal fun AccountPanel(app: AppState) {
    val accounts = remember(app.accountEpoch) { signIn.accounts }
    Text("切換帳號", fontSize = 22.sp, fontWeight = FontWeight.Bold)
    accounts.forEach { profile ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.weight(1f).actionSurface(profile.isSelected) {
                if (!profile.isSelected) app.changeAccount { signIn.selectAccount(profile) }
            }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Artwork(profile.avatarImageUrl, Modifier.size(36.dp).clip(CircleShape), profile.name)
                Spacer(Modifier.width(12.dp))
                Text(profile.name, Modifier.weight(1f))
                if (profile.isSelected) Glyph(0xE73E, 16, palette.focus)
            }
            TextButton(onClick = {
                app.overlay = Overlay.Prompt("登出帳號", "確定要在此電腦登出 ${profile.name} 嗎？", "登出") {
                    app.changeAccount { signIn.removeAccount(profile) }
                }
            }) { Text("登出") }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Primary("新增帳號") { app.login() }
        if (app.account != null) TextButton(onClick = { app.changeAccount { signIn.selectAccount(null) } }) {
            Text("使用訪客模式")
        }
    }
}

@Composable
internal fun LoginPanel(app: AppState, mode: Overlay) {
    var fault by remember(mode) { mutableStateOf("") }
    var url by remember(mode) { mutableStateOf<String?>(null) }
    var generation by remember { mutableIntStateOf(0) }
    Text("登入 Bilibili", fontSize = 23.sp, fontWeight = FontWeight.Bold)
    if (mode === Overlay.Login) {
        Text("透過 Bilibili 官方登入頁驗證帳號。SmartTube 不會讀取你的密碼或簡訊驗證碼。", color = palette.muted)
        Primary("密碼或簡訊登入") { app.overlay = Overlay.Web }
        Chip("使用手機掃碼", icon = 0xED14) { app.overlay = Overlay.Qr }
        return
    }
    if (mode === Overlay.Qr) {
        DisposableEffect(generation) {
            val login = signIn.signInObserve().subscribe({ url = it }, { fault = it.displayMessage() })
            onDispose { login.dispose() }
        }
        if (fault.isEmpty()) {
            val value = url
            when {
                value == null -> CircularProgressIndicator(Modifier.size(30.dp))
                value.isEmpty() -> Text("已掃描，請在手機上確認登入。")
                else -> {
                    Text("請使用嗶哩嗶哩 App 掃描此 QR Code", color = palette.muted)
                    QrCode(value)
                }
            }
        }
    } else {
        var subscription by remember { mutableStateOf<Disposable?>(null) }
        DisposableEffect(Unit) { onDispose { subscription?.dispose() } }
        LaunchedEffect(generation) {
            try {
                val headers = WebLogin.open()
                if (headers == null) app.dismiss()
                else subscription = signIn.signInFromWeb(headers).subscribe({}, { fault = it.displayMessage() })
            } catch (_: TimeoutCancellationException) {
                fault = "登入逾時，請重試"
            } catch (failure: Exception) {
                fault = failure.displayMessage()
            }
        }
        if (fault.isEmpty()) {
            Text(if (subscription == null) "請在新開啟的官方視窗中完成登入。" else "正在向 Bilibili 驗證帳號…")
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
    if (fault.isNotBlank()) {
        Text(fault)
        Primary("重試") { url = null; fault = ""; generation++ }
    }
    TextButton(onClick = { app.overlay = Overlay.Login }) { Text("其他登入方式") }
}
