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
import android.speech.tts.TextToSpeech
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
            // 最終検知表示用に最新レポートを復元
            var best: JSONObject? = null
            var bestKey = ""
            for (i in 0 until recentReports.length()) {
                val r = recentReports.optJSONObject(i) ?: continue
                val k = r.optString("at").filter { it.isDigit() }.take(12)
                if (k > bestKey) { bestKey = k; best = r }
            }
            lastReport = best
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
        try { quakeAutoAction(j) } catch (e: Exception) { }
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

    /** EEW areas のうち設定地域に合致するエリア一覧を返す。未設定(空)なら全国対象 */
    fun eewMatchedAreas(ctx: Context, areas: JSONArray): List<JSONObject> {
        val regs = Prefs.quakeEewRegions(ctx)
            .split(',', '、', ' ', '\n', '\t')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val out = mutableListOf<JSONObject>()
        if (regs.isEmpty()) {
            for (i in 0 until areas.length()) {
                areas.optJSONObject(i)?.let { out.add(it) }
            }
            return out
        }
        for (i in 0 until areas.length()) {
            val a = areas.optJSONObject(i) ?: continue
            val names = listOfNotNull(
                a.optString("pref").ifEmpty { null },
                a.optString("name").ifEmpty { null }
            )
            var hit = false
            for (n in names) {
                for (r in regs) {
                    if (n.contains(r)) { hit = true; break }
                }
                if (hit) break
            }
            if (hit) out.add(a)
        }
        return out
    }

    /** EEW areas が設定地域に合致するか。未設定(空)なら全国対象 */
    fun eewRegionMatch(ctx: Context, areas: JSONArray): Boolean {
        return eewMatchedAreas(ctx, areas).isNotEmpty()
    }

    /** 対象地域のエリア名（最大3件）とその中の最大scaleToを返す。対象なしならnull */
    fun eewMatchInfo(ctx: Context, areas: JSONArray): Pair<String, Double>? {
        val matched = eewMatchedAreas(ctx, areas)
        if (matched.isEmpty()) return null
        var maxTo = -1.0
        val names = LinkedHashSet<String>()
        for (a in matched) {
            maxTo = maxOf(maxTo, a.optDouble("scaleTo", -1.0))
            val n = a.optString("pref").ifEmpty { a.optString("name") }
            if (n.isNotEmpty()) names.add(n)
        }
        val label = names.take(3).joinToString(I18n.t(ctx, "、")) +
            if (names.size > 3) I18n.t(ctx, " ほか") else ""
        return label to maxTo
    }

    // --- EEW 音声読み上げ (TTS) ---
    private var tts: TextToSpeech? = null
    private var ttsPending: String? = null

    /** テキストをTTSで読み上げる（プリファレンス判定は呼び出し側） */
    fun speakTts(ctx: Context, text: String) {
        val app = ctx.applicationContext
        Handler(Looper.getMainLooper()).post {
            try {
                if (tts == null) {
                    ttsPending = text
                    tts = TextToSpeech(app) { status ->
                        if (status == TextToSpeech.SUCCESS) {
                            tts?.setSpeechRate(1.0f)
                            ttsPending?.let {
                                tts?.speak(it, TextToSpeech.QUEUE_FLUSH, null, "eew")
                            }
                            ttsPending = null
                        }
                    }
                } else {
                    tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "eew")
                }
            } catch (e: Exception) { }
        }
    }

    /** EEW内容を音声で読み上げる。Prefs.quakeEewVoice がOFFなら何もしない */
    fun eewSpeak(ctx: Context, text: String) {
        if (!Prefs.quakeEewVoice(ctx)) return
        speakTts(ctx, text)
    }

    /** 震度情報(DetailScale)の読み上げ。対象地域キーワード・最低震度でフィルタ */
    fun scaleSpeak(ctx: Context, points: JSONArray) {
        if (!Prefs.quakeScaleVoice(ctx)) return
        val minLvl = Prefs.quakeScaleMin(ctx)
        if (minLvl <= 0) return
        val regs = Prefs.quakeEewRegions(ctx)
            .split(',', '、', ' ', '\n', '\t')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        var maxScale = -1.0
        val topNames = LinkedHashSet<String>()
        // まず対象範囲内の最大震度を求める
        for (i in 0 until points.length()) {
            val p = points.optJSONObject(i) ?: continue
            val sc = p.optDouble("scale", -1.0)
            if (sc < 0) continue
            val names = listOfNotNull(
                p.optString("pref").ifEmpty { null },
                p.optString("addr").ifEmpty { null }
            )
            if (regs.isNotEmpty() && names.none { n -> regs.any { r -> n.contains(r) } }) continue
            if (sc > maxScale) maxScale = sc
        }
        if (maxScale < 0 || intensityNum(P2P.scaleText(maxScale)) < minLvl) return
        // 最大震度の地点名を収集
        for (i in 0 until points.length()) {
            val p = points.optJSONObject(i) ?: continue
            if (p.optDouble("scale", -1.0) != maxScale) continue
            val names = listOfNotNull(
                p.optString("pref").ifEmpty { null },
                p.optString("addr").ifEmpty { null }
            )
            if (regs.isNotEmpty() && names.none { n -> regs.any { r -> n.contains(r) } }) continue
            names.firstOrNull { it.isNotEmpty() }?.let { topNames.add(it) }
            if (topNames.size >= 3) break
        }
        if (topNames.isEmpty()) return
        val label = topNames.joinToString(I18n.t(ctx, "、")) +
            if (topNames.size >= 3) I18n.t(ctx, " ほか") else ""
        val sh = I18n.scaleWord(ctx, P2P.scaleText(maxScale))
        speakTts(ctx, I18n.tf(ctx, "地震情報。{0}で最大震度{1}を観測しました。", label, sh))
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

    /** EEW専用の高優先度通知（警報チャンネル）。静粛時間帯はスキップ（震度バイパス設定時は例外） */
    fun eewNotify(ctx: Context, title: String, text: String, maxi: String = "") {
        if (Prefs.notifQuietActive(ctx) && !Prefs.notifQuietBypass(ctx, maxi)) return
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

    /** ポーリング診断用（/api/quake で公開） */
    @Volatile var lastFetchAt = 0L
    @Volatile var lastFetchErr: String? = null
    @Volatile var lastFetchCount = -1

    /** 気象庁 list.json を取得。失敗時 null */
    fun fetch(): JSONArray? {
        var conn: HttpURLConnection? = null
        return try {
            conn = URL(LIST_URL).openConnection() as HttpURLConnection
            conn.connectTimeout = 10_000
            conn.readTimeout = 20_000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "TabletLauncher/1.0")
            if (conn.responseCode != 200) {
                lastFetchErr = "HTTP ${conn.responseCode}"
                android.util.Log.w("SevTabOS", "quake fetch: HTTP ${conn.responseCode}")
                return null
            }
            val text = conn.inputStream.bufferedReader().readText()
            val arr = JSONArray(text)
            lastFetchAt = System.currentTimeMillis()
            lastFetchErr = null
            lastFetchCount = arr.length()
            arr
        } catch (e: Exception) {
            lastFetchErr = "${e.javaClass.simpleName}: ${e.message}"
            android.util.Log.w("SevTabOS", "quake fetch failed", e)
            null
        } finally {
            conn?.disconnect()
        }
    }

    /** 同一地震（発生時刻+最大震度）が既に記録済みならそのレコードを返す（P2P/ポーリング重複防止） */
    fun findReported(at: String, maxi: String): JSONObject? {
        val atKey = at.filter { it.isDigit() }.take(12)
        if (atKey.isEmpty()) return null
        val n = minOf(recentReports.length(), 30)
        for (i in recentReports.length() - 1 downTo recentReports.length() - n) {
            val r = recentReports.optJSONObject(i) ?: continue
            val rat = r.optString("at").filter { it.isDigit() }.take(12)
            if (rat == atKey && r.optString("maxi") == maxi) return r
        }
        return null
    }

    /** 震度テキスト→数値（"5弱"/"5強"→5, "6弱"→6 等） */
    fun intensityNum(maxi: String): Int {
        val s = maxi.trim()
        val d = s.firstOrNull { it.isDigit() }?.digitToIntOrNull() ?: return 0
        return d.coerceIn(0, 7)
    }

    /** 新規検知時の自動アクション（閾値以上でバックアップ。backfill/catchupは除外） */
    private fun quakeAutoAction(j: JSONObject) {
        val ctx = appCtx ?: return
        val src = j.optString("src")
        if (src == "backfill" || src == "catchup") return
        val lvl = Prefs.quakeAlertLvl(ctx)
        if (lvl <= 0) return
        if (intensityNum(j.optString("maxi")) < lvl) return
        if (!Prefs.quakeAutoBackup(ctx)) return
        Thread {
            try { Backup.run(ctx) } catch (e: Exception) { }
        }.apply { isDaemon = true; name = "quake-backup"; start() }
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

    fun notify(ctx: Context, title: String, text: String, maxi: String = "") {
        if (Prefs.notifQuietActive(ctx) && !Prefs.notifQuietBypass(ctx, maxi)) return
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
