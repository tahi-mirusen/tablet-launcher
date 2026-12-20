package com.example.tabletlauncher

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import org.json.JSONObject
import java.io.File

object Battery {

    private const val DIR = "/sys/class/power_supply/battery"
    const val CHANNEL_ID = "battery_channel"
    private const val NOTIF_ID = 2

    fun read(): JSONObject {
        fun rd(n: String) = try { File("$DIR/$n").readText().trim() } catch (e: Exception) { "" }
        val j = JSONObject()
        j.put("level", rd("capacity").toIntOrNull() ?: -1)
        j.put("status", rd("status"))
        j.put("temp", rd("batt_temp").toIntOrNull()?.div(10.0) ?: -1.0)
        j.put("voltage", rd("batt_vol").toIntOrNull()?.div(1000.0) ?: -1.0)
        j.put("health", rd("health"))
        j.put("present", rd("present") == "1")
        return j
    }

    fun ensureChannel(ctx: Context) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID, I18n.t(ctx, "バッテリー"), NotificationManager.IMPORTANCE_DEFAULT
            ).apply { description = I18n.t(ctx, "充電量のお知らせ") }
            ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
    }

    fun notify(ctx: Context, level: Int) {
        if (Prefs.notifQuietActive(ctx)) return
        ensureChannel(ctx)
        val pi = PendingIntent.getActivity(
            ctx, 0,
            Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setContentTitle(I18n.tf(ctx, "バッテリー {0}%", level))
            .setContentText(I18n.t(ctx, "充電上限の目安に達しました。充電器を抜くことをおすすめします"))
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(NOTIF_ID, n)
    }
}
