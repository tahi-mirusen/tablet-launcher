package com.example.tabletlauncher

import android.content.Context
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import org.json.JSONObject

/**
 * 画面共有用の簡易WebSocketサーバー。
 * NanoHTTPDとは別ポートで動作し、screencapのPNGフレームを配信、
 * クライアントからのタップ/キー入力JSONを受け取って `input` コマンドで注入する。
 */
class ScreenStreamServer(private val ctx: Context, private val port: Int) {

    private var server: ServerSocket? = null
    private var acceptThread: Thread? = null
    @Volatile private var running = false

    fun start() {
        if (running) return
        running = true
        acceptThread = Thread {
            try {
                val srv = ServerSocket(port)
                server = srv
                while (running) {
                    try {
                        val s = srv.accept()
                        Thread { handleClient(s) }.apply { isDaemon = true }.start()
                    } catch (e: Exception) {
                        if (running) android.util.Log.w("ScreenStream", "accept", e)
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e("ScreenStream", "listen failed", e)
            }
        }.apply { isDaemon = true; start() }
    }

    fun stop() {
        running = false
        try { server?.close() } catch (e: Exception) { }
        server = null
    }

    // ---------- client session ----------

    private fun handleClient(s: Socket) {
        try {
            s.soTimeout = 0
            s.tcpNoDelay = true
            val ins = s.getInputStream()
            val outs = s.getOutputStream()

            // --- WebSocket handshake ---
            val req = String(readHttpHead(ins), Charsets.ISO_8859_1)
            val path = req.lineSequence().firstOrNull()
                ?.split(" ")?.getOrNull(1)?.substringBefore("?") ?: "/"
            val key = Regex("""(?i)sec-websocket-key:\s*(\S+)""")
                .find(req)?.groupValues?.get(1) ?: run { s.close(); return }
            val accept = Base64.encodeToString(
                MessageDigest.getInstance("SHA-1")
                    .digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray()),
                Base64.NO_WRAP)
            val resp = "HTTP/1.1 101 Switching Protocols\r\n" +
                "Upgrade: websocket\r\nConnection: Upgrade\r\n" +
                "Sec-WebSocket-Accept: $accept\r\n\r\n"
            outs.write(resp.toByteArray(Charsets.ISO_8859_1))
            outs.flush()

            // /vnc -> VNCサーバー(127.0.0.1:5900), /x11 -> Xvfb+x11vnc(127.0.0.1:5901)
            if (path.startsWith("/vnc")) {
                handleVncProxy(ins, outs, 5900, "droidVNC-NG")
                return
            }
            if (path.startsWith("/x11")) {
                handleVncProxy(ins, outs, 5901, "X11 (Alpine)")
                return
            }

            // --- input reader thread ---
            val closed = AtomicBoolean(false)
            Thread {
                try {
                    while (!closed.get()) {
                        val frame = readFrame(ins) ?: break
                        if (frame.opcode == 0x8) break
                        if (frame.opcode == 0x9) { // ping -> pong
                            sendFrame(outs, 0xA, frame.payload)
                            continue
                        }
                        if (frame.opcode == 0x1 || frame.opcode == 0x0) {
                            handleInput(frame.payload)
                        }
                    }
                } catch (e: Exception) { }
                closed.set(true)
            }.apply { isDaemon = true; start() }

            // --- frame sender loop ---
            while (!closed.get()) {
                val png = capturePng()
                if (png == null) {
                    Thread.sleep(1000)
                    continue
                }
                try {
                    sendBinary(outs, png)
                } catch (e: Exception) { break }
                Thread.sleep(350) // ~2.5fps
            }
        } catch (e: Exception) {
            android.util.Log.w("ScreenStream", "client", e)
        } finally {
            try { s.close() } catch (e: Exception) { }
        }
    }

    // ---------- VNC proxy (noVNC -> localhost:5900) ----------

    private fun handleVncProxy(ins: InputStream, outs: OutputStream,
                               port: Int, label: String) {
        val tcp = try {
            Socket("127.0.0.1", port).apply { tcpNoDelay = true }
        } catch (e: Exception) {
            // VNCサーバー未起動: エラーメッセージをテキストフレームで返して終了
            try { sendFrame(outs, 0x1, "$label (127.0.0.1:$port) に接続できません".toByteArray()) } catch (e2: Exception) { }
            return
        }
        val tcpOut = tcp.getOutputStream()
        val tcpIn = tcp.getInputStream()

        // WebSocket(client) -> TCP(vnc)
        Thread {
            try {
                while (true) {
                    val f = readFrame(ins) ?: break
                    when (f.opcode) {
                        0x8 -> break
                        0x9 -> sendFrame(outs, 0xA, f.payload)
                        0x2, 0x1, 0x0 -> { tcpOut.write(f.payload); tcpOut.flush() }
                    }
                }
            } catch (e: Exception) { }
            try { tcp.close() } catch (e: Exception) { }
        }.apply { isDaemon = true; start() }

        // TCP(vnc) -> WebSocket(client)
        val buf = ByteArray(65536)
        try {
            while (true) {
                val n = tcpIn.read(buf)
                if (n < 0) break
                sendFrame(outs, 0x2, buf.copyOf(n))
            }
        } catch (e: Exception) { }
        try { tcp.close() } catch (e: Exception) { }
    }

    // ---------- websocket frames ----------

    private class Frame(val opcode: Int, val payload: ByteArray)

    private fun readHttpHead(ins: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        var matched = 0
        val end = byteArrayOf(13, 10, 13, 10)
        while (matched < 4) {
            val b = ins.read()
            if (b < 0) break
            out.write(b)
            matched = if (b == end[matched].toInt()) matched + 1 else 0
        }
        return out.toByteArray()
    }

    private fun readFrame(ins: InputStream): Frame? {
        val b0 = ins.read(); if (b0 < 0) return null
        val opcode = b0 and 0x0F
        val b1 = ins.read(); if (b1 < 0) return null
        val masked = (b1 and 0x80) != 0
        var len = (b1 and 0x7F).toLong()
        when (len) {
            126L -> len = readInt(ins, 2)
            127L -> len = readInt(ins, 8)
        }
        if (len < 0 || len > 16 * 1024 * 1024) return null
        val mask = if (masked) ByteArray(4).also { readFull(ins, it) } else null
        val payload = ByteArray(len.toInt())
        readFull(ins, payload)
        if (mask != null) {
            for (i in payload.indices) payload[i] = (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
        }
        return Frame(opcode, payload)
    }

    private fun readInt(ins: InputStream, n: Int): Long {
        var v = 0L
        repeat(n) { v = (v shl 8) or (ins.read().toLong() and 0xFF) }
        return v
    }

    private fun readFull(ins: InputStream, buf: ByteArray) {
        var off = 0
        while (off < buf.size) {
            val n = ins.read(buf, off, buf.size - off)
            if (n < 0) throw java.io.IOException("eof")
            off += n
        }
    }

    @Synchronized
    private fun sendFrame(outs: OutputStream, opcode: Int, payload: ByteArray) {
        val len = payload.size
        val header: ByteArray
        when {
            len < 126 -> header = byteArrayOf(
                (0x80 or opcode).toByte(), len.toByte())
            len < 65536 -> header = byteArrayOf(
                (0x80 or opcode).toByte(), 126,
                (len shr 8).toByte(), len.toByte())
            else -> {
                val ext = ByteArray(8)
                var v = len.toLong()
                for (i in 7 downTo 0) { ext[i] = (v and 0xFF).toByte(); v = v shr 8 }
                header = byteArrayOf((0x80 or opcode).toByte(), 127) + ext
            }
        }
        outs.write(header)
        outs.write(payload)
        outs.flush()
    }

    private fun sendBinary(outs: OutputStream, data: ByteArray) =
        sendFrame(outs, 0x2, data)

    // ---------- screen / input ----------

    private fun suExec(cmd: String, timeoutMs: Long = 10_000): Pair<Int, ByteArray> {
        val p = ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start()
        val bytes = ByteArrayOutputStream()
        val reader = Thread {
            try {
                p.inputStream.use { input ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        bytes.write(buf, 0, n)
                    }
                }
            } catch (e: Exception) { }
        }
        reader.isDaemon = true
        reader.start()
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (!procAlive(p)) break
            Thread.sleep(50)
        }
        if (procAlive(p)) {
            try { p.destroy() } catch (e: Exception) { }
        }
        reader.join(2000)
        val code = try { p.exitValue() } catch (e: Exception) { -1 }
        return code to bytes.toByteArray()
    }

    private fun procAlive(p: Process): Boolean = try {
        p.exitValue(); false
    } catch (e: IllegalThreadStateException) { true }
      catch (e: Exception) { false }

    private fun capturePng(): ByteArray? {
        return try {
            val (code, out) = suExec("screencap -p", 8000)
            if (code == 0 && out.size > 100 && out[0] == 0x89.toByte()) out else null
        } catch (e: Exception) { null }
    }

    private fun handleInput(payload: ByteArray) {
        try {
            val j = JSONObject(String(payload, Charsets.UTF_8))
            val cmd = when (j.optString("action")) {
                "tap" -> "input tap ${j.optInt("x")} ${j.optInt("y")}"
                "swipe" -> "input swipe ${j.optInt("x1")} ${j.optInt("y1")} " +
                    "${j.optInt("x2")} ${j.optInt("y2")} ${j.optInt("dur", 200)}"
                "text" -> {
                    val t = j.optString("text").replace(" ", "%s").replace("'", "'\\''")
                    "input text \"$t\""
                }
                "key" -> "input keyevent ${j.optString("key")}"
                else -> return
            }
            Thread { suExec(cmd, 5000) }.apply { isDaemon = true }.start()
        } catch (e: Exception) { }
    }
}
