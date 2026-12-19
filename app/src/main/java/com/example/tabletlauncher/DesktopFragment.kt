package com.example.tabletlauncher

import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.GridView
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import kotlin.concurrent.thread

class DesktopFragment : Fragment() {

    private class Item(
        val label: String,
        val icon: Drawable?,
        val packageName: String?,
        val windowTab: Int?,   // internal window tab index, null = launch app
        val linuxMode: Boolean = false,
        val shortcutIdx: Int = -1  // >=0 ならショートカット実行
    )

    private class SC(val label: String, val type: String, val target: String)

    private val items = mutableListOf<Item>()
    private var scList = emptyList<SC>()
    private lateinit var adapter: BaseAdapter
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        val v = inflater.inflate(R.layout.fragment_desktop, container, false)
        val ctx = requireContext()

        v.findViewById<TextView>(R.id.tv_status).text =
            "${Prefs.deviceName(ctx)} — サーバー: ポート${Prefs.serverPort(ctx)}  " +
                "http://${localIp()}:${Prefs.serverPort(ctx)}  " +
                if (ServerService.running) "[稼働中]" else "[停止]"

        adapter = object : BaseAdapter() {
            override fun getCount() = items.size
            override fun getItem(pos: Int) = items[pos]
            override fun getItemId(pos: Int) = pos.toLong()
            override fun getView(pos: Int, convertView: View?, parent: ViewGroup?): View {
                val view = convertView ?: LayoutInflater.from(context)
                    .inflate(R.layout.item_desktop, parent, false)
                val item = items[pos]
                view.findViewById<ImageView>(R.id.iv_icon).setImageDrawable(item.icon)
                view.findViewById<TextView>(R.id.tv_label).text = item.label
                return view
            }
        }

        val grid = v.findViewById<GridView>(R.id.grid_icons)
        grid.adapter = adapter
        grid.setOnItemClickListener { _, _, pos, _ ->
            val item = items[pos]
            if (item.shortcutIdx >= 0) {
                runShortcut(item.shortcutIdx)
                return@setOnItemClickListener
            }
            if (item.windowTab != null) {
                val args = if (item.linuxMode)
                    android.os.Bundle().apply { putBoolean("linux", true) }
                else null
                (activity as? MainActivity)?.openTab(item.windowTab, args)
            } else if (item.packageName != null) {
                try {
                    val intent = ctx.packageManager
                        .getLaunchIntentForPackage(item.packageName)
                    if (intent != null) {
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        startActivity(intent)
                    }
                } catch (e: Exception) { }
            }
        }

        v.findViewById<Button>(R.id.btn_qr).setOnClickListener { showQrDialog() }

        // 内蔵ウィンドウは即時表示
        items += Item("ファイル", ContextCompat.getDrawable(ctx, R.drawable.ic_win_files), null, 1)
        items += Item("Web", ContextCompat.getDrawable(ctx, R.drawable.ic_win_web), null, 2)
        items += Item("ターミナル", ContextCompat.getDrawable(ctx, R.drawable.ic_win_term), null, 3)
        items += Item("Linux (Alpine)", ContextCompat.getDrawable(ctx, R.drawable.ic_win_linux), null, 3, linuxMode = true)
        items += Item("設定", ContextCompat.getDrawable(ctx, R.drawable.ic_win_settings), null, 4)
        adapter.notifyDataSetChanged()

        // ショートカット（Python/コマンド）をデスクトップに追加
        scList = loadShortcuts(ctx)
        scList.forEachIndexed { i, sc ->
            val iconRes = when (sc.type) {
                "py" -> R.drawable.ic_win_py
                "quake" -> R.drawable.ic_win_quake
                else -> R.drawable.ic_win_console
            }
            items += Item(sc.label, ContextCompat.getDrawable(ctx, iconRes),
                null, null, shortcutIdx = i)
        }
        adapter.notifyDataSetChanged()

        // アプリ一覧はバックグラウンドで読み込み（loadIconは重いのでUIスレッドをブロックしない）
        thread {
            val loaded = loadAppItems(ctx)
            handler.post {
                if (isAdded) {
                    items.addAll(loaded)
                    adapter.notifyDataSetChanged()
                }
            }
        }
        return v
    }

    private fun loadShortcuts(ctx: android.content.Context): List<SC> {
        return try {
            val arr = org.json.JSONArray(Prefs.shortcuts(ctx))
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                SC(o.optString("label"), o.optString("type"), o.optString("target"))
            }
        } catch (e: Exception) { emptyList() }
    }

    /** ショートカット実行: loopback(127.0.0.1)経由で自サーバーAPIを呼ぶ（認証不要） */
    private fun runShortcut(idx: Int) {
        val sc = scList.getOrNull(idx) ?: return
        val ctx = context ?: return
        if (sc.type == "quake") { showQuakeDialog(ctx); return }
        thread {
            try {
                val port = Prefs.serverPort(ctx)
                val (path, body) = if (sc.type == "py") {
                    "/api/py/run" to org.json.JSONObject()
                        .put("file", sc.target).toString()
                } else {
                    "/api/exec" to org.json.JSONObject()
                        .put("cmd", sc.target).put("linux", true).toString()
                }
                val conn = java.net.URL("http://127.0.0.1:$port$path")
                    .openConnection() as java.net.HttpURLConnection
                conn.requestMethod = "POST"
                conn.connectTimeout = 5000
                conn.readTimeout = 20_000
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(body.toByteArray()) }
                conn.responseCode
                conn.disconnect()
            } catch (e: Exception) { }
        }
    }

    /** 地震監視ショートカット: /api/quake の状態をダイアログ表示 */
    private fun showQuakeDialog(ctx: android.content.Context) {
        thread {
            try {
                val port = Prefs.serverPort(ctx)
                val conn = java.net.URL("http://127.0.0.1:$port/api/quake")
                    .openConnection() as java.net.HttpURLConnection
                conn.connectTimeout = 5000
                conn.readTimeout = 8000
                val text = conn.inputStream.bufferedReader().readText()
                conn.disconnect()
                val j = org.json.JSONObject(text)
                val sb = StringBuilder()
                sb.append("通知: ").append(if (j.optBoolean("enabled")) "ON" else "OFF").append('\n')
                sb.append("WebSocket: ").append(if (j.optBoolean("ws")) "接続中" else "未接続（ポーリング）").append('\n')
                val rec = j.optJSONArray("recent")
                if (rec != null && rec.length() > 0) {
                    sb.append('\n').append("直近の地震:\n")
                    val from = maxOf(0, rec.length() - 5)
                    for (i in from until rec.length()) {
                        val r = rec.optJSONObject(i) ?: continue
                        sb.append("・").append(r.optString("ttl"))
                            .append(' ').append(r.optString("maxi"))
                            .append(' ').append(r.optString("anm"))
                            .append(" ").append(r.optString("at")).append('\n')
                    }
                } else {
                    sb.append("\nまだ検知なし")
                }
                handler.post {
                    if (!isAdded) return@post
                    androidx.appcompat.app.AlertDialog.Builder(requireContext())
                        .setTitle("地震監視")
                        .setMessage(sb.toString())
                        .setPositiveButton("閉じる", null)
                        .show()
                }
            } catch (e: Exception) { }
        }
    }

    /** アプリアイコン取得。失敗時はアプリ→デフォルトアイコンの順でフォールバック */
    private fun appIcon(pm: PackageManager, ri: android.content.pm.ResolveInfo,
                        pkg: String): Drawable? {
        try { ri.loadIcon(pm)?.let { return it } } catch (e: Exception) { }
        try { return pm.getApplicationIcon(pkg) } catch (e: Exception) { }
        return try { pm.defaultActivityIcon } catch (e: Exception) { null }
    }

    private fun loadAppItems(ctx: android.content.Context): List<Item> {
        val pm = ctx.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return try {
            pm.queryIntentActivities(intent, 0)
                .filter { it.activityInfo.packageName != ctx.packageName }
                .sortedBy { it.loadLabel(pm).toString().lowercase() }
                .map { ri ->
                    val pkg = ri.activityInfo.packageName
                    Item(
                        ri.loadLabel(pm).toString(),
                        appIcon(pm, ri, pkg),
                        pkg,
                        null
                    )
                }
        } catch (e: Exception) { emptyList() }
    }

    override fun onResume() {
        super.onResume()
        applyWallpaper()
    }

    private fun showQrDialog() {
        val ctx = requireContext()
        val url = "http://${localIp()}:${Prefs.serverPort(ctx)}/"
        val bmp = try {
            val size = 512
            val matrix = com.google.zxing.qrcode.QRCodeWriter().encode(
                url, com.google.zxing.BarcodeFormat.QR_CODE, size, size,
                mapOf(com.google.zxing.EncodeHintType.MARGIN to 2)
            )
            android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888).also { b ->
                for (x in 0 until size) for (y in 0 until size) {
                    b.setPixel(x, y, if (matrix[x, y]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt())
                }
            }
        } catch (e: Exception) { null }

        val box = android.widget.LinearLayout(ctx).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER_HORIZONTAL
            setPadding(32, 24, 32, 16)
        }
        if (bmp != null) {
            box.addView(android.widget.ImageView(ctx).apply {
                setImageBitmap(bmp)
                layoutParams = android.widget.LinearLayout.LayoutParams(360, 360)
            })
        }
        box.addView(TextView(ctx).apply {
            text = url
            textSize = 14f
            setTextColor(0xFF333333.toInt())
            setPadding(0, 16, 0, 0)
        })
        android.app.AlertDialog.Builder(ctx)
            .setTitle("スマホからアクセス")
            .setView(box)
            .setPositiveButton("閉じる", null)
            .show()
    }

    fun refreshWallpaper() = applyWallpaper()

    private fun applyWallpaper() {
        val ctx = requireContext()
        val imgPath = Prefs.wallImage(ctx)
        if (imgPath.isNotBlank()) {
            val bmp = decodeSampled(imgPath, 1280)
            if (bmp != null) {
                view?.background = android.graphics.drawable.BitmapDrawable(resources, bmp)
                return
            }
        }
        val color = Prefs.wallColor(ctx)
        if (color >= 0) {
            view?.setBackgroundColor(color)
        } else {
            view?.setBackgroundResource(R.drawable.desktop_bg)
        }
    }

    private fun decodeSampled(path: String, maxDim: Int): android.graphics.Bitmap? {
        return try {
            val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(path, opts)
            var sample = 1
            val longest = maxOf(opts.outWidth, opts.outHeight)
            while (longest / (sample * 2) >= maxDim) sample *= 2
            android.graphics.BitmapFactory.decodeFile(path,
                android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
        } catch (e: Exception) { null }
    }

    private fun localIp(): String = try {
        val wm = requireContext().applicationContext
            .getSystemService(android.content.Context.WIFI_SERVICE) as android.net.wifi.WifiManager
        @Suppress("DEPRECATION")
        val ip = wm.dhcpInfo.ipAddress
        String.format("%d.%d.%d.%d",
            ip and 0xff, ip shr 8 and 0xff, ip shr 16 and 0xff, ip shr 24 and 0xff)
    } catch (e: Exception) { "0.0.0.0" }
}
