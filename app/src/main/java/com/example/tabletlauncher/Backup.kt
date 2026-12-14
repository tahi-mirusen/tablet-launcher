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
        val base = File(usb, DEST_DIR).apply { mkdirs() }
        var copied = 0; var skipped = 0; var failed = 0
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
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
        if (!Prefs.backupEnabled(ctx)) return
        val now = System.currentTimeMillis()
        if (now - lastCheck < 60_000) return
        lastCheck = now
        val interval = Prefs.backupIntervalMin(ctx) * 60_000L
        val lastRun = Prefs.backupLastRun(ctx)
        if (lastRun > 0 && now - lastRun < interval) return
        running = true
        Thread {
            try { run(ctx) } catch (e: Exception) { }
            Prefs.setBackupLastRun(ctx, System.currentTimeMillis())
            running = false
        }.apply { isDaemon = true; start() }
    }
}
