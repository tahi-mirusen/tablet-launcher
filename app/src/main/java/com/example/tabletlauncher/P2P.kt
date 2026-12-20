package com.example.tabletlauncher

import android.content.Context
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

object P2P {

    const val WS_URL = "wss://api.p2pquake.net/v2/ws"

    @Volatile
    var connected = false
        private set

    /** 最終メッセージ受信時刻（接続確認用） */
    @Volatile
    var lastMsgAt = 0L
        private set

    /** 最終「データ」メッセージ受信時刻（地震/津波/EEW）。これが古い=実質無通信 */
    @Volatile
    var lastDataAt = 0L
        private set

    /** 接続中だが長時間データ無通信ならフォールバックポーリングを許可する閾値(ms) */
    const val STALE_MS = 10 * 60_000L

    fun stale(): Boolean = connected &&
        (System.currentTimeMillis() - lastDataAt) > STALE_MS

    private var appCtx: Context? = null
    private val quakeIds = LinkedHashSet<String>()
    private val eewNotified = LinkedHashSet<String>()
    private val tsunamiIds = LinkedHashSet<String>()

    private fun remember(set: LinkedHashSet<String>, key: String): Boolean {
        if (set.contains(key)) return false
        set.add(key)
        if (set.size > 500) set.remove(set.first())
        return true
    }

    fun scaleText(scale: Double): String = when (scale.toInt()) {
        10 -> "1"
        20 -> "2"
        30 -> "3"
        40 -> "4"
        45 -> "5弱"
        50 -> "5強"
        55 -> "6弱"
        60 -> "6強"
        70 -> "7"
        else -> scale.toInt().toString()
    }

    /** WebSocketメッセージ1件を処理 */
    fun handleMessage(ctx: Context, msg: JSONObject) {
        when (msg.optInt("code", -1)) {
            551 -> { lastDataAt = System.currentTimeMillis(); handleQuake(ctx, msg) }
            556 -> { lastDataAt = System.currentTimeMillis(); handleEew(ctx, msg) }
            552 -> { lastDataAt = System.currentTimeMillis(); handleTsunami(ctx, msg) }
        }
    }

    // 551: 地震情報（震度速報/震源・震度情報/各地の震度 等）
    private fun handleQuake(ctx: Context, msg: JSONObject) {
        val eq = msg.optJSONObject("earthquake") ?: return
        val maxScale = eq.optDouble("maxScale", -1.0)
        if (maxScale < 10) return
        val id = msg.optString("id")
        if (!remember(quakeIds, id)) return

        val issue = msg.optJSONObject("issue") ?: JSONObject()
        val type = issue.optString("type", "地震情報")
        val hypo = eq.optJSONObject("hypocenter") ?: JSONObject()
        val name = hypo.optString("name", "")
        val mag = hypo.optDouble("magnitude", -1.0)
        val shindo = I18n.intensity(ctx, scaleText(maxScale))
        val at = eq.optString("time", "")
        val notifyDetail = type != "DetailScale" && type != "Foreign" && type != "Other"
        if (!notifyDetail) {
            // 震度情報(DetailScale)更新時は音声読み上げ
            if (type == "DetailScale") {
                msg.optJSONArray("points")?.let { Quake.scaleSpeak(ctx, it) }
            }
            return
        }

        // 震央座標（地図表示用）
        val lat = hypo.optDouble("latitude", hypo.optJSONObject("coordinate")
            ?.optDouble("latitude", Double.NaN) ?: Double.NaN)
        val lon = hypo.optDouble("longitude", hypo.optJSONObject("coordinate")
            ?.optDouble("longitude", Double.NaN) ?: Double.NaN)
        Quake.record(JSONObject()
            .put("at", at).put("anm", name).put("mag", if (mag >= 0) mag else "")
            .put("maxi", scaleText(maxScale)).put("ttl", type).put("src", "p2p")
            .put("lat", if (lat.isNaN()) JSONObject.NULL else lat)
            .put("lon", if (lon.isNaN()) JSONObject.NULL else lon))

        val text = buildString {
            append(type)
            if (name.isNotEmpty()) append("  ").append(name)
            if (mag >= 0) append("  M").append(mag)
            append("  ").append(I18n.tf(ctx, "最大{0}", shindo))
            if (at.isNotEmpty()) append("  ").append(I18n.tf(ctx, "({0} 発生)", at))
        }
        val title = if (type.contains("速報"))
            I18n.tf(ctx, "地震速報 — {0}", shindo)
        else I18n.tf(ctx, "地震情報 — {0}", shindo)
        Quake.notify(ctx, title, text, scaleText(maxScale))
    }

    // 556: 緊急地震速報（警報）
    private fun handleEew(ctx: Context, msg: JSONObject) {
        // 居住地域が日本以外の場合はEEWを無効化
        if (Prefs.region(ctx) != "JP") return
        val issue = msg.optJSONObject("issue") ?: return
        val eventId = issue.optString("eventId")
        if (eventId.isEmpty()) return
        val cancelled = msg.optBoolean("cancelled", false)
        val key = "eew:$eventId"
        val eq = msg.optJSONObject("earthquake")
        val areas = msg.optJSONArray("areas")

        if (cancelled) {
            Quake.stopEewAlarm()
            if (remember(eewNotified, key + ":cancel")) {
                val hypoName = eq?.optJSONObject("hypocenter")?.optString("name") ?: ""
                Quake.notify(ctx, I18n.t(ctx, "緊急地震速報 取消"),
                    I18n.tf(ctx, "{0} のEEWが取消されました", hypoName))
            }
            return
        }
        if (eq == null || areas == null || areas.length() == 0) return

        var maxTo = -1.0
        for (i in 0 until areas.length()) {
            val a = areas.optJSONObject(i) ?: continue
            maxTo = maxOf(maxTo, a.optDouble("scaleTo", -1.0))
        }
        if (maxTo < 0) return
        if (!remember(eewNotified, key)) return

        val hypo = eq.optJSONObject("hypocenter") ?: JSONObject()
        val name = hypo.optString("name", "")
        val mag = hypo.optDouble("magnitude", -1.0)
        val shindo = I18n.intensity(ctx, scaleText(maxTo))
        val eewLat = hypo.optDouble("latitude", hypo.optJSONObject("coordinate")
            ?.optDouble("latitude", Double.NaN) ?: Double.NaN)
        val eewLon = hypo.optDouble("longitude", hypo.optJSONObject("coordinate")
            ?.optDouble("longitude", Double.NaN) ?: Double.NaN)
        Quake.record(JSONObject()
            .put("at", eq.optString("arrivalTime", ""))
            .put("anm", name).put("mag", if (mag >= 0) mag else "")
            .put("maxi", scaleText(maxTo)).put("ttl", "緊急地震速報").put("src", "p2p")
            .put("lat", if (eewLat.isNaN()) JSONObject.NULL else eewLat)
            .put("lon", if (eewLon.isNaN()) JSONObject.NULL else eewLon))
        val eewTitle = I18n.tf(ctx, "緊急地震速報 — {0}", shindo)
        val eewText = "${if (name.isNotEmpty()) "$name  " else ""}M${if (mag >= 0) mag else "-"}  " +
            I18n.tf(ctx, "最大予測{0}", shindo)
        Quake.eewNotify(ctx, eewTitle, eewText, scaleText(maxTo))
        val match = Quake.eewMatchInfo(ctx, areas)
        if (match != null) {
            val (regionLabel, mMax) = match
            if (Prefs.quakeEewSound(ctx)) Quake.eewAlarm(ctx)
            if (Prefs.quakeEewVoice(ctx) && mMax >= 0) {
                val sh = I18n.scaleWord(ctx, scaleText(mMax))
                Quake.eewSpeak(ctx,
                    I18n.tf(ctx, "緊急地震速報。{0}で最大震度{1}の強い揺れが予想されます。",
                        regionLabel, sh))
            }
        }
    }

    // 552: 津波予報
    private fun handleTsunami(ctx: Context, msg: JSONObject) {
        val id = msg.optString("id")
        if (!remember(tsunamiIds, id)) return
        val cancelled = msg.optBoolean("cancelled", false)
        val areas = msg.optJSONArray("areas") ?: return
        if (cancelled || areas.length() == 0) {
            if (cancelled) Quake.notify(ctx, I18n.t(ctx, "津波予報 解除"),
                I18n.t(ctx, "津波予報・注意報が解除されました"))
            return
        }
        val names = mutableListOf<String>()
        var major = false
        var any = false
        for (i in 0 until areas.length()) {
            val a = areas.optJSONObject(i) ?: continue
            val grade = a.optString("grade", "")
            val name = a.optString("name", "")
            if (grade.contains("不明")) continue
            any = true
            if (name.isNotEmpty()) names.add(name)
            if (grade.contains("大津波")) major = true
        }
        if (!any || names.isEmpty()) return
        val title = if (major) I18n.t(ctx, "【大津波警報】") else I18n.t(ctx, "津波警報・注意報")
        Quake.notify(ctx, title,
            I18n.tf(ctx, "{0} ほか", names.take(5).joinToString(I18n.t(ctx, "、"))))
    }

    /** WebSocketに接続（切断されるまでブロック） */
    fun run(ctx: Context, wsUrl: String = WS_URL) {
        appCtx = ctx.applicationContext
        val client = OkHttpClient.Builder()
            .pingInterval(20, TimeUnit.SECONDS)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.SECONDS)
            .build()
        val latch = CountDownLatch(1)
        val req = Request.Builder().url(wsUrl).build()
        client.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                connected = true
                lastMsgAt = System.currentTimeMillis()
                lastDataAt = System.currentTimeMillis()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                lastMsgAt = System.currentTimeMillis()
                try {
                    val c = appCtx ?: return
                    handleMessage(c, JSONObject(text))
                } catch (e: Exception) { }
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) { }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                connected = false
                latch.countDown()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                connected = false
                latch.countDown()
            }
        })
        try { latch.await() } catch (e: InterruptedException) { }
        connected = false
    }
}
