package com.example.tabletlauncher

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import org.json.JSONObject

class ServerService : Service() {

    companion object {
        const val ACTION_START = "com.example.tabletlauncher.START"
        const val ACTION_STOP = "com.example.tabletlauncher.STOP"
        const val PORT = 8080
        const val CHANNEL_ID = "server_channel"
        const val NOTIFICATION_ID = 1

        @Volatile
        var running = false
            private set

        @Volatile
        var activePort = PORT
            private set

        @Volatile
        var instance: ServerService? = null
    }

    private var server: TabletHttpServer? = null
    private var streamServer: ScreenStreamServer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var battThread: Thread? = null
    @Volatile private var battAlerted = false
    private var quakeThread: Thread? = null
    private var p2pThread: Thread? = null
    private var schedThread: Thread? = null
    private var schedLastKey = ""
    private val schedDone = HashSet<String>()
    private var dimmed = false
    private var savedBrightness = -1
    private var screenOffDone = false
    private val quakeSeen = HashSet<String>()
    private val quakeDetailSent = HashSet<String>()
    @Volatile private var quakeSeeded = false
    @Volatile private var lastQuakePollAt = 0L

    // ---- 簡易地震計（加速度センサー） ----
    private var sensorMgr: android.hardware.SensorManager? = null
    private val seismoBuf = ArrayDeque<Double>()
    private var lastSeismoAt = 0L
    @Volatile var seismoNow = 0.0
        private set

    private val seismoListener = object : android.hardware.SensorEventListener {
        override fun onSensorChanged(e: android.hardware.SensorEvent) {
            val now = System.currentTimeMillis()
            if (now - lastSeismoAt < 50) return  // ~20Hz
            lastSeismoAt = now
            val x = e.values[0].toDouble()
            val y = e.values[1].toDouble()
            val z = e.values[2].toDouble()
            var mag = kotlin.math.sqrt(x * x + y * y + z * z)
            if (e.sensor.type == android.hardware.Sensor.TYPE_ACCELEROMETER) {
                mag = kotlin.math.abs(mag - 9.81)  // 重力分を除く簡易値
            }
            seismoNow = mag
            synchronized(seismoBuf) {
                seismoBuf.addLast(mag)
                while (seismoBuf.size > 240) seismoBuf.removeFirst()
            }
        }
        override fun onAccuracyChanged(s: android.hardware.Sensor?, a: Int) { }
    }

    fun seismoSamples(): DoubleArray {
        synchronized(seismoBuf) { return seismoBuf.toDoubleArray() }
    }

    private fun startSeismo() {
        try {
            sensorMgr = getSystemService(SENSOR_SERVICE)
                as? android.hardware.SensorManager ?: return
            val lin = sensorMgr?.getDefaultSensor(
                android.hardware.Sensor.TYPE_LINEAR_ACCELERATION)
            val acc = sensorMgr?.getDefaultSensor(
                android.hardware.Sensor.TYPE_ACCELEROMETER)
            val s = lin ?: acc ?: return
            sensorMgr?.registerListener(seismoListener, s,
                android.hardware.SensorManager.SENSOR_DELAY_GAME)
        } catch (e: Exception) { }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        FileOps.applyRoot(this)
        Quake.init(this)
        NotifStore.init(this)
        Collector.init(this)
        createChannel()
        startInForeground()
        acquireLocks()
        startServer()
        startBatteryMonitor()
        startQuakeMonitor()
        startP2PQuake()
        startScheduler()
        startSeismo()
        Collector.start()
    }

    // スケジュール電源：自動再起動 / 省電力時間帯（画面輝度を下げる）
    private fun startScheduler() {
        schedThread = Thread {
            while (true) {
                try { tickSchedule() } catch (e: Exception) { }
                try { Thread.sleep(30_000) } catch (e: InterruptedException) { break }
            }
        }.apply { isDaemon = true; start() }
    }

    private fun su(cmd: String): String {
        return try {
            val p = Runtime.getRuntime().exec(arrayOf("su", "-c", cmd))
            p.inputStream.bufferedReader().readText().trim()
        } catch (e: Exception) { "" }
    }

    private fun tickSchedule() {
        val sdf = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US)
        val dayFmt = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US)
        val now = sdf.format(java.util.Date())
        val day = dayFmt.format(java.util.Date())
        val reboot = Prefs.schedReboot(this).trim()
        if (reboot.isNotEmpty() && reboot == now && schedLastKey != "R$day") {
            schedLastKey = "R$day"
            su("reboot")
            return
        }
        val dim = Prefs.schedDim(this).trim()
        val inWindow = if (dim.contains("-")) {
            val p = dim.split("-", limit = 2)
            val s = p[0].trim(); val e = p[1].trim()
            if (s.length == 5 && e.length == 5) {
                if (s <= e) now >= s && now <= e else now >= s || now <= e
            } else false
        } else false
        if (inWindow && !dimmed) {
            dimmed = true
            val cur = su("settings get system screen_brightness").toIntOrNull() ?: -1
            savedBrightness = if (cur > 0) cur else 128
            su("settings put system screen_brightness 20")
        } else if (!inWindow && dimmed) {
            dimmed = false
            if (savedBrightness > 0) su("settings put system screen_brightness $savedBrightness")
        }
        // 画面自動消灯スケジュール（"HH:mm-HH:mm"）
        val offWin = Prefs.schedScreenOff(this).trim()
        val offActive = if (offWin.contains("-")) {
            val p = offWin.split("-", limit = 2)
            val s = p[0].trim(); val e = p[1].trim()
            if (s.length == 5 && e.length == 5) {
                if (s <= e) now >= s && now < e else now >= s || now < e
            } else false
        } else false
        if (offActive != screenOffDone) {
            screenOffDone = offActive
            if (offActive) su("input keyevent 223")   // KEYCODE_SLEEP
            else su("input keyevent 224")             // KEYCODE_WAKEUP
        }
        tickJobs(now, day)
    }

    /** カスタムスケジュールジョブ（day=毎日HH:mm / hour=毎時mm分 / week=毎週dow曜日HH:mm） */
    private fun tickJobs(now: String, day: String) {
        try {
            val jobs = org.json.JSONArray(Prefs.schedJobsJson(this))
            if (jobs.length() == 0) return
            if (schedDone.size > 2000) schedDone.clear()
            val cal = java.util.Calendar.getInstance()
            val hh = String.format(java.util.Locale.US, "%02d", cal.get(java.util.Calendar.HOUR_OF_DAY))
            val mm = String.format(java.util.Locale.US, "%02d", cal.get(java.util.Calendar.MINUTE))
            for (i in 0 until jobs.length()) {
                val j = jobs.optJSONObject(i) ?: continue
                if (!j.optBoolean("enabled", true)) continue
                val every = j.optString("every", "day")
                val time = j.optString("time")
                var key = ""
                when (every) {
                    "hour" -> {
                        // timeの分部分で毎時実行
                        val m = time.substringAfter(":", "00").take(2)
                        if (m != mm) continue
                        key = "J${j.optString("id")}$day$hh"
                    }
                    "week" -> {
                        if (time != now) continue
                        val dow = (cal.get(java.util.Calendar.DAY_OF_WEEK) + 6) % 7 // 日=0〜土=6
                        if (j.optInt("dow", -1) != dow) continue
                        key = "J${j.optString("id")}$day"
                    }
                    else -> {
                        if (time != now) continue
                        key = "J${j.optString("id")}$day"
                    }
                }
                if (key.isEmpty() || schedDone.contains(key)) continue
                schedDone.add(key)
                val cond = j.optJSONObject("cond")
                if (cond != null && !jobCondOk(cond)) {
                    schedLog(j, false, "cond")
                    continue
                }
                val ok = runJob(j.optString("action"))
                schedLog(j, ok)
            }
        } catch (e: Exception) { }
    }

    /** ジョブ条件（batBelow=バッテリー残量%以下, cpuAbove=CPU使用率%超） */
    private fun jobCondOk(cond: org.json.JSONObject): Boolean {
        val batBelow = cond.optInt("batBelow", -1)
        if (batBelow > 0) {
            val lvl = Battery.read().optInt("level", -1)
            if (lvl < 0 || lvl > batBelow) return false
        }
        val cpuAbove = cond.optInt("cpuAbove", -1)
        if (cpuAbove > 0 && cpuPctNow() < cpuAbove) return false
        return true
    }

    /** /proc/stat 2点測定でCPU使用率(%)を返す */
    private fun cpuPctNow(): Int {
        fun snap(): Pair<Long, Long>? {
            return try {
                val line = java.io.File("/proc/stat").readLines()
                    .firstOrNull { it.startsWith("cpu ") } ?: return null
                val v = line.trim().split(Regex("\\s+")).drop(1)
                    .mapNotNull { it.toLongOrNull() }
                if (v.size < 8) return null
                val idle = v[3] + v[4]
                val busy = v[0] + v[1] + v[2] + v[5] + v[6] + v[7]
                busy to (busy + idle)
            } catch (e: Exception) { null }
        }
        val a = snap() ?: return -1
        try { Thread.sleep(300) } catch (e: InterruptedException) { return -1 }
        val b = snap() ?: return -1
        val db = b.first - a.first; val dt = b.second - a.second
        return if (dt > 0) (db * 100 / dt).toInt() else -1
    }

    private val schedLogFile get() = java.io.File(filesDir, "sched_log.jsonl")

    private fun schedLog(j: org.json.JSONObject, ok: Boolean, note: String = "") {
        try {
            val e = JSONObject()
                .put("at", System.currentTimeMillis())
                .put("id", j.optString("id"))
                .put("action", j.optString("action"))
                .put("ok", ok)
            if (note.isNotEmpty()) e.put("note", note)
            schedLogFile.appendText(e.toString() + "\n")
            val lines = schedLogFile.readLines()
            if (lines.size > 200)
                schedLogFile.writeText(lines.takeLast(200).joinToString("\n") + "\n")
        } catch (e: Exception) { }
    }

    fun schedLogList(limit: Int = 30): org.json.JSONArray {
        val out = org.json.JSONArray()
        try {
            val lines = schedLogFile.readLines()
            for (i in lines.size - 1 downTo maxOf(0, lines.size - limit)) {
                try { out.put(JSONObject(lines[i])) } catch (e: Exception) { }
            }
        } catch (e: Exception) { }
        return out
    }

    private fun runJob(action: String): Boolean {
        return try {
            when (action) {
                "collectorUpload" -> { Collector.uploadNow(); true }
                "collectorSample" -> {
                    val b = Battery.read()
                    Collector.event("metric", JSONObject()
                        .put("bat", b.optInt("level", -1))
                        .put("batTemp", b.optDouble("temp", -1.0))
                        .put("manual", true).put("sched", true))
                    true
                }
                "notifClear" -> { NotifStore.clear(); true }
                "reboot" -> { su("reboot"); true }
                "shutdown" -> { su("svc power shutdown"); true }
                "emptyTrash" -> {
                    FileOps.roots.forEach { r ->
                        try { FileOps.emptyTrash(java.io.File(r, ".trash").path) }
                        catch (e: Exception) { }
                    }
                    true
                }
                else -> false
            }
        } catch (e: Exception) { false }
    }

    // P2P地震情報 WebSocket（高速検知。切断時は自動再接続）
    private fun startP2PQuake() {
        p2pThread = Thread {
            while (true) {
                try {
                    if (Prefs.quakeEnabled(this)) {
                        P2P.run(this)   // 切断されるまでブロック
                    } else {
                        Thread.sleep(10_000)
                    }
                } catch (e: Exception) { }
                try { Thread.sleep(5_000) } catch (e: InterruptedException) { break }
            }
        }.apply { isDaemon = true; start() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!running) startServer()
        return START_STICKY
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID, "サーバー状態", NotificationManager.IMPORTANCE_LOW
            ).apply { description = "ローカルHTTPサーバーの状態" }
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
    }

    private fun buildNotification(): Notification {
        val pi = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("SevTabOS")
            .setContentText("ポート ${Prefs.serverPort(this)} で稼働中 — http://${localIp}:${Prefs.serverPort(this)}")
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
    }

    private fun startInForeground() {
        val n = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, n)
        }
    }

    private fun acquireLocks() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tabletlauncher:server")
                .apply { setReferenceCounted(false); acquire() }
        } catch (e: Exception) { }
        try {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            @Suppress("DEPRECATION")
            wifiLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "tabletlauncher:wifi")
                .apply { setReferenceCounted(false); acquire() }
        } catch (e: Exception) { }
    }

    private fun startServer() {
        if (running) return
        val port = Prefs.serverPort(this)
        server = TabletHttpServer(this, port).also {
            try {
                it.start(port, false)
                running = true
                activePort = port
            } catch (e: Exception) {
                running = false
            }
        }
        // 画面共有WebSocketサーバー（HTTPポート+1）
        try {
            streamServer = ScreenStreamServer(this, port + 1).also { it.start() }
        } catch (e: Exception) { }
    }

    private val localIp: String
        get() = try {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            @Suppress("DEPRECATION")
            val ip = wm.dhcpInfo.ipAddress
            String.format(
                "%d.%d.%d.%d",
                ip and 0xff, ip shr 8 and 0xff, ip shr 16 and 0xff, ip shr 24 and 0xff
            )
        } catch (e: Exception) { "0.0.0.0" }

    private fun startBatteryMonitor() {
        battThread = Thread {
            while (true) {
                try {
                    val j = Battery.read()
                    val level = j.optInt("level", -1)
                    val status = j.optString("status", "")
                    val thr = Prefs.batteryAlertLevel(this)
                    val charging = status.startsWith("Charging") || status == "Full"
                    if (!charging || level < thr - 5 || level < 0) battAlerted = false
                    if (thr > 0 && charging && level >= thr && !battAlerted) {
                        battAlerted = true
                        Battery.notify(this, level)
                    }
                    Backup.tick(this)
                } catch (e: Exception) { }
                try { Thread.sleep(60_000) } catch (e: InterruptedException) { break }
            }
        }.apply { isDaemon = true; start() }
    }

    private fun startQuakeMonitor() {
        quakeThread = Thread {
            while (true) {
                try {
                    if (!Prefs.quakeEnabled(this)) {
                        quakeSeeded = false
                    } else {
                        // WS切断時・無通信時に加え、P2Pが正常でも10分毎に
                        // ヘルスチェックとしてポーリング（接続は生きているが
                        // データが来ないケースを拾う）
                        val needPoll = !P2P.connected || P2P.stale() ||
                            System.currentTimeMillis() - lastQuakePollAt > 10 * 60_000L
                        if (needPoll) {
                            pollQuake()
                            lastQuakePollAt = System.currentTimeMillis()
                        }
                    }
                } catch (e: Exception) { }
                try { Thread.sleep(30_000) } catch (e: InterruptedException) { break }
            }
        }.apply { isDaemon = true; start() }
    }

    private fun pollQuake() {
        val arr = Quake.fetch() ?: return
        if (!quakeSeeded) {
            // 初回(または再有効化直後)は既存分を既読にして過去分の通知を防ぐ
            quakeSeen.clear()
            quakeDetailSent.clear()
            for (i in 0 until arr.length()) {
                val e = arr.optJSONObject(i) ?: continue
                val eid = e.optString("eid")
                val maxi = e.optString("maxi")
                if (eid.isNotEmpty() && maxi.isNotEmpty()) {
                    quakeSeen.add(eid)
                    if (e.optString("ttl").contains("震源・震度情報")) quakeDetailSent.add(eid)
                }
            }
            // 履歴が空なら気象庁の直近データでバックフィル（最大30件）
            if (Quake.recentReports.length() == 0) {
                var n = 0
                for (i in 0 until arr.length()) {
                    if (n >= 30) break
                    val e = arr.optJSONObject(i) ?: continue
                    val maxi = e.optString("maxi")
                    if (maxi.isEmpty()) continue
                    Quake.record(JSONObject()
                        .put("at", e.optString("at")).put("anm", e.optString("anm"))
                        .put("mag", e.optString("mag"))
                        .put("maxi", Quake.intensityText(maxi))
                        .put("ttl", e.optString("ttl")).put("src", "backfill"))
                    n++
                }
            }
            // 前回記録以降に発生した地震を無通知で履歴に補完（停止中の分を拾う）
            var maxAt = ""
            for (i in 0 until Quake.recentReports.length()) {
                val r = Quake.recentReports.optJSONObject(i) ?: continue
                val k = r.optString("at").filter { it.isDigit() }.take(12)
                if (k > maxAt) maxAt = k
            }
            if (maxAt.isNotEmpty()) {
                for (i in 0 until arr.length()) {
                    val e = arr.optJSONObject(i) ?: continue
                    val atKey = e.optString("at").filter { it.isDigit() }.take(12)
                    val maxi = e.optString("maxi")
                    if (atKey.isEmpty() || maxi.isEmpty() || atKey <= maxAt) continue
                    Quake.record(JSONObject()
                        .put("at", e.optString("at")).put("anm", e.optString("anm"))
                        .put("mag", e.optString("mag"))
                        .put("maxi", Quake.intensityText(maxi))
                        .put("ttl", e.optString("ttl")).put("src", "catchup"))
                }
            }
            quakeSeeded = true
            return
        }
        for (i in 0 until arr.length()) {
            val e = arr.optJSONObject(i) ?: continue
            val eid = e.optString("eid")
            val maxi = e.optString("maxi")
            if (eid.isEmpty() || maxi.isEmpty()) continue
            val ttl = e.optString("ttl")
            val isDetail = ttl.contains("震源・震度情報")
            val at = e.optString("at")
            // WebSocket側で通知済みの同一イベントはスキップ（時刻+震度で照合）
            val lr = Quake.lastReport
            val dup = lr != null && lr.optString("src") == "p2p" &&
                lr.optString("at").filter { it.isDigit() }.take(12) ==
                    at.filter { it.isDigit() }.take(12) &&
                lr.optString("maxi") == Quake.intensityText(maxi)
            if (dup) {
                quakeSeen.add(eid)
                if (isDetail) quakeDetailSent.add(eid)
                continue
            }
            if (!quakeSeen.contains(eid)) {
                quakeSeen.add(eid)
                // P2P等で既に記録済みの同一地震はスキップ（速報→詳細の昇格は許可）
                val maxiTxt = Quake.intensityText(maxi)
                val prev = Quake.findReported(at, maxiTxt)
                if (prev != null &&
                    !(isDetail && !prev.optString("ttl").contains("震源・震度情報"))) {
                    if (isDetail) quakeDetailSent.add(eid)
                    continue
                }
                val shindo = I18n.intensity(this, maxiTxt)
                if (isDetail) {
                    quakeDetailSent.add(eid)
                    val anm = e.optString("anm")
                    val mag = e.optString("mag")
                    val text = buildString {
                        append(anm).append("  M").append(mag).append("  ")
                            .append(I18n.tf(this@ServerService, "最大{0}", shindo))
                        if (at.isNotEmpty()) append("  ").append(I18n.tf(this@ServerService, "({0} 発生)", at))
                    }
                    Quake.record(JSONObject()
                        .put("at", at).put("anm", anm).put("mag", mag)
                        .put("maxi", Quake.intensityText(maxi)).put("ttl", ttl).put("src", "poll"))
                    Quake.notify(this, I18n.tf(this, "地震情報 — {0}", shindo), text)
                } else {
                    Quake.record(JSONObject()
                        .put("at", at).put("anm", "").put("mag", e.optString("mag"))
                        .put("maxi", Quake.intensityText(maxi)).put("ttl", ttl).put("src", "poll"))
                    val suffix = if (at.isNotEmpty()) " " + I18n.tf(this, "（{0}）", at) else ""
                    Quake.notify(this, I18n.tf(this, "地震速報 — {0}", shindo),
                        I18n.tf(this, "{0} 最大{1} を検知{2}", ttl, shindo, suffix))
                }
            } else if (isDetail && !quakeDetailSent.contains(eid)) {
                quakeDetailSent.add(eid)
                // P2P側で詳細が記録済みならスキップ
                val prev2 = Quake.findReported(at, Quake.intensityText(maxi))
                if (prev2 != null && prev2.optString("ttl").contains("震源・震度情報")) continue
                val anm = e.optString("anm")
                val mag = e.optString("mag")
                Quake.record(JSONObject()
                    .put("at", at).put("anm", anm).put("mag", mag)
                    .put("maxi", Quake.intensityText(maxi)).put("ttl", ttl).put("src", "poll"))
                val sh2 = I18n.intensity(this, Quake.intensityText(maxi))
                Quake.notify(this, I18n.tf(this, "地震情報 — {0}", sh2),
                    "${anm}  M${mag}  " + I18n.tf(this, "最大震度{0}", I18n.scaleWord(this, Quake.intensityText(maxi))) +
                        (if (at.isNotEmpty()) "  " + I18n.tf(this, "({0} 発生)", at) else ""))
            }
        }
    }

    override fun onDestroy() {
        running = false
        instance = null
        battThread?.interrupt()
        battThread = null
        quakeThread?.interrupt()
        quakeThread = null
        schedThread?.interrupt()
        schedThread = null
        if (dimmed && savedBrightness > 0) {
            try { su("settings put system screen_brightness $savedBrightness") } catch (e: Exception) { }
        }
        dimmed = false
        p2pThread?.interrupt()
        p2pThread = null
        try { sensorMgr?.unregisterListener(seismoListener) } catch (e: Exception) { }
        sensorMgr = null
        Collector.stop()
        try { server?.stop() } catch (e: Exception) { }
        server = null
        try { streamServer?.stop() } catch (e: Exception) { }
        streamServer = null
        try { wakeLock?.let { if (it.isHeld) it.release() } } catch (e: Exception) { }
        try { wifiLock?.let { if (it.isHeld) it.release() } } catch (e: Exception) { }
        wakeLock = null
        wifiLock = null
        super.onDestroy()
    }
}
