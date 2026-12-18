package vn.songtv.app.net

import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom

/**
 * A tiny web page on the TV, reachable from a phone on the same Wi-Fi, to hand over a Google
 * Takeout file (the TV has no browser for downloading it). Runs only while the import screen is
 * open; the address carries a random one-time token; accepts one file at a time, up to 400 MB.
 */
object TakeoutReceiver {
    sealed interface State {
        data object Off : State
        data class Waiting(val url: String) : State
        data class Receiving(val url: String, val mb: Int) : State
        data class Received(val url: String, val file: File) : State
        /** The file is being read and imported (independent of any screen). */
        data class Importing(val url: String) : State
        data class Done(val message: String) : State
        data class Failed(val url: String?, val message: String) : State
    }

    val state = MutableStateFlow<State>(State.Off)
    @Volatile private var server: ServerSocket? = null
    private const val MAX = 400L * 1024 * 1024

    /** Reads and imports a received file; returns the message for the TV and the phone. Runs on the receiver thread. */
    @Volatile var importer: ((File) -> String)? = null
    /** Tests only: serve on this host instead of the Wi-Fi address. */
    @Volatile internal var hostForTest: String? = null

    fun start(cacheDir: File) {
        if (server != null) return
        val ip = hostForTest ?: lanIp() ?: run { state.value = State.Failed(null, "TV chưa kết nối Wi-Fi / mạng LAN."); return }
        val token = ByteArray(6).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        val ss = runCatching { ServerSocket(0) }.getOrElse { state.value = State.Failed(null, "Không mở được cổng: ${it.message}"); return }
        server = ss
        val url = "http://$ip:${ss.localPort}/$token"
        state.value = State.Waiting(url)
        Thread({
            while (!ss.isClosed) {
                val s = runCatching { ss.accept() }.getOrNull() ?: break
                runCatching { handle(s, token, url, cacheDir) }
                runCatching { s.close() }
            }
        }, "takeout-receiver").apply { isDaemon = true }.start()
    }

    fun stop() {
        runCatching { server?.close() }; server = null
        if (state.value !is State.Importing && state.value !is State.Done) state.value = State.Off
    }

    private fun lanIp(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }.filterIsInstance<Inet4Address>()
            .firstOrNull { it.isSiteLocalAddress }?.hostAddress
    }.getOrNull()

    private fun handle(s: Socket, token: String, url: String, cacheDir: File) {
        s.soTimeout = 120_000
        val input = s.getInputStream().buffered()
        val head = StringBuilder()
        while (!head.endsWith("\r\n\r\n")) { val c = input.read(); if (c < 0) return; head.append(c.toChar()); if (head.length > 16_000) return }
        val lines = head.lines()
        val (method, path) = lines.first().split(" ").let { (it.getOrNull(0) ?: "") to (it.getOrNull(1) ?: "") }
        val headers = lines.drop(1).mapNotNull { l -> l.indexOf(':').takeIf { it > 0 }?.let { l.substring(0, it).trim().lowercase() to l.substring(it + 1).trim() } }.toMap()
        val out = s.getOutputStream()
        fun reply(code: String, type: String, body: String) {
            val b = body.toByteArray()
            out.write("HTTP/1.1 $code\r\nContent-Type: $type; charset=utf-8\r\nContent-Length: ${b.size}\r\nConnection: close\r\n\r\n".toByteArray()); out.write(b); out.flush()
        }
        if (!path.startsWith("/$token")) { reply("404 Not Found", "text/plain", "Không tìm thấy"); return }
        if (method == "GET") { reply("200 OK", "text/html", PAGE); return }
        if (method != "POST") { reply("405 Method Not Allowed", "text/plain", ""); return }
        val len = headers["content-length"]?.toLongOrNull() ?: -1
        if (len <= 0 || len > MAX) { reply("413 Payload Too Large", "text/plain", "Tệp quá lớn hoặc trống."); return }
        val f = File(cacheDir, "takeout-upload.bin")
        f.outputStream().buffered().use { o ->
            val buf = ByteArray(64 * 1024); var left = len; var last = 0
            while (left > 0) {
                val n = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt()); if (n < 0) break
                o.write(buf, 0, n); left -= n
                val mb = ((len - left) / (1024 * 1024)).toInt(); if (mb != last) { last = mb; state.value = State.Receiving(url, mb) }
            }
            if (left > 0) { reply("400 Bad Request", "text/plain", "Mất kết nối khi gửi."); state.value = State.Failed(url, "Mất kết nối khi gửi tệp."); return }
        }
        // Import right here (not in a screen that may close or scroll away), then answer the phone
        // with the result, so both screens say what happened.
        state.value = State.Importing(url)
        val msg = runCatching { importer?.invoke(f) ?: "Đã nhận tệp." }.getOrElse { "Lỗi: " + (it.message ?: it.javaClass.simpleName) }
        runCatching { f.delete() }
        state.value = if (msg.startsWith("Lỗi")) State.Failed(url, msg) else State.Done(msg)
        reply("200 OK", "text/plain", msg)
    }

    private val PAGE = """<!doctype html><html lang="vi"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>NEXORA – Nhập lịch sử YouTube</title><style>body{font-family:system-ui,sans-serif;background:#08090D;color:#F5F3FA;margin:0;padding:24px;line-height:1.5}
h1{font-size:22px;margin:0 0 12px}ol{padding-left:20px;color:#C9C7D6}a{color:#A78BFA}.box{background:#171725;border:1px solid #292638;border-radius:14px;padding:18px;margin-top:16px}
button{background:#8055FF;color:#fff;border:0;border-radius:24px;padding:12px 22px;font-size:16px;margin-top:12px}#s{margin-top:12px;color:#9BD3FF}</style></head><body>
<h1>Nhập lịch sử xem YouTube vào NEXORA</h1>
<ol><li>Mở <a href="https://takeout.google.com/" target="_blank">takeout.google.com</a> (đăng nhập đúng tài khoản Google).</li>
<li>Bấm <b>Bỏ chọn tất cả</b>, kéo xuống chọn <b>YouTube và YouTube Music</b>.</li>
<li>Bấm <b>Tất cả dữ liệu YouTube…</b> → chỉ để lại <b>lịch sử</b>. Ở <b>Định dạng</b> có thể chọn JSON (HTML cũng được).</li>
<li>Tạo bản xuất, đợi email của Google rồi tải tệp .zip về điện thoại.</li>
<li>Chọn tệp .zip (hoặc watch-history.json / .html) ở dưới rồi bấm Gửi.</li></ol>
<div class="box"><input id="f" type="file" accept=".zip,.json,.html"><br><button onclick="send()">Gửi tới TV</button><div id="s"></div></div>
<script>function send(){var f=document.getElementById('f').files[0],s=document.getElementById('s');if(!f){s.textContent='Chưa chọn tệp.';return}
s.textContent='Đang gửi '+(f.size/1048576).toFixed(1)+' MB rồi TV sẽ đọc tệp (có thể mất 10–40 giây), đừng đóng trang…';fetch(location.pathname,{method:'POST',body:f}).then(function(r){return r.text()}).then(function(t){s.textContent=t}).catch(function(){s.textContent='Gửi thất bại, thử lại.'})}</script>
</body></html>"""
}
