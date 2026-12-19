package com.example.tabletlauncher

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Environment
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * 匿名データ収集。
 * メトリクス(60秒毎)・加速度センサー・地震/通知/アプリ起動イベントを
 * filesDir/collector/d_YYYY-MM-DD.jsonl に記録し、設定URLへ定期アップロードする。
 * 個人が特定できる情報（ユーザー名・ファイル名・通知本文・ウィンドウタイトル等）は記録しない。
 */
object Collector {

    private var appCtx: Context? = null
    private var started = false
    private var workThread: Thread? = null
    private var sensorMgr: SensorManager? = null
    private val dayFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }

    // CPU/ネットワーク差分計算用
    private var prevCpuBusy = -1L
    private var prevCpuTotal = -1L
    private var prevNetRx = -1L
    private var prevNetTx = -1L
    private var prevNetTime = 0L

    // 加速度（間引きログ用）
    @Volatile private var accX = 0f; @Volatile private var accY = 0f; @Volatile private var accZ = 0f
    @Volatile private var accHas = false
    @Volatile private var lastAccLog = 0L
    @Volatile private var lastAccX = 0f; @Volatile private var lastAccY = 0f; @Volatile private var lastAccZ = 0f

    // アップロード状態（collector_state.json に永続化）
    private val offsets = HashMap<String, Long>()
    private var stateLoaded = false
    @Volatile var lastUpload = 0L; private set
    @Volatile var lastError = ""; private set
    @Volatile var uploading = false; private set

    private val dir get() = appCtx?.let { File(it.filesDir, "collector") }
    private val stateFile get() = appCtx?.let { File(it.filesDir, "collector_state.json") }
    private val clipFile get() = appCtx?.let { File(it.filesDir, "clip_history.jsonl") }
    private val clipImgDir get() = appCtx?.let { File(it.filesDir, "clipimg") }
    @Volatile private var lastClipText = ""
    @Volatile private var lastClipImg = ""
    @Volatile private var lastClipPoll = 0L

    fun init(ctx: Context) {
        appCtx = ctx.applicationContext
        loadState()
    }

    fun start() {
        val c = appCtx ?: return
        if (started) return
        started = true
        cleanupOld()
        registerSensor(c)
        event("sys", JSONObject()
            .put("model", Build.MODEL)
            .put("android", Build.VERSION.RELEASE)
            .put("sdk", Build.VERSION.SDK_INT))
        workThread = Thread {
            var lastCleanup = System.currentTimeMillis()
            var lastTrashPurge = System.currentTimeMillis()
            while (started) {
                try {
                    if (Prefs.collectEnabled(c)) {
                        sampleMetric()
                    }
                    if (System.currentTimeMillis() - lastCleanup > 86_400_000) {
                        lastCleanup = System.currentTimeMillis()
                        cleanupOld()
                    }
                    // ゴミ箱の自動削除（1時間毎チェック）
                    val td = Prefs.trashAutoDays(c)
                    if (td > 0 && System.currentTimeMillis() - lastTrashPurge > 3_600_000) {
                        lastTrashPurge = System.currentTimeMillis()
                        FileOps.purgeTrash(td)
                    }
                    // クリップボード監視（30秒毎。フォアグラウンド時のみ取得可）
                    if (System.currentTimeMillis() - lastClipPoll > 30_000) {
                        lastClipPoll = System.currentTimeMillis()
                        pollClipboard()
                    }
                    uploadTick()
                } catch (e: Exception) { }
                try { Thread.sleep(5_000) } catch (e: InterruptedException) { break }
            }
        }.apply { isDaemon = true; name = "collector"; start() }
    }

    fun stop() {
        started = false
        workThread?.interrupt()
        workThread = null
        try {
            sensorMgr?.unregisterListener(accelListener)
        } catch (e: Exception) { }
        sensorMgr = null
        saveState()
    }

    // ---------- logging ----------

    /** kind ごとのイベントを記録。fields に個人情報を入れないこと */
    fun event(kind: String, fields: JSONObject? = null) {
        val c = appCtx ?: return
        if (!Prefs.collectEnabled(c)) return
        try {
            val j = JSONObject()
                .put("at", System.currentTimeMillis())
                .put("k", kind)
            if (fields != null) {
                val keys = fields.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    j.put(k, fields.get(k))
                }
            }
            append(j.toString())
        } catch (e: Exception) { }
    }

    private fun append(line: String) {
        val d = dir ?: return
        try {
            d.mkdirs()
            File(d, "d_${dayFmt.format(Date())}.jsonl").appendText(line + "\n")
        } catch (e: Exception) { }
    }

    // ---------- metrics ----------

    private var lastMetricAt = 0L

    private fun sampleMetric() {
        val c = appCtx ?: return
        val now = System.currentTimeMillis()
        val interval = Prefs.collectSec(c) * 1000L
        if (now - lastMetricAt < interval) return
        lastMetricAt = now
        try {
            val j = JSONObject().put("at", now).put("k", "metric")
            // バッテリー
            try {
                val b = Battery.read()
                j.put("bat", b.optInt("level", -1))
                j.put("batTemp", b.optDouble("temp", -1.0))
                val st = b.optString("status", "")
                j.put("chg", st.startsWith("Charging") || st == "Full")
            } catch (e: Exception) { }
            // メモリ
            try {
                val am = c.getSystemService(Context.ACTIVITY_SERVICE)
                    as android.app.ActivityManager
                val mi = android.app.ActivityManager.MemoryInfo()
                am.getMemoryInfo(mi)
                if (mi.totalMem > 0) {
                    j.put("memPct", ((mi.totalMem - mi.availMem) * 100 / mi.totalMem).toInt())
                    j.put("memAvailMB", mi.availMem / (1024 * 1024))
                }
            } catch (e: Exception) { }
            // CPU（jiffies差分）
            readCpuJiffies()?.let { (busy, total) ->
                if (prevCpuTotal >= 0 && total > prevCpuTotal) {
                    j.put("cpuPct",
                        ((busy - prevCpuBusy) * 100 / (total - prevCpuTotal)).toInt())
                }
                prevCpuBusy = busy; prevCpuTotal = total
            }
            // ネットワーク（/proc/net/dev 差分）
            val (rx, tx) = readNetBytes()
            if (prevNetRx >= 0 && now > prevNetTime) {
                val dt = (now - prevNetTime) / 1000.0
                j.put("netRxKBs", (((rx - prevNetRx) / 1024.0) / dt).toInt())
                j.put("netTxKBs", (((tx - prevNetTx) / 1024.0) / dt).toInt())
            }
            prevNetRx = rx; prevNetTx = tx; prevNetTime = now
            // 温度（thermal_zone最大値）
            readTempC()?.let { j.put("tempC", (it * 10).toInt() / 10.0) }
            // ストレージ空き（/sdcard）
            try {
                val sf = android.os.StatFs(Environment.getExternalStorageDirectory().path)
                j.put("freeMB", sf.availableBytes / (1024 * 1024))
            } catch (e: Exception) { }
            // 稼働時間・ウィンドウ数（タイトル等は取らない）
            j.put("upS", android.os.SystemClock.elapsedRealtime() / 1000)
            try {
                j.put("wins", MainActivity.instance?.snapshotOpenWindows()?.size ?: 0)
            } catch (e: Exception) { }
            // 加速度の最新値（未取得なら省略）
            if (accHas) {
                j.put("ax", Math.round(accX * 100) / 100.0)
                j.put("ay", Math.round(accY * 100) / 100.0)
                j.put("az", Math.round(accZ * 100) / 100.0)
            }
            append(j.toString())
        } catch (e: Exception) { }
    }

    // ---------- sensors ----------

    private val accelListener = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            if (e.sensor.type != Sensor.TYPE_ACCELEROMETER) return
            accX = e.values[0]; accY = e.values[1]; accZ = e.values[2]
            accHas = true
            val c = appCtx ?: return
            if (!Prefs.collectEnabled(c)) return
            val now = System.currentTimeMillis()
            val dx = accX - lastAccX; val dy = accY - lastAccY; val dz = accZ - lastAccZ
            val moved = kotlin.math.sqrt(dx * dx + dy * dy + dz * dz) > 1.5f
            // 大きな動きは即記録、小さな変化は15秒毎に間引き
            if (now - lastAccLog < 1000) return
            if (!moved && now - lastAccLog < 15_000) return
            lastAccLog = now
            lastAccX = accX; lastAccY = accY; lastAccZ = accZ
            event("accel", JSONObject()
                .put("x", Math.round(accX * 100) / 100.0)
                .put("y", Math.round(accY * 100) / 100.0)
                .put("z", Math.round(accZ * 100) / 100.0))
        }
        override fun onAccuracyChanged(s: Sensor?, a: Int) { }
    }

    private fun registerSensor(c: Context) {
        try {
            sensorMgr = c.getSystemService(Context.SENSOR_SERVICE) as SensorManager
            sensorMgr?.registerListener(accelListener,
                sensorMgr?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER),
                SensorManager.SENSOR_DELAY_NORMAL)
        } catch (e: Exception) { }
    }

    // ---------- sys readers ----------

    private fun readCpuJiffies(): Pair<Long, Long>? {
        return try {
            val line = File("/proc/stat").readLines().firstOrNull { it.startsWith("cpu ") }
                ?: return null
            val v = line.trim().split(Regex("\\s+")).drop(1)
                .mapNotNull { it.toLongOrNull() }
            if (v.size < 8) return null
            val idle = v[3] + v[4]
            val busy = v[0] + v[1] + v[2] + v[5] + v[6] + v[7]
            busy to (busy + idle)
        } catch (e: Exception) { null }
    }

    private fun readNetBytes(): Pair<Long, Long> {
        var rx = 0L; var tx = 0L
        try {
            File("/proc/net/dev").readLines().drop(2).forEach { l ->
                val i = l.indexOf(':')
                if (i < 0) return@forEach
                val iface = l.substring(0, i).trim()
                if (iface == "lo") return@forEach
                val f = l.substring(i + 1).trim().split(Regex("\\s+"))
                if (f.size >= 9) {
                    rx += f[0].toLongOrNull() ?: 0
                    tx += f[8].toLongOrNull() ?: 0
                }
            }
        } catch (e: Exception) { }
        return rx to tx
    }

    private fun readTempC(): Double? {
        try {
            var max = Double.NaN
            for (i in 0..19) {
                val t = File("/sys/class/thermal/thermal_zone$i/temp")
                if (!t.exists()) continue
                val v = t.readText().trim().toDoubleOrNull() ?: continue
                val c = if (v > 1000) v / 1000.0 else v
                if (c in 10.0..150.0 && (max.isNaN() || c > max)) max = c
            }
            return if (max.isNaN()) null else max
        } catch (e: Exception) { return null }
    }

    // ---------- retention ----------

    private fun cleanupOld() {
        val d = dir ?: return
        try {
            val cutoff = System.currentTimeMillis() - 30L * 86_400_000
            d.listFiles { f -> f.name.startsWith("d_") && f.name.endsWith(".jsonl") }
                ?.forEach { f ->
                    val name = f.name.removePrefix("d_").removeSuffix(".jsonl")
                    try {
                        val t = dayFmt.parse(name)?.time ?: 0L
                        // dayFmtはUTC基準。ファイル名日付の翌日UTC 0時を期限とみなす
                        if (t > 0 && t + 86_400_000 < cutoff) f.delete()
                    } catch (e: Exception) { }
                }
            // 消えたファイルのoffsetを掃除
            val names = d.list()?.filter { it.startsWith("d_") }?.toSet() ?: emptySet()
            synchronized(offsets) {
                offsets.keys.retainAll(names)
            }
            saveState()
        } catch (e: Exception) { }
    }

    // ---------- upload ----------

    private fun loadState() {
        if (stateLoaded) return
        stateLoaded = true
        try {
            val f = stateFile ?: return
            if (!f.exists()) return
            val j = JSONObject(f.readText())
            val o = j.optJSONObject("offsets") ?: return
            val keys = o.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                offsets[k] = o.optLong(k, 0L)
            }
            lastUpload = j.optLong("lastUpload", 0L)
        } catch (e: Exception) { }
    }

    private fun saveState() {
        try {
            val f = stateFile ?: return
            val o = JSONObject()
            synchronized(offsets) {
                offsets.forEach { (k, v) -> o.put(k, v) }
            }
            f.writeText(JSONObject()
                .put("offsets", o)
                .put("lastUpload", lastUpload)
                .toString())
        } catch (e: Exception) { }
    }

    /** 5秒毎に呼ばれる。URL設定時のみ未送信分をPOSTする */
    // 設定バックアップ: 1時間毎に設定JSONを d_settings.jsonl へ追記（収集URLへ自動アップロードされる）
    @Volatile private var lastSettingsBackup = 0L

    private fun maybeBackupSettings(c: Context) {
        val now = System.currentTimeMillis()
        if (now - lastSettingsBackup < 3_600_000L) return
        lastSettingsBackup = now
        try {
            val j = JSONObject()
                .put("at", now)
                .put("k", "settings")
                .put("data", JSONObject(Prefs.exportJson(c)))
            val d = dir ?: return
            d.mkdirs()
            val f = File(d, "d_settings.jsonl")
            f.appendText(j.toString() + "\n")
            // 世代管理: 72行を超えたら古い方を間引いて直近36件だけ残す
            try {
                val lines = f.readLines()
                if (lines.size > 72) {
                    f.writeText(lines.takeLast(36).joinToString("\n", postfix = "\n"))
                }
            } catch (e: Exception) { }
        } catch (e: Exception) { }
    }

    private fun uploadTick() {
        val c = appCtx ?: return
        val base = Prefs.collectUrl(c)
        if (base.isEmpty()) return
        if (uploading) return
        uploading = true
        try {
            maybeBackupSettings(c)
            val d = dir ?: return
            val files = d.listFiles { f ->
                f.name.startsWith("d_") && f.name.endsWith(".jsonl")
            }?.sortedBy { it.name } ?: return
            for (f in files) {
                val off = synchronized(offsets) { offsets[f.name] ?: 0L }
                if (f.length() <= off) continue
                val bytes = f.readBytes()
                if (bytes.size <= off.toInt()) continue
                val chunk = bytes.copyOfRange(off.toInt(), bytes.size)
                // 1回のPOSTは最大4MB。残りは次回
                val part = if (chunk.size > 4 * 1024 * 1024) chunk.copyOf(4 * 1024 * 1024) else chunk
                val sent = post(base, f.name, part)
                if (!sent) {
                    lastError = "upload failed (${f.name})"
                    return
                }
                synchronized(offsets) { offsets[f.name] = off + part.size }
            }
            lastUpload = System.currentTimeMillis()
            lastError = ""
            saveState()
        } catch (e: Exception) {
            lastError = e.message?.take(200) ?: "upload error"
        } finally {
            uploading = false
        }
    }

    /** 収集データを設定URLへPOST。nameはファイル名。成功時true */
    fun post(base: String, name: String, data: ByteArray): Boolean {
        var conn: HttpURLConnection? = null
        return try {
            val sep = if (base.contains('?')) "&" else "?"
            val u = URL("$base$sep" + "name=" + java.net.URLEncoder.encode(name, "UTF-8"))
            conn = u.openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = 10_000
            conn.readTimeout = 20_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/x-ndjson")
            conn.setRequestProperty("User-Agent", "SevTabOS-Collector/1.0")
            conn.outputStream.use { it.write(data) }
            conn.responseCode in 200..299
        } catch (e: Exception) {
            false
        } finally {
            conn?.disconnect()
        }
    }

    /** 今すぐアップロードを試行（設定画面のボタン用） */
    fun uploadNow() {
        Thread { uploadTick() }.apply { isDaemon = true }.start()
    }

    // ---------- status / files ----------

    fun files(): List<File> {
        val d = dir ?: return emptyList()
        return d.listFiles { f -> f.name.startsWith("d_") && f.name.endsWith(".jsonl") }
            ?.sortedByDescending { it.name } ?: emptyList()
    }

    fun fileByName(name: String): File? {
        if (!name.matches(Regex("d_\\d{4}-\\d{2}-\\d{2}\\.jsonl"))) return null
        val f = File(dir ?: return null, name)
        return if (f.isFile) f else null
    }

    fun lineCount(f: File): Long {
        return try {
            if (f.length() > 20 * 1024 * 1024) -1
            else f.bufferedReader().use { r -> r.lineSequence().count().toLong() }
        } catch (e: Exception) { -1 }
    }

    fun totalBytes(): Long = files().sumOf { it.length() }

    fun status(): JSONObject {
        val arr = org.json.JSONArray()
        files().forEach { f ->
            arr.put(JSONObject()
                .put("name", f.name)
                .put("size", f.length())
                .put("lines", lineCount(f))
                .put("uploaded", synchronized(offsets) { offsets[f.name] ?: 0L }))
        }
        return JSONObject()
            .put("enabled", appCtx?.let { Prefs.collectEnabled(it) } ?: false)
            .put("url", appCtx?.let { Prefs.collectUrl(it) } ?: "")
            .put("sec", appCtx?.let { Prefs.collectSec(it) } ?: 60)
            .put("files", arr)
            .put("bytes", totalBytes())
            .put("lastUpload", lastUpload)
            .put("lastError", lastError)
            .put("uploading", uploading)
            .put("dir", dir?.absolutePath ?: "")
    }

    fun clear() {
        files().forEach { try { it.delete() } catch (e: Exception) { } }
        synchronized(offsets) { offsets.clear() }
        lastError = ""
        saveState()
    }

    // ---------- clipboard history ----------

    /** テキストを履歴に記録（300件で古い方を間引き） */
    fun clipRecord(text: String) {
        val c = appCtx ?: return
        val t = text.trim()
        if (t.isEmpty() || t == lastClipText) return
        lastClipText = t
        val f = clipFile ?: return
        try {
            f.appendText(JSONObject()
                .put("t", System.currentTimeMillis())
                .put("text", t.take(4000))
                .toString() + "\n")
            // 300行超なら末尾300行だけ残す
            val lines = f.readLines()
            if (lines.size > 300) {
                f.writeText(lines.takeLast(300).joinToString("\n") + "\n")
            }
        } catch (e: Exception) { }
    }

    /** 直近の履歴を新しい順に返す */
    fun clipHistory(limit: Int = 50): org.json.JSONArray {
        val f = clipFile ?: return org.json.JSONArray()
        val out = org.json.JSONArray()
        try {
            val lines = f.readLines()
            for (i in lines.size - 1 downTo maxOf(0, lines.size - limit)) {
                try { out.put(JSONObject(lines[i])) } catch (e: Exception) { }
            }
        } catch (e: Exception) { }
        return out
    }

    /** クリップボード画像をJPEGで保存し履歴に記録 */
    fun clipRecordImage(bmp: android.graphics.Bitmap) {
        val c = appCtx ?: return
        try {
            // 1024pxに縮小して保存
            val scale = if (bmp.width > 1024 || bmp.height > 1024)
                1024f / maxOf(bmp.width, bmp.height) else 1f
            val w = (bmp.width * scale).toInt().coerceAtLeast(1)
            val h = (bmp.height * scale).toInt().coerceAtLeast(1)
            val small = if (scale < 1f)
                android.graphics.Bitmap.createScaledBitmap(bmp, w, h, true)
            else bmp
            val dir = clipImgDir ?: return
            dir.mkdirs()
            val name = "clip_${System.currentTimeMillis()}.jpg"
            File(dir, name).outputStream().use {
                small.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it)
            }
            if (small != bmp) small.recycle()
            val f = clipFile ?: return
            f.appendText(JSONObject()
                .put("t", System.currentTimeMillis())
                .put("img", name)
                .put("w", bmp.width).put("h", bmp.height)
                .toString() + "\n")
            val lines = f.readLines()
            if (lines.size > 300) f.writeText(lines.takeLast(300).joinToString("\n") + "\n")
            lastClipImg = name
        } catch (e: Exception) { }
    }

    fun clipClear() {
        try { clipFile?.delete() } catch (e: Exception) { }
        try { clipImgDir?.deleteRecursively() } catch (e: Exception) { }
    }

    /** クリップボード画像ファイルを返す（Web配信用） */
    fun clipImgFile(name: String): File? {
        if (!name.matches(Regex("clip_\\d+\\.jpg"))) return null
        val f = File(clipImgDir ?: return null, name)
        return if (f.isFile) f else null
    }

    /** システムクリップボードをポーリング（Android 10+はフォアグラウンドのみ取得可） */
    private fun pollClipboard() {
        val c = appCtx ?: return
        try {
            val cm = c.getSystemService(Context.CLIPBOARD_SERVICE)
                as? android.content.ClipboardManager ?: return
            val clip = cm.primaryClip ?: return
            if (clip.itemCount == 0) return
            val item = clip.getItemAt(0)
            // 画像URIを優先チェック
            val uri = try { item.uri } catch (e: Exception) { null }
            if (uri != null && uri.scheme == "content") {
                try {
                    val bmp = c.contentResolver.openInputStream(uri)?.use {
                        android.graphics.BitmapFactory.decodeStream(it)
                    }
                    if (bmp != null) {
                        clipRecordImage(bmp)
                        bmp.recycle()
                        return
                    }
                } catch (e: Exception) { }
            }
            val text = item.coerceToText(c)?.toString() ?: return
            clipRecord(text)
        } catch (e: Exception) { }
    }
}
