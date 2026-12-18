package com.example.tabletlauncher

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.core.content.FileProvider
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/** GitHub Releasesからのアプリ内アップデート */
object Updater {

    private const val API_URL =
        "https://api.github.com/repos/tahi-mirusen/tablet-launcher/releases/latest"
    private const val APK_NAME = "sevtabos-update.apk"

    @Volatile var state = "idle"        // idle/downloading/danceloaded/error
    @Volatile var progress = 0
    @Volatile var error = ""
    @Volatile var latest: JSONObject? = null

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private fun apkFile(ctx: Context) = File(
        ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: ctx.filesDir,
        APK_NAME)

    /** 最新リリース情報を取得（失敗時はキャッシュを返す） */
    fun check(ctx: Context): JSONObject {
        val cur = BuildConfig.VERSION_NAME
        try {
            val req = Request.Builder().url(API_URL)
                .header("User-Agent", "SevTabOS/${cur}")
                .header("Accept", "application/vnd.github+json")
                .build()
            client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) throw Exception("HTTP ${r.code}")
                val j = JSONObject(r.body?.string() ?: "{}")
                val tag = j.optString("tag_name").removePrefix("v")
                val assets = j.optJSONArray("assets")
                var url = ""; var size = 0L; var assetName = ""
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val a = assets.optJSONObject(i) ?: continue
                        val n = a.optString("name")
                        if (n.endsWith(".apk")) {
                            url = a.optString("browser_download_url")
                            size = a.optLong("size")
                            assetName = n
                            break
                        }
                    }
                }
                val notes = j.optString("body").take(800)
                latest = JSONObject()
                    .put("tag", tag).put("url", url).put("size", size)
                    .put("asset", assetName).put("notes", notes)
            }
        } catch (e: Exception) {
            // キャッシュがあればそれを使う
        }
        val l = latest
        val update = l != null && l.optString("tag").isNotEmpty() &&
            l.optString("tag") != cur && l.optString("url").isNotEmpty()
        return JSONObject()
            .put("current", cur)
            .put("latest", l?.optString("tag") ?: JSONObject.NULL)
            .put("update", update)
            .put("url", l?.optString("url") ?: "")
            .put("size", l?.optLong("size") ?: 0)
            .put("notes", l?.optString("notes") ?: "")
            .put("state", state).put("progress", progress).put("error", error)
    }

    /** APKをダウンロード（バックグラウンド） */
    fun download(ctx: Context, url: String) {
        if (state == "downloading") return
        state = "downloading"; progress = 0; error = ""
        Thread {
            try {
                val req = Request.Builder().url(url)
                    .header("User-Agent", "SevTabOS/${BuildConfig.VERSION_NAME}")
                    .build()
                client.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) throw Exception("HTTP ${r.code}")
                    val body = r.body ?: throw Exception("empty body")
                    val total = body.contentLength()
                    val out = apkFile(ctx)
                    val tmp = File(out.parentFile, out.name + ".part")
                    body.byteStream().use { ins ->
                        tmp.outputStream().use { outs ->
                            val buf = ByteArray(64 * 1024)
                            var read: Int; var done = 0L
                            while (ins.read(buf).also { read = it } >= 0) {
                                outs.write(buf, 0, read)
                                done += read
                                if (total > 0) {
                                    progress = (done * 100 / total).toInt().coerceIn(0, 99)
                                }
                            }
                        }
                    }
                    if (tmp.length() < 500_000) throw Exception("download too small")
                    if (out.exists()) out.delete()
                    tmp.renameTo(out)
                    progress = 100
                    state = "downloaded"
                }
            } catch (e: Exception) {
                state = "error"; error = e.message ?: "download failed"
            }
        }.apply { isDaemon = true; start() }
    }

    /** ダウンロード済みAPKのインストールを開始 */
    fun install(ctx: Context): JSONObject {
        val f = apkFile(ctx)
        if (!f.exists() || f.length() < 500_000) {
            return JSONObject().put("ok", false).put("error", "APKがありません。先にダウンロードしてください")
        }
        return try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
                !ctx.packageManager.canRequestPackageInstalls()) {
                // 不明なアプリのインストール許可を設定画面で要求
                val i = Intent(
                    android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(i)
                return JSONObject().put("ok", false)
                    .put("error", "設定画面で「不明なアプリのインストール」を許可してください")
            }
            val uri = FileProvider.getUriForFile(
                ctx, "${ctx.packageName}.fileprovider", f)
            val i = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            ctx.startActivity(i)
            JSONObject().put("ok", true)
        } catch (e: Exception) {
            JSONObject().put("ok", false).put("error", e.message ?: "install failed")
        }
    }
}
