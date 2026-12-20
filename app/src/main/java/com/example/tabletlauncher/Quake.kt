package com.example.tabletlauncher

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object Quake {

    private const val LIST_URL = "https://www.jma.go.jp/bosai/quake/data/list.json"
    const val CHANNEL_ID = "quake_channel"
    const val CHANNEL_EEW = "quake_eew_channel"
    private const val NOTIF_ID = 3
    private const val ALARM_MS = 20_000L

    private var appCtx: Context? = null
    private var alarmPlayer: MediaPlayer? = null
    @Volatile
    var lastReport: JSONObject? = null

    /** 直近の地震レポート（メモリ上は最大200件。全履歴はファイルに永続化） */
    val recentReports = org.json.JSONArray()
    private var historyLoaded = false

    private val histFile get() = appCtx?.let { java.io.File(it.filesDir, "quake_history.jsonl") }

    /** 起動時に履歴ファイルを読み込む */
    fun init(ctx: Context) {
        appCtx = ctx.applicationContext
        if (historyLoaded) return
        historyLoaded = true
        try {
            val f = histFile ?: return
            if (!f.exists()) return
            f.bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    try { recentReports.put(JSONObject(line.trim())) } catch (e: Exception) { }
                }
            }
            while (recentReports.length() > 200) recentReports.remove(0)
        } catch (e: Exception) { }
    }

    /** 履歴ファイル全体をJSONArrayで返す */
    fun history(): org.json.JSONArray {
        val out = org.json.JSONArray()
        try {
            val f = histFile ?: return out
            if (!f.exists()) return out
            f.bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    try { out.put(JSONObject(line.trim())) } catch (e: Exception) { }
                }
            }
        } catch (e: Exception) { }
        return out
    }

    fun record(j: JSONObject) {
        lastReport = j
        try { SseHub.broadcast("quake", j.toString()) } catch (e: Exception) { }
        try { Collector.event("quake", JSONObject(j.toString())) } catch (e: Exception) { }
        try {
            val s = JSONObject(j.toString()).toString()
            recentReports.put(JSONObject(s))
            while (recentReports.length() > 200) recentReports.remove(0)
            histFile?.appendText(s + "\n")
        } catch (e: Exception) { }
    }

    fun ensureChannel(ctx: Context) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID, I18n.t(ctx, "地震速報"), NotificationManager.IMPORTANCE_HIGH
            ).apply { description = I18n.t(ctx, "震度1以上の地震を検知したときに通知") }
            ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
            val eew = NotificationChannel(
                CHANNEL_EEW, I18n.t(ctx, "緊急地震速報"), NotificationManager.IMPORTANCE_HIGH
            ).apply { description = I18n.t(ctx, "EEW発表時の警報") }
            ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(eew)
        }
    }

    /** EEW areas が設定地域に合致するか。未設定(空)なら全国対象 */
    fun eewRegionMatch(ctx: Context, areas: JSONArray): Boolean {
        val regs = Prefs.quakeEewRegions(ctx)
            .split(',', '、', ' ', '\n', '\t')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (regs.isEmpty()) return true
        for (i in 0 until areas.length()) {
            val a = areas.optJSONObject(i) ?: continue
            val names = listOfNotNull(
                a.optString("pref").ifEmpty { null },
                a.optString("name").ifEmpty { null }
            )
            for (n in names) for (r in regs) {
                if (n.contains(r)) return true
            }
        }
        return false
    }

    /** EEW警報音を鳴らす（アラーム音量・約20秒ループ）。連続発表時は鳴り直し */
    fun eewAlarm(ctx: Context) {
        try {
            stopEewAlarm()
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                ?: return
            val p = MediaPlayer()
            p.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            p.setDataSource(ctx, uri)
            p.isLooping = true
            p.prepare()
            p.start()
            alarmPlayer = p
            Handler(Looper.getMainLooper()).postDelayed({
                try { p.stop() } catch (e: Exception) { }
                try { p.release() } catch (e: Exception) { }
                if (alarmPlayer === p) alarmPlayer = null
            }, ALARM_MS)
        } catch (e: Exception) { }
    }

    fun stopEewAlarm() {
        try {
            alarmPlayer?.let {
                try { it.stop() } catch (e: Exception) { }
                try { it.release() } catch (e: Exception) { }
            }
        } catch (e: Exception) { }
        alarmPlayer = null
    }

    /** EEW専用の高優先度通知（警報チャンネル） */
    fun eewNotify(ctx: Context, title: String, text: String) {
        ensureChannel(ctx)
        val pi = PendingIntent.getActivity(
            ctx, 1,
            Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL_EEW)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(4, n)
    }

    /** 気象庁 list.json を取得。失敗時 null */
    fun fetch(): JSONArray? {
        var conn: HttpURLConnection? = null
        return try {
            conn = URL(LIST_URL).openConnection() as HttpURLConnection
            conn.connectTimeout = 10_000
            conn.readTimeout = 20_000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "TabletLauncher/1.0")
            if (conn.responseCode != 200) return null
            val text = conn.inputStream.bufferedReader().readText()
            JSONArray(text)
        } catch (e: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    /** "5-"→"5弱" 等に整形 */
    fun intensityText(maxi: String): String {
        return when (maxi) {
            "5-" -> "5弱"
            "5+" -> "5強"
            "6-" -> "6弱"
            "6+" -> "6強"
            else -> maxi
        }
    }

    fun notify(ctx: Context, title: String, text: String) {
        ensureChannel(ctx)
        val pi = PendingIntent.getActivity(
            ctx, 0,
            Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(NOTIF_ID, n)
    }
}
