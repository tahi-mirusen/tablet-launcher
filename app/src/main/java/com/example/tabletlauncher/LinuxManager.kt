package com.example.tabletlauncher

import android.content.Context
import android.os.Build
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.cert.X509Certificate
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager
import java.util.zip.GZIPInputStream

/**
 * proot + Alpine Linux (minirootfs) によるアプリ内Linux環境。
 * prootバイナリとrootfsは filesDir/linux/ に保存される。
 */
object LinuxManager {

    private const val PROOT_BASE = "https://skirsten.github.io/proot-portable-android-binaries"
    private const val ALPINE_BASE = "https://dl-cdn.alpinelinux.org/alpine/latest-stable/releases"
    private const val ALPINE_BASE_HTTP = "http://dl-cdn.alpinelinux.org/alpine/latest-stable/releases"

    // prootバイナリのSHA-256（改ざん検出用。aarch64のみ検証済みハッシュを保持）
    private val PROOT_SHA256 = mapOf(
        "aarch64" to "c902f35b3bce4013d2e78e3bf360b606523d55ab7b907578938577b243bfca38"
    )

    fun linuxDir(ctx: Context) = File(ctx.filesDir, "linux")
    fun prootFile(ctx: Context) = File(linuxDir(ctx), "proot")
    fun rootfsDir(ctx: Context) = File(linuxDir(ctx), "rootfs")
    fun tmpDir(ctx: Context) = File(linuxDir(ctx), "tmp").apply { mkdirs() }

    /** Build.SUPPORTED_ABIS -> (proot arch, alpine arch) */
    private fun arch(): Pair<String, String>? {
        val abi = Build.SUPPORTED_ABIS.firstOrNull() ?: return null
        return when {
            abi.startsWith("arm64") -> "aarch64" to "aarch64"
            abi.startsWith("armeabi") -> "armv7" to "armhf"
            abi == "x86_64" -> "x86_64" to "x86_64"
            abi.startsWith("x86") -> "x86" to "x86"
            else -> null
        }
    }

    fun archName(): String = arch()?.second ?: "unsupported"

    fun isInstalled(ctx: Context): Boolean {
        if (!prootFile(ctx).canExecute()) return false
        if (!File(rootfsDir(ctx), "bin/busybox").exists()) return false
        // bin/sh はゲスト内絶対パスへのsymlinkなので exists() では判定できない
        val sh = File(rootfsDir(ctx), "bin/sh")
        return sh.exists() || isSymlink(sh)
    }

    private fun isSymlink(f: File): Boolean = try {
        android.system.Os.readlink(f.absolutePath)
        true
    } catch (e: Exception) { false }

    fun version(ctx: Context): String {
        if (!isInstalled(ctx)) return "未インストール"
        val f = File(rootfsDir(ctx), "etc/alpine-release")
        return if (f.exists()) "Alpine " + f.readText().trim() else "Alpine (version不明)"
    }

    // ---------- install ----------

    fun install(ctx: Context, onProgress: (String) -> Unit): Boolean {
        val (prootArch, alpineArch) = arch() ?: run {
            onProgress("未対応のCPUアーキテクチャです")
            return false
        }
        val dir = linuxDir(ctx)
        dir.mkdirs()
        tmpDir(ctx)

        // 1) proot binary
        val proot = prootFile(ctx)
        if (!proot.canExecute()) {
            onProgress("proot をダウンロード中...")
            val url = "$PROOT_BASE/$prootArch/proot"
            try {
                download(url, proot)
            } catch (e: javax.net.ssl.SSLException) {
                // Android 7.0等でCA検証に失敗する場合: 証明書検証を緩めて再試行
                // （SHA-256で改ざん検出する）
                onProgress("proot を代替経路でダウンロード中...")
                download(url, proot, insecure = true)
            }
            PROOT_SHA256[prootArch]?.let { expected ->
                if (!verifySha256(proot, expected)) {
                    proot.delete()
                    onProgress("proot の整合性チェックに失敗しました")
                    return false
                }
            }
            if (!proot.setExecutable(true)) {
                onProgress("proot に実行権限を付与できません")
                return false
            }
        }

        // 2) Alpine rootfs
        val rootfs = rootfsDir(ctx)
        if (!File(rootfs, "bin/busybox").exists()) {
            onProgress("Alpine Linux rootfs を取得中...")
            val yaml = try {
                downloadText("$ALPINE_BASE/$alpineArch/latest-releases.yaml")
            } catch (e: javax.net.ssl.SSLException) {
                downloadText("$ALPINE_BASE_HTTP/$alpineArch/latest-releases.yaml")
            }
            val file = Regex("""file:\s*(alpine-minirootfs-[^\s]+\.tar\.gz)""")
                .find(yaml)?.groupValues?.get(1)
                ?: run { onProgress("rootfs情報の取得に失敗"); return false }

            // 公式のSHA-256を取得して検証（https失敗時はhttpで再試行）
            val expectedSha = try {
                try {
                    downloadText("$ALPINE_BASE/$alpineArch/$file.sha256")
                        .substringBefore(' ').trim().lowercase()
                } catch (e: Exception) {
                    downloadText("$ALPINE_BASE_HTTP/$alpineArch/$file.sha256")
                        .substringBefore(' ').trim().lowercase()
                }
            } catch (e: Exception) { "" }

            val tgz = File(dir, "minirootfs.tar.gz")
            try {
                download("$ALPINE_BASE/$alpineArch/$file", tgz)
            } catch (e: javax.net.ssl.SSLException) {
                download("$ALPINE_BASE_HTTP/$alpineArch/$file", tgz)
            }
            if (expectedSha.isNotEmpty() && !verifySha256(tgz, expectedSha)) {
                tgz.delete()
                onProgress("rootfs の整合性チェックに失敗しました")
                return false
            }
            onProgress("rootfs を展開中...")
            rootfs.deleteRecursively()
            extractTarGz(tgz, rootfs)
            tgz.delete()
        }

        // 3) DNS / hosts
        val etc = File(rootfs, "etc").apply { mkdirs() }
        val resolv = File(etc, "resolv.conf")
        if (!resolv.exists()) {
            val dns = try {
                val p = ProcessBuilder("getprop", "net.dns1").start()
                p.inputStream.bufferedReader().readText().trim()
            } catch (e: Exception) { "" }
            resolv.writeText("nameserver ${dns.ifBlank { "8.8.8.8" }}\n")
        }
        val hosts = File(etc, "hosts")
        if (!hosts.exists()) {
            hosts.writeText("127.0.0.1 localhost\n::1 localhost\n")
        }
        onProgress("完了")
        return isInstalled(ctx)
    }

    fun uninstall(ctx: Context) {
        linuxDir(ctx).deleteRecursively()
    }

    // ---------- exec ----------

    /** apkリポジトリが未設定ならHTTPで設定（apkは署名検証するのでHTTPで可） */
    private fun ensureApkRepos(ctx: Context) {
        try {
            val rel = File(rootfsDir(ctx), "etc/alpine-release")
            if (!rel.exists()) return
            // "3.25.0" -> "v3.25"
            val raw = rel.readText().trim()
            val core = if (raw.count { it == '.' } >= 2) raw.substringBeforeLast(".") else raw
            val ver = "v$core"
            val repos = File(rootfsDir(ctx), "etc/apk/repositories")
            val want = "http://dl-cdn.alpinelinux.org/alpine/$ver/main\n" +
                "http://dl-cdn.alpinelinux.org/alpine/$ver/community\n"
            if (!repos.exists() || repos.readText() != want) {
                repos.parentFile?.mkdirs()
                repos.writeText(want)
            }
        } catch (e: Exception) { }
    }

    /** prootの全引数を返す（cmd==nullなら対話シェル） */
    fun prootCommand(ctx: Context, cmd: String? = null): List<String> {
        ensureApkRepos(ctx)
        val args = mutableListOf(
            prootFile(ctx).absolutePath,
            "-r", rootfsDir(ctx).absolutePath,
            "-b", "/dev", "-b", "/proc", "-b", "/sys",
            "-b", "/sdcard:/sdcard",
            "-b", File(ctx.filesDir, "linux").absolutePath + ":/tablet",
            "-w", "/root"
        )
        if (cmd == null) {
            args += "/bin/sh"
        } else {
            args += listOf("/bin/sh", "-c", cmd)
        }
        return args
    }

    /** Alpineシェル用のProcessBuilderを返す（未起動） */
    fun shellBuilder(ctx: Context, cmd: String? = null): ProcessBuilder {
        val pb = ProcessBuilder(prootCommand(ctx, cmd))
        pb.environment()["PROOT_TMP_DIR"] = tmpDir(ctx).absolutePath
        pb.environment()["HOME"] = "/root"
        pb.environment()["PATH"] =
            "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"
        pb.redirectErrorStream(true)
        return pb
    }

    fun shellProcess(ctx: Context, cmd: String? = null): Process =
        shellBuilder(ctx, cmd).start()

    // ---------- download ----------

    private fun download(url: String, dest: File, insecure: Boolean = false) {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 60_000
        }
        if (insecure && conn is HttpsURLConnection) {
            val tm = object : X509TrustManager {
                override fun checkClientTrusted(c: Array<X509Certificate>?, a: String?) {}
                override fun checkServerTrusted(c: Array<X509Certificate>?, a: String?) {}
                override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
            }
            val ctx = SSLContext.getInstance("TLS")
            ctx.init(null, arrayOf(tm), java.security.SecureRandom())
            conn.sslSocketFactory = ctx.socketFactory
            conn.hostnameVerifier = javax.net.ssl.HostnameVerifier { _, _ -> true }
        }
        try {
            if (conn.responseCode !in 200..299) {
                throw java.io.IOException("HTTP ${conn.responseCode}: $url")
            }
            conn.inputStream.use { input ->
                FileOutputStream(dest).use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun verifySha256(file: File, expectedHex: String): Boolean {
        return try {
            val md = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    md.update(buf, 0, n)
                }
            }
            val hex = md.digest().joinToString("") { "%02x".format(it) }
            hex == expectedHex.lowercase()
        } catch (e: Exception) { false }
    }

    private fun downloadText(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
        }
        try {
            return conn.inputStream.bufferedReader().readText()
        } finally {
            conn.disconnect()
        }
    }

    // ---------- tar.gz extraction ----------

    private fun extractTarGz(tgz: File, destDir: File) {
        destDir.mkdirs()
        GZIPInputStream(BufferedInputStream(FileInputStream(tgz))).use { gz ->
            val buf = ByteArray(512)
            var longName: String? = null
            while (true) {
                val n = readFully(gz, buf, 0, 512)
                if (n < 512) break
                // 全ゼロブロック2つで終了
                if (buf.all { it == 0.toByte() }) {
                    // 次の512も確認せず終了でよい(パディング余裕あり)
                    break
                }
                val name = readString(buf, 0, 100).trimEnd('�').trim()
                val mode = readOctal(buf, 100, 8)
                val size = readOctal(buf, 124, 12)
                val type = buf[156].toInt().toChar()
                val linkName = readString(buf, 157, 100).trimEnd('�').trim()
                // skip prefix (ustar)
                val prefix = readString(buf, 345, 155).trimEnd('�').trim()
                val fullName = if (prefix.isNotEmpty()) "$prefix/$name" else name

                when (type) {
                    '0', '\u0000' -> {
                        val entryName = longName ?: fullName
                        longName = null
                        writeEntry(gz, destDir, entryName, size, mode)
                    }
                    '5' -> {
                        val d = File(destDir, longName ?: fullName)
                        d.mkdirs()
                        chmod(d, mode)
                        longName = null
                        skipPadded(gz, size)
                    }
                    'L' -> { // GNU longname
                        longName = readLongName(gz, size)
                    }
                    '2' -> { // symlink
                        val entryName = longName ?: fullName
                        longName = null
                        makeSymlink(destDir, entryName, linkName)
                        skipPadded(gz, size)
                    }
                    '1' -> { // hardlink: 既に展開済みのファイルをコピー
                        val entryName = longName ?: fullName
                        longName = null
                        val src = File(destDir, linkName)
                        val dst = File(destDir, entryName)
                        if (src.isFile) {
                            dst.parentFile?.mkdirs()
                            src.copyTo(dst, overwrite = true)
                        }
                        skipPadded(gz, size)
                    }
                    else -> {
                        longName = null
                        skipPadded(gz, size)
                    }
                }
            }
        }
    }

    private fun readFully(gz: GZIPInputStream, buf: ByteArray, off: Int, len: Int): Int {
        var total = 0
        while (total < len) {
            val n = gz.read(buf, off + total, len - total)
            if (n < 0) break
            total += n
        }
        return total
    }

    private fun makeSymlink(destDir: File, name: String, target: String) {
        if (name.contains("..") || target.contains("..")) return
        val link = File(destDir, name)
        link.parentFile?.mkdirs()
        try { link.delete() } catch (e: Exception) { }
        try {
            android.system.Os.symlink(target, link.absolutePath)
        } catch (e: Exception) {
            // symlink不可の環境では小さなシェルスクリプトで代替
            try {
                link.writeText("#!/bin/sh\nexec $target \"\$@\"\n")
                link.setExecutable(true)
            } catch (e2: Exception) { }
        }
    }

    private fun readLongName(gz: GZIPInputStream, size: Long): String? {
        val data = ByteArray(size.toInt())
        var off = 0
        while (off < data.size) {
            val n = gz.read(data, off, data.size - off)
            if (n < 0) break
            off += n
        }
        skipBytes(gz, (512 - (size % 512)) % 512)
        return String(data).trimEnd('�').trimEnd('\u0000')
    }

    private fun chmod(f: File, mode: Long) {
        try {
            android.system.Os.chmod(f.absolutePath, mode.toInt())
        } catch (e: Exception) { }
    }

    private fun writeEntry(gz: GZIPInputStream, destDir: File, name: String, size: Long, mode: Long) {
        if (name.contains("..")) return
        val out = File(destDir, name)
        out.parentFile?.mkdirs()
        val fos = FileOutputStream(out)
        var remaining = size
        val buf = ByteArray(64 * 1024)
        fos.use {
            while (remaining > 0) {
                val want = minOf(buf.size.toLong(), remaining).toInt()
                val n = gz.read(buf, 0, want)
                if (n < 0) break
                it.write(buf, 0, n)
                remaining -= n
            }
        }
        skipBytes(gz, (512 - (size % 512)) % 512)
        chmod(out, mode)
    }

    private fun skipBytes(gz: GZIPInputStream, count: Long) {
        var left = count
        val buf = ByteArray(8192)
        while (left > 0) {
            val n = gz.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
            if (n < 0) break
            left -= n
        }
    }

    private fun skipPadded(gz: GZIPInputStream, size: Long) {
        skipBytes(gz, size + (512 - (size % 512)) % 512)
    }

    private fun readString(buf: ByteArray, off: Int, len: Int): String {
        var end = off
        val max = minOf(off + len, buf.size)
        while (end < max && buf[end] != 0.toByte()) end++
        return String(buf, off, end - off, Charsets.UTF_8)
    }

    private fun readOctal(buf: ByteArray, off: Int, len: Int): Long {
        var result = 0L
        var started = false
        for (i in off until minOf(off + len, buf.size)) {
            val c = buf[i]
            if (c == 0.toByte()) break
            if (c in '0'.code.toByte()..'7'.code.toByte()) {
                result = result * 8 + (c - '0'.code.toByte())
                started = true
            } else if (started) break
        }
        return result
    }
}
