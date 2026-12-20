package com.example.tabletlauncher

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * USBメモリへの差分バックアップ。
 * Prefs の設定に従い ServerService から定期実行される。
 */
object Backup {

    private const val DEST_DIR = "TabletBackup"

    /** 接続中のUSBボリューム（なければnull） */
    fun usbRoot(): File? = FileOps.roots.firstOrNull { FileOps.isUsbVolume(it) }

    /** 1回分のバックアップを実行。結果サマリを返す */
    fun run(ctx: Context): String {
        val usb = usbRoot() ?: return "USBメモリが見つかりません"
        val sources = Prefs.backupSources(ctx)
        if (sources.isEmpty()) return "バックアップ対象フォルダが未設定です"
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        // 世代管理: 既存のTabletBackupをタイムスタンプ付きにリネーム（最新8世代保持）
        val base = File(usb, DEST_DIR)
        if (base.isDirectory) {
            try {
                val gens = usb.listFiles { f -> f.isDirectory && f.name.startsWith(DEST_DIR + "_") }
                    ?.sortedByDescending { it.name } ?: emptyList()
                val rotated = File(usb, "${DEST_DIR}_$stamp")
                if (base.renameTo(rotated)) {
                    (gens + rotated).drop(8).forEach { g ->
                        g.deleteRecursively()
                    }
                }
            } catch (e: Exception) { }
        }
        base.mkdirs()
        var copied = 0; var skipped = 0; var failed = 0
        for (srcPath in sources) {
            val src = runCatching { File(srcPath).canonicalFile }.getOrNull()
                ?.takeIf { it.isDirectory } ?: continue
            val dest = File(base, src.name)
            try {
                src.walkTopDown().forEach { f ->
                    if (f.isDirectory) return@forEach
                    val rel = f.relativeTo(src).path
                    val d = File(dest, rel)
                    if (d.exists() && d.length() == f.length() &&
                        d.lastModified() == f.lastModified()) {
                        skipped++
                        return@forEach
                    }
                    try {
                        d.parentFile?.mkdirs()
                        f.copyTo(d, overwrite = true)
                        d.setLastModified(f.lastModified())
                        copied++
                    } catch (e: Exception) { failed++ }
                }
            } catch (e: Exception) { failed++ }
        }
        val msg = "$stamp copied=$copied skipped=$skipped failed=$failed -> ${usb.path}/$DEST_DIR"
        Prefs.setBackupLastMsg(ctx, msg)
        return msg
    }

    /** 定期実行チェック（ServerServiceから60秒ごとに呼ぶ） */
    @Volatile private var lastCheck = 0L
    @Volatile private var running = false

    fun tick(ctx: Context) {
        if (running) return
        val daily = Prefs.backupDaily(ctx).trim()      // "HH:mm" or ""
        val freePct = Prefs.backupFreePct(ctx)         // 0=off
        if (!Prefs.backupEnabled(ctx) && daily.isEmpty() && freePct <= 0) return
        val now = System.currentTimeMillis()
        if (now - lastCheck < 60_000) return
        lastCheck = now
        val lastRun = Prefs.backupLastRun(ctx)
        var should = false
        // 従来の定期実行（backupEnabled + 間隔）
        if (Prefs.backupEnabled(ctx)) {
            val interval = Prefs.backupIntervalMin(ctx) * 60_000L
            if (lastRun <= 0 || now - lastRun >= interval) should = true
        }
        // 毎日HH:mmトリガー
        if (!should && daily.length == 5 && daily[2] == ':') {
            try {
                val fmt = SimpleDateFormat("yyyyMMddHHmm", Locale.US)
                val schedToday = fmt.parse(
                    SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(now)) +
                    daily.replace(":", ""))!!.time
                if (now >= schedToday && lastRun < schedToday) should = true
            } catch (e: Exception) { }
        }
        // 空き容量トリガー（1時間に1回まで）
        if (!should && freePct > 0 && now - lastRun >= 3_600_000L) {
            val src = Prefs.backupSources(ctx).firstOrNull() ?: FileOps.root.path
            try {
                val st = android.os.StatFs(src)
                if (st.totalBytes > 0 &&
                    st.availableBytes * 100 / st.totalBytes < freePct) should = true
            } catch (e: Exception) { }
        }
        if (!should) return
        running = true
        Thread {
            try { run(ctx) } catch (e: Exception) { }
            Prefs.setBackupLastRun(ctx, System.currentTimeMillis())
            running = false
        }.apply { isDaemon = true; start() }
    }
}
