package com.example.tabletlauncher

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object Prefs {
    private const val NAME = "server_prefs"
    private const val KEY_AUTH = "auth_enabled"
    private const val KEY_USER = "auth_user"
    private const val KEY_PASS = "auth_pass"
    private const val KEY_BATTERY_PROMPTED = "battery_prompted"
    private const val KEY_LAST_TAB = "last_tab"
    private const val KEY_DEVICE_NAME = "device_name"
    private const val KEY_PORT = "server_port"
    private const val KEY_WALL_COLOR = "wall_color"
    private const val KEY_WALL_IMAGE = "wall_image"
    private const val KEY_STORAGE_ROOT = "storage_root"
    private const val KEY_SHARED_FOLDERS = "shared_folders"
    private const val KEY_SHOW_HIDDEN = "show_hidden"
    private const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
    private const val KEY_AUTO_START = "auto_start"
    private const val KEY_SHORTCUTS = "shortcuts"
    private const val KEY_POWER_SAVER = "power_saver"
    private const val KEY_BATT_ALERT = "battery_alert_level"
    private const val KEY_QUAKE_ENABLED = "quake_enabled"
    private const val KEY_QUAKE_EEW_SOUND = "quake_eew_sound"
    private const val KEY_QUAKE_EEW_REGIONS = "quake_eew_regions"
    private const val KEY_QUAKE_EEW_VOICE = "quake_eew_voice"
    private const val KEY_QUAKE_SCALE_VOICE = "quake_scale_voice"
    private const val KEY_QUAKE_SCALE_MIN = "quake_scale_min"
    private const val KEY_BACKUP_ENABLED = "backup_enabled"
    private const val KEY_BACKUP_INTERVAL = "backup_interval_min"
    private const val KEY_BACKUP_SOURCES = "backup_sources"
    private const val KEY_BACKUP_LAST_RUN = "backup_last_run"
    private const val KEY_BACKUP_LAST_MSG = "backup_last_msg"
    private const val KEY_SCHED_REBOOT = "sched_reboot"
    private const val KEY_SCHED_DIM = "sched_dim"
    private const val KEY_USERS = "users_json"
    private const val KEY_SETUP_DONE = "setup_done"
    private const val KEY_REGION = "region"
    private const val KEY_UI_LANG = "ui_lang"
    private const val KEY_COLLECT_ENABLED = "collect_enabled"
    private const val KEY_COLLECT_URL = "collect_url"
    private const val KEY_COLLECT_SEC = "collect_sec"
    private const val KEY_TRASH_DAYS = "trash_auto_days"
    private const val KEY_DEVICES = "devices_json"
    private const val KEY_SCHED_JOBS = "sched_jobs_json"
    private const val KEY_TOTP_SECRET = "totp_secret"
    private const val KEY_TOTP_ENABLED = "totp_enabled"
    private const val KEY_TOTP_PENDING = "totp_pending"
    private const val KEY_QUAKE_ALERT_LVL = "quake_alert_lvl"
    private const val KEY_QUAKE_AUTO_BACKUP = "quake_auto_backup"
    private const val KEY_NOTIF_MUTED = "notif_muted_json"
    private const val KEY_NOTIF_QUIET = "notif_quiet"
    private const val KEY_BACKUP_DAILY = "backup_daily"
    private const val KEY_BACKUP_FREE_PCT = "backup_free_pct"
    private const val KEY_SCHED_SCREEN_OFF = "sched_screen_off"
    private const val KEY_KAKEIBO_BUDGET = "kakeibo_budget"
    private const val KEY_NOTIF_CRIT_PKGS = "notif_crit_pkgs"
    private const val KEY_NOTIF_QUIET_BYPASS = "notif_quiet_bypass"
    private const val KEY_TRANSCRIBE_URL = "transcribe_url"

    private fun sp(c: Context) = c.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun authEnabled(c: Context) = sp(c).getBoolean(KEY_AUTH, true)
    fun authUser(c: Context) = sp(c).getString(KEY_USER, "admin") ?: "admin"
    fun authPass(c: Context) = sp(c).getString(KEY_PASS, "admin") ?: "admin"

    fun setAuth(c: Context, enabled: Boolean, user: String, pass: String) {
        sp(c).edit()
            .putBoolean(KEY_AUTH, enabled)
            .putString(KEY_USER, user)
            .putString(KEY_PASS, pass)
            .apply()
    }

    // ---------- users (multi-user auth) ----------

    private fun hashPass(salt: String, pass: String): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        val d = md.digest("$salt:$pass".toByteArray(Charsets.UTF_8))
        return d.joinToString("") { "%02x".format(it) }
    }

    private fun userArray(c: Context): org.json.JSONArray {
        val s = sp(c).getString(KEY_USERS, "[]") ?: "[]"
        return try { org.json.JSONArray(s) } catch (e: Exception) { org.json.JSONArray() }
    }

    private fun saveUsers(c: Context, a: org.json.JSONArray) {
        sp(c).edit().putString(KEY_USERS, a.toString()).apply()
    }

    fun userList(c: Context): List<org.json.JSONObject> {
        val a = userArray(c)
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }
    }

    fun userCount(c: Context) = userArray(c).length()

    fun setupDone(c: Context) = sp(c).getBoolean(KEY_SETUP_DONE, false)
    fun setSetupDone(c: Context, v: Boolean) {
        sp(c).edit().putBoolean(KEY_SETUP_DONE, v).apply()
    }

    // 全設定を初期化（/sdcard以下の個人ファイルは削除しない）
    fun resetAll(c: Context) {
        val wall = sp(c).getString(KEY_WALL_IMAGE, null)
        sp(c).edit().clear().apply()
        wall?.let { try { File(it).delete() } catch (e: Exception) {} }
    }

    private fun findUserIdx(c: Context, name: String): Int {
        val a = userArray(c)
        for (i in 0 until a.length()) {
            if (a.optJSONObject(i)?.optString("name") == name) return i
        }
        return -1
    }

    // ユーザー専用フォルダ /sdcard/users/<name>（自動作成）
    fun userDir(c: Context, name: String): java.io.File {
        val safe = name.trim()
            .replace(Regex("[^\\w\\-ぁ-んァ-ヶ一-龥]"), "_")
            .ifBlank { "user" }
        val f = java.io.File(
            android.os.Environment.getExternalStorageDirectory(), "users/$safe")
        f.mkdirs()
        return f
    }

    // 認証成功時はユーザーJSONObject、失敗時null
    fun verifyUser(c: Context, name: String, pass: String): org.json.JSONObject? {
        val a = userArray(c)
        for (i in 0 until a.length()) {
            val u = a.optJSONObject(i) ?: continue
            if (u.optString("name") != name) continue
            val salt = u.optString("salt")
            if (hashPass(salt, pass) == u.optString("hash")) return u
            return null
        }
        return null
    }

    fun addUser(c: Context, name: String, pass: String, role: String): Boolean {
        val n = name.trim()
        if (n.isEmpty() || pass.isEmpty() || findUserIdx(c, n) >= 0) return false
        val salt = java.util.UUID.randomUUID().toString().replace("-", "").take(16)
        val u = org.json.JSONObject()
            .put("name", n).put("salt", salt)
            .put("hash", hashPass(salt, pass))
            .put("role", if (role == "admin") "admin" else "user")
        val a = userArray(c)
        a.put(u)
        saveUsers(c, a)
        userDir(c, n)
        return true
    }

    fun removeUser(c: Context, name: String): Boolean {
        val idx = findUserIdx(c, name)
        if (idx < 0) return false
        val a = userArray(c)
        val list = (0 until a.length()).filter { it != idx }
            .mapNotNull { a.optJSONObject(it) }
        saveUsers(c, org.json.JSONArray(list))
        return true
    }

    fun setUserPass(c: Context, name: String, pass: String): Boolean {
        val idx = findUserIdx(c, name)
        if (idx < 0 || pass.isEmpty()) return false
        val a = userArray(c)
        val u = a.optJSONObject(idx) ?: return false
        val salt = java.util.UUID.randomUUID().toString().replace("-", "").take(16)
        u.put("salt", salt).put("hash", hashPass(salt, pass))
        a.put(idx, u)
        saveUsers(c, a)
        return true
    }

    // Googleアカウント連携
    fun linkGoogle(c: Context, name: String, sub: String, email: String) {
        val idx = findUserIdx(c, name.trim())
        if (idx < 0) return
        val a = userArray(c)
        val u = a.optJSONObject(idx) ?: return
        u.put("googleSub", sub).put("googleEmail", email)
        a.put(idx, u)
        saveUsers(c, a)
    }

    fun unlinkGoogle(c: Context, name: String) {
        val idx = findUserIdx(c, name.trim())
        if (idx < 0) return
        val a = userArray(c)
        val u = a.optJSONObject(idx) ?: return
        u.remove("googleSub")
        u.remove("googleEmail")
        a.put(idx, u)
        saveUsers(c, a)
    }

    /** Google sub または email でユーザーを検索 */
    fun findUserByGoogle(c: Context, sub: String, email: String): org.json.JSONObject? {
        val a = userArray(c)
        for (i in 0 until a.length()) {
            val u = a.optJSONObject(i) ?: continue
            if (u.optString("googleSub").isNotEmpty() && u.optString("googleSub") == sub) return u
        }
        if (email.isNotEmpty()) {
            for (i in 0 until a.length()) {
                val u = a.optJSONObject(i) ?: continue
                if (u.optString("googleEmail").equals(email, true)) return u
            }
        }
        return null
    }

    /** Googleアカウントからユーザー作成（パスワードはランダム＝Googleログイン専用） */
    fun addUserGoogle(c: Context, name: String, sub: String, email: String, role: String): Boolean {
        val n = name.trim()
        if (n.isEmpty() || findUserIdx(c, n) >= 0) return false
        val rand = java.util.UUID.randomUUID().toString()
        if (!addUser(c, n, rand, role)) return false
        linkGoogle(c, n, sub, email)
        return true
    }

    // 存在すればパスワード更新、なければ追加（タブレット側設定との同期用）
    fun upsertUser(c: Context, name: String, pass: String, role: String) {
        if (findUserIdx(c, name.trim()) >= 0) {
            setUserPass(c, name, pass)
        } else {
            addUser(c, name, pass, role)
        }
    }

    fun batteryPrompted(c: Context) = sp(c).getBoolean(KEY_BATTERY_PROMPTED, false)
    fun setBatteryPrompted(c: Context) { sp(c).edit().putBoolean(KEY_BATTERY_PROMPTED, true).apply() }

    fun lastTab(c: Context) = sp(c).getInt(KEY_LAST_TAB, 0)
    fun setLastTab(c: Context, tab: Int) { sp(c).edit().putInt(KEY_LAST_TAB, tab).apply() }

    fun deviceName(c: Context) = sp(c).getString(KEY_DEVICE_NAME, "Tablet") ?: "Tablet"
    fun serverPort(c: Context) = sp(c).getInt(KEY_PORT, 8080)
    fun wallColor(c: Context) = sp(c).getInt(KEY_WALL_COLOR, -1)

    fun saveSettings(
        c: Context,
        name: String,
        port: Int,
        authEnabled: Boolean,
        user: String,
        pass: String,
        wallColor: Int
    ) {
        sp(c).edit()
            .putString(KEY_DEVICE_NAME, name.ifBlank { "Tablet" })
            .putInt(KEY_PORT, port.coerceIn(1024, 65535))
            .putBoolean(KEY_AUTH, authEnabled)
            .putString(KEY_USER, user.ifBlank { "admin" })
            .putString(KEY_PASS, pass.ifBlank { "admin" })
            .putInt(KEY_WALL_COLOR, wallColor)
            .apply()
    }

    fun wallImage(c: Context) = sp(c).getString(KEY_WALL_IMAGE, "") ?: ""
    fun setWallImage(c: Context, path: String) {
        sp(c).edit().putString(KEY_WALL_IMAGE, path).apply()
    }

    fun storageRoot(c: Context) = sp(c).getString(KEY_STORAGE_ROOT, "") ?: ""
    fun setStorageRoot(c: Context, path: String) {
        sp(c).edit().putString(KEY_STORAGE_ROOT, path).apply()
    }

    // Web共有フォルダ（複数）。空なら storage_root または /sdcard を使う
    fun sharedFolders(c: Context): List<String> {
        val s = sp(c).getString(KEY_SHARED_FOLDERS, "[]") ?: "[]"
        return try {
            val a = org.json.JSONArray(s)
            (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }
        } catch (e: Exception) { emptyList() }
    }
    fun setSharedFolders(c: Context, folders: List<String>) {
        sp(c).edit()
            .putString(KEY_SHARED_FOLDERS, org.json.JSONArray(folders).toString())
            .apply()
    }

    fun showHidden(c: Context) = sp(c).getBoolean(KEY_SHOW_HIDDEN, true)
    fun setShowHidden(c: Context, v: Boolean) {
        sp(c).edit().putBoolean(KEY_SHOW_HIDDEN, v).apply()
    }

    fun keepScreenOn(c: Context) = sp(c).getBoolean(KEY_KEEP_SCREEN_ON, false)
    fun setKeepScreenOn(c: Context, v: Boolean) {
        sp(c).edit().putBoolean(KEY_KEEP_SCREEN_ON, v).apply()
    }

    fun autoStart(c: Context) = sp(c).getBoolean(KEY_AUTO_START, true)
    fun setAutoStart(c: Context, v: Boolean) {
        sp(c).edit().putBoolean(KEY_AUTO_START, v).apply()
    }

    // 地震速報通知（震度1以上を検知）
    fun quakeEnabled(c: Context) = sp(c).getBoolean(KEY_QUAKE_ENABLED, true)
    fun setQuakeEnabled(c: Context, v: Boolean) {
        sp(c).edit().putBoolean(KEY_QUAKE_ENABLED, v).apply()
    }

    // 緊急地震速報の警報音（発表時にアラーム音を鳴らす）
    fun quakeEewSound(c: Context) = sp(c).getBoolean(KEY_QUAKE_EEW_SOUND, true)
    fun setQuakeEewSound(c: Context, v: Boolean) {
        sp(c).edit().putBoolean(KEY_QUAKE_EEW_SOUND, v).apply()
    }

    // EEW警報音の対象地域（カンマ区切りのキーワード。空=全国）
    fun quakeEewRegions(c: Context) = sp(c).getString(KEY_QUAKE_EEW_REGIONS, "") ?: ""
    fun setQuakeEewRegions(c: Context, v: String) {
        sp(c).edit().putString(KEY_QUAKE_EEW_REGIONS, v.take(500)).apply()
    }

    // EEWの音声読み上げ（対象地域の発表時にTTSで予想最大震度を読み上げ）
    fun quakeEewVoice(c: Context) = sp(c).getBoolean(KEY_QUAKE_EEW_VOICE, true)
    fun setQuakeEewVoice(c: Context, v: Boolean) {
        sp(c).edit().putBoolean(KEY_QUAKE_EEW_VOICE, v).apply()
    }

    // 震度情報(DetailScale)の音声読み上げと最低震度
    fun quakeScaleVoice(c: Context) = sp(c).getBoolean(KEY_QUAKE_SCALE_VOICE, true)
    fun setQuakeScaleVoice(c: Context, v: Boolean) {
        sp(c).edit().putBoolean(KEY_QUAKE_SCALE_VOICE, v).apply()
    }
    fun quakeScaleMin(c: Context) = sp(c).getInt(KEY_QUAKE_SCALE_MIN, 3)
    fun setQuakeScaleMin(c: Context, v: Int) {
        sp(c).edit().putInt(KEY_QUAKE_SCALE_MIN, v.coerceIn(0, 7)).apply()
    }

    // UI言語（通知等のサーバー側文字列用。ja/en/zh/ko/ru）
    fun lang(c: Context) = sp(c).getString(KEY_UI_LANG, "ja") ?: "ja"
    fun setLang(c: Context, v: String) {
        val l = if (v == "en" || v == "zh" || v == "ko" || v == "ru") v else "ja"
        sp(c).edit().putString(KEY_UI_LANG, l).apply()
    }

    // 居住地域（"JP"=日本 / "OTHER"=日本以外。OTHERの場合EEWは無効）
    fun region(c: Context) = sp(c).getString(KEY_REGION, "JP") ?: "JP"
    fun setRegion(c: Context, v: String) {
        sp(c).edit().putString(KEY_REGION, if (v == "OTHER") "OTHER" else "JP").apply()
    }

    // USB自動バックアップ
    fun backupEnabled(c: Context) = sp(c).getBoolean(KEY_BACKUP_ENABLED, false)
    fun setBackupEnabled(c: Context, v: Boolean) {
        sp(c).edit().putBoolean(KEY_BACKUP_ENABLED, v).apply()
    }
    fun backupIntervalMin(c: Context) = sp(c).getInt(KEY_BACKUP_INTERVAL, 360)
    fun setBackupIntervalMin(c: Context, v: Int) {
        sp(c).edit().putInt(KEY_BACKUP_INTERVAL, v.coerceIn(15, 10080)).apply()
    }
    fun backupSources(c: Context): List<String> {
        val s = sp(c).getString(KEY_BACKUP_SOURCES, "") ?: ""
        return s.split(',', '、', '\n', '\t').map { it.trim() }
            .filter { it.startsWith("/") }
    }
    fun setBackupSources(c: Context, v: String) {
        sp(c).edit().putString(KEY_BACKUP_SOURCES, v.take(2000)).apply()
    }
    fun backupLastRun(c: Context) = sp(c).getLong(KEY_BACKUP_LAST_RUN, 0L)
    fun setBackupLastRun(c: Context, v: Long) {
        sp(c).edit().putLong(KEY_BACKUP_LAST_RUN, v).apply()
    }
    fun backupLastMsg(c: Context) = sp(c).getString(KEY_BACKUP_LAST_MSG, "") ?: ""
    fun setBackupLastMsg(c: Context, v: String) {
        sp(c).edit().putString(KEY_BACKUP_LAST_MSG, v.take(500)).apply()
    }

    // スケジュール電源（自動再起動時刻 "HH:MM"、省電力時間帯 "HH:MM-HH:MM"。空=無効）
    fun schedReboot(c: Context) = sp(c).getString(KEY_SCHED_REBOOT, "") ?: ""
    fun setSchedReboot(c: Context, v: String) {
        sp(c).edit().putString(KEY_SCHED_REBOOT, v.trim().take(5)).apply()
    }
    fun schedDim(c: Context) = sp(c).getString(KEY_SCHED_DIM, "") ?: ""
    fun setSchedDim(c: Context, v: String) {
        sp(c).edit().putString(KEY_SCHED_DIM, v.trim().take(11)).apply()
    }

    // 充電アラート閾値（残量%）。0=無効
    fun batteryAlertLevel(c: Context) = sp(c).getInt(KEY_BATT_ALERT, 0)
    fun setBatteryAlertLevel(c: Context, v: Int) {
        sp(c).edit().putInt(KEY_BATT_ALERT, v).apply()
    }

    // データ収集（匿名メトリクス/センサー/イベント → JSONL → 任意URLへアップロード）
    fun collectEnabled(c: Context) = sp(c).getBoolean(KEY_COLLECT_ENABLED, false)
    fun setCollectEnabled(c: Context, v: Boolean) {
        sp(c).edit().putBoolean(KEY_COLLECT_ENABLED, v).apply()
    }
    fun collectUrl(c: Context) = sp(c).getString(KEY_COLLECT_URL, "") ?: ""
    fun setCollectUrl(c: Context, v: String) {
        sp(c).edit().putString(KEY_COLLECT_URL, v.trim().take(500)).apply()
    }
    fun collectSec(c: Context) = sp(c).getInt(KEY_COLLECT_SEC, 60)
    fun setCollectSec(c: Context, v: Int) {
        sp(c).edit().putInt(KEY_COLLECT_SEC, v.coerceIn(15, 3600)).apply()
    }

    // ゴミ箱の自動削除（日数。0=無効）
    fun trashAutoDays(c: Context) = sp(c).getInt(KEY_TRASH_DAYS, 0)
    fun setTrashAutoDays(c: Context, v: Int) {
        sp(c).edit().putInt(KEY_TRASH_DAYS, v.coerceIn(0, 365)).apply()
    }

    // マルチデバイス登録（JSON配列 [{name,url,user,pass}]）
    fun devicesJson(c: Context) = sp(c).getString(KEY_DEVICES, "[]") ?: "[]"
    fun setDevicesJson(c: Context, v: String) {
        sp(c).edit().putString(KEY_DEVICES, v.take(20000)).apply()
    }

    // カスタムスケジュールジョブ（JSON配列 [{id,time,action,enabled,cond?}]）
    fun schedJobsJson(c: Context) = sp(c).getString(KEY_SCHED_JOBS, "[]") ?: "[]"
    fun setSchedJobsJson(c: Context, v: String) {
        sp(c).edit().putString(KEY_SCHED_JOBS, v.take(20000)).apply()
    }

    // TOTP 2段階認証（シークレットはBase32。enabled時はログインにコード必須）
    fun totpSecret(c: Context) = sp(c).getString(KEY_TOTP_SECRET, "") ?: ""
    fun setTotpSecret(c: Context, v: String) {
        sp(c).edit().putString(KEY_TOTP_SECRET, v.take(64)).apply()
    }
    fun totpEnabled(c: Context) = sp(c).getBoolean(KEY_TOTP_ENABLED, false)
    fun setTotpEnabled(c: Context, v: Boolean) {
        sp(c).edit().putBoolean(KEY_TOTP_ENABLED, v).apply()
    }
    // セットアップ済み・未有効化のシークレット（再起動してもQR再表示できるよう永続化）
    fun totpPending(c: Context) = sp(c).getString(KEY_TOTP_PENDING, "") ?: ""
    fun setTotpPending(c: Context, v: String) {
        sp(c).edit().putString(KEY_TOTP_PENDING, v.take(64)).apply()
    }

    // 地震アラート閾値（震度。0=無効）と自動バックアップ
    fun quakeAlertLvl(c: Context) = sp(c).getInt(KEY_QUAKE_ALERT_LVL, 0)
    fun setQuakeAlertLvl(c: Context, v: Int) {
        sp(c).edit().putInt(KEY_QUAKE_ALERT_LVL, v.coerceIn(0, 7)).apply()
    }
    fun quakeAutoBackup(c: Context) = sp(c).getBoolean(KEY_QUAKE_AUTO_BACKUP, false)
    fun setQuakeAutoBackup(c: Context, v: Boolean) {
        sp(c).edit().putBoolean(KEY_QUAKE_AUTO_BACKUP, v).apply()
    }

    // 通知ルール: ミュート対象pkg(JSON配列)と夜間静粛時間帯("HH:mm-HH:mm"、空=無効)
    fun notifMutedJson(c: Context) = sp(c).getString(KEY_NOTIF_MUTED, "[]") ?: "[]"
    fun setNotifMutedJson(c: Context, v: String) {
        sp(c).edit().putString(KEY_NOTIF_MUTED, v.take(8000)).apply()
    }
    fun notifQuiet(c: Context) = sp(c).getString(KEY_NOTIF_QUIET, "") ?: ""
    fun setNotifQuiet(c: Context, v: String) {
        sp(c).edit().putString(KEY_NOTIF_QUIET, v.take(20)).apply()
    }
    /** 静粛時間帯の中か（"HH:mm-HH:mm"。日跨ぎ対応） */
    fun notifQuietActive(c: Context): Boolean {
        val w = notifQuiet(c).trim()
        if (w.isEmpty()) return false
        val p = w.split("-")
        if (p.size != 2) return false
        val now = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US)
            .format(java.util.Date())
        val s = p[0].trim(); val e = p[1].trim()
        if (s.length != 5 || e.length != 5) return false
        return if (s <= e) now >= s && now < e else now >= s || now < e
    }

    // バックアップ自動化: 毎日HH:mm / 空き容量がX%を切ったら実行
    fun backupDaily(c: Context) = sp(c).getString(KEY_BACKUP_DAILY, "") ?: ""
    fun setBackupDaily(c: Context, v: String) {
        sp(c).edit().putString(KEY_BACKUP_DAILY, v.take(10)).apply()
    }
    fun backupFreePct(c: Context) = sp(c).getInt(KEY_BACKUP_FREE_PCT, 0)
    fun setBackupFreePct(c: Context, v: Int) {
        sp(c).edit().putInt(KEY_BACKUP_FREE_PCT, v.coerceIn(0, 50)).apply()
    }

    // 画面自動消灯スケジュール("HH:mm-HH:mm"、空=無効)
    fun schedScreenOff(c: Context) = sp(c).getString(KEY_SCHED_SCREEN_OFF, "") ?: ""
    fun setSchedScreenOff(c: Context, v: String) {
        sp(c).edit().putString(KEY_SCHED_SCREEN_OFF, v.take(20)).apply()
    }

    // 家計簿の月予算（円。0=なし）
    fun kakeiboBudget(c: Context) = sp(c).getInt(KEY_KAKEIBO_BUDGET, 0)
    fun setKakeiboBudget(c: Context, v: Int) {
        sp(c).edit().putInt(KEY_KAKEIBO_BUDGET, v.coerceIn(0, 10_000_000)).apply()
    }

    // 通知ルール拡張: 静粛時間を無視する重要pkg(JSON配列)と、静粛中でも通知する震度(0=なし)
    fun notifCritPkgsJson(c: Context) = sp(c).getString(KEY_NOTIF_CRIT_PKGS, "[]") ?: "[]"
    fun setNotifCritPkgsJson(c: Context, v: String) {
        sp(c).edit().putString(KEY_NOTIF_CRIT_PKGS, v.take(8000)).apply()
    }
    fun notifQuietBypassLvl(c: Context) = sp(c).getInt(KEY_NOTIF_QUIET_BYPASS, 0)
    fun setNotifQuietBypassLvl(c: Context, v: Int) {
        sp(c).edit().putInt(KEY_NOTIF_QUIET_BYPASS, v.coerceIn(0, 7)).apply()
    }
    /** 静粛時間中でも通知してよいか（震度バイパス判定用） */
    fun notifQuietBypass(c: Context, maxi: String): Boolean {
        val lvl = notifQuietBypassLvl(c)
        if (lvl <= 0 || !notifQuietActive(c)) return false
        val s = maxi.trim()
        val d = s.firstOrNull { it.isDigit() }?.digitToIntOrNull() ?: return false
        return d >= lvl
    }
    /** pkgが重要通知対象か */
    fun notifIsCritPkg(c: Context, pkg: String): Boolean {
        return try {
            val a = org.json.JSONArray(notifCritPkgsJson(c))
            (0 until a.length()).any { a.optString(it) == pkg }
        } catch (e: Exception) { false }
    }

    // 音声文字起こしAPI（OpenAI互換 /audio/transcriptions。空=無効）
    fun transcribeUrl(c: Context) = sp(c).getString(KEY_TRANSCRIBE_URL, "") ?: ""
    fun setTranscribeUrl(c: Context, v: String) {
        sp(c).edit().putString(KEY_TRANSCRIBE_URL, v.take(500)).apply()
    }

    // 省電力モード（CPUガバナー powersave/interactive）
    fun powerSaver(c: Context) = sp(c).getBoolean(KEY_POWER_SAVER, false)
    fun setPowerSaver(c: Context, v: Boolean) {
        sp(c).edit().putBoolean(KEY_POWER_SAVER, v).apply()
    }

    // デスクトップショートカット（Pythonスクリプト/シェルコマンド）
    fun shortcuts(c: Context) = sp(c).getString(KEY_SHORTCUTS, "[]") ?: "[]"
    fun setShortcuts(c: Context, json: String) {
        sp(c).edit().putString(KEY_SHORTCUTS, json).apply()
    }

    // 設定のエクスポート/インポート用（全キー）
    fun exportJson(c: Context): String {
        val s = sp(c)
        val j = JSONObject()
        s.all.forEach { (k, v) ->
            when (v) {
                is Boolean -> j.put(k, v)
                is Int -> j.put(k, v)
                is Long -> j.put(k, v)
                is Float -> j.put(k, v.toDouble())
                is String -> j.put(k, v)
                is Set<*> -> j.put(k, JSONArray(v.toList()))
                else -> j.put(k, v.toString())
            }
        }
        j.put("_exported", System.currentTimeMillis())
        j.put("_version", 1)
        return j.toString(2)
    }

    fun importJson(c: Context, json: String): Boolean {
        return try {
            val j = JSONObject(json)
            val e = sp(c).edit()
            j.keys().forEach { k ->
                if (k.startsWith("_")) return@forEach
                when (val v = j.opt(k)) {
                    is Boolean -> e.putBoolean(k, v)
                    is Int -> e.putInt(k, v)
                    is Long -> e.putLong(k, v)
                    is Double -> e.putLong(k, v.toLong())
                    is String -> e.putString(k, v)
                    is JSONArray -> {
                        val set = (0 until v.length()).map { v.optString(it) }.toSet()
                        e.putStringSet(k, set)
                    }
                }
            }
            e.apply()
            true
        } catch (ex: Exception) { false }
    }
}
