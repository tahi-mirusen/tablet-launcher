package com.example.tabletlauncher

import android.app.Notification
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** 通知の収集・永続化 */
object NotifStore {

    private var appCtx: Context? = null
    private var loaded = false
    private val recent = JSONArray()
    private val seenKeys = LinkedHashSet<String>()
    // 通知キー -> アクション（PendingIntentは永続化不可なのでメモリのみ）
    private val actionMap = HashMap<String, Array<android.app.Notification.Action>>()
    @Volatile var listener: NotifListenerService? = null

    private val histFile get() = appCtx?.let { File(it.filesDir, "notif_history.jsonl") }

    fun init(ctx: Context) {
        appCtx = ctx.applicationContext
        if (loaded) return
        loaded = true
        try {
            val f = histFile ?: return
            if (!f.exists()) return
            f.bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    try {
                        val j = JSONObject(line.trim())
                        recent.put(j)
                        j.optString("key")?.let { if (it.isNotEmpty()) seenKeys.add(it) }
                    } catch (e: Exception) { }
                }
            }
            while (recent.length() > 200) recent.remove(0)
            while (seenKeys.size > 1000) seenKeys.remove(seenKeys.first())
        } catch (e: Exception) { }
    }

    /** 通知アクセスが許可されているか */
    fun enabled(ctx: Context): Boolean {
        val flat = Settings.Secure.getString(
            ctx.contentResolver, "enabled_notification_listeners") ?: return false
        return flat.contains(ctx.packageName)
    }

    fun record(sbn: StatusBarNotification) {
        val key = sbn.key ?: return
        synchronized(seenKeys) {
            if (!seenKeys.add(key)) return
            if (seenKeys.size > 1000) seenKeys.remove(seenKeys.first())
        }
        val n = sbn.notification
        val ex = n.extras
        fun cs(name: String) = try {
            ex.getCharSequence(name)?.toString() ?: ""
        } catch (e: Exception) { "" }
        val big = cs(Notification.EXTRA_BIG_TEXT)
        // アクションボタンを記録（タイトルのみJSONへ。実行はactionMap経由）
        val acts = n.actions
        val actTitles = JSONArray()
        val replyable = JSONArray()
        if (acts != null) {
            synchronized(actionMap) { actionMap[key] = acts }
            acts.forEach { a ->
                actTitles.put(a?.title?.toString() ?: "")
                replyable.put(a?.remoteInputs?.isNotEmpty() == true)
            }
        }
        // 通知ルール: ミュート対象pkgは履歴には残すがトースト/SSE通知しない（重要pkgは例外）
        val muted = try {
            val c = appCtx
            if (c == null) false else {
                if (Prefs.notifIsCritPkg(c, sbn.packageName)) false else {
                    val arr = org.json.JSONArray(Prefs.notifMutedJson(c))
                    (0 until arr.length()).any { arr.optString(it) == sbn.packageName }
                }
            }
        } catch (e: Exception) { false }
        val j = JSONObject()
            .put("key", key)
            .put("pkg", sbn.packageName)
            .put("muted", muted)
            .put("title", cs(Notification.EXTRA_TITLE))
            .put("text", cs(Notification.EXTRA_TEXT))
            .put("sub", cs(Notification.EXTRA_SUB_TEXT))
            .put("big", big)
            .put("ongoing", (n.flags and Notification.FLAG_ONGOING_EVENT) != 0)
            .put("actions", actTitles)
            .put("replyable", replyable)
            .put("time", sbn.postTime)
        synchronized(recent) {
            recent.put(j)
            while (recent.length() > 200) recent.remove(0)
        }
        try { histFile?.appendText(j.toString() + "\n") } catch (e: Exception) { }
        if (!muted) try { SseHub.broadcast("notif", j.toString()) } catch (e: Exception) { }
        // 収集用にはパッケージ名と常駐フラグのみ（タイトル・本文は個人情報になり得るため送らない）
        try {
            Collector.event("notif", JSONObject()
                .put("pkg", sbn.packageName)
                .put("ongoing", (n.flags and Notification.FLAG_ONGOING_EVENT) != 0))
        } catch (e: Exception) { }
    }

    fun list(): JSONArray {
        synchronized(recent) { return JSONArray(recent.toString()) }
    }

    fun clear() {
        synchronized(recent) { while (recent.length() > 0) recent.remove(0) }
        synchronized(actionMap) { actionMap.clear() }
        try { histFile?.writeText("") } catch (e: Exception) { }
        try { java.io.File(appCtx!!.filesDir, "notif_read.json").writeText("{}") }
        catch (e: Exception) { }
    }

    /** 通知のアクションボタンを実行。action="dismiss" で通知を消去 */
    fun perform(key: String, actionIdx: Int): Boolean {
        if (actionIdx < 0) {
            // dismiss
            return try {
                listener?.cancelNotification(key)
                true
            } catch (e: Exception) { false }
        }
        val acts = synchronized(actionMap) { actionMap[key] } ?: return false
        val a = acts.getOrNull(actionIdx) ?: return false
        return try {
            a.actionIntent?.send()
            true
        } catch (e: Exception) { false }
    }

    /** テキスト入力付きアクション（RemoteInput）に定型文を送信 */
    fun performText(key: String, actionIdx: Int, text: String): Boolean {
        val acts = synchronized(actionMap) { actionMap[key] } ?: return false
        val a = acts.getOrNull(actionIdx) ?: return false
        val ri = a.remoteInputs?.firstOrNull() ?: return false
        return try {
            val results = android.os.Bundle()
            results.putCharSequence(ri.resultKey, text)
            val intent = android.content.Intent()
            android.app.RemoteInput.addResultsToIntent(arrayOf(ri), intent, results)
            a.actionIntent?.send(appCtx, 0, intent) ?: return false
            true
        } catch (e: Exception) { false }
    }
}

class NotifListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        NotifStore.listener = this
        NotifStore.init(applicationContext)
        try {
            activeNotifications?.forEach { NotifStore.record(it) }
        } catch (e: Exception) { }
    }

    override fun onListenerDisconnected() {
        NotifStore.listener = null
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        NotifStore.record(sbn)
    }
}
