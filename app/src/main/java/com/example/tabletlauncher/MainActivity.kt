package com.example.tabletlauncher

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.StatFs
import android.provider.Settings
import android.text.InputType
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import android.widget.ToggleButton
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    companion object {
        @Volatile var instance: MainActivity? = null
        // ウィンドウキー -> Web UI側のウィンドウID
        val webWindowMap = mapOf(
            1 to "winFiles", 2 to "winBrowser", 3 to "winTerm", 4 to "winSettings"
        )
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var container: FrameLayout   // window_layer
    private lateinit var desktopContainer: FrameLayout
    private lateinit var tvStatus: TextView
    private lateinit var tvMonitor: TextView
    private lateinit var tvClock: TextView
    private lateinit var btnServer: Button

    // window tab keys: 1=ファイル, 2=Web, 3=端末
    private val windows = mutableMapOf<Int, Pair<View, Fragment>>()

    private fun isCompact() =
        resources.configuration.smallestScreenWidthDp < 600

    private fun applyCompactUi() {
        val compact = isCompact()
        tvMonitor.visibility = if (compact) View.GONE else View.VISIBLE
        val taskButtons = findViewById<LinearLayout>(R.id.task_buttons)
        for (i in 0 until taskButtons.childCount) {
            val b = taskButtons.getChildAt(i) as? Button ?: continue
            b.textSize = if (compact) 10f else 12f
            b.setPadding(
                if (compact) 24 else 48,
                b.paddingTop, if (compact) 24 else 48, b.paddingBottom
            )
        }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        applyCompactUi()
    }

    private val monitorTick = object : Runnable {
        override fun run() {
            updateStatus()
            updateMonitor()
            updateClock()
            handler.postDelayed(this, 5000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        instance = this
        setContentView(R.layout.activity_main)

        container = findViewById(R.id.window_layer)
        desktopContainer = findViewById(R.id.fragment_container)
        tvStatus = findViewById(R.id.tv_status)
        tvMonitor = findViewById(R.id.tv_monitor)
        tvClock = findViewById(R.id.tv_clock)
        btnServer = findViewById(R.id.btn_server)

        if (Prefs.setupDone(this)) {
            initDesktop()
        } else {
            // セットアップにはHTTPサーバーが必須なので先に起動
            startServerService()
            showSetupBlock()
        }

        handler.post(monitorTick)
        applyCompactUi()
    }

    private var desktopReady = false
    private var setupOverlay: View? = null
    private var pendingDesktopInit = false
    private var resumed = false

    /** 初期設定完了後の通常UI初期化（1回だけ実行） */
    private fun initDesktop() {
        if (desktopReady) return
        desktopReady = true

        FileOps.applyRoot(this)
        requestPermissions()
        maybePromptBatteryOptimization()
        applyKeepScreenOn()
        if (Prefs.autoStart(this)) startServerService()

        // デスクトップ（壁紙＋アイコン）を土台として常時表示
        if (supportFragmentManager.findFragmentById(R.id.fragment_container) == null) {
            supportFragmentManager.beginTransaction()
                .add(R.id.fragment_container, DesktopFragment())
                .commitAllowingStateLoss()
        }
        // map button id -> window key
        val buttonToWindow = mapOf(
            R.id.btn_explorer to 1, R.id.btn_web to 2, R.id.btn_terminal to 3,
            R.id.btn_settings to 4
        )
        buttonToWindow.forEach { (btnId, win) ->
            findViewById<Button>(btnId).setOnClickListener { toggleWindow(win) }
        }

        findViewById<Button>(R.id.btn_apps).setOnClickListener { showAppsDrawer() }
        findViewById<Button>(R.id.btn_desktop).setOnClickListener { closeAllWindows() }
        btnServer.setOnClickListener { restartServer() }
        findViewById<Button>(R.id.btn_auth).setOnClickListener { showAuthDialog() }
    }

    /** 初期設定が完了するまで全面ブロック画面を表示 */
    private fun showSetupBlock() {
        val ctx = this
        val url = "http://${localIp()}:${Prefs.serverPort(this)}/setup?via=site"

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER
            setBackgroundColor(0xFF0A1128.toInt())
            setPadding(48, 48, 48, 48)
        }
        // ロゴ
        val logo = TextView(ctx).apply {
            text = "S"
            textSize = 44f
            setTextColor(Color.WHITE)
            gravity = android.view.Gravity.CENTER
            val sz = (110 * resources.displayMetrics.density).roundToInt()
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = 22f * resources.displayMetrics.density
                setColors(intArrayOf(0xFF42A5F5.toInt(), 0xFF1565C0.toInt()))
                orientation = android.graphics.drawable.GradientDrawable.Orientation.TL_BR
            }
            layoutParams = LinearLayout.LayoutParams(sz, sz).apply {
                gravity = android.view.Gravity.CENTER_HORIZONTAL
            }
        }
        val title = TextView(ctx).apply {
            text = I18n.t(ctx, "初期セットアップが必要です")
            textSize = 22f
            setTextColor(Color.WHITE)
            gravity = android.view.Gravity.CENTER
            setPadding(0, 28, 0, 12)
        }
        val msg = TextView(ctx).apply {
            text = I18n.t(ctx, "このSevTabOSデバイスはまだセットアップされていません。") + "\n" +
                I18n.t(ctx, "セットアップは公式サイトの手順に従って行います。")
            textSize = 14f
            setTextColor(0xFFB0BEC5.toInt())
            gravity = android.view.Gravity.CENTER
            setLineSpacing(0f, 1.5f)
        }
        val urlView = TextView(ctx).apply {
            text = url
            textSize = 13f
            setTextColor(0xFF64B5F6.toInt())
            gravity = android.view.Gravity.CENTER
            setPadding(0, 20, 0, 20)
        }
        val btn = Button(ctx).apply {
            text = I18n.t(ctx, "セットアップを開始")
            textSize = 15f
            setTextColor(Color.WHITE)
            isAllCaps = false
            val pad = (14 * resources.displayMetrics.density).roundToInt()
            setPadding(pad, pad, pad, pad)
            setOnClickListener {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                } catch (e: Exception) { }
            }
        }
        root.addView(logo); root.addView(title); root.addView(msg)
        root.addView(urlView); root.addView(btn)

        setupOverlay = root
        addContentView(root, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT))

        // サーバー経由でセットアップが完了したら自動で解除
        val watcher = object : Runnable {
            override fun run() {
                if (Prefs.setupDone(ctx)) {
                    setupOverlay?.let { v ->
                        (v.parent as? android.view.ViewGroup)?.removeView(v)
                    }
                    setupOverlay = null
                    if (resumed) initDesktop() else pendingDesktopInit = true
                } else {
                    handler.postDelayed(this, 2000)
                }
            }
        }
        handler.postDelayed(watcher, 2000)
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        updateStatus()
        if (pendingDesktopInit) {
            pendingDesktopInit = false
            initDesktop()
        }
        handler.post(monitorTick)
    }

    override fun onPause() {
        super.onPause()
        resumed = false
        handler.removeCallbacks(monitorTick)
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    /** サーバースレッドから呼ぶ。現在開いているウィンドウキー一覧を返す */
    fun snapshotOpenWindows(): List<Int> {
        if (!::container.isInitialized) return emptyList()
        val latch = java.util.concurrent.CountDownLatch(1)
        var result = emptyList<Int>()
        runOnUiThread {
            result = windows.keys.toList()
            latch.countDown()
        }
        latch.await(1, java.util.concurrent.TimeUnit.SECONDS)
        return result
    }

    // ---------- permissions ----------

    private fun requestPermissions() {
        val perms = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.READ_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
                perms.add(android.Manifest.permission.READ_EXTERNAL_STORAGE)
            }
            if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
                perms.add(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
                perms.add(android.Manifest.permission.POST_NOTIFICATIONS)
            }
            // 地図の現在地表示用（最終既知位置のみ使用）
            if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
                perms.add(android.Manifest.permission.ACCESS_FINE_LOCATION)
            }
            if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_COARSE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
                perms.add(android.Manifest.permission.ACCESS_COARSE_LOCATION)
            }
            if (perms.isNotEmpty()) {
                ActivityCompat.requestPermissions(this, perms.toTypedArray(), 100)
            }
        }
        // Android 11+ (API 30): request "All files access" once for full file manager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager()) {
                try {
                    startActivity(Intent(
                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:$packageName")
                    ))
                } catch (e: Exception) {
                    startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                }
            }
        }
    }

    private fun maybePromptBatteryOptimization() {
        if (Prefs.batteryPrompted(this)) return
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (pm.isIgnoringBatteryOptimizations(packageName)) {
            Prefs.setBatteryPrompted(this)
            return
        }
        try {
            startActivity(Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:$packageName")
            ))
            Prefs.setBatteryPrompted(this)
        } catch (e: Exception) {
            Prefs.setBatteryPrompted(this)
        }
    }

    // ---------- server ----------

    private fun startServerService(force: Boolean = false) {
        if (!force && !Prefs.autoStart(this)) return
        val i = Intent(this, ServerService::class.java).setAction(ServerService.ACTION_START)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(i)
        } else {
            startService(i)
        }
    }

    private fun restartServer() {
        val i = Intent(this, ServerService::class.java)
        if (ServerService.running) {
            i.action = ServerService.ACTION_STOP
            startService(i)
            handler.postDelayed({ startServerService(force = true) }, 800)
        } else {
            startServerService(force = true)
        }
        handler.postDelayed({ updateStatus() }, 1500)
    }

    private fun applyKeepScreenOn() {
        if (Prefs.keepScreenOn(this)) {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun localIp(): String = try {
        val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as android.net.wifi.WifiManager
        @Suppress("DEPRECATION")
        val ip = wm.dhcpInfo.ipAddress
        String.format("%d.%d.%d.%d",
            ip and 0xff, ip shr 8 and 0xff, ip shr 16 and 0xff, ip shr 24 and 0xff)
    } catch (e: Exception) { "0.0.0.0" }

    private fun updateStatus() {
        val state = if (ServerService.running) "稼働中" else "停止"
        val port = Prefs.serverPort(this)
        tvStatus.text = "port $port  http://${localIp()}:$port  [$state]"
        tvStatus.setTextColor(if (ServerService.running) 0xFF2E7D32.toInt() else 0xFFC62828.toInt())
    }

    // ---------- monitor ----------

    private fun updateMonitor() {
        try {
            val am = getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            val mi = android.app.ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            val freeMb = mi.availMem / (1024 * 1024)
            val totalMb = mi.totalMem / (1024 * 1024)

            val stat = StatFs(Environment.getDataDirectory().path)
            val freeGb = stat.availableBytes / (1024.0 * 1024 * 1024)
            val totalGb = stat.totalBytes / (1024.0 * 1024 * 1024)

            val bi = registerReceiver(null, IntentFilterCompat.battery())
            val level = bi?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = bi?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val temp = bi?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
            val batPct = if (scale > 0) level * 100 / scale else -1

            tvMonitor.text = String.format(
                Locale.US,
                "RAM %d/%dMB  ストレージ %.1f/%.0fGB  バッテリー %d%% %.1f°C",
                freeMb, totalMb, freeGb, totalGb, batPct, temp / 10.0
            )
        } catch (e: Exception) {
            tvMonitor.text = "モニター unavailable"
        }
    }

    private fun updateClock() {
        tvClock.text = SimpleDateFormat("HH:mm", Locale.JAPAN).format(Date())
    }

    // ---------- floating windows ----------

    private val windowTitles = mapOf(
        1 to "ファイル エクスプローラー",
        2 to "Webブラウザ",
        3 to "ターミナル",
        4 to "設定"
    )

    fun openTab(tab: Int, args: android.os.Bundle? = null) {
        val entry = windows[tab]
        if (entry != null) {
            if (args != null) {
                (entry.second as? TerminalFragment)?.applyLinuxArg(args)
            }
            container.bringChildToFront(entry.first)
        } else {
            openWindow(tab, args)
        }
    }

    fun toggleWindow(tab: Int) {
        if (windows.containsKey(tab)) closeWindow(tab) else openWindow(tab)
    }

    private fun fragmentFor(tab: Int, args: android.os.Bundle?): Fragment {
        val f = when (tab) {
            1 -> ExplorerFragment()
            2 -> WebFragment()
            3 -> TerminalFragment()
            else -> SettingsFragment()
        }
        f.arguments = args
        return f
    }

    private fun openWindow(tab: Int, args: android.os.Bundle? = null) {
        if (windows.containsKey(tab)) {
            windows[tab]?.first?.let { container.bringChildToFront(it) }
            updateWindowButtons()
            return
        }
        val view = LayoutInflater.from(this).inflate(R.layout.window_frame, container, false)
        val titleBar = view.findViewById<View>(R.id.title_bar)
        val tvTitle = view.findViewById<TextView>(R.id.tv_title)
        val content = view.findViewById<FrameLayout>(R.id.window_content)
        content.id = View.generateViewId()
        tvTitle.text = windowTitles[tab] ?: "Window"

        // ウィンドウサイズ: タブレットは約72% x 78%、設定は大きめ、スマホ(小画面)はほぼ全画面
        val compact = isCompact()
        val isSettings = tab == 4
        container.post {
            val wRatio = when {
                compact -> 0.94f
                isSettings -> 0.62f
                else -> 0.72f
            }
            val hRatio = when {
                compact -> 0.90f
                isSettings -> 0.94f
                else -> 0.78f
            }
            val w = (container.width * wRatio).roundToInt()
            val h = (container.height * hRatio).roundToInt()
            val cascade = if (compact) 8 else (windows.size % 4) * 36
            val params = FrameLayout.LayoutParams(w, h).apply {
                leftMargin = cascade
                topMargin = cascade
            }
            view.layoutParams = params
        }
        view.elevation = 12f
        view.setBackgroundColor(Color.WHITE)

        container.addView(view)
        val frag = fragmentFor(tab, args)
        supportFragmentManager.beginTransaction()
            .add(content.id, frag, "window_$tab")
            .commitNow()
        windows[tab] = view to frag

        // ドラッグ移動
        var downRawX = 0f; var downRawY = 0f
        var startLeft = 0; var startTop = 0
        titleBar.setOnTouchListener { _, ev ->
            val lp = view.layoutParams as FrameLayout.LayoutParams
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = ev.rawX; downRawY = ev.rawY
                    startLeft = lp.leftMargin; startTop = lp.topMargin
                    container.bringChildToFront(view)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    lp.leftMargin = startLeft + (ev.rawX - downRawX).roundToInt()
                    lp.topMargin = startTop + (ev.rawY - downRawY).roundToInt()
                    view.layoutParams = lp
                    true
                }
                else -> false
            }
        }

        // 閉じるボタン
        view.findViewById<TextView>(R.id.btn_close).apply {
            isClickable = true
            setOnClickListener { closeWindow(tab) }
        }

        // どこをクリックしても最前面へ
        view.setOnClickListener { container.bringChildToFront(view) }

        updateWindowButtons()
    }

    private fun closeWindow(tab: Int) {
        val entry = windows.remove(tab) ?: return
        supportFragmentManager.beginTransaction().remove(entry.second).commitNow()
        container.removeView(entry.first)
        updateWindowButtons()
    }

    private fun closeAllWindows() {
        windows.keys.toList().forEach { closeWindow(it) }
    }

    private fun updateWindowButtons() {
        val openWindows = windows.keys
        // window key -> button res
        val map = mapOf(
            1 to R.id.btn_explorer, 2 to R.id.btn_web, 3 to R.id.btn_terminal,
            4 to R.id.btn_settings
        )
        map.forEach { (win, btnId) ->
            findViewById<Button>(btnId).alpha = if (openWindows.contains(win)) 1.0f else 0.55f
        }
    }

    // ---------- apps drawer ----------

    private fun showAppsDrawer() {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(intent, 0)
            .sortedBy { it.loadLabel(pm).toString().lowercase() }

        val names = apps.map { it.loadLabel(pm).toString() }.toTypedArray()
        val list = ListView(this)
        list.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, names)

        val dialog = AlertDialog.Builder(this)
            .setTitle("アプリ一覧")
            .setView(list)
            .setNegativeButton("閉じる", null)
            .show()

        list.setOnItemClickListener { _, _, pos, _ ->
            try {
                startActivity(pm.getLaunchIntentForPackage(apps[pos].activityInfo.packageName)
                    ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) { }
            dialog.dismiss()
        }
    }

    // ---------- auth dialog ----------

    private fun showAuthDialog() {
        val ctx = this
        val layout = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 8)
        }
        val toggle = ToggleButton(ctx).apply {
            textOff = "認証: OFF"
            textOn = "認証: ON"
            isChecked = Prefs.authEnabled(ctx)
        }
        val etUser = EditText(ctx).apply {
            hint = "ユーザー名"
            setText(Prefs.authUser(ctx))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        }
        val etPass = EditText(ctx).apply {
            hint = "パスワード"
            setText(Prefs.authPass(ctx))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        layout.addView(toggle)
        layout.addView(etUser)
        layout.addView(etPass)

        AlertDialog.Builder(ctx)
            .setTitle("サーバー認証")
            .setView(layout)
            .setPositiveButton("保存") { _, _ ->
                Prefs.setAuth(ctx, toggle.isChecked,
                    etUser.text.toString().ifBlank { "admin" },
                    etPass.text.toString().ifBlank { "admin" })
                val uname = etUser.text.toString().trim()
                val upass = etPass.text.toString()
                if (toggle.isChecked && uname.isNotEmpty() && upass.isNotEmpty()) {
                    if (Prefs.userCount(ctx) == 0) {
                        Prefs.addUser(ctx, uname, upass, "admin")
                        Prefs.setSetupDone(ctx, true)
                    } else {
                        Prefs.upsertUser(ctx, uname, upass, "admin")
                    }
                }
                Toast.makeText(ctx, "保存しました", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("キャンセル", null)
            .show()
    }

    fun onSettingsApplied() {
        FileOps.applyRoot(this)
        applyKeepScreenOn()
        supportFragmentManager.fragments.forEach {
            (it as? DesktopFragment)?.refreshWallpaper()
        }
        // ポートが変わった場合のみサーバーを再起動
        if (ServerService.activePort != Prefs.serverPort(this)) {
            restartServer()
        } else if (!ServerService.running && Prefs.autoStart(this)) {
            startServerService(force = true)
        }
        updateStatus()
    }

    private object IntentFilterCompat {
        fun battery() = android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED)
    }
}
