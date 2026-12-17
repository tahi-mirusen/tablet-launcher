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
        val j = JSONObject()
            .put("key", key)
            .put("pkg", sbn.packageName)
            .put("title", cs(Notification.EXTRA_TITLE))
            .put("text", cs(Notification.EXTRA_TEXT))
            .put("sub", cs(Notification.EXTRA_SUB_TEXT))
            .put("big", big)
            .put("ongoing", (n.flags and Notification.FLAG_ONGOING_EVENT) != 0)
            .put("time", sbn.postTime)
        synchronized(recent) {
            recent.put(j)
            while (recent.length() > 200) recent.remove(0)
        }
        try { histFile?.appendText(j.toString() + "\n") } catch (e: Exception) { }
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
        try { histFile?.writeText("") } catch (e: Exception) { }
    }
}

class NotifListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        NotifStore.init(applicationContext)
        try {
            activeNotifications?.forEach { NotifStore.record(it) }
        } catch (e: Exception) { }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        NotifStore.record(sbn)
    }
}
