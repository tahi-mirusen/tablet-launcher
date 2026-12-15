package com.example.tabletlauncher

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.PowerManager
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import android.widget.ToggleButton
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import java.io.File
import java.io.FileOutputStream
import kotlin.concurrent.thread

class SettingsFragment : Fragment() {

    private var selectedWall = -1
    private lateinit var etName: EditText
    private lateinit var etPort: EditText
    private lateinit var etUser: EditText
    private lateinit var etPass: EditText
    private lateinit var etRoot: EditText
    private lateinit var toggleAuth: ToggleButton
    private lateinit var swHidden: Switch
    private lateinit var swScreenOn: Switch
    private lateinit var swAutoStart: Switch
    private lateinit var tvWallImage: TextView
    private lateinit var tvUrl: TextView
    private lateinit var tvBattery: TextView
    private lateinit var tvLinux: TextView
    private lateinit var tvLinuxProgress: TextView

    private val pickWallpaper = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { copyWallpaper(it) } }

    private val pickImport = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { importSettings(it) } }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        val v = inflater.inflate(R.layout.fragment_settings, container, false)
        bindViews(v)
        fillFields()
        v.findViewById<TextView>(R.id.tv_version).text =
            "Tablet Server v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
        setupRootSpinner(v)
        setupWallpaper(v)
        setupBattery(v)
        setupUrl(v)
        setupDataButtons(v)
        setupLinux(v)

        v.findViewById<Button>(R.id.btn_save).setOnClickListener { save() }
        return v
    }

    private fun bindViews(v: View) {
        etName = v.findViewById(R.id.et_device_name)
        etPort = v.findViewById(R.id.et_port)
        etUser = v.findViewById(R.id.et_user)
        etPass = v.findViewById(R.id.et_pass)
        etRoot = v.findViewById(R.id.et_root)
        toggleAuth = v.findViewById(R.id.toggle_auth)
        swHidden = v.findViewById(R.id.sw_hidden)
        swScreenOn = v.findViewById(R.id.sw_screen_on)
        swAutoStart = v.findViewById(R.id.sw_autostart)
        tvWallImage = v.findViewById(R.id.tv_wall_image)
        tvUrl = v.findViewById(R.id.tv_url)
        tvBattery = v.findViewById(R.id.tv_battery)
        tvLinux = v.findViewById(R.id.tv_linux)
        tvLinuxProgress = v.findViewById(R.id.tv_linux_progress)
    }

    private fun fillFields() {
        val ctx = requireContext()
        etName.setText(Prefs.deviceName(ctx))
        etPort.setText(Prefs.serverPort(ctx).toString())
        toggleAuth.isChecked = Prefs.authEnabled(ctx)
        etUser.setText(Prefs.authUser(ctx))
        etPass.setText(Prefs.authPass(ctx))
        etRoot.setText(Prefs.storageRoot(ctx))
        swHidden.isChecked = Prefs.showHidden(ctx)
        swScreenOn.isChecked = Prefs.keepScreenOn(ctx)
        swAutoStart.isChecked = Prefs.autoStart(ctx)
        selectedWall = Prefs.wallColor(ctx)
        updateWallSwatches()
        tvWallImage.text = "壁紙画像: " +
            (Prefs.wallImage(ctx).ifBlank { "なし" })
    }

    // ---------- root dir spinner ----------

    private var spinnerInit = false

    private fun setupRootSpinner(v: View) {
        val spinner = v.findViewById<Spinner>(R.id.spinner_root)
        val presets = arrayOf(
            "内蔵ストレージ (/sdcard)",
            "Download (/sdcard/Download)",
            "ルート (/)",
            "カスタムパス（下の欄に入力）"
        )
        spinner.adapter = ArrayAdapter(requireContext(),
            android.R.layout.simple_spinner_dropdown_item, presets)
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                if (!spinnerInit) { spinnerInit = true; return }
                when (pos) {
                    0 -> etRoot.setText("")
                    1 -> etRoot.setText("/sdcard/Download")
                    2 -> etRoot.setText("/")
                    3 -> etRoot.requestFocus()
                }
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
    }

    // ---------- wallpaper ----------

    private fun setupWallpaper(v: View) {
        val wallButtons = mapOf(
            R.id.wall_default to -1,
            R.id.wall_blue to 0xFF1565C0.toInt(),
            R.id.wall_green to 0xFF2E7D32.toInt(),
            R.id.wall_purple to 0xFF4A148C.toInt(),
            R.id.wall_black to 0xFF111111.toInt()
        )
        wallButtons.forEach { (id, color) ->
            v.findViewById<View>(id).setOnClickListener {
                selectedWall = color
                // 画像壁紙を選択した場合は色選択で解除
                if (Prefs.wallImage(requireContext()).isNotBlank()) {
                    Prefs.setWallImage(requireContext(), "")
                    tvWallImage.text = "壁紙画像: なし"
                }
                updateWallSwatches()
            }
        }
        v.findViewById<Button>(R.id.btn_wall_pick).setOnClickListener {
            pickWallpaper.launch(arrayOf("image/*"))
        }
        v.findViewById<Button>(R.id.btn_wall_clear).setOnClickListener {
            Prefs.setWallImage(requireContext(), "")
            tvWallImage.text = "壁紙画像: なし"
        }
    }

    private fun updateWallSwatches() {
        val v = view ?: return
        val wallButtons = mapOf(
            R.id.wall_default to -1,
            R.id.wall_blue to 0xFF1565C0.toInt(),
            R.id.wall_green to 0xFF2E7D32.toInt(),
            R.id.wall_purple to 0xFF4A148C.toInt(),
            R.id.wall_black to 0xFF111111.toInt()
        )
        wallButtons.forEach { (id, color) ->
            v.findViewById<View>(id).alpha = if (color == selectedWall) 1.0f else 0.45f
        }
    }

    private fun copyWallpaper(uri: Uri) {
        try {
            val ctx = requireContext()
            val out = File(ctx.filesDir, "wallpaper.jpg")
            ctx.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(out).use { input.copyTo(it) }
            } ?: return
            Prefs.setWallImage(ctx, out.absolutePath)
            tvWallImage.text = "壁紙画像: ${out.name} (${out.length() / 1024}KB)"
        } catch (e: Exception) {
            toast("壁紙の読み込みに失敗しました")
        }
    }

    // ---------- battery ----------

    private fun setupBattery(v: View) {
        refreshBatteryStatus()
        v.findViewById<Button>(R.id.btn_battery).setOnClickListener {
            try {
                startActivity(Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:${requireContext().packageName}")
                ))
            } catch (e: Exception) {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        }
    }

    private fun refreshBatteryStatus() {
        val ctx = requireContext()
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
        val ignored = pm.isIgnoringBatteryOptimizations(ctx.packageName)
        tvBattery.text = "状態: " + if (ignored) "除外済み" else "未除外"
        tvBattery.setTextColor(if (ignored) 0xFF2E7D32.toInt() else 0xFFE57373.toInt())
    }

    // ---------- url ----------

    private fun setupUrl(v: View) {
        val ctx = requireContext()
        val port = Prefs.serverPort(ctx)
        val ip = try {
            val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE)
                as android.net.wifi.WifiManager
            @Suppress("DEPRECATION")
            val i = wm.dhcpInfo.ipAddress
            String.format("%d.%d.%d.%d", i and 0xff, i shr 8 and 0xff,
                i shr 16 and 0xff, i shr 24 and 0xff)
        } catch (e: Exception) { "0.0.0.0" }
        tvUrl.text = "http://$ip:$port/"
        v.findViewById<Button>(R.id.btn_copy_url).setOnClickListener {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("url", tvUrl.text))
            toast("URLをコピーしました")
        }
    }

    // ---------- export / import ----------

    private fun setupDataButtons(v: View) {
        v.findViewById<Button>(R.id.btn_export).setOnClickListener {
            try {
                val dir = File(Environment.getExternalStorageDirectory(), "Download")
                dir.mkdirs()
                val f = File(dir, "tablet_settings.json")
                f.writeText(Prefs.exportJson(requireContext()))
                toast("エクスポート: ${f.absolutePath}")
            } catch (e: Exception) {
                toast("エクスポート失敗: ${e.message}")
            }
        }
        v.findViewById<Button>(R.id.btn_import).setOnClickListener {
            pickImport.launch(arrayOf("application/json", "text/*", "*/*"))
        }
    }

    private fun importSettings(uri: Uri) {
        try {
            val text = requireContext().contentResolver.openInputStream(uri)
                ?.bufferedReader()?.readText() ?: return
            if (Prefs.importJson(requireContext(), text)) {
                toast("インポートしました")
                fillFields()
                setupUrl(view!!)
                (activity as? MainActivity)?.onSettingsApplied()
            } else {
                toast("インポート失敗: JSON形式が不正です")
            }
        } catch (e: Exception) {
            toast("インポート失敗: ${e.message}")
        }
    }

    // ---------- linux ----------

    private fun setupLinux(v: View) {
        refreshLinuxStatus()
        v.findViewById<Button>(R.id.btn_linux_install).setOnClickListener {
            if (LinuxManager.isInstalled(requireContext())) {
                toast("すでにインストール済みです")
                return@setOnClickListener
            }
            tvLinuxProgress.text = "インストール中..."
            thread {
                val ok = try {
                    LinuxManager.install(requireContext()) { msg ->
                        activity?.runOnUiThread { tvLinuxProgress.text = msg }
                    }
                } catch (e: Exception) {
                    activity?.runOnUiThread {
                        tvLinuxProgress.text = "失敗: ${e.message}"
                    }
                    false
                }
                activity?.runOnUiThread {
                    if (ok) {
                        tvLinuxProgress.text = "インストール完了"
                        refreshLinuxStatus()
                        toast("Alpine Linux をインストールしました")
                    } else if (tvLinuxProgress.text.toString() == "インストール中...") {
                        // install() 内でエラーメッセージを表示済み
                    }
                }
            }
        }
        v.findViewById<Button>(R.id.btn_linux_remove).setOnClickListener {
            AlertDialog.Builder(requireContext())
                .setTitle("Linux環境を削除")
                .setMessage("Alpine Linux をアンインストールしますか？")
                .setPositiveButton("削除") { _, _ ->
                    LinuxManager.uninstall(requireContext())
                    refreshLinuxStatus()
                    toast("削除しました")
                }
                .setNegativeButton("キャンセル", null)
                .show()
        }
    }

    private fun refreshLinuxStatus() {
        val ctx = requireContext()
        tvLinux.text = "状態: " + if (LinuxManager.isInstalled(ctx)) {
            LinuxManager.version(ctx)
        } else {
            "未インストール（${LinuxManager.archName()}）"
        }
    }

    // ---------- save ----------

    private fun save() {
        val ctx = requireContext()
        val port = etPort.text.toString().toIntOrNull() ?: Prefs.serverPort(ctx)
        Prefs.saveSettings(
            ctx,
            etName.text.toString(),
            port,
            toggleAuth.isChecked,
            etUser.text.toString(),
            etPass.text.toString(),
            selectedWall
        )
        Prefs.setStorageRoot(ctx, etRoot.text.toString().trim())
        Prefs.setShowHidden(ctx, swHidden.isChecked)
        Prefs.setKeepScreenOn(ctx, swScreenOn.isChecked)
        Prefs.setAutoStart(ctx, swAutoStart.isChecked)
        // Web認証ユーザーへ同期（初回はadminとして登録）
        val uname = etUser.text.toString().trim()
        val upass = etPass.text.toString()
        if (uname.isNotEmpty() && upass.isNotEmpty()) {
            if (Prefs.userCount(ctx) == 0) {
                Prefs.addUser(ctx, uname, upass, "admin")
                Prefs.setSetupDone(ctx, true)
            } else {
                Prefs.upsertUser(ctx, uname, upass, "admin")
            }
        }
        toast("設定を保存しました")
        (activity as? MainActivity)?.onSettingsApplied()
        setupUrl(view!!)
        refreshBatteryStatus()
    }

    private fun toast(msg: String) {
        Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()
    }
}
