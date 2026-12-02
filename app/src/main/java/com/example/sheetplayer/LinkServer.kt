package com.example.sheetplayer

import java.io.InputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder

/** Máy chủ HTTP nhỏ trong app: thiết bị cùng Wi-Fi quét QR, mở trang và gửi link vào app. */
class LinkServer(
    private val token: String,
    private val onLink: (category: String, title: String, url: String) -> Unit
) {
    companion object {
        const val PORT = 8080

        fun localIp(): String? {
            val list = NetworkInterface.getNetworkInterfaces() ?: return null
            for (ni in list) {
                if (!ni.isUp || ni.isLoopback) continue
                for (a in ni.inetAddresses) {
                    if (a is Inet4Address && !a.isLoopbackAddress) return a.hostAddress
                }
            }
            return null
        }
    }

    @Volatile private var running = false
    private var ss: ServerSocket? = null

    fun start() {
        running = true
        Thread {
            try {
                ss = ServerSocket(PORT)
                while (running) {
                    val s = ss!!.accept()
                    Thread { handle(s) }.start()
                }
            } catch (_: Exception) { }
        }.start()
    }

    fun stop() {
        running = false
        try { ss?.close() } catch (_: Exception) { }
    }

    private fun readLine(i: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val b = i.read()
            if (b == -1) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) break
            if (b != '\r'.code) sb.append(b.toChar())
        }
        return sb.toString()
    }

    private fun parseForm(s: String): Map<String, String> =
        s.split("&").filter { it.contains("=") }.associate {
            val (k, v) = it.split("=", limit = 2)
            URLDecoder.decode(k, "UTF-8") to URLDecoder.decode(v, "UTF-8")
        }

    private fun handle(s: Socket) {
        try {
            s.soTimeout = 8000
            val input = s.getInputStream()
            val reqLine = readLine(input) ?: return
            val parts = reqLine.split(" ")
            val method = parts[0]
            val target = parts.getOrElse(1) { "/" }
            var len = 0
            while (true) {
                val h = readLine(input) ?: break
                if (h.isEmpty()) break
                if (h.lowercase().startsWith("content-length:")) len = h.substringAfter(":").trim().toInt()
            }
            val query = if (target.contains("?")) parseForm(target.substringAfter("?")) else emptyMap()
            var body = emptyMap<String, String>()
            if (method == "POST" && len in 1..20000) {
                val buf = ByteArray(len)
                var read = 0
                while (read < len) {
                    val n = input.read(buf, read, len - read)
                    if (n < 0) break
                    read += n
                }
                body = parseForm(String(buf, 0, read, Charsets.UTF_8))
            }
            val key = body["k"] ?: query["k"]
            if (key != token) { respond(s, 403, page("Mã không hợp lệ. Hãy quét lại mã QR trên app.")); return }

            if (method == "POST") {
                val url = (body["u"] ?: "").trim()
                if (url.startsWith("http")) {
                    val cat = (body["c"] ?: "").trim().ifEmpty { "Link gửi" }
                    val title = (body["t"] ?: "").trim().ifEmpty { url.substringAfterLast("/").take(40) }
                    onLink(cat, title, url)
                    respond(s, 200, page("Đã gửi tới loanTV. Bạn có thể gửi tiếp link khác.") + "")
                } else {
                    respond(s, 400, page("Link phải bắt đầu bằng http hoặc https."))
                }
            } else {
                respond(s, 200, form())
            }
        } catch (_: Exception) {
        } finally {
            try { s.close() } catch (_: Exception) { }
        }
    }

    private fun respond(s: Socket, code: Int, html: String) {
        val bytes = html.toByteArray(Charsets.UTF_8)
        val head = "HTTP/1.1 $code OK\r\nContent-Type: text/html; charset=utf-8\r\n" +
            "Content-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        val out = s.getOutputStream()
        out.write(head.toByteArray()); out.write(bytes); out.flush()
    }

    private val css = "body{font-family:sans-serif;background:#0f1419;color:#e8edf2;margin:0;padding:24px;max-width:480px}" +
        "input,button{width:100%;box-sizing:border-box;height:48px;margin:6px 0 14px;border-radius:10px;border:1px solid #3a4756;" +
        "background:#18202a;color:#e8edf2;padding:0 12px;font-size:16px}button{background:#2dd4bf;color:#0f1419;font-weight:700;border:0}"

    private fun page(msg: String) =
        "<!doctype html><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'>" +
            "<style>$css</style><h2>loanTV</h2><p>$msg</p><p><a style='color:#2dd4bf' href='/?k=$token'>Gửi link khác</a></p>"

    private fun form() =
        "<!doctype html><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'>" +
            "<style>$css</style><h2>Gửi link tới loanTV</h2><form method=post action=/send>" +
            "<input type=hidden name=k value='$token'>" +
            "<label>Link video</label><input name=u placeholder='https://...m3u8 / .mp4 / .flv' required>" +
            "<label>Danh mục</label><input name=c value='Link gửi'>" +
            "<label>Tên (không bắt buộc)</label><input name=t>" +
            "<button type=submit>Gửi</button></form>"
}
