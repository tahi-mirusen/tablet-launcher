package com.example.tabletlauncher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.os.Build
import android.util.Base64
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoHTTPD.IHTTPSession
import fi.iki.elonen.NanoHTTPD.Method
import fi.iki.elonen.NanoHTTPD.Response
import fi.iki.elonen.NanoHTTPD.Response.Status
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class TabletHttpServer(private val ctx: Context, private val port: Int) : NanoHTTPD(port) {

    private val utf8 = StandardCharsets.UTF_8

    init {
        if (Prefs.powerSaver(ctx)) {
            Thread { applyPowerSaver(true) }.apply { isDaemon = true }.start()
        }
    }

    // ---------- auth ----------

    private fun isLoopback(ip: String) =
        ip == "127.0.0.1" || ip == "::1" || ip == "localhost" || ip.startsWith("127.")

    private fun authorized(session: IHTTPSession): Boolean {
        if (!Prefs.authEnabled(ctx)) return true
        if (isLoopback(session.remoteIpAddress ?: "")) return true
        // Basic認証フォールバック（API/スクリプト用。登録ユーザーで検証）
        val header = session.headers["authorization"]
        if (header != null && header.startsWith("Basic ", ignoreCase = true)) {
            try {
                val decoded = String(Base64.decode(header.substring(6), Base64.DEFAULT), utf8)
                val idx = decoded.indexOf(':')
                if (idx >= 0 && Prefs.verifyUser(ctx,
                        decoded.substring(0, idx), decoded.substring(idx + 1)) != null) {
                    return true
                }
            } catch (e: Exception) { }
        }
        return sessionUser(session) != null
    }

    private fun unauthorized(): Response {
        val r = newFixedLengthResponse(Status.UNAUTHORIZED, "application/json; charset=utf-8",
            JSONObject().put("error", "auth required").toString())
        r.addHeader("WWW-Authenticate", "Basic realm=\"Tablet Server\"")
        return r
    }

    // ---------- session (cookie auth) ----------

    private data class Sess(val name: String, val role: String, val exp: Long)
    private val sessions = java.util.concurrent.ConcurrentHashMap<String, Sess>()

    private fun cookieToken(session: IHTTPSession): String? {
        val c = session.headers["cookie"] ?: return null
        c.split(';').map { it.trim() }.forEach {
            if (it.startsWith("tl_session=")) return it.substringAfter('=')
        }
        return null
    }

    private fun sessionUser(session: IHTTPSession): Sess? {
        val t = cookieToken(session) ?: return null
        val s = sessions[t] ?: return null
        if (s.exp < System.currentTimeMillis()) {
            sessions.remove(t)
            return null
        }
        return s
    }

    private fun isAdmin(session: IHTTPSession): Boolean {
        if (!Prefs.authEnabled(ctx)) return true
        if (isLoopback(session.remoteIpAddress ?: "")) return true
        return sessionUser(session)?.role == "admin"
    }

    private fun newSessionCookie(name: String, role: String): String {
        Prefs.userDir(ctx, name) // ユーザーフォルダを自動作成
        val token = java.util.UUID.randomUUID().toString().replace("-", "") +
            java.util.UUID.randomUUID().toString().replace("-", "").take(8)
        sessions[token] = Sess(name, role, System.currentTimeMillis() + 7L * 24 * 3600 * 1000)
        return "tl_session=$token; Path=/; HttpOnly; Max-Age=604800; SameSite=Lax"
    }

    private fun clearSessionCookie(session: IHTTPSession): String {
        val t = cookieToken(session)
        if (t != null) sessions.remove(t)
        return "tl_session=; Path=/; HttpOnly; Max-Age=0"
    }

    private fun loginRedirect(): Response {
        return newFixedLengthResponse(Status.OK, "text/html; charset=utf-8",
            "<!DOCTYPE html><meta http-equiv='refresh' content='0;url=/login'>")
    }

    // 初期セットアップは公式サイト経由のみ許可（Refererまたは ?via=site で判定）
    private fun serveSetup(session: IHTTPSession): Response {
        val ref = session.headers["referer"] ?: ""
        val viaSite = session.parameters["via"]?.contains("site") == true
        return if (ref.contains("tahi-mirusen.github.io") || viaSite) {
            serveStatic("login.html", session)
        } else {
            newFixedLengthResponse(Status.OK, "text/html; charset=utf-8",
                "<!DOCTYPE html><meta http-equiv='refresh' content='0;url=/login'>")
        }
    }

    // ---------- entry ----------

    override fun serve(session: IHTTPSession): Response {
        // CORS（登録デバイス間でブラウザから直接APIを叩けるように。認証は別途必要）
        if (session.method == Method.OPTIONS) {
            val r = newFixedLengthResponse(Status.OK, "text/plain", "")
            r.addHeader("Access-Control-Allow-Origin", "*")
            r.addHeader("Access-Control-Allow-Methods", "GET,POST,PUT,DELETE,OPTIONS")
            r.addHeader("Access-Control-Allow-Headers", "Content-Type,Authorization")
            r.addHeader("Access-Control-Max-Age", "86400")
            return r
        }
        return try {
            val raw = session.uri.removePrefix("/").substringBefore("?")
            // QR送信・ログイン関連はトークン/Cookie認証（事前認証不要）
            val exempt = raw == "send" || raw == "share" || raw == "api/inbox" || raw == "login" ||
                raw == "login.html" || raw == "i18n.js" || raw == "setup" ||
                raw == "api/auth" || raw == "api/login" || raw == "api/setup" ||
                raw == "api/logout" || raw == "api/lang" || raw == "sw.js" ||
                raw == "manifest.webmanifest" ||
                raw == "icon-192.png" || raw == "icon-512.png" ||
                raw.startsWith("api/auth/google")
            if (!authorized(session) && !exempt) {
                val r = if (raw.startsWith("api/")) unauthorized() else loginRedirect()
                r.addHeader("Access-Control-Allow-Origin", "*")
                return r
            }
            route(session).also {
                it.addHeader("Access-Control-Allow-Origin", "*")
            }
        } catch (e: SecurityException) {
            jsonError(Status.FORBIDDEN, "forbidden path")
        } catch (e: Exception) {
            android.util.Log.e("TabletHttp", "serve error", e)
            jsonError(Status.INTERNAL_ERROR, e.message ?: "error")
        }
    }

    private fun route(session: IHTTPSession): Response {
        val path = session.uri.removePrefix("/").substringBefore("?").ifEmpty { "index.html" }
        return when {
            path == "index.html" || path.isEmpty() -> serveIndex()
            path == "api/files" && session.method == Method.GET -> apiList(session)
            path == "api/search" && session.method == Method.GET -> apiSearch(session)
            path == "api/file" && session.method == Method.GET -> apiDownload(session)
            path == "api/thumb" && session.method == Method.GET -> apiThumb(session)
            path == "api/file" && session.method == Method.POST -> apiSave(session)
            path == "api/mkdir" && session.method == Method.POST -> apiMkdir(session)
            path == "api/folders" -> apiFolders(session)
            path == "api/zipmulti" && session.method == Method.POST -> apiZipMulti(session)
            path == "api/backup" -> apiBackup(session)
            path == "api/backup/gens" -> apiBackupGens(session)
            path == "api/stats" -> apiStats()
            path == "api/sysgraph" && session.method == Method.GET -> apiSysGraph(session)
            path == "api/schedule" -> apiSchedule(session)
            path == "api/filehash" && session.method == Method.GET -> apiFileHash(session)
            path == "api/clipimg" && session.method == Method.GET -> apiClipImg(session)
            path == "api/seismo" && session.method == Method.GET -> apiSeismo()
            path == "api/image/convert" && session.method == Method.POST -> apiImageConvert(session)
            path == "api/devices" -> apiDevices(session)
            path == "api/todo" -> apiTodo(session)
            path == "api/wallpaper" -> apiWallpaper(session)
            path == "api/delete" && session.method == Method.POST -> apiDelete(session)
            path == "api/rename" && session.method == Method.POST -> apiRename(session)
            path == "api/clipboard" && session.method == Method.GET -> apiClipboardGet()
            path == "api/clipboard" && session.method == Method.POST -> apiClipboardSet(session)
            path == "api/clipboard/clear" && session.method == Method.POST -> apiClipClear()
            path == "api/upload" && session.method == Method.POST -> apiUpload(session)
            path == "api/system" && session.method == Method.GET -> apiSystem()
            path == "api/zip" && session.method == Method.GET -> apiZip(session)
            path == "api/unzip" && session.method == Method.POST -> apiUnzip(session)
            path == "api/linux" && session.method == Method.GET -> apiLinuxStatus()
            path == "api/linux/install" && session.method == Method.POST -> apiLinuxInstall(session)
            path == "api/linux/uninstall" && session.method == Method.POST -> apiLinuxUninstall(session)
            path == "api/trash" && session.method == Method.GET -> apiTrashList(session)
            path == "api/trash/restore" && session.method == Method.POST -> apiTrashRestore(session)
            path == "api/trash/empty" && session.method == Method.POST -> apiTrashEmpty(session)
            path == "api/move" && session.method == Method.POST -> apiMove(session)
            path == "api/renameMulti" && session.method == Method.POST -> apiRenameMulti(session)
            path == "api/notif/report" && session.method == Method.GET -> apiNotifReport(session)
            path == "api/image/edit" && session.method == Method.POST -> apiImageEdit(session)
            path == "api/qrcode.png" && session.method == Method.GET -> apiQr(session)
            path == "api/xferlog" -> apiXferLog(session)
            path == "api/settings/history" -> apiSettingsHistory()
            path == "api/settings/restore" && session.method == Method.POST -> apiSettingsRestore(session)
            path == "api/notif/read" && session.method == Method.POST -> apiNotifRead(session)
            path == "api/events" && session.method == Method.GET -> apiEvents(session)
            path == "send" -> serveSend()
            path == "setup" -> serveSetup(session)
            path == "login" || path == "login.html" -> serveStatic("login.html", session)
            path == "api/auth" -> apiAuth(session)
            path == "api/login" && session.method == Method.POST -> apiLogin(session)
            path == "api/setup" && session.method == Method.POST -> apiSetup(session)
            path == "api/logout" && session.method == Method.POST -> apiLogout(session)
            path == "api/users" -> apiUsers(session)
            path == "api/reset" && session.method == Method.POST -> apiReset(session)
            path == "api/about" -> apiAbout()
            path == "api/inbox" && session.method == Method.GET -> apiInboxGet(session)
            path == "api/inbox" && session.method == Method.POST -> apiInboxPost(session)
            path == "api/exec" && session.method == Method.POST -> apiExec(session)
            path == "api/apps" && session.method == Method.GET -> apiApps()
            path == "api/launch" && session.method == Method.POST -> apiLaunch(session)
            path == "api/screen" && session.method == Method.GET -> apiScreen()
            path == "api/input" && session.method == Method.POST -> apiInput(session)
            path == "api/procs" && session.method == Method.GET -> apiProcs()
            path == "api/proc" && session.method == Method.GET -> apiProcDetail(session)
            path == "api/kill" && session.method == Method.POST -> apiKill(session)
            path == "api/browser" && session.method == Method.GET -> apiBrowser(session)
            path == "api/windows" && session.method == Method.GET -> apiWindows()
            path == "api/py/check" && session.method == Method.GET -> apiPyCheck()
            path == "api/py/setup" && session.method == Method.POST -> apiPySetup(session)
            path == "api/py/run" && session.method == Method.POST -> apiPyRun(session)
            path == "api/py/list" && session.method == Method.GET -> apiPyList()
            path == "api/py/stop" && session.method == Method.POST -> apiPyStop(session)
            path == "api/su" && session.method == Method.GET -> apiSu(session)
            path == "api/py/x11" && session.method == Method.GET -> apiPyX11()
            path == "api/py/x11" && session.method == Method.POST -> apiPyX11Stop(session)
            path == "api/shortcut" && session.method == Method.GET -> apiShortcutList()
            path == "api/shortcut" && session.method == Method.POST -> apiShortcutAdd(session)
            path == "api/shortcut/delete" && session.method == Method.POST -> apiShortcutDelete(session)
            path == "api/power" && session.method == Method.GET -> apiPower(null)
            path == "api/power" && session.method == Method.POST -> apiPower(session)
            path == "api/battery" -> apiBattery(session)
            path == "api/quake" -> apiQuake(session)
            path == "api/quake/history" -> apiQuakeHistory()
            path == "api/quake/test" && session.method == Method.POST -> apiQuakeTest()
            path == "api/quake/eewtest" && session.method == Method.POST -> apiQuakeEewTest()
            path == "api/lang" -> apiLang(session)
            path == "api/collector" -> apiCollector(session)
            path == "api/collector/file" && session.method == Method.GET -> apiCollectorFile(session)
            path == "api/collector/zip" && session.method == Method.GET -> apiCollectorZip()
            path == "api/collector/clear" && session.method == Method.POST -> apiCollectorClear()
            path == "api/auth/google/start" && session.method == Method.POST -> apiGoogleStart(session)
            path == "api/auth/google/web/start" -> apiGoogleWebStart(session)
            path == "api/auth/google/web/cb" -> apiGoogleWebCb(session)
            path == "api/auth/google/poll" -> apiGooglePoll(session)
            path == "api/auth/google/link" && session.method == Method.POST -> apiGoogleLink(session)
            path == "api/notif" -> apiNotif(session)
            path == "api/notif/clear" && session.method == Method.POST -> apiNotifClear()
            path == "api/notif/open" && session.method == Method.POST -> apiNotifOpen()
            path == "api/notif/action" && session.method == Method.POST -> apiNotifAction(session)
            path == "api/dupes" && session.method == Method.POST -> apiDupes(session)
            path == "api/fetch" && session.method == Method.GET -> apiFetch(session)
            path == "api/kakeibo" -> apiKakeibo(session)
            path == "api/bbs" -> apiBbs(session)
            path == "api/reader" -> apiReader(session)
            path == "api/transcribe" && session.method == Method.POST -> apiTranscribe(session)
            path == "api/transcribe/url" -> apiTranscribeUrl(session)
            path == "api/speak" && session.method == Method.POST -> apiSpeak(session)
            path == "api/screenoff" && session.method == Method.POST -> apiScreenOff(session)
            path == "api/location" && session.method == Method.GET -> apiLocation(session)
            path == "api/totp" -> apiTotp(session)
            path == "api/update/check" -> apiUpdateCheck()
            path == "api/update" && session.method == Method.POST -> apiUpdate(session)
            path == "api/settings/export" && session.method == Method.GET -> apiSettingsExport(session)
            path == "api/settings/import" && session.method == Method.POST -> apiSettingsImport(session)
            path == "share" -> serveShare(session)
            path.startsWith("api/") -> jsonError(Status.NOT_FOUND, "unknown api")
            else -> serveStatic(path, session)
        }
    }

    // ---------- helpers ----------

    private fun json(obj: Any): Response =
        newFixedLengthResponse(Status.OK, "application/json; charset=utf-8",
            obj.toString())

    private fun jsonError(status: Status, msg: String): Response =
        newFixedLengthResponse(status, "application/json; charset=utf-8",
            JSONObject().put("error", msg).toString())

    private fun param(session: IHTTPSession, key: String): String =
        session.parms[key] ?: ""

    private fun relPath(session: IHTTPSession): String = param(session, "path")

    private fun readBody(session: IHTTPSession): ByteArray {
        val input = session.inputStream ?: return ByteArray(0)
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        // Content-Length があればその分だけ読む（EOF待ちだとKeep-Aliveでタイムアウトする）
        val contentLength = session.headers["content-length"]?.toLongOrNull()
        var remaining = if (contentLength != null && contentLength >= 0) {
            if (contentLength > 50L * 1024 * 1024) throw java.io.IOException("body too large")
            contentLength
        } else -1L
        while (remaining != 0L) {
            val want = if (remaining > 0) minOf(buf.size.toLong(), remaining).toInt() else buf.size
            val n = input.read(buf, 0, want)
            if (n < 0) break
            out.write(buf, 0, n)
            if (remaining > 0) remaining -= n
            if (out.size() > 50 * 1024 * 1024) throw java.io.IOException("body too large")
        }
        return out.toByteArray()
    }

    private fun parseMultipartIfNeeded(session: IHTTPSession): MutableMap<String, String> {
        val files = mutableMapOf<String, String>()
        val ct = session.headers["content-type"] ?: ""
        if (ct.contains("multipart/form-data")) {
            session.parseBody(files)
        }
        return files
    }

    // ---------- static / index ----------

    private fun serveIndex(): Response {
        return try {
            ctx.assets.open("www/index.html").use { input ->
                val bytes = input.readBytes()
                newFixedLengthResponse(Status.OK, "text/html; charset=utf-8",
                    ByteArrayInputStream(bytes), bytes.size.toLong())
            }
        } catch (e: Exception) {
            newFixedLengthResponse(Status.INTERNAL_ERROR, "text/plain", "index.html missing")
        }
    }

    // ---------- file api ----------

    private fun apiList(session: IHTTPSession): Response {
        val entries = JSONArray()
        FileOps.list(relPath(session), Prefs.showHidden(ctx)).forEach { e ->
            entries.put(JSONObject()
                .put("name", e.name)
                .put("path", e.path)
                .put("apath", e.apath)
                .put("dir", e.isDir)
                .put("size", e.size)
                .put("mtime", e.mtime))
        }
        // 表示用の絶対パスと、共有フォルダ内にある親ディレクトリ（なければ null）
        val dirF = try { FileOps.resolve(relPath(session)) } catch (e: Exception) { null }
        val dirAbs = dirF?.path ?: ""
        val parent = dirF?.parentFile?.takeIf { p ->
            FileOps.roots.any { r -> p.path == r.path || p.path.startsWith(r.path + File.separator) }
        }?.path
        return json(JSONObject()
            .put("path", relPath(session))
            .put("dir", dirAbs)
            .put("parent", parent ?: JSONObject.NULL)
            .put("entries", entries))
    }

    // ---------- file search (start menu) ----------

    private fun apiSearch(session: IHTTPSession): Response {
        val q = param(session, "q").trim()
        if (q.length < 2) return json(JSONObject().put("results", JSONArray()))
        val entries = JSONArray()
        FileOps.search(q, Prefs.showHidden(ctx), 40).forEach { e ->
            entries.put(JSONObject()
                .put("name", e.name).put("path", e.path).put("apath", e.apath)
                .put("dir", e.isDir).put("size", e.size).put("mtime", e.mtime))
        }
        val content = JSONArray()
        if (param(session, "content") == "1") {
            FileOps.searchContent(q, Prefs.showHidden(ctx), 30).forEach { (e, snip) ->
                content.put(JSONObject()
                    .put("name", e.name).put("path", e.path).put("apath", e.apath)
                    .put("dir", false).put("size", e.size).put("mtime", e.mtime)
                    .put("snippet", snip))
            }
        }
        return json(JSONObject().put("results", entries).put("content", content))
    }

    // ---------- shared folders ----------

    private fun apiFolders(session: IHTTPSession?): Response {
        if (session == null || session.method == Method.GET) {
            val arr = JSONArray()
            FileOps.roots.forEach { r ->
                val usb = FileOps.isUsbVolume(r)
                val size = try { FileOps.dirSize(r) } catch (e: Exception) { 0L }
                var files = 0
                try {
                    r.walkTopDown().forEach { f -> if (f.isFile) files++ }
                } catch (e: Exception) { }
                val stat = android.os.StatFs(r.path)
                arr.put(JSONObject()
                    .put("path", r.path)
                    .put("name", if (usb) "USB ${r.name}" else r.name.ifBlank { r.path })
                    .put("usb", usb)
                    .put("size", size)
                    .put("files", files)
                    .put("free", stat.availableBytes)
                    .put("total", stat.totalBytes)
                    .put("primary", r.path == FileOps.root.path))
            }
            return json(JSONObject().put("folders", arr))
        }
        val body = String(readBody(session), utf8)
        val j = try { JSONObject(body) } catch (e: Exception) { JSONObject() }
        var folders = Prefs.sharedFolders(ctx).toMutableList()
        fun canon(p: String) = runCatching { java.io.File(p).canonicalFile.path }
            .getOrDefault(p.trim())
        if (j.has("add")) {
            val p = j.optString("add").trim()
            val f = runCatching { java.io.File(p).canonicalFile }.getOrNull()
            if (f == null || !f.isDirectory) {
                return jsonError(Status.BAD_REQUEST, "not a directory")
            }
            if (!folders.contains(f.path)) folders.add(f.path)
        } else if (j.has("remove")) {
            val p = j.optString("remove").trim()
            val c = canon(p)
            folders.removeAll { it == p || it == c }
        } else if (j.has("folders")) {
            val a = j.optJSONArray("folders") ?: JSONArray()
            folders = (0 until a.length()).map { canon(a.optString(it)) }
                .filter { it.isNotBlank() }.distinct().toMutableList()
        }
        // 実在するディレクトリのみ残す
        folders = folders.filter {
            runCatching { java.io.File(it).isDirectory }.getOrDefault(false)
        }.toMutableList()
        Prefs.setSharedFolders(ctx, folders)
        FileOps.applyRoot(ctx)
        return apiFolders(null)
    }

    // ---------- backup ----------

    private fun sourcesJson(): org.json.JSONArray {
        val a = org.json.JSONArray()
        Prefs.backupSources(ctx).forEach { a.put(it) }
        return a
    }

    private fun apiBackup(session: IHTTPSession?): Response {
        if (session == null || session.method == Method.GET) {
            return json(JSONObject()
                .put("enabled", Prefs.backupEnabled(ctx))
                .put("intervalMin", Prefs.backupIntervalMin(ctx))
                .put("daily", Prefs.backupDaily(ctx))
                .put("freePct", Prefs.backupFreePct(ctx))
                .put("sources", sourcesJson())
                .put("lastMsg", Prefs.backupLastMsg(ctx))
                .put("usb", Backup.usbRoot()?.path ?: JSONObject.NULL))
        }
        val body = String(readBody(session), utf8)
        val j = try { JSONObject(body) } catch (e: Exception) { JSONObject() }
        if (j.has("enabled")) Prefs.setBackupEnabled(ctx, j.optBoolean("enabled"))
        if (j.has("intervalMin")) {
            Prefs.setBackupIntervalMin(ctx, j.optInt("intervalMin", 360))
        }
        if (j.has("daily")) Prefs.setBackupDaily(ctx, j.optString("daily"))
        if (j.has("freePct")) Prefs.setBackupFreePct(ctx, j.optInt("freePct", 0))
        if (j.has("sources")) {
            val a = j.optJSONArray("sources")
            val list = if (a != null) {
                (0 until a.length()).map { a.optString(it) }
            } else {
                j.optString("sources").split(',', '、', '\n')
            }
            Prefs.setBackupSources(ctx, list.joinToString(","))
        }
        if (j.optBoolean("run")) {
            val msg = try { Backup.run(ctx) } catch (e: Exception) {
                "error: ${e.message}"
            }
            Prefs.setBackupLastRun(ctx, System.currentTimeMillis())
            return json(JSONObject().put("ok", true).put("result", msg))
        }
        return json(JSONObject().put("ok", true)
            .put("enabled", Prefs.backupEnabled(ctx))
            .put("intervalMin", Prefs.backupIntervalMin(ctx))
            .put("daily", Prefs.backupDaily(ctx))
            .put("freePct", Prefs.backupFreePct(ctx))
            .put("sources", sourcesJson()))
    }

    // ---------- バックアップ世代一覧 ----------

    private fun apiBackupGens(session: IHTTPSession?): Response {
        val usb = Backup.usbRoot()
            ?: return json(JSONObject().put("ok", false).put("error", "no usb"))
        val gens = JSONArray()
        // 現行 + 世代ローテーション済みを全て列挙
        val dirs = usb.listFiles { f -> f.isDirectory &&
            (f.name == "TabletBackup" || f.name.startsWith("TabletBackup_")) }
            ?.sortedByDescending { it.name } ?: emptyList()
        for (d in dirs) {
            var size = 0L; var count = 0
            try {
                d.walkTopDown().forEach { f -> if (f.isFile) { size += f.length(); count++ } }
            } catch (e: Exception) { }
            gens.put(JSONObject().put("name", d.name)
                .put("stamp", d.name.removePrefix("TabletBackup").removePrefix("_")
                    .ifEmpty { "current" })
                .put("files", count)
                .put("size", size))
        }
        return json(JSONObject().put("ok", true).put("usb", usb.path)
            .put("gens", gens))
    }

    // ---------- static files (assets/www) ----------

    private fun serveStatic(path: String, session: IHTTPSession? = null): Response {
        // パストラバーサル防止
        val clean = path.replace("\\", "/")
        if (clean.contains("..") || clean.startsWith("/")) {
            return jsonError(Status.FORBIDDEN, "forbidden")
        }
        return try {
            val assetPath = "www/$clean"
            ctx.assets.open(assetPath).use { input ->
                var bytes = input.readBytes()
                val ext = clean.substringAfterLast('.', "").lowercase()
                // テキスト系はgzip圧縮（低速回線での体感速度対策）
                val compressible = ext in setOf("html","htm","js","mjs","css","json","webmanifest","svg","txt","xml")
                val acceptsGzip = session?.headers?.get("accept-encoding")
                    ?.contains("gzip", ignoreCase = true) == true
                var gzipped = false
                if (compressible && acceptsGzip && bytes.size > 512) {
                    try {
                        val bos = java.io.ByteArrayOutputStream(bytes.size / 2)
                        java.util.zip.GZIPOutputStream(bos).use { it.write(bytes) }
                        if (bos.size() < bytes.size) {
                            bytes = bos.toByteArray()
                            gzipped = true
                        }
                    } catch (e: Exception) { }
                }
                val resp = newFixedLengthResponse(Status.OK, mimeOf(clean),
                    ByteArrayInputStream(bytes), bytes.size.toLong())
                if (gzipped) resp.addHeader("Content-Encoding", "gzip")
                // 静的アセットのキャッシュ（毎回全再DLで体感が遅かった対策）
                when {
                    clean.endsWith("sw.js") ->
                        resp.addHeader("Cache-Control", "no-cache")
                    ext in setOf("html", "htm", "js", "css", "json", "webmanifest") ->
                        resp.addHeader("Cache-Control", "public, max-age=300")
                    else ->
                        resp.addHeader("Cache-Control", "public, max-age=86400")
                }
                resp
            }
        } catch (e: Exception) {
            jsonError(Status.NOT_FOUND, "not found")
        }
    }

    private fun mimeOf(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "html", "htm" -> "text/html; charset=utf-8"
            "css" -> "text/css; charset=utf-8"
            "js", "mjs" -> "application/javascript; charset=utf-8"
            "json", "webmanifest" -> "application/json; charset=utf-8"
            "txt", "md", "csv", "tsv", "log", "srt", "vtt", "jsonl",
            "ini", "conf", "cfg", "yaml", "yml", "toml", "env",
            "py", "sh", "bash", "kt", "kts", "java", "c", "h", "cpp", "hpp",
            "cs", "go", "rs", "rb", "php", "pl", "lua", "r", "swift",
            "ts", "tsx", "jsx", "vue", "sql", "gradle", "pro", "mk",
            "diff", "patch", "gitignore", "editorconfig" -> "text/plain; charset=utf-8"
            "xml", "xhtml" -> "application/xml; charset=utf-8"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "gif" -> "image/gif"
            "svg" -> "image/svg+xml"
            "pdf" -> "application/pdf"
            "zip" -> "application/zip"
            "mp3" -> "audio/mpeg"
            "mp4" -> "video/mp4"
            else -> "application/octet-stream"
        }
    }

    private fun apiDownload(session: IHTTPSession): Response {
        val f = FileOps.resolve(relPath(session))
        if (!f.exists()) return jsonError(Status.NOT_FOUND, "not found")
        if (f.isDirectory) return jsonError(Status.BAD_REQUEST, "is directory")
        // ストリーミングで返す（大きなファイルでOOMにならないようreadBytesは使わない）
        val r = newFixedLengthResponse(Status.OK, mimeOf(f.name),
            FileInputStream(f), f.length())
        // ?inline=1 でブラウザ内表示、通常は添付ダウンロード
        if (param(session, "inline") != "1") {
            val safeName = f.name.replace("\"", "_")
            r.addHeader("Content-Disposition",
                "attachment; filename=\"$safeName\"; filename*=UTF-8''" +
                    URLEncoder.encode(f.name, "UTF-8"))
        }
        return r
    }

    private val thumbExts = setOf("jpg","jpeg","png","gif","webp","bmp","heic","heif")

    /** 画像サムネイル生成（?path=&size=128〜512） */
    private fun apiThumb(session: IHTTPSession): Response {
        val f = FileOps.resolve(relPath(session))
        if (!f.isFile) return jsonError(Status.NOT_FOUND, "not found")
        if (f.extension.lowercase() !in thumbExts)
            return jsonError(Status.BAD_REQUEST, "not an image")
        val size = param(session, "size").toIntOrNull()?.coerceIn(64, 512) ?: 256
        return try {
            // まず寸法だけ読んで縮小率を決める（巨大画像でOOMしないよう）
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.absolutePath, opts)
            if (opts.outWidth <= 0 || opts.outHeight <= 0)
                return jsonError(Status.BAD_REQUEST, "decode failed")
            var sample = 1
            while (opts.outWidth / (sample * 2) >= size &&
                   opts.outHeight / (sample * 2) >= size) sample *= 2
            val full = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            var bmp = BitmapFactory.decodeFile(f.absolutePath, full)
                ?: return jsonError(Status.BAD_REQUEST, "decode failed")
            val scale = size.toFloat() / maxOf(bmp.width, bmp.height)
            if (scale < 1f) {
                val w = (bmp.width * scale).toInt().coerceAtLeast(1)
                val h = (bmp.height * scale).toInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(bmp, w, h, true)
                if (scaled != bmp) bmp.recycle()
                bmp = scaled
            }
            val out = java.io.ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 82, out)
            bmp.recycle()
            val bytes = out.toByteArray()
            newFixedLengthResponse(Status.OK, "image/jpeg",
                java.io.ByteArrayInputStream(bytes), bytes.size.toLong())
                .also { it.addHeader("Cache-Control", "max-age=86400") }
        } catch (e: Exception) {
            jsonError(Status.INTERNAL_ERROR, e.message ?: "thumb failed")
        }
    }

    // ---------- Alpine Linux (proot) ----------

    @Volatile private var linuxInstallMsg = ""
    @Volatile private var linuxInstallState = ""   // "" / "running" / "ok" / "error"

    private fun apiLinuxStatus(): Response {
        return json(JSONObject()
            .put("installed", LinuxManager.isInstalled(ctx))
            .put("version", LinuxManager.version(ctx))
            .put("arch", LinuxManager.archName())
            .put("state", linuxInstallState)
            .put("progress", linuxInstallMsg))
    }

    private fun apiLinuxInstall(session: IHTTPSession): Response {
        if (!isAdmin(session)) return jsonError(Status.FORBIDDEN, "admin only")
        if (LinuxManager.isInstalled(ctx)) {
            return json(JSONObject().put("ok", true).put("installed", true))
        }
        if (linuxInstallState == "running") {
            return json(JSONObject().put("ok", false).put("running", true)
                .put("progress", linuxInstallMsg))
        }
        linuxInstallState = "running"
        linuxInstallMsg = "開始..."
        Thread {
            val ok = try {
                LinuxManager.install(ctx) { linuxInstallMsg = it }
            } catch (e: Exception) {
                linuxInstallMsg = e.message ?: "install failed"
                false
            }
            linuxInstallState = if (ok) "ok" else "error"
        }.apply { isDaemon = true; name = "linux-install"; start() }
        return json(JSONObject().put("ok", true).put("started", true))
    }

    private fun apiLinuxUninstall(session: IHTTPSession): Response {
        if (!isAdmin(session)) return jsonError(Status.FORBIDDEN, "admin only")
        if (linuxInstallState == "running")
            return jsonError(Status.CONFLICT, "install in progress")
        LinuxManager.uninstall(ctx)
        return json(JSONObject().put("ok", true))
    }

    // ---------- trash / move ----------

    /** ゴミ箱の中身一覧（元パス付き） */
    private fun apiTrashList(session: IHTTPSession): Response {
        val dir = FileOps.resolve(param(session, "path").ifBlank { ".trash" })
        if (!dir.isDirectory || dir.name != ".trash")
            return jsonError(Status.BAD_REQUEST, "not a trash folder")
        val arr = org.json.JSONArray()
        dir.listFiles()?.filter { it.name != ".index.json" }?.sortedByDescending { it.lastModified() }
            ?.forEach { f ->
                arr.put(JSONObject()
                    .put("name", f.name)
                    .put("path", FileOps.relOf(f))
                    .put("isDir", f.isDirectory)
                    .put("size", if (f.isDirectory) 0L else f.length())
                    .put("mtime", f.lastModified())
                    .put("orig", FileOps.trashOrig(FileOps.relOf(f)) ?: ""))
            }
        return json(JSONObject().put("entries", arr))
    }

    private fun apiTrashRestore(session: IHTTPSession): Response {
        val body = String(readBody(session), utf8)
        val j = try { JSONObject(body) } catch (e: Exception) { JSONObject() }
        val f = FileOps.restore(j.optString("path"))
        return json(JSONObject().put("ok", true).put("path", FileOps.relOf(f)))
    }

    private fun apiTrashEmpty(session: IHTTPSession): Response {
        FileOps.emptyTrash(param(session, "path").ifBlank { ".trash" })
        return json(JSONObject().put("ok", true))
    }

    private fun apiMove(session: IHTTPSession): Response {
        val body = String(readBody(session), utf8)
        val j = try { JSONObject(body) } catch (e: Exception) { JSONObject() }
        val paths = j.optJSONArray("paths") ?: return jsonError(Status.BAD_REQUEST, "no paths")
        val to = j.optString("to")
        val list = (0 until paths.length()).map { paths.getString(it) }
        val n = if (j.optBoolean("copy")) FileOps.copy(list, to)
                else FileOps.move(list, to)
        xferLog(if (j.optBoolean("copy")) "copy" else "move", list, to)
        return json(JSONObject().put("ok", true).put("moved", n))
    }

    private fun apiRenameMulti(session: IHTTPSession): Response {
        val body = String(readBody(session), utf8)
        val j = try { JSONObject(body) } catch (e: Exception) { JSONObject() }
        val paths = j.optJSONArray("paths") ?: return jsonError(Status.BAD_REQUEST, "no paths")
        val list = (0 until paths.length()).map { paths.getString(it) }
        val n = FileOps.renameMulti(list, j.optString("mode"), j.optString("value"))
        return json(JSONObject().put("ok", true).put("renamed", n))
    }

    /** 画像編集保存: dataUrl(JPEG) を受け取り "-edited.jpg" として保存 */
    private fun apiImageEdit(session: IHTTPSession): Response {
        val body = readBody(session)
        val j = try { JSONObject(String(body, utf8)) } catch (e: Exception) {
            return jsonError(Status.BAD_REQUEST, "bad json")
        }
        val path = j.optString("path")
        val dataUrl = j.optString("dataUrl")
        if (path.isEmpty() || !dataUrl.startsWith("data:image"))
            return jsonError(Status.BAD_REQUEST, "path/dataUrl required")
        return try {
            val b64 = dataUrl.substringAfter(",")
            val bytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
            val bmp = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                ?: return jsonError(Status.BAD_REQUEST, "decode failed")
            val src = FileOps.resolve(path)
            if (!src.isFile) return jsonError(Status.NOT_FOUND, "not found")
            val dir = src.parentFile ?: return jsonError(Status.BAD_REQUEST, "no dir")
            val nn = src.nameWithoutExtension + "-edited.jpg"
            val out = java.io.File(dir, nn)
            out.outputStream().use {
                bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it)
            }
            json(JSONObject().put("ok", true).put("path", FileOps.relOf(out)))
        } catch (e: Exception) {
            jsonError(Status.INTERNAL_ERROR, e.message ?: "error")
        }
    }

    /** ファイルのSHA-256ハッシュ（512MBまで） */
    private fun apiFileHash(session: IHTTPSession): Response {
        return try {
            val f = FileOps.resolve(param(session, "path"))
            if (!f.isFile) return jsonError(Status.NOT_FOUND, "not found")
            if (f.length() > 512L * 1024 * 1024)
                return jsonError(Status.BAD_REQUEST, "too large")
            val md = java.security.MessageDigest.getInstance("SHA-256")
            f.inputStream().use { ins ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = ins.read(buf)
                    if (n < 0) break
                    md.update(buf, 0, n)
                }
            }
            val hex = md.digest().joinToString("") { "%02x".format(it) }
            json(JSONObject().put("ok", true).put("sha256", hex)
                .put("size", f.length()))
        } catch (e: Exception) {
            jsonError(Status.BAD_REQUEST, e.message ?: "error")
        }
    }

    /** クリップボード画像を返す */
    private fun apiClipImg(session: IHTTPSession): Response {
        val f = Collector.clipImgFile(param(session, "f"))
            ?: return jsonError(Status.NOT_FOUND, "not found")
        return newFixedLengthResponse(Status.OK, "image/jpeg",
            FileInputStream(f), f.length())
    }

    /** 簡易地震計: 直近の加速度サンプル（m/s²） */
    private fun apiSeismo(): Response {
        val svc = ServerService.instance
        val samples = svc?.seismoSamples() ?: doubleArrayOf()
        val arr = JSONArray()
        samples.forEach { arr.put((it * 100).toInt() / 100.0) }
        return json(JSONObject()
            .put("now", svc?.seismoNow ?: 0.0)
            .put("count", samples.size)
            .put("samples", arr))
    }

    /** 画像の一括変換（リサイズ＋JPEG/PNG/WebP） */
    private fun apiImageConvert(session: IHTTPSession): Response {
        val body = String(readBody(session), utf8)
        val j = try { JSONObject(body) } catch (e: Exception) { JSONObject() }
        val paths = j.optJSONArray("paths") ?: return jsonError(Status.BAD_REQUEST, "paths required")
        val format = j.optString("format", "jpeg").lowercase()
        val compressFmt = when (format) {
            "png" -> Bitmap.CompressFormat.PNG
            "webp" -> Bitmap.CompressFormat.WEBP
            else -> Bitmap.CompressFormat.JPEG
        }
        val ext = when (format) { "png" -> "png"; "webp" -> "webp"; else -> "jpg" }
        val maxW = j.optInt("maxW", 0)
        val maxSize = j.optInt("maxSize", 0)   // 長辺px（maxWより優先）
        val rotate = j.optInt("rotate", 0)
        val trim = j.optBoolean("trim", false) // 端の単色余白を自動切り落とし
        val bright = j.optInt("bright", 0).coerceIn(-100, 100)
        val contrast = j.optDouble("contrast", 1.0).coerceIn(0.1, 3.0)
        val wmText = j.optString("text", "").take(100)   // 透かし/テキスト合成
        val wmPos = j.optString("textPos", "br")          // tl/tr/bl/br/cc
        val quality = j.optInt("quality", 90).coerceIn(10, 100)
        val results = JSONArray()
        var done = 0; var failed = 0
        for (i in 0 until paths.length()) {
            val p = paths.optString(i)
            try {
                val src = FileOps.resolve(p)
                if (!src.isFile) { failed++; continue }
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(src.path, opts)
                if (opts.outWidth <= 0) { failed++; continue }
                // デコード（maxW/maxSize指定時は縮小。長辺基準）
                val edge = if (maxSize > 0) maxSize else maxW
                var sample = 1
                if (edge > 0 && maxOf(opts.outWidth, opts.outHeight) > edge) {
                    var s = maxOf(opts.outWidth, opts.outHeight) / edge
                    while (maxOf(opts.outWidth, opts.outHeight) / (s * 2) >= edge) s *= 2
                    sample = s.coerceAtLeast(1)
                }
                val dopts = BitmapFactory.Options().apply { inSampleSize = sample }
                var bmp = BitmapFactory.decodeFile(src.path, dopts)
                if (bmp == null) { failed++; continue }
                if (rotate != 0) {
                    val m = android.graphics.Matrix()
                    m.postRotate(rotate.toFloat())
                    val rb = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
                    if (rb != bmp) { bmp.recycle(); bmp = rb }
                }
                if (edge > 0 && maxOf(bmp.width, bmp.height) > edge) {
                    val sc = edge.toFloat() / maxOf(bmp.width, bmp.height)
                    val nb = Bitmap.createScaledBitmap(bmp,
                        (bmp.width * sc).toInt().coerceAtLeast(1),
                        (bmp.height * sc).toInt().coerceAtLeast(1), true)
                    bmp.recycle(); bmp = nb
                }
                // 端の単色余白をトリミング
                if (trim) {
                    val rect = trimRect(bmp)
                    if (rect != null) {
                        val tb = Bitmap.createBitmap(bmp, rect.left, rect.top,
                            rect.width(), rect.height())
                        if (tb != bmp) { bmp.recycle(); bmp = tb }
                    }
                }
                // 明るさ・コントラスト（out = c*(v-128)+128+bright*2.55）
                if (bright != 0 || contrast != 1.0) {
                    val c = contrast.toFloat()
                    val off = 128f * (1f - c) + bright * 2.55f
                    val cm = android.graphics.ColorMatrix(floatArrayOf(
                        c,0f,0f,0f,off, 0f,c,0f,0f,off, 0f,0f,c,0f,off, 0f,0f,0f,1f,0f))
                    val f = android.graphics.ColorMatrixColorFilter(cm)
                    val out = Bitmap.createBitmap(bmp.width, bmp.height,
                        bmp.config ?: Bitmap.Config.ARGB_8888)
                    android.graphics.Canvas(out).drawBitmap(bmp, 0f, 0f,
                        android.graphics.Paint().apply { colorFilter = f })
                    bmp.recycle(); bmp = out
                }
                // テキスト合成（透かし）
                if (wmText.isNotBlank()) {
                    val out = Bitmap.createBitmap(bmp.width, bmp.height,
                        bmp.config ?: Bitmap.Config.ARGB_8888)
                    val cv = android.graphics.Canvas(out)
                    cv.drawBitmap(bmp, 0f, 0f, null)
                    val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        color = android.graphics.Color.WHITE
                        textSize = (bmp.height * 0.045f).coerceIn(14f, 64f)
                        setShadowLayer(3f, 1f, 1f, android.graphics.Color.BLACK)
                    }
                    val tw = p.measureText(wmText)
                    val pad = bmp.height * 0.03f
                    val x = when (wmPos) {
                        "tl" -> pad; "tr" -> bmp.width - tw - pad
                        "cc" -> (bmp.width - tw) / 2f
                        else -> bmp.width - tw - pad   // br/bl
                    }
                    val y = when (wmPos) {
                        "tl", "tr" -> p.textSize + pad
                        "cc" -> bmp.height / 2f + p.textSize / 3f
                        else -> bmp.height - pad
                    }
                    cv.drawText(wmText, x, y, p)
                    bmp.recycle(); bmp = out
                }
                val dir = src.parentFile
                if (dir == null) { bmp.recycle(); failed++; continue }
                val nn = src.nameWithoutExtension + "-conv." + ext
                var out = File(dir, nn); var n = 1
                while (out.exists()) { out = File(dir, "${src.nameWithoutExtension}-conv$n.$ext"); n++ }
                out.outputStream().use {
                    bmp.compress(compressFmt, quality, it)
                }
                bmp.recycle()
                results.put(JSONObject().put("src", p)
                    .put("dst", FileOps.relOf(out)))
                done++
            } catch (e: Exception) { failed++ }
        }
        return json(JSONObject().put("ok", true)
            .put("done", done).put("failed", failed).put("results", results))
    }

    /** 画像端の単色余白を検出してトリミング矩形を返す（見つからなければnull） */
    private fun trimRect(bmp: Bitmap): android.graphics.Rect? {
        val w = bmp.width; val h = bmp.height
        if (w < 8 || h < 8) return null
        val ref = bmp.getPixel(0, 0)
        fun close(c: Int) = kotlin.math.abs(((c shr 16) and 255) - ((ref shr 16) and 255)) < 24 &&
            kotlin.math.abs(((c shr 8) and 255) - ((ref shr 8) and 255)) < 24 &&
            kotlin.math.abs((c and 255) - (ref and 255)) < 24
        var left = 0; var right = w - 1; var top = 0; var bottom = h - 1
        fun rowClose(y: Int) = (0 until w).all { close(bmp.getPixel(it, y)) }
        fun colClose(x: Int, y0: Int, y1: Int) = (y0..y1).all { close(bmp.getPixel(x, it)) }
        // 上端: 最初に「非余白ピクセルを含む行」まで進める
        while (top < h && rowClose(top)) top++
        while (bottom >= 0 && rowClose(bottom)) bottom--
        if (top > bottom) return null
        while (left < w && colClose(left, top, bottom)) left++
        while (right >= 0 && colClose(right, top, bottom)) right--
        if (left > right) return null
        // 余白が画像の1/4未満しか削れない場合はトリミングしない（誤検出防止）
        if (right - left + 1 < w / 2 || bottom - top + 1 < h / 2) return null
        return android.graphics.Rect(left, top, right + 1, bottom + 1)
    }

    /** 通知履歴の期間レポート（pkg別件数・合計・時間帯） */
    private fun apiNotifReport(session: IHTTPSession): Response {
        val hours = param(session, "hours").toIntOrNull()?.coerceIn(1, 24 * 30) ?: 24
        val cutoff = System.currentTimeMillis() - hours * 3_600_000L
        val perPkg = JSONObject()
        val perHour = JSONObject()
        var total = 0
        var ongoing = 0
        try {
            val f = java.io.File(ctx.filesDir, "notif_history.jsonl")
            if (f.exists()) {
                f.bufferedReader().useLines { lines ->
                    lines.forEach { line ->
                        try {
                            val j = JSONObject(line)
                            val t = j.optLong("time", 0)
                            if (t < cutoff) return@forEach
                            total++
                            if (j.optBoolean("ongoing")) ongoing++
                            val p = j.optString("pkg", "?")
                            perPkg.put(p, perPkg.optInt(p) + 1)
                            val hr = java.text.SimpleDateFormat("MM/dd HH:00",
                                java.util.Locale.US).format(java.util.Date(t))
                            perHour.put(hr, perHour.optInt(hr) + 1)
                        } catch (e: Exception) { }
                    }
                }
            }
        } catch (e: Exception) { }
        // pkg別を件数降順の配列に
        val pkgs = JSONArray()
        val sorted = perPkg.keys().asSequence().map { it to perPkg.getInt(it) }
            .sortedByDescending { it.second }
        sorted.forEach { (k, v) -> pkgs.put(JSONObject().put("pkg", k).put("count", v)) }
        val hrs = JSONArray()
        perHour.keys().asSequence().map { it to perHour.getInt(it) }
            .sortedBy { it.first }
            .forEach { (k, v) -> hrs.put(JSONObject().put("hour", k).put("count", v)) }
        return json(JSONObject()
            .put("hours", hours).put("total", total).put("ongoing", ongoing)
            .put("perPkg", pkgs).put("perHour", hrs))
    }

    private fun apiSave(session: IHTTPSession): Response {
        val f = FileOps.resolve(relPath(session))
        if (f.isDirectory) return jsonError(Status.BAD_REQUEST, "is directory")
        val body = readBody(session)
        FileOutputStream(f).use { it.write(body) }
        return json(JSONObject().put("ok", true).put("size", body.size))
    }

    private fun apiMkdir(session: IHTTPSession): Response {
        val name = param(session, "name")
        val f = FileOps.mkdir(relPath(session), name)
        return json(JSONObject().put("ok", true).put("path", FileOps.relOf(f)))
    }

    private fun apiDelete(session: IHTTPSession): Response {
        FileOps.delete(relPath(session))
        return json(JSONObject().put("ok", true))
    }

    private fun apiRename(session: IHTTPSession): Response {
        val name = param(session, "name")
        val f = FileOps.rename(relPath(session), name)
        return json(JSONObject().put("ok", true).put("path", FileOps.relOf(f)))
    }

    private fun apiUpload(session: IHTTPSession): Response {
        val fileMap = parseMultipartIfNeeded(session)
        val dirRel = param(session, "path")
        val dir = FileOps.resolve(dirRel)
        if (!dir.isDirectory) return jsonError(Status.BAD_REQUEST, "bad dir")
        var count = 0
        fileMap.forEach { (field, tmpPath) ->
            val safeName = File(param(session, "filename").ifBlank { field }).name
            val dest = File(dir, safeName)
            FileInputStream(tmpPath).use { input ->
                FileOutputStream(dest).use { output -> input.copyTo(output) }
            }
            File(tmpPath).delete()
            count++
        }
        if (count == 0) {
            // fallback: raw body upload with ?name=
            val name = param(session, "name")
            if (name.isNotBlank()) {
                val dest = File(dir, File(name).name)
                FileOutputStream(dest).use { it.write(readBody(session)) }
                count = 1
            }
        }
        return json(JSONObject().put("ok", true).put("count", count))
    }

    // ---------- clipboard ----------

    private fun apiClipboardGet(): Response {
        val text = ctx.getSharedPreferences("server_prefs", Context.MODE_PRIVATE)
            .getString("clipboard", "") ?: ""
        return json(JSONObject()
            .put("text", text)
            .put("history", Collector.clipHistory(50)))
    }

    private fun apiClipboardSet(session: IHTTPSession): Response {
        var body = param(session, "text")
        if (body.isEmpty()) {
            val raw = String(readBody(session), utf8)
            body = try {
                JSONObject(raw).optString("text", raw)
            } catch (e: Exception) { raw }
        }
        ctx.getSharedPreferences("server_prefs", Context.MODE_PRIVATE)
            .edit().putString("clipboard", body).apply()
        Collector.clipRecord(body)
        return json(JSONObject().put("ok", true))
    }

    private fun apiClipClear(): Response {
        Collector.clipClear()
        return json(JSONObject().put("ok", true))
    }

    // ---------- folder zip download ----------

    private fun apiZip(session: IHTTPSession): Response {
        val dir = try { FileOps.resolve(relPath(session)) } catch (e: Exception) {
            return jsonError(Status.BAD_REQUEST, "bad path")
        }
        if (!dir.isDirectory) return jsonError(Status.BAD_REQUEST, "not a directory")
        val tmp = File(ctx.cacheDir, "dl_${System.currentTimeMillis()}.zip")
        return try {
            ZipOutputStream(FileOutputStream(tmp).buffered()).use { zos ->
                val buf = ByteArray(64 * 1024)
                dir.walkTopDown().forEach { f ->
                    if (f == dir) return@forEach
                    val rel = f.relativeTo(dir).path.replace(File.separatorChar, '/')
                    if (f.isDirectory) {
                        zos.putNextEntry(ZipEntry("$rel/"))
                        zos.closeEntry()
                    } else {
                        zos.putNextEntry(ZipEntry(rel))
                        f.inputStream().use { input ->
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                zos.write(buf, 0, n)
                            }
                        }
                        zos.closeEntry()
                    }
                }
            }
            val name = (dir.name.ifBlank { "root" }) + ".zip"
            val r = newFixedLengthResponse(Status.OK, "application/zip",
                FileInputStream(tmp), tmp.length())
            r.addHeader("Content-Disposition",
                "attachment; filename*=UTF-8''" + URLEncoder.encode(name, "UTF-8"))
            tmp.delete() // open stream keeps data alive on Linux/Android
            r
        } catch (e: Exception) {
            tmp.delete()
            jsonError(Status.INTERNAL_ERROR, e.message ?: "zip failed")
        }
    }

    // ---------- unzip ----------

    private fun apiUnzip(session: IHTTPSession): Response {
        val f = try { FileOps.resolve(relPath(session)) } catch (e: Exception) {
            return jsonError(Status.BAD_REQUEST, "bad path")
        }
        if (!f.isFile || !f.name.endsWith(".zip", true)) {
            return jsonError(Status.BAD_REQUEST, "not a zip file")
        }
        val password = param(session, "password")
        val dest = File(f.parentFile, f.name.removeSuffix(".zip")
            .removeSuffix(".ZIP"))
        var count = 0
        return try {
            val zf = net.lingala.zip4j.ZipFile(f)
            if (zf.isEncrypted) {
                if (password.isEmpty()) {
                    return jsonError(Status.BAD_REQUEST, "need_password")
                }
                zf.setPassword(password.toCharArray())
            }
            val buf = ByteArray(64 * 1024)
            for (h in zf.fileHeaders) {
                val name = h.fileName.replace('\\', '/')
                if (name.contains("..") || name.startsWith("/")) continue
                val out = File(dest, name)
                if (!out.canonicalPath.startsWith(dest.canonicalPath + File.separator) &&
                    out.canonicalPath != dest.canonicalPath) continue
                if (h.isDirectory) { out.mkdirs(); continue }
                out.parentFile?.mkdirs()
                zf.getInputStream(h).use { ins ->
                    out.outputStream().use { outs ->
                        while (true) {
                            val n = ins.read(buf)
                            if (n < 0) break
                            outs.write(buf, 0, n)
                        }
                    }
                }
                count++
            }
            json(JSONObject().put("ok", true).put("files", count)
                .put("dir", dest.path))
        } catch (ex: Exception) {
            val msg = ex.message ?: ""
            if (msg.contains("password", true) || msg.contains("encrypt", true)) {
                jsonError(Status.BAD_REQUEST, "bad_password")
            } else {
                jsonError(Status.INTERNAL_ERROR, msg.ifEmpty { "unzip failed" })
            }
        }
    }

    // ---------- multi-path zip download ----------

    private fun apiZipMulti(session: IHTTPSession): Response {
        val body = String(readBody(session), utf8)
        val j = try { JSONObject(body) } catch (e: Exception) { JSONObject() }
        val arr = j.optJSONArray("paths") ?: return jsonError(Status.BAD_REQUEST, "paths required")
        if (arr.length() == 0 || arr.length() > 50) {
            return jsonError(Status.BAD_REQUEST, "paths must be 1-50")
        }
        val targets = mutableListOf<java.io.File>()
        for (i in 0 until arr.length()) {
            val p = arr.optString(i)
            val f = try { FileOps.resolve(p) } catch (e: Exception) {
                return jsonError(Status.BAD_REQUEST, "bad path: $p")
            }
            if (!f.exists()) return jsonError(Status.NOT_FOUND, "not found: $p")
            targets.add(f)
        }
        // saveDir指定時は共有フォルダ内にZIPを保存してパスを返す
        val saveDir = j.optString("saveDir")
        val outFile = if (saveDir.isNotEmpty()) {
            try {
                val d = FileOps.resolve(saveDir)
                if (!d.isDirectory) return jsonError(Status.BAD_REQUEST, "not a dir")
                var candidate = File(d, "selected_${targets.size}.zip")
                var n = 1
                while (candidate.exists()) {
                    candidate = File(d, "selected_${targets.size}_$n.zip"); n++
                }
                candidate
            } catch (e: Exception) { return jsonError(Status.BAD_REQUEST, "bad dir") }
        } else null
        val tmp = outFile ?: File(ctx.cacheDir, "dl_multi_${System.currentTimeMillis()}.zip")
        return try {
            ZipOutputStream(FileOutputStream(tmp).buffered()).use { zos ->
                val buf = ByteArray(64 * 1024)
                for (t in targets) {
                    val baseName = t.name.ifBlank { "root" }
                    if (t.isDirectory) {
                        t.walkTopDown().forEach { f ->
                            if (f == t) return@forEach
                            val rel = "$baseName/" + f.relativeTo(t).path
                                .replace(File.separatorChar, '/')
                            if (f.isDirectory) {
                                zos.putNextEntry(ZipEntry("$rel/"))
                                zos.closeEntry()
                            } else {
                                zos.putNextEntry(ZipEntry(rel))
                                f.inputStream().use { input ->
                                    while (true) {
                                        val n = input.read(buf)
                                        if (n < 0) break
                                        zos.write(buf, 0, n)
                                    }
                                }
                                zos.closeEntry()
                            }
                        }
                    } else {
                        zos.putNextEntry(ZipEntry(baseName))
                        t.inputStream().use { input ->
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                zos.write(buf, 0, n)
                            }
                        }
                        zos.closeEntry()
                    }
                }
            }
            if (outFile != null) {
                return json(JSONObject().put("ok", true)
                    .put("path", FileOps.relOf(outFile)))
            }
            val name = "selected_${targets.size}.zip"
            val r = newFixedLengthResponse(Status.OK, "application/zip",
                FileInputStream(tmp), tmp.length())
            r.addHeader("Content-Disposition",
                "attachment; filename*=UTF-8''" + URLEncoder.encode(name, "UTF-8"))
            tmp.delete()
            r
        } catch (e: Exception) {
            tmp.delete()
            jsonError(Status.INTERNAL_ERROR, e.message ?: "zip failed")
        }
    }

    // ---------- system stats (cpu/mem/temp/net) ----------

    private var prevCpuBusy = -1L
    private var prevCpuTotal = -1L
    private var prevNetRx = -1L
    private var prevNetTx = -1L
    private var prevNetTime = 0L

    private fun readProcStatCpu(): Pair<Long, Long>? {
        return try {
            val line = File("/proc/stat").readLines().firstOrNull { it.startsWith("cpu ") }
                ?: return null
            val v = line.trim().split(Regex("\\s+")).drop(1)
                .mapNotNull { it.toLongOrNull() }
            if (v.size < 8) return null
            val idle = v[3] + v[4]
            val busy = v[0] + v[1] + v[2] + v[5] + v[6] + v[7]
            busy to (busy + idle)
        } catch (e: Exception) { null }
    }

    private fun readNetRxTx(): Pair<Long, Long> {
        var rx = 0L; var tx = 0L
        try {
            File("/proc/net/dev").readLines().drop(2).forEach { l ->
                val i = l.indexOf(':')
                if (i < 0) return@forEach
                val iface = l.substring(0, i).trim()
                if (iface == "lo") return@forEach
                val f = l.substring(i + 1).trim().split(Regex("\\s+"))
                if (f.size >= 9) {
                    rx += f[0].toLongOrNull() ?: 0
                    tx += f[8].toLongOrNull() ?: 0
                }
            }
        } catch (e: Exception) {}
        return rx to tx
    }

    private fun readCpuInfo(): Pair<Int, String> {
        var cores = 0; var model = ""
        try {
            File("/proc/cpuinfo").readLines().forEach { l ->
                when {
                    l.startsWith("processor") -> cores++
                    model.isEmpty() && (l.startsWith("Hardware") || l.startsWith("model name")) ->
                        model = l.substringAfter(':').trim()
                }
            }
        } catch (e: Exception) {}
        if (cores == 0) cores = Runtime.getRuntime().availableProcessors()
        return cores to model
    }

    private fun readTempC(): Double? {
        try {
            var max = Double.NaN
            for (i in 0..19) {
                val t = File("/sys/class/thermal/thermal_zone$i/temp")
                if (!t.exists()) continue
                val v = t.readText().trim().toDoubleOrNull() ?: continue
                val c = if (v > 1000) v / 1000.0 else v
                if (c in 10.0..150.0 && (max.isNaN() || c > max)) max = c
            }
            return if (max.isNaN()) null else max
        } catch (e: Exception) { return null }
    }

    private fun apiStats(): Response {
        val now = System.currentTimeMillis()
        val cpu = JSONObject()
        readProcStatCpu()?.let { (busy, total) ->
            if (prevCpuTotal >= 0 && total > prevCpuTotal) {
                val dBusy = busy - prevCpuBusy
                val dTotal = total - prevCpuTotal
                cpu.put("pct", ((dBusy * 100.0) / dTotal).toInt())
            }
            prevCpuBusy = busy; prevCpuTotal = total
        }
        val (cores, model) = readCpuInfo()
        if (cores > 0) cpu.put("cores", cores)
        if (model.isNotEmpty()) cpu.put("model", model)
        val mem = JSONObject()
        try {
            var total = 0L; var avail = 0L
            File("/proc/meminfo").readLines().forEach { l ->
                when {
                    l.startsWith("MemTotal:") -> total = l.split(Regex("\\s+"))[1].toLong()
                    l.startsWith("MemAvailable:") -> avail = l.split(Regex("\\s+"))[1].toLong()
                }
            }
            if (total > 0) {
                mem.put("totalMB", total / 1024)
                mem.put("availMB", avail / 1024)
                mem.put("usedMB", (total - avail) / 1024)
                mem.put("pct", ((total - avail) * 100 / total).toInt())
            }
        } catch (e: Exception) {}
        val net = JSONObject()
        val (nbRx, nbTx) = readNetRxTx()
        if (prevNetRx >= 0 && now > prevNetTime) {
            val dt = (now - prevNetTime) / 1000.0
            net.put("rxKBs", (((nbRx - prevNetRx) / 1024.0) / dt).toInt())
            net.put("txKBs", (((nbTx - prevNetTx) / 1024.0) / dt).toInt())
        }
        prevNetRx = nbRx; prevNetTx = nbTx; prevNetTime = now
        val temp = readTempC()
        val o = JSONObject().put("cpu", cpu).put("mem", mem).put("net", net)
        if (temp != null) o.put("tempC", (temp * 10).toInt() / 10.0)
        return json(o)
    }

    // ---------- schedule power ----------

    private fun apiSchedule(session: IHTTPSession?): Response {
        if (session == null || session.method == Method.GET) {
            return json(JSONObject()
                .put("reboot", Prefs.schedReboot(ctx))
                .put("dim", Prefs.schedDim(ctx))
                .put("screenOff", Prefs.schedScreenOff(ctx))
                .put("notifMuted", Prefs.notifMutedJson(ctx))
                .put("notifQuiet", Prefs.notifQuiet(ctx))
                .put("notifCritPkgs", Prefs.notifCritPkgsJson(ctx))
                .put("notifQuietBypass", Prefs.notifQuietBypassLvl(ctx))
                .put("jobs", Prefs.schedJobsJson(ctx))
                .put("log", ServerService.instance?.schedLogList(30)
                    ?: JSONArray()))
        }
        val body = String(readBody(session), utf8)
        val j = try { JSONObject(body) } catch (e: Exception) { JSONObject() }
        if (j.has("reboot")) Prefs.setSchedReboot(ctx, j.optString("reboot"))
        if (j.has("dim")) Prefs.setSchedDim(ctx, j.optString("dim"))
        if (j.has("screenOff")) Prefs.setSchedScreenOff(ctx, j.optString("screenOff"))
        if (j.has("notifMuted")) Prefs.setNotifMutedJson(ctx,
            j.optJSONArray("notifMuted")?.toString() ?: "[]")
        if (j.has("notifQuiet")) Prefs.setNotifQuiet(ctx, j.optString("notifQuiet"))
        if (j.has("notifCritPkgs")) Prefs.setNotifCritPkgsJson(ctx,
            j.optJSONArray("notifCritPkgs")?.toString() ?: "[]")
        if (j.has("notifQuietBypass")) Prefs.setNotifQuietBypassLvl(ctx,
            j.optInt("notifQuietBypass", 0))
        if (j.has("jobs")) Prefs.setSchedJobsJson(ctx,
            j.optJSONArray("jobs")?.toString() ?: "[]")
        return json(JSONObject().put("ok", true)
            .put("reboot", Prefs.schedReboot(ctx))
            .put("dim", Prefs.schedDim(ctx))
            .put("screenOff", Prefs.schedScreenOff(ctx))
            .put("jobs", Prefs.schedJobsJson(ctx)))
    }

    /** 収集メトリクスの時系列（CPU/MEM/電池）を直近N点返す */
    private fun apiSysGraph(session: IHTTPSession): Response {
        val n = param(session, "n").toIntOrNull()?.coerceIn(10, 500) ?: 120
        val pts = JSONArray()
        try {
            val lines = mutableListOf<String>()
            Collector.files().sortedBy { it.name }.forEach { f ->
                try {
                    f.bufferedReader().useLines { seq ->
                        seq.forEach { line ->
                            if (line.contains("\"metric\"") || line.contains("\"k\":\"metric\""))
                                lines.add(line)
                        }
                    }
                } catch (e: Exception) { }
            }
            val start = maxOf(0, lines.size - n)
            for (i in start until lines.size) {
                try {
                    val j = JSONObject(lines[i])
                    pts.put(JSONObject()
                        .put("t", j.optLong("at", j.optLong("time", 0)))
                        .put("cpu", j.optInt("cpuPct", -1))
                        .put("mem", j.optInt("memPct", -1))
                        .put("bat", j.optInt("bat", -1)))
                } catch (e: Exception) { }
            }
        } catch (e: Exception) { }
        return json(JSONObject().put("points", pts))
    }

    // ---------- multi-device ----------

    private fun apiDevices(session: IHTTPSession): Response {
        if (session.method == Method.GET) {
            val arr = try { JSONArray(Prefs.devicesJson(ctx)) } catch (e: Exception) { JSONArray() }
            val out = JSONArray()
            for (i in 0 until arr.length()) {
                val d = arr.optJSONObject(i) ?: continue
                out.put(JSONObject()
                    .put("name", d.optString("name"))
                    .put("url", d.optString("url"))
                    .put("user", d.optString("user"))
                    .put("hasPass", d.optString("pass").isNotEmpty()))
            }
            return json(JSONObject().put("devices", out))
        }
        val body = String(readBody(session), utf8)
        val j = try { JSONObject(body) } catch (e: Exception) { JSONObject() }
        val arr = try { JSONArray(Prefs.devicesJson(ctx)) } catch (e: Exception) { JSONArray() }
        when (j.optString("action")) {
            "add" -> {
                val name = j.optString("name").trim()
                var url = j.optString("url").trim().trimEnd('/')
                if (name.isEmpty() || url.isEmpty())
                    return jsonError(Status.BAD_REQUEST, "name/url required")
                if (!url.startsWith("http")) url = "http://$url"
                arr.put(JSONObject().put("name", name.take(30))
                    .put("url", url.take(200))
                    .put("user", j.optString("user").take(50))
                    .put("pass", j.optString("pass").take(100)))
                Prefs.setDevicesJson(ctx, arr.toString())
            }
            "del" -> {
                val i = j.optInt("index", -1)
                if (i in 0 until arr.length()) arr.remove(i)
                Prefs.setDevicesJson(ctx, arr.toString())
            }
            "status" -> return deviceStatus(arr)
        }
        return json(JSONObject().put("ok", true))
    }

    /** 登録デバイスの /api/system をBasic認証でポーリング */
    private fun deviceStatus(arr: JSONArray): Response {
        val out = JSONArray()
        for (i in 0 until arr.length()) {
            val d = arr.optJSONObject(i) ?: continue
            val base = d.optString("url").trimEnd('/')
            val item = JSONObject()
                .put("name", d.optString("name")).put("url", base)
            try {
                val req = okhttp3.Request.Builder().url("$base/api/system").get()
                val user = d.optString("user")
                val pass = d.optString("pass")
                if (user.isNotEmpty()) {
                    req.header("Authorization", "Basic " + android.util.Base64.encodeToString(
                        "$user:$pass".toByteArray(), android.util.Base64.NO_WRAP))
                }
                okhttp3.OkHttpClient().newBuilder()
                    .connectTimeout(3, java.util.concurrent.TimeUnit.SECONDS)
                    .readTimeout(3, java.util.concurrent.TimeUnit.SECONDS)
                    .build()
                    .newCall(req.build()).execute().use { resp ->
                        if (resp.isSuccessful && resp.body != null) {
                            val sys = JSONObject(resp.body!!.string())
                            item.put("ok", true)
                            item.put("device", sys.optString("device"))
                            item.put("port", sys.optInt("port"))
                            item.put("battery", sys.optJSONObject("battery"))
                            item.put("freeStorage", sys.optLong("freeStorage"))
                            item.put("totalStorage", sys.optLong("totalStorage"))
                        } else item.put("ok", false).put("error", "HTTP ${resp.code}")
                    }
            } catch (e: Exception) {
                item.put("ok", false).put("error", e.message?.take(80) ?: "unreachable")
            }
            out.put(item)
        }
        return json(JSONObject().put("devices", out))
    }

    // ---------- todo (multi-device sync) ----------

    private val todoFile get() = java.io.File(ctx.filesDir, "todo.json")

    private fun todoRead(): org.json.JSONArray {
        return try { org.json.JSONArray(todoFile.readText()) }
        catch (e: Exception) { org.json.JSONArray() }
    }

    private fun todoWrite(a: org.json.JSONArray) {
        try { todoFile.writeText(a.toString()) } catch (e: Exception) { }
    }

    private fun apiTodo(session: IHTTPSession): Response {
        if (session.method == Method.GET) {
            return json(JSONObject().put("todos", todoRead()))
        }
        val body = String(readBody(session), utf8)
        val j = try { JSONObject(body) } catch (e: Exception) { JSONObject() }
        when (j.optString("action")) {
            "set" -> todoWrite(j.optJSONArray("todos") ?: org.json.JSONArray())
            "sync" -> {
                val merged = HashMap<String, JSONObject>()
                fun addArr(a: org.json.JSONArray) {
                    for (i in 0 until a.length()) {
                        val t = a.optJSONObject(i) ?: continue
                        val id = t.optString("id")
                        if (id.isEmpty()) continue
                        val cur = merged[id]
                        if (cur == null || t.optLong("updated", 0) > cur.optLong("updated", 0))
                            merged[id] = t
                    }
                }
                addArr(todoRead())
                try {
                    val devs = org.json.JSONArray(Prefs.devicesJson(ctx))
                    for (i in 0 until devs.length()) {
                        val d = devs.optJSONObject(i) ?: continue
                        val base = d.optString("url").trimEnd('/')
                        try {
                            val req = okhttp3.Request.Builder().url("$base/api/todo").get()
                            val u = d.optString("user"); val p = d.optString("pass")
                            if (u.isNotEmpty()) req.header("Authorization", "Basic " +
                                android.util.Base64.encodeToString("$u:$p".toByteArray(),
                                    android.util.Base64.NO_WRAP))
                            okhttp3.OkHttpClient().newBuilder()
                                .connectTimeout(3, java.util.concurrent.TimeUnit.SECONDS)
                                .readTimeout(3, java.util.concurrent.TimeUnit.SECONDS)
                                .build()
                                .newCall(req.build()).execute().use { resp ->
                                    if (resp.isSuccessful && resp.body != null) {
                                        val rj = JSONObject(resp.body!!.string())
                                        addArr(rj.optJSONArray("todos") ?: org.json.JSONArray())
                                    }
                                }
                        } catch (e: Exception) { }
                    }
                } catch (e: Exception) { }
                val out = org.json.JSONArray()
                merged.values.sortedByDescending { it.optLong("updated", 0) }
                    .forEach { out.put(it) }
                todoWrite(out)
                return json(JSONObject().put("ok", true).put("todos", out))
            }
        }
        return json(JSONObject().put("ok", true).put("todos", todoRead()))
    }

    // ---------- wallpaper ----------

    private fun apiWallpaper(session: IHTTPSession): Response {
        if (session.method == Method.GET) {
            if (param(session, "img") == "1") {
                val f = File(ctx.filesDir, "wallpaper.jpg")
                if (!f.exists()) return jsonError(Status.NOT_FOUND, "no wallpaper")
                val head = ByteArray(4)
                f.inputStream().use { it.read(head, 0, 4) }
                val mime = if (head[0] == 0x89.toByte() && head[1] == 0x50.toByte())
                    "image/png" else "image/jpeg"
                return newFixedLengthResponse(Status.OK, mime,
                    FileInputStream(f), f.length())
            }
            return json(JSONObject()
                .put("hasImage", File(ctx.filesDir, "wallpaper.jpg").exists())
                .put("color", Prefs.wallColor(ctx)))
        }
        // POST: 画像バイナリ or JSON {color|clear}
        val ct = session.headers["content-type"] ?: ""
        if (ct.contains("application/json")) {
            val body = String(readBody(session), utf8)
            val j = try { JSONObject(body) } catch (e: Exception) { JSONObject() }
            if (j.optBoolean("clear")) {
                Prefs.setWallImage(ctx, "")
                Prefs.saveSettings(ctx, Prefs.deviceName(ctx), Prefs.serverPort(ctx),
                    Prefs.authEnabled(ctx), Prefs.authUser(ctx), Prefs.authPass(ctx), -1)
                File(ctx.filesDir, "wallpaper.jpg").delete()
            } else if (j.has("color")) {
                Prefs.setWallImage(ctx, "")
                File(ctx.filesDir, "wallpaper.jpg").delete()
                Prefs.saveSettings(ctx, Prefs.deviceName(ctx), Prefs.serverPort(ctx),
                    Prefs.authEnabled(ctx), Prefs.authUser(ctx), Prefs.authPass(ctx),
                    j.optInt("color", -1))
            }
            return json(JSONObject().put("ok", true))
        }
        // 画像アップロード（最大10MB）
        val bytes = readBody(session)
        if (bytes.size < 100 || bytes.size > 10 * 1024 * 1024) {
            return jsonError(Status.BAD_REQUEST, "bad image size")
        }
        try {
            val out = File(ctx.filesDir, "wallpaper.jpg")
            FileOutputStream(out).use { it.write(bytes) }
            Prefs.setWallImage(ctx, out.absolutePath)
            return json(JSONObject().put("ok", true).put("size", bytes.size))
        } catch (e: Exception) {
            return jsonError(Status.INTERNAL_ERROR, e.message ?: "save failed")
        }
    }

    // ---------- QR text inbox ----------

    private val sendToken = java.util.UUID.randomUUID().toString()
        .replace("-", "").take(20)
    private val inbox = java.util.concurrent.CopyOnWriteArrayList<JSONObject>()

    private fun sendUrl(): String = "http://${localIp()}:${port}/send?t=$sendToken"

    private fun serveSend(): Response {
        val html = """<!DOCTYPE html><html><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>テキスト送信</title>
<style>body{font-family:sans-serif;max-width:480px;margin:24px auto;padding:0 12px}
textarea{width:100%;height:140px;font-size:16px;padding:8px;box-sizing:border-box}
button{font-size:18px;padding:10px 24px;margin-top:8px}</style></head><body>
<h3>タブレットへテキスト送信</h3>
<textarea id="t" placeholder="送信するテキスト"></textarea><br>
<button onclick="send()">送信</button>
<div id="r" style="margin-top:12px"></div>
<script>
async function send(){
  const text=document.getElementById('t').value;
  if(!text) return;
  const r=await fetch('/api/inbox?t=$sendToken',{method:'POST',
    headers:{'Content-Type':'application/json'},body:JSON.stringify({text})});
  document.getElementById('r').textContent = r.ok ? '送信しました' : '失敗しました';
  if(r.ok) document.getElementById('t').value='';
}
</script></body></html>"""
        return newFixedLengthResponse(Status.OK, "text/html; charset=utf-8", html)
    }

    private fun apiInboxGet(session: IHTTPSession): Response {
        val since = param(session, "since").toLongOrNull() ?: 0L
        val arr = org.json.JSONArray()
        inbox.filter { it.optLong("id", 0) > since }
            .sortedBy { it.optLong("id", 0) }
            .forEach { arr.put(it) }
        return json(JSONObject().put("list", arr))
    }

    private fun apiInboxPost(session: IHTTPSession): Response {
        if (param(session, "t") != sendToken) {
            return jsonError(Status.FORBIDDEN, "bad token")
        }
        val body = String(readBody(session), utf8)
        val j = try { JSONObject(body) } catch (e: Exception) { JSONObject() }
        val text = j.optString("text", "").trim()
        if (text.isEmpty() || text.length > 10000) {
            return jsonError(Status.BAD_REQUEST, "text required")
        }
        val id = System.currentTimeMillis()
        inbox.add(JSONObject()
            .put("id", id).put("text", text).put("at", id))
        while (inbox.size > 100) inbox.removeAt(0)
        try {
            Quake.notify(ctx, I18n.t(ctx, "テキスト受信"), text.take(80))
        } catch (e: Exception) { }
        return json(JSONObject().put("ok", true).put("id", id))
    }

    // ---------- QR code ----------

    private fun localIp(): String = try {
        val wm = ctx.applicationContext
            .getSystemService(Context.WIFI_SERVICE) as android.net.wifi.WifiManager
        @Suppress("DEPRECATION")
        val ip = wm.dhcpInfo.ipAddress
        String.format("%d.%d.%d.%d",
            ip and 0xff, ip shr 8 and 0xff, ip shr 16 and 0xff, ip shr 24 and 0xff)
    } catch (e: Exception) { "127.0.0.1" }

    private fun apiQr(session: IHTTPSession): Response {
        val what = param(session, "what")
        val url = when {
            what == "send" -> sendUrl()
            // タブレット→スマホ共有: QRに/shareページのURLを埋め込む
            what == "shareurl" -> {
                val u = param(session, "data").take(500)
                "http://${localIp()}:${port}/share?t=$sendToken&k=url&text=" +
                    URLEncoder.encode(u, "UTF-8")
            }
            what == "sharetext" -> {
                val t = param(session, "data").take(800)
                "http://${localIp()}:${port}/share?t=$sendToken&k=text&text=" +
                    URLEncoder.encode(t, "UTF-8")
            }
            what == "custom" -> param(session, "data").take(1000).ifEmpty { " " }
            else -> "http://${localIp()}:${port}/"
        }
        return try {
            val size = 400
            val matrix = com.google.zxing.qrcode.QRCodeWriter().encode(
                url, com.google.zxing.BarcodeFormat.QR_CODE, size, size,
                mapOf(com.google.zxing.EncodeHintType.MARGIN to 2)
            )
            val bmp = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
            for (x in 0 until size) {
                for (y in 0 until size) {
                    bmp.setPixel(x, y, if (matrix[x, y]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt())
                }
            }
            val out = ByteArrayOutputStream()
            bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
            val bytes = out.toByteArray()
            newFixedLengthResponse(Status.OK, "image/png",
                ByteArrayInputStream(bytes), bytes.size.toLong())
        } catch (e: Exception) {
            jsonError(Status.INTERNAL_ERROR, "qr failed")
        }
    }

    // ---------- app launch ----------

    private val appIconCache = HashMap<String, String>()

    private fun appIconDataUrl(ri: android.content.pm.ResolveInfo): String {
        val pkg = ri.activityInfo.packageName
        appIconCache[pkg]?.let { return it }
        val url = try {
            val d = ri.loadIcon(ctx.packageManager)
            val size = 96
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            d.setBounds(0, 0, size, size)
            d.draw(c)
            val bos = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 100, bos)
            "data:image/png;base64," + Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP)
        } catch (e: Exception) { "" }
        appIconCache[pkg] = url
        return url
    }

    private fun apiApps(): Response {
        val pm = ctx.packageManager
        val intent = android.content.Intent(
            android.content.Intent.ACTION_MAIN
        ).addCategory(android.content.Intent.CATEGORY_LAUNCHER)
        val arr = JSONArray()
        try {
            pm.queryIntentActivities(intent, 0)
                .filter { it.activityInfo.packageName != ctx.packageName }
                .sortedBy { it.loadLabel(pm).toString().lowercase() }
                .forEach { ri ->
                    arr.put(JSONObject()
                        .put("pkg", ri.activityInfo.packageName)
                        .put("label", ri.loadLabel(pm).toString())
                        .put("icon", appIconDataUrl(ri)))
                }
        } catch (e: Exception) { }
        return json(JSONObject().put("apps", arr))
    }

    private fun apiLaunch(session: IHTTPSession): Response {
        val pkg = param(session, "pkg")
        if (pkg.isEmpty()) return jsonError(Status.BAD_REQUEST, "pkg required")
        return try {
            val intent = ctx.packageManager.getLaunchIntentForPackage(pkg)
                ?: return jsonError(Status.NOT_FOUND, "no launch intent")
            intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(intent)
            try {
                Collector.event("app", JSONObject().put("op", "launch").put("pkg", pkg))
            } catch (e: Exception) { }
            json(JSONObject().put("ok", true))
        } catch (e: Exception) {
            jsonError(Status.INTERNAL_ERROR, e.message ?: "launch failed")
        }
    }

    // ---------- screen share (su screencap / input) ----------

    private fun suExec(cmd: String, timeoutMs: Long = 10_000): Pair<Int, ByteArray> {
        val p = ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start()
        val bytes = java.io.ByteArrayOutputStream()
        val reader = Thread {
            try {
                p.inputStream.use { input ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        bytes.write(buf, 0, n)
                    }
                }
            } catch (e: Exception) { }
        }
        reader.isDaemon = true
        reader.start()
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (!procAlive(p)) break
            Thread.sleep(50)
        }
        if (procAlive(p)) {
            try { p.destroy() } catch (e: Exception) { }
        }
        reader.join(2000)
        val code = try { p.exitValue() } catch (e: Exception) { -1 }
        return code to bytes.toByteArray()
    }

    private fun apiScreen(): Response {
        return try {
            val (code, png) = suExec("screencap -p", 8000)
            if (code == 0 && png.size > 100 && png[0] == 0x89.toByte()) {
                newFixedLengthResponse(Status.OK, "image/png",
                    ByteArrayInputStream(png), png.size.toLong())
            } else {
                jsonError(Status.FORBIDDEN,
                    "画面取得に失敗しました（su権限が必要です）。Magiskでこのアプリにrootを許可してください。")
            }
        } catch (e: Exception) {
            jsonError(Status.INTERNAL_ERROR,
                "su が利用できません: ${e.message}")
        }
    }

    private fun apiInput(session: IHTTPSession): Response {
        val body = String(readBody(session), utf8)
        return try {
            val j = JSONObject(body)
            val action = j.optString("action")
            val cmd = when (action) {
                "tap" -> "input tap ${j.optInt("x")} ${j.optInt("y")}"
                "swipe" -> "input swipe ${j.optInt("x1")} ${j.optInt("y1")} " +
                    "${j.optInt("x2")} ${j.optInt("y2")} ${j.optInt("dur", 200)}"
                "text" -> {
                    val t = j.optString("text")
                        .replace(" ", "%s").replace("'", "'\\''")
                    "input text \"$t\""
                }
                "key" -> "input keyevent ${j.optString("key")}"
                else -> return jsonError(Status.BAD_REQUEST, "bad action")
            }
            val (code, out) = suExec(cmd, 5000)
            if (code == 0) json(JSONObject().put("ok", true))
            else jsonError(Status.INTERNAL_ERROR,
                "input failed: " + String(out).take(200))
        } catch (e: Exception) {
            jsonError(Status.INTERNAL_ERROR, e.message ?: "input failed")
        }
    }

    // ---------- task manager ----------

    // プロセス毎CPU%計算用の前回値（pid -> (jiffies, 時刻ms)）
    private val prevProcCpu = HashMap<Int, Pair<Long, Long>>()

    /** /proc/pid/stat から utime+stime(jiffies) を取得 */
    private fun procJiffies(pid: Int): Long? {
        return try {
            val s = File("/proc/$pid/stat").readText()
            val rparen = s.lastIndexOf(')')
            if (rparen < 0) return null
            val f = s.substring(rparen + 2).split(" ")
            // f[11]=utime(14), f[12]=stime(15)（statの3列目から数えて）
            (f.getOrNull(11)?.toLongOrNull() ?: 0L) +
                (f.getOrNull(12)?.toLongOrNull() ?: 0L)
        } catch (e: Exception) { null }
    }

    /** 前回呼び出しからのCPU%（1コア=100%基準）を返す */
    private fun procCpuPct(pid: Int): Double {
        val j = procJiffies(pid) ?: return -1.0
        val now = System.currentTimeMillis()
        val prev = synchronized(prevProcCpu) { prevProcCpu[pid] }
        synchronized(prevProcCpu) { prevProcCpu[pid] = j to now }
        if (prev == null || now <= prev.second) return -1.0
        val dj = j - prev.first
        val dt = (now - prev.second) / 1000.0
        if (dj < 0 || dt <= 0) return 0.0
        return dj / (dt * 100.0) * 100.0  // CLK_TCK=100想定
    }

    /** プロセス詳細（stat/status/cmdline） */
    private fun apiProcDetail(session: IHTTPSession): Response {
        val pid = param(session, "pid").toIntOrNull()
            ?: return jsonError(Status.BAD_REQUEST, "pid required")
        if (pid == android.os.Process.myPid()) {
            // 自プロセスも許可（詳細表示のみ）
        }
        return try {
            val j = JSONObject().put("pid", pid)
            try {
                val st = File("/proc/$pid/stat").readText()
                val rparen = st.lastIndexOf(')')
                if (rparen >= 0) {
                    val name = st.substring(st.indexOf('(') + 1, rparen)
                    val f = st.substring(rparen + 2).split(" ")
                    j.put("name", name)
                        .put("state", f.getOrNull(0) ?: "?")
                        .put("ppid", f.getOrNull(1)?.toIntOrNull() ?: -1)
                        .put("threads", f.getOrNull(17)?.toIntOrNull() ?: -1)
                        .put("cpuJiffies", procJiffies(pid) ?: -1)
                }
            } catch (e: Exception) { }
            try {
                File("/proc/$pid/status").readLines().forEach { l ->
                    val k = l.substringBefore(':').trim()
                    val v = l.substringAfter(':', "").trim()
                    when (k) {
                        "VmSize" -> j.put("vmSize", v)
                        "VmRSS" -> j.put("vmRss", v)
                        "State" -> if (!j.has("state")) j.put("state", v)
                    }
                }
            } catch (e: Exception) { }
            try {
                val cmd = File("/proc/$pid/cmdline").readBytes()
                    .toString(Charsets.UTF_8).replace("\u0000", " ").trim()
                if (cmd.isNotEmpty()) j.put("cmdline", cmd)
            } catch (e: Exception) { }
            json(j)
        } catch (e: Exception) {
            jsonError(Status.NOT_FOUND, "process gone")
        }
    }

    private fun apiProcs(): Response {
        // suで全プロセス取得を試行（kernel threadはRSS=0で除外）
        try {
            val (code, out) = suExec("ps", 8000)
            if (code == 0) {
                val arr = JSONArray()
                String(out).lineSequence().forEach { line ->
                    val t = line.trim().split(Regex("\\s+"))
                    // USER PID PPID VSIZE RSS WCHAN PC NAME ...
                    if (t.size >= 8 && t[0] != "USER") {
                        val rss = t[4].toLongOrNull() ?: 0L
                        if (rss <= 0) return@forEach
                        // USER PID PPID VSIZE RSS WCHAN PC STAT NAME
                        val name = t.drop(8).joinToString(" ")
                        arr.put(JSONObject()
                            .put("user", t[0]).put("pid", t[1].toIntOrNull() ?: 0)
                            .put("name", name).put("memKB", rss)
                            .put("imp", -1).put("pkg", ""))
                    }
                }
                val sorted = (0 until arr.length()).map { arr.getJSONObject(it) }
                    .sortedByDescending { it.optLong("memKB") }
                val res = JSONArray()
                sorted.take(100).forEach {
                    it.put("cpuPct", procCpuPct(it.optInt("pid")))
                    res.put(it)
                }
                return json(JSONObject().put("procs", res).put("su", true))
            }
        } catch (e: Exception) { }
        // フォールバック: 自アプリのプロセスのみ
        return try {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE)
                as android.app.ActivityManager
            val procs = am.runningAppProcesses ?: emptyList()
            val pids = procs.map { it.pid }.toIntArray()
            val memInfo = try { am.getProcessMemoryInfo(pids) } catch (e: Exception) { null }
            val arr = JSONArray()
            procs.forEachIndexed { i, p ->
                val kb = memInfo?.getOrNull(i)?.totalPss?.toLong() ?: 0L
                arr.put(JSONObject()
                    .put("pid", p.pid)
                    .put("name", p.processName)
                    .put("pkg", p.pkgList?.firstOrNull() ?: "")
                    .put("imp", p.importance)
                    .put("memKB", kb))
            }
            val sorted = (0 until arr.length()).map { arr.getJSONObject(it) }
                .sortedByDescending { it.optLong("memKB") }
            val out = JSONArray()
            sorted.take(80).forEach {
                it.put("cpuPct", procCpuPct(it.optInt("pid")))
                out.put(it)
            }
            json(JSONObject().put("procs", out).put("su", false))
        } catch (e: Exception) {
            jsonError(Status.INTERNAL_ERROR, e.message ?: "proc list failed")
        }
    }

    private fun apiKill(session: IHTTPSession): Response {
        val pid = param(session, "pid").toIntOrNull()
            ?: return jsonError(Status.BAD_REQUEST, "pid required")
        // 自アプリは殺さない
        if (pid == android.os.Process.myPid()) {
            return jsonError(Status.FORBIDDEN, "cannot kill self")
        }
        return try {
            // /proc/pid/cmdline からプロセス名→パッケージ名を取得
            val pkg = try {
                val (_, cb) = suExec("cat /proc/$pid/cmdline", 5000)
                String(cb).split("\u0000").firstOrNull { it.isNotBlank() }
                    ?.substringBefore(":")
            } catch (e: Exception) { null }
            if (pkg.isNullOrBlank()) {
                return jsonError(Status.FORBIDDEN, "プロセス情報を取得できません（su必要）")
            }
            // インストール済みパッケージのみforce-stop許可（systemプロセスは拒否）
            try {
                ctx.packageManager.getPackageInfo(pkg, 0)
            } catch (e: android.content.pm.PackageManager.NameNotFoundException) {
                return jsonError(Status.FORBIDDEN, "$pkg はアプリではありません")
            }
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE)
                as android.app.ActivityManager
            am.killBackgroundProcesses(pkg)
            try { suExec("am force-stop $pkg", 8000) } catch (e: Exception) { }
            json(JSONObject().put("ok", true).put("pkg", pkg))
        } catch (e: Exception) {
            jsonError(Status.INTERNAL_ERROR, e.message ?: "kill failed")
        }
    }

    private fun apiBrowser(session: IHTTPSession): Response {
        val url = param(session, "url")
        if (url.isBlank() || !(url.startsWith("http://") || url.startsWith("https://"))) {
            return jsonError(Status.BAD_REQUEST, "url (http/https) required")
        }
        return try {
            val i = android.content.Intent(android.content.Intent.ACTION_VIEW,
                android.net.Uri.parse(url))
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(i)
            try { Collector.event("app", JSONObject().put("op", "browse")) } catch (e: Exception) { }
            json(JSONObject().put("ok", true))
        } catch (e: Exception) {
            jsonError(Status.INTERNAL_ERROR, e.message ?: "no browser")
        }
    }

    // ---------- tablet window state ----------

    private fun apiWindows(): Response {
        val tabs = try {
            MainActivity.instance?.snapshotOpenWindows() ?: emptyList()
        } catch (e: Exception) { emptyList() }
        val arr = JSONArray()
        tabs.forEach { arr.put(it) }
        val names = JSONObject()
        MainActivity.webWindowMap.forEach { (k, v) -> names.put(k.toString(), v) }
        return json(JSONObject().put("tabs", arr).put("map", names))
    }

    // ---------- python (Alpine) ----------

    private val pyProcs = mutableMapOf<String, Process>()

    /** Alpine内でコマンドを実行し出力を返す（専用プロセス・長時間可） */
    private fun runAlpine(cmd: String, timeoutMs: Long): Pair<Int, String> {
        val p = LinuxManager.shellBuilder(ctx, cmd).start()
        val out = ByteArrayOutputStream()
        val t = Thread {
            try { p.inputStream.copyTo(out) } catch (e: Exception) { }
        }
        t.isDaemon = true
        t.start()
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline && procAlive(p)) Thread.sleep(100)
        if (procAlive(p)) { try { p.destroy() } catch (e: Exception) { } }
        t.join(2000)
        val code = try { p.exitValue() } catch (e: Exception) { -1 }
        return code to out.toString()
    }

    private fun apiPyCheck(): Response {
        if (!LinuxManager.isInstalled(ctx)) {
            return json(JSONObject().put("installed", false))
        }
        return try {
            val (code, out) = runAlpine("python3 --version 2>&1", 15_000)
            json(JSONObject()
                .put("installed", true)
                .put("ok", code == 0)
                .put("version", out.trim().take(80))
                .put("linux", LinuxManager.version(ctx)))
        } catch (e: Exception) {
            jsonError(Status.INTERNAL_ERROR, e.message ?: "check failed")
        }
    }

    private fun apiPySetup(session: IHTTPSession): Response {
        if (!LinuxManager.isInstalled(ctx)) {
            return jsonError(Status.BAD_REQUEST, "Alpine Linux が未インストールです")
        }
        val body = String(readBody(session), utf8)
        val pkg = try { JSONObject(body).optString("pkg") } catch (e: Exception) { "" }
        val mode = try { JSONObject(body).optString("mode", "apk") } catch (e: Exception) { "apk" }
        if (!pkg.matches(Regex("^[A-Za-z0-9_.+\\- ]{1,200}$"))) {
            return jsonError(Status.BAD_REQUEST, "bad pkg")
        }
        val apkCmd = if (mode == "pip")
            "pip3 install --break-system-packages --no-cache-dir $pkg"
        else "apk add --no-cache $pkg"
        return try {
            // apkはproot(fake root)下でDB書き込み/chownに失敗するため、
            // su(実root)が使える場合はそちらで実行する
            var code = -1
            var out = ""
            if (mode != "pip") {
                val hasSu = try {
                    suExec("id -u", 5000).first == 0
                } catch (e: Exception) { false }
                if (hasSu) {
                    val args = LinuxManager.prootCommand(ctx, apkCmd)
                    val quoted = args.joinToString(" ") {
                        "'" + it.replace("'", "'\\''") + "'"
                    }
                    val env = "PROOT_TMP_DIR='${LinuxManager.tmpDir(ctx).absolutePath}' " +
                        "HOME=/root PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"
                    val r = suExec("$env $quoted", 270_000)
                    code = r.first
                    out = String(r.second)
                    // suでroot所有になったrootfsをアプリ所有に戻す
                    // （アプリ(uid)から読めなくなるのを防ぐ）
                    if (code == 0) {
                        val uid = android.os.Process.myUid()
                        val rf = LinuxManager.rootfsDir(ctx).absolutePath
                        try {
                            suExec("chown -R $uid:$uid '$rf'", 60_000)
                        } catch (e: Exception) { }
                        // suで作られたファイルはSELinuxカテゴリが欠け、
                        // アプリ(uid)から実行/読込がPermission deniedになる。
                        // filesDirのコンテキストをrootfs全体に再帰適用して修復
                        try {
                            val q = { s: String -> "'" + s.replace("'", "'\\''") + "'" }
                            val fd = ctx.filesDir.absolutePath
                            suExec("CTX=\$(ls -Zd ${q(fd)} | cut -d' ' -f1); " +
                                "[ -n \"\$CTX\" ] && chcon -R \"\$CTX\" ${q(rf)}; true",
                                180_000)
                        } catch (e: Exception) { }
                    }
                }
            }
            if (code < 0) {
                val r = runAlpine(apkCmd, 270_000)
                code = r.first
                out = r.second
            }
            json(JSONObject().put("ok", code == 0)
                .put("code", code).put("out", out.takeLast(4000)))
        } catch (e: Exception) {
            jsonError(Status.INTERNAL_ERROR, e.message ?: "setup failed")
        }
    }

    // ---------- X11 (Xvfb + x11vnc for tkinter etc.) ----------

    @Volatile private var x11Proc: Process? = null

    /** 127.0.0.1:5901 (x11vnc) に接続できるか。wrapper死後も残る常駐を正しく検出する */
    private fun x11VncAlive(): Boolean = try {
        java.net.Socket().use { s ->
            s.connect(java.net.InetSocketAddress("127.0.0.1", 5901), 300)
            true
        }
    } catch (e: Exception) { false }

    private fun ensureX11() {
        val p = x11Proc
        if ((p != null && procAlive(p)) || x11VncAlive()) return
        // Xvfbは/tmpにロック/ソケットを作るため実root(su)で起動する。
        // 既に :99 のXサーバー(前回の残り等)がいればXvfbは起動せずx11vncだけ繋ぐ。
        // -noshm: カーネルがSysV shm未対応のためMIT-SHMを無効化しないとx11vncが落ちる
        // pidofで実際にXvfbが生きているか判定（staleなlock/ソケットだけ残るケース対策）
        val inner = "if ! pidof Xvfb >/dev/null 2>&1; then " +
            "rm -f /tmp/.X99-lock /tmp/.X11-unix/X99; " +
            "Xvfb :99 -ac -screen 0 1280x800x24 >/sdcard/.xvfb.log 2>&1 & " +
            "sleep 1; fi; " +
            "x11vnc -localhost -display :99 -rfbport 5901 " +
            "-forever -shared -nopw -xkb -noshm >/sdcard/.x11vnc.log 2>&1 & wait"
        val args = LinuxManager.prootCommand(ctx, inner)
        val quoted = args.joinToString(" ") {
            "'" + it.replace("'", "'\\''") + "'"
        }
        val env = "PROOT_TMP_DIR='${LinuxManager.tmpDir(ctx).absolutePath}' " +
            "HOME=/root PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"
        val np = try {
            ProcessBuilder("su", "-c", "$env $quoted")
                .redirectErrorStream(true).start()
        } catch (e: Exception) { return }
        x11Proc = np
        Thread {
            try { np.inputStream.copyTo(ByteArrayOutputStream()) } catch (e: Exception) { }
        }.apply { isDaemon = true }.start()
        // Xvfb+x11vncの準備完了を待つ（最大15秒）。
        // x11vncが5901でLISTENし始めた= Xディスプレイ接続済み、が確実な準備完了判定
        val sock = java.io.File(LinuxManager.rootfsDir(ctx), "tmp/.X11-unix/X99")
        val dl = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < dl && !x11VncAlive() && procAlive(np)) {
            Thread.sleep(200)
        }
        // x11vncが間に合わなくてもXvfbソケットがあれば続行（X11アプリは動く）
        val dl2 = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < dl2 && !sock.exists() && procAlive(np)) {
            Thread.sleep(200)
        }
    }

    private fun apiPyX11(): Response {
        val p = x11Proc
        return json(JSONObject().put("running", x11VncAlive() || (p != null && procAlive(p)))
            .put("display", ":99").put("vncPort", 5901))
    }

    private fun apiPyX11Stop(session: IHTTPSession): Response {
        val p = x11Proc
        x11Proc = null
        if (p != null) { try { p.destroy() } catch (e: Exception) { } }
        // proot/su終了後も残る可能性のあるXvfb/x11vncを掃除
        try {
            suExec("pkill -f 'Xvfb :99'; pkill x11vnc; true", 5000)
        } catch (e: Exception) { }
        return json(JSONObject().put("ok", true))
    }

    // ---------- desktop shortcuts ----------

    private fun shortcutJson(): JSONArray = try {
        JSONArray(Prefs.shortcuts(ctx))
    } catch (e: Exception) { JSONArray() }

    private fun apiShortcutList(): Response {
        return json(JSONObject().put("shortcuts", shortcutJson()))
    }

    private fun apiShortcutAdd(session: IHTTPSession): Response {
        val body = String(readBody(session), utf8)
        val label = try { JSONObject(body).optString("label") } catch (e: Exception) { "" }
        val type = try { JSONObject(body).optString("type") } catch (e: Exception) { "" }
        val target = try { JSONObject(body).optString("target") } catch (e: Exception) { "" }
        val cleanLabel = label.trim().take(40)
        if (cleanLabel.isEmpty()) return jsonError(Status.BAD_REQUEST, "label required")
        if (type != "py" && type != "sh" && type != "quake") {
            return jsonError(Status.BAD_REQUEST, "type must be py, sh or quake")
        }
        val cleanTarget = target.trim()
        if (cleanTarget.isNotEmpty() && (cleanTarget.length > 500 ||
            cleanTarget.contains('\n') || cleanTarget.contains('\r'))) {
            return jsonError(Status.BAD_REQUEST, "bad target")
        }
        if (type != "quake" && cleanTarget.isEmpty()) {
            return jsonError(Status.BAD_REQUEST, "bad target")
        }
        if (type == "py" &&
            (!cleanTarget.matches(Regex("^[A-Za-z0-9_./\\-]+\\.py$")) || cleanTarget.contains(".."))) {
            return jsonError(Status.BAD_REQUEST, "py target must be /sdcard内の.py")
        }
        val arr = shortcutJson()
        if (arr.length() >= 30) return jsonError(Status.BAD_REQUEST, "too many shortcuts")
        arr.put(JSONObject().put("label", cleanLabel).put("type", type).put("target", cleanTarget))
        Prefs.setShortcuts(ctx, arr.toString())
        return json(JSONObject().put("ok", true).put("index", arr.length() - 1))
    }

    private fun apiShortcutDelete(session: IHTTPSession): Response {
        val body = String(readBody(session), utf8)
        val idx = try { JSONObject(body).optInt("idx", -1) } catch (e: Exception) { -1 }
        val arr = shortcutJson()
        if (idx < 0 || idx >= arr.length()) {
            return jsonError(Status.BAD_REQUEST, "bad idx")
        }
        val next = JSONArray()
        for (i in 0 until arr.length()) if (i != idx) next.put(arr.get(i))
        Prefs.setShortcuts(ctx, next.toString())
        return json(JSONObject().put("ok", true))
    }

    // ---------- power saving (CPU governor via su) ----------

    private fun applyPowerSaver(enabled: Boolean) {
        val gov = if (enabled) "powersave" else "interactive"
        try {
            suExec("for c in /sys/devices/system/cpu/cpu[0-9]*/cpufreq/scaling_governor; " +
                "do echo $gov > \$c 2>/dev/null; done; true", 10_000)
        } catch (e: Exception) { }
    }

    private fun apiPower(session: IHTTPSession?): Response {
        if (session == null) {
            return json(JSONObject().put("saver", Prefs.powerSaver(ctx)))
        }
        val body = String(readBody(session), utf8)
        val mode = try { JSONObject(body).optString("mode") } catch (e: Exception) { "" }
        if (mode != "saver" && mode != "normal") {
            return jsonError(Status.BAD_REQUEST, "mode must be saver or normal")
        }
        val enabled = mode == "saver"
        Prefs.setPowerSaver(ctx, enabled)
        applyPowerSaver(enabled)
        return json(JSONObject().put("ok", true).put("saver", enabled))
    }

    // ---------- battery ----------

    private fun apiBattery(session: IHTTPSession?): Response {
        if (session == null || session.method == Method.GET) {
            val j = Battery.read()
            j.put("alertLevel", Prefs.batteryAlertLevel(ctx))
            return json(j)
        }
        val body = String(readBody(session), utf8)
        val level = try { JSONObject(body).optInt("level", -1) } catch (e: Exception) { -1 }
        if (level !in 0..100) return jsonError(Status.BAD_REQUEST, "level must be 0-100 (0=off)")
        Prefs.setBatteryAlertLevel(ctx, level)
        return json(JSONObject().put("ok", true).put("alertLevel", level))
    }

    // ---------- earthquake ----------

    private fun apiQuake(session: IHTTPSession?): Response {
        if (session == null || session.method == Method.GET) {
            val j = JSONObject()
                .put("enabled", Prefs.quakeEnabled(ctx))
                .put("eewSound", Prefs.quakeEewSound(ctx))
                .put("eewVoice", Prefs.quakeEewVoice(ctx))
                .put("scaleVoice", Prefs.quakeScaleVoice(ctx))
                .put("scaleMin", Prefs.quakeScaleMin(ctx))
                .put("eewRegions", Prefs.quakeEewRegions(ctx))
                .put("region", Prefs.region(ctx))
                .put("ws", P2P.connected)
                .put("wsStale", P2P.stale())
                .put("last", Quake.lastReport ?: JSONObject.NULL)
                .put("recent", Quake.recentReports)
                .put("pollAt", Quake.lastFetchAt)
                .put("pollErr", Quake.lastFetchErr ?: JSONObject.NULL)
                .put("pollCount", Quake.lastFetchCount)
                .put("alertLvl", Prefs.quakeAlertLvl(ctx))
                .put("autoBackup", Prefs.quakeAutoBackup(ctx))
            return json(j)
        }
        val body = String(readBody(session), utf8)
        val j = try { JSONObject(body) } catch (e: Exception) { JSONObject() }
        if (j.has("enabled")) {
            val enabled = j.optBoolean("enabled", true)
            Prefs.setQuakeEnabled(ctx, enabled)
        }
        if (j.has("eewSound")) {
            Prefs.setQuakeEewSound(ctx, j.optBoolean("eewSound", true))
        }
        if (j.has("eewRegions")) {
            Prefs.setQuakeEewRegions(ctx, j.optString("eewRegions"))
        }
        if (j.has("eewVoice")) {
            Prefs.setQuakeEewVoice(ctx, j.optBoolean("eewVoice", true))
        }
        if (j.has("scaleVoice")) {
            Prefs.setQuakeScaleVoice(ctx, j.optBoolean("scaleVoice", true))
        }
        if (j.has("scaleMin")) {
            Prefs.setQuakeScaleMin(ctx, j.optInt("scaleMin", 3))
        }
        if (j.has("region")) {
            Prefs.setRegion(ctx, j.optString("region"))
        }
        if (j.has("alertLvl")) {
            Prefs.setQuakeAlertLvl(ctx, j.optInt("alertLvl", 0))
        }
        if (j.has("autoBackup")) {
            Prefs.setQuakeAutoBackup(ctx, j.optBoolean("autoBackup", false))
        }
        // 居住地域が日本以外の場合はEEWを強制OFF
        if (Prefs.region(ctx) != "JP") {
            if (j.optBoolean("eewSound", false)) Prefs.setQuakeEewSound(ctx, false)
            if (j.optBoolean("eewVoice", false)) Prefs.setQuakeEewVoice(ctx, false)
            if (j.optBoolean("scaleVoice", false)) Prefs.setQuakeScaleVoice(ctx, false)
        }
        return json(JSONObject()
            .put("ok", true)
            .put("enabled", Prefs.quakeEnabled(ctx))
            .put("eewSound", Prefs.quakeEewSound(ctx))
            .put("eewVoice", Prefs.quakeEewVoice(ctx))
            .put("scaleVoice", Prefs.quakeScaleVoice(ctx))
            .put("scaleMin", Prefs.quakeScaleMin(ctx))
            .put("eewRegions", Prefs.quakeEewRegions(ctx))
            .put("region", Prefs.region(ctx)))
    }

    private fun apiLang(session: IHTTPSession?): Response {
        if (session != null && session.method == Method.POST) {
            val body = String(readBody(session), utf8)
            val j = try { JSONObject(body) } catch (e: Exception) { JSONObject() }
            j.optString("lang").takeIf { it.isNotEmpty() }?.let { Prefs.setLang(ctx, it) }
        }
        return json(JSONObject().put("lang", Prefs.lang(ctx)))
    }

    // ---------- data collector ----------

    private fun apiCollector(session: IHTTPSession): Response {
        if (session.method == Method.GET) {
            val st = Collector.status()
            st.put("clientIp", session.remoteIpAddress ?: "")
            st.put("trashDays", Prefs.trashAutoDays(ctx))
            return json(st)
        }
        val body = String(readBody(session), utf8)
        val j = try { JSONObject(body) } catch (e: Exception) { JSONObject() }
        if (j.has("enabled")) {
            Prefs.setCollectEnabled(ctx, j.optBoolean("enabled"))
        }
        if (j.has("url")) {
            Prefs.setCollectUrl(ctx, j.optString("url"))
        }
        if (j.has("sec")) {
            Prefs.setCollectSec(ctx, j.optInt("sec", 60))
        }
        if (j.has("trashDays")) {
            Prefs.setTrashAutoDays(ctx, j.optInt("trashDays", 0))
        }
        when (j.optString("action")) {
            "upload" -> Collector.uploadNow()
            "sample" -> {
                // 計測間隔を無視して1件だけ即時記録（動作確認用）
                try {
                    val b = Battery.read()
                    Collector.event("metric", JSONObject()
                        .put("bat", b.optInt("level", -1))
                        .put("batTemp", b.optDouble("temp", -1.0))
                        .put("manual", true))
                } catch (e: Exception) { }
            }
        }
        return json(Collector.status())
    }

    private fun apiCollectorFile(session: IHTTPSession): Response {
        val name = param(session, "name")
        val f = Collector.fileByName(name)
            ?: return jsonError(Status.NOT_FOUND, "not found")
        val r = newFixedLengthResponse(Status.OK, "application/x-ndjson",
            FileInputStream(f), f.length())
        r.addHeader("Content-Disposition",
            "attachment; filename=\"$name\"")
        return r
    }

    private fun apiCollectorClear(): Response {
        Collector.clear()
        return json(JSONObject().put("ok", true))
    }

    // 収集データ全ファイルをZIPで一括ダウンロード
    private fun apiCollectorZip(): Response {
        val files = Collector.files()
        if (files.isEmpty()) return jsonError(Status.NOT_FOUND, "no data")
        val tmp = File(ctx.cacheDir, "collector_${System.currentTimeMillis()}.zip")
        return try {
            ZipOutputStream(FileOutputStream(tmp).buffered()).use { zos ->
                val buf = ByteArray(64 * 1024)
                files.forEach { f ->
                    zos.putNextEntry(ZipEntry(f.name))
                    f.inputStream().use { input ->
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            zos.write(buf, 0, n)
                        }
                    }
                    zos.closeEntry()
                }
            }
            val r = newFixedLengthResponse(Status.OK, "application/zip",
                FileInputStream(tmp), tmp.length())
            r.addHeader("Content-Disposition",
                "attachment; filename=\"collector-data.zip\"")
            tmp.delete()
            r
        } catch (e: Exception) {
            tmp.delete()
            jsonError(Status.INTERNAL_ERROR, e.message ?: "zip failed")
        }
    }

    // ---------- Google login (device flow) ----------

    private fun apiGoogleStart(session: IHTTPSession): Response {
        if (!GoogleAuth.enabled()) return jsonError(Status.NOT_FOUND, "google login disabled")
        val body = String(readBody(session), utf8)
        val j = try { JSONObject(body) } catch (e: Exception) { JSONObject() }
        var purpose = j.optString("purpose", "login")
        if (purpose.startsWith("link:")) {
            val target = purpose.substringAfter(":")
            val me = sessionUser(session)
            if (me == null || (me.name != target && me.role != "admin")) {
                return jsonError(Status.FORBIDDEN, "login required")
            }
        } else if (purpose != "setup") {
            purpose = "login"
        }
        val r = GoogleAuth.start(purpose)
            ?: return jsonError(Status.SERVICE_UNAVAILABLE, "google unreachable")
        return json(r)
    }

    // ---------- Google Web OAuth（サイト経由・コード入力不要） ----------

    private fun htmlPage(title: String, body: String): Response =
        newFixedLengthResponse(Status.OK, "text/html; charset=utf-8",
            "<!DOCTYPE html><html lang=\"ja\"><head><meta charset=\"utf-8\">" +
                "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
                "<title>$title</title><style>body{font-family:sans-serif;max-width:480px;" +
                "margin:60px auto;padding:0 16px;color:#333}a{color:#0067C0}</style></head>" +
                "<body>$body</body></html>")

    private fun apiGoogleWebStart(session: IHTTPSession): Response {
        if (!GoogleAuth.webEnabled()) {
            return htmlPage("SevTabOS", "<h3>Googleログイン（Web）は未設定です</h3>" +
                "<p>サーバーにWEB用OAuthクライアントが設定されていません。</p>")
        }
        val purpose = session.parameters["purpose"]?.firstOrNull() ?: "login"
        val host = session.headers["host"] ?: return htmlPage("SevTabOS",
            "<h3>ホストを取得できません</h3>")
        val r = GoogleAuth.webBegin(purpose, host)
            ?: return htmlPage("SevTabOS", "<h3>Googleログインを開始できません</h3>")
        return newFixedLengthResponse(Status.FOUND, "text/plain", "")
            .also { it.addHeader("Location", r.optString("authUrl")) }
    }

    private fun apiGoogleWebCb(session: IHTTPSession): Response {
        val code = session.parameters["code"]?.firstOrNull() ?: ""
        val state = session.parameters["state"]?.firstOrNull() ?: ""
        val dest = if (code.isNotEmpty() && state.isNotEmpty())
            GoogleAuth.webFinish(state, code) else null
        return if (dest != null) {
            newFixedLengthResponse(Status.FOUND, "text/plain", "")
                .also { it.addHeader("Location", dest) }
        } else {
            htmlPage("SevTabOS", "<h3>Google認証に失敗しました</h3>" +
                "<p>コードが無効か期限切れです。もう一度お試しください。</p>" +
                "<p><a href=\"/login\">ログイン画面へ</a></p>")
        }
    }

    private fun apiGooglePoll(session: IHTTPSession): Response {
        val flow = session.parameters["flow"]?.firstOrNull() ?: ""
        val st = GoogleAuth.poll(flow)
        if (st.optString("status") != "authed") return json(st)
        val p = GoogleAuth.pending[flow] ?: return json(JSONObject().put("status", "expired"))
        val id = p.identity ?: return json(JSONObject().put("status", "expired"))
        val sub = id.optString("sub")
        val email = id.optString("email")
        when {
            p.purpose.startsWith("link:") -> {
                val target = p.purpose.substringAfter(":")
                val me = sessionUser(session)
                if (!(isAdmin(session) || me?.name == target)) {
                    return jsonError(Status.FORBIDDEN, "admin only")
                }
                Prefs.linkGoogle(ctx, target, sub, email)
                GoogleAuth.remove(flow)
                return json(JSONObject().put("status", "ok").put("linked", target))
            }
            p.purpose == "setup" -> {
                // identity確定のみ返す。完了は /api/setup {googleFlow} で行う
                return json(st)
            }
            else -> {
                val u = Prefs.findUserByGoogle(ctx, sub, email)
                if (u != null) {
                    GoogleAuth.remove(flow)
                    val r = json(JSONObject().put("status", "ok")
                        .put("user", u.optString("name"))
                        .put("role", u.optString("role")))
                    r.addHeader("Set-Cookie",
                        newSessionCookie(u.optString("name"), u.optString("role")))
                    return r
                }
                return json(JSONObject().put("status", "needlink")
                    .put("name", id.optString("name"))
                    .put("email", email))
            }
        }
    }

    private fun apiGoogleLink(session: IHTTPSession): Response {
        val body = String(readBody(session), utf8)
        val j = try { JSONObject(body) } catch (e: Exception) { JSONObject() }
        val flow = j.optString("flow")
        val name = j.optString("user").trim()
        val pass = j.optString("pass")
        val p = GoogleAuth.pending[flow]
            ?: return jsonError(Status.GONE, "expired")
        val id = p.identity ?: return jsonError(Status.BAD_REQUEST, "not authenticated")
        if (p.purpose != "login") return jsonError(Status.BAD_REQUEST, "invalid flow")
        val u = Prefs.verifyUser(ctx, name, pass)
            ?: return jsonError(Status.UNAUTHORIZED, "invalid user or password")
        Prefs.linkGoogle(ctx, name, id.optString("sub"), id.optString("email"))
        GoogleAuth.remove(flow)
        val r = json(JSONObject().put("ok", true).put("user", name)
            .put("role", u.optString("role")))
        r.addHeader("Set-Cookie", newSessionCookie(name, u.optString("role")))
        return r
    }

    private fun apiQuakeHistory(): Response {
        return json(JSONObject().put("history", Quake.history()))
    }

    private fun apiQuakeTest(): Response {
        Quake.notify(ctx, I18n.t(ctx, "地震速報テスト"),
            I18n.t(ctx, "震度1以上の地震を検知するとこのように通知されます（テスト）"))
        return json(JSONObject().put("ok", true))
    }

    private fun apiQuakeEewTest(): Response {
        Quake.eewNotify(ctx, I18n.t(ctx, "緊急地震速報 — 震度7（テスト）"),
            I18n.t(ctx, "テスト：対象地域のEEW発表時はこの警報＋アラーム音が鳴ります"))
        if (Prefs.region(ctx) == "JP") {
            Quake.eewAlarm(ctx)
            Quake.eewSpeak(ctx, I18n.t(ctx,
                "緊急地震速報。全国で最大震度7の強い揺れが予想されます。（テスト）"))
        }
        return json(JSONObject().put("ok", true))
    }

    // ---------- notifications ----------

    private fun apiNotif(session: IHTTPSession?): Response {
        val list = NotifStore.list()
        val readKeys = notifReadKeys()
        val allAt = notifReadAllAt()
        for (i in 0 until list.length()) {
            val n = list.optJSONObject(i) ?: continue
            val t = n.optLong("time", 0)
            val read = n.optString("key") in readKeys || (allAt > 0 && t <= allAt)
            n.put("read", read)
        }
        return json(JSONObject()
            .put("enabled", NotifStore.enabled(ctx))
            .put("list", list))
    }

    // ---------- notification read state (server-side) ----------

    private fun notifReadFile() = java.io.File(ctx.filesDir, "notif_read.json")

    private fun notifReadDoc(): JSONObject {
        return try {
            JSONObject(notifReadFile().readText())
        } catch (e: Exception) { JSONObject() }
    }

    private fun notifReadKeys(): Set<String> {
        val a = notifReadDoc().optJSONArray("keys") ?: return emptySet()
        return (0 until a.length()).map { a.optString(it) }.toSet()
    }

    private fun notifReadAllAt(): Long = notifReadDoc().optLong("allAt", 0)

    private fun apiNotifRead(session: IHTTPSession): Response {
        val body = String(readBody(session), utf8)
        val j = try { JSONObject(body) } catch (e: Exception) { JSONObject() }
        val doc = notifReadDoc()
        if (j.optBoolean("all")) {
            doc.put("allAt", System.currentTimeMillis())
            doc.put("keys", JSONArray())
        } else {
            val key = j.optString("key")
            if (key.isNotEmpty()) {
                val keys = doc.optJSONArray("keys") ?: JSONArray()
                val set = (0 until keys.length()).map { keys.optString(it) }.toMutableSet()
                set.add(key)
                while (set.size > 1000) set.remove(set.first())
                doc.put("keys", JSONArray(set.toList()))
            }
        }
        try { notifReadFile().writeText(doc.toString()) } catch (e: Exception) { }
        return json(JSONObject().put("ok", true))
    }

    // ---------- file transfer log ----------

    private fun xferFile() = java.io.File(ctx.filesDir, "xfer_history.jsonl")

    private fun xferLog(op: String, from: List<String>, to: String) {
        try {
            val j = JSONObject()
                .put("ts", System.currentTimeMillis())
                .put("op", op)
                .put("from", JSONArray(from))
                .put("to", to)
            val f = xferFile()
            f.appendText(j.toString() + "\n")
            // 世代管理: 500行を超えたら古い方を間引く
            val lines = f.readLines()
            if (lines.size > 500) f.writeText(lines.takeLast(300).joinToString("\n", postfix = "\n"))
        } catch (e: Exception) { }
    }

    private fun apiXferLog(session: IHTTPSession): Response {
        if (session.method == Method.GET) {
            val list = JSONArray()
            try {
                val f = xferFile()
                if (f.exists()) {
                    f.readLines().takeLast(200).reversed().forEach { line ->
                        try { list.put(JSONObject(line)) } catch (e: Exception) { }
                    }
                }
            } catch (e: Exception) { }
            return json(JSONObject().put("list", list))
        }
        val body = String(readBody(session), utf8)
        val j = try { JSONObject(body) } catch (e: Exception) { JSONObject() }
        val op = j.optString("op")
        val from = j.optJSONArray("from")
        val to = j.optString("to")
        if (op.isEmpty() || from == null) {
            return jsonError(Status.BAD_REQUEST, "op/from required")
        }
        val list = (0 until from.length()).map { from.optString(it) }
        xferLog(op, list, to)
        return json(JSONObject().put("ok", true))
    }

    // ---------- settings backup generations ----------

    private fun settingsHistFile() =
        java.io.File(ctx.filesDir, "collector/d_settings.jsonl")

    private fun apiSettingsHistory(): Response {
        val list = JSONArray()
        try {
            val f = settingsHistFile()
            if (f.exists()) {
                val lines = f.readLines()
                lines.mapIndexedNotNull { i, line ->
                    try {
                        val j = JSONObject(line)
                        if (j.optString("k") != "settings") return@mapIndexedNotNull null
                        JSONObject().put("idx", i).put("at", j.optLong("at"))
                    } catch (e: Exception) { null }
                }.takeLast(48).reversed().forEach { list.put(it) }
            }
        } catch (e: Exception) { }
        return json(JSONObject().put("list", list))
    }

    private fun apiSettingsRestore(session: IHTTPSession): Response {
        val body = String(readBody(session), utf8)
        val j = try { JSONObject(body) } catch (e: Exception) { JSONObject() }
        val idx = j.optInt("idx", -1)
        return try {
            val lines = settingsHistFile().readLines()
            val line = lines.getOrNull(idx)
                ?: return jsonError(Status.NOT_FOUND, "generation not found")
            val data = JSONObject(line).optJSONObject("data")
                ?: return jsonError(Status.BAD_REQUEST, "bad entry")
            if (!Prefs.importJson(ctx, data.toString()))
                return jsonError(Status.BAD_REQUEST, "import failed")
            json(JSONObject().put("ok", true))
        } catch (e: Exception) {
            jsonError(Status.INTERNAL_ERROR, e.message ?: "error")
        }
    }

    // ---------- duplicate file detection ----------

    /** 指定フォルダ配下を再帰スキャンし、SHA-256が一致する重複グループを返す */
    private fun apiDupes(session: IHTTPSession): Response {
        val body = String(readBody(session), utf8)
        val j = try { JSONObject(body) } catch (e: Exception) { JSONObject() }
        val p = j.optString("path").trim()
        val base = try {
            FileOps.resolve(if (p.isEmpty()) "." else p)
        } catch (e: Exception) {
            return jsonError(Status.BAD_REQUEST, "bad path")
        }
        if (!base.isDirectory) return jsonError(Status.BAD_REQUEST, "not a directory")
        when (j.optString("mode", "dup")) {
            "similar" -> return apiDupesSimilar(base)
            "empty" -> return apiDupesEmpty(base)
            "largest" -> return apiDupesLargest(base, j.optInt("limit", 100))
        }
        val minSize = j.optLong("minSize", 0).coerceAtLeast(0)
        // サイズでグループ化（0バイトとminSize未満は除外）
        val bySize = HashMap<Long, MutableList<File>>()
        var scanned = 0
        try {
            base.walkTopDown().forEach { f ->
                if (!f.isFile || f.length() <= 0 || f.length() < minSize) return@forEach
                if (scanned > 30000) return@forEach
                scanned++
                bySize.getOrPut(f.length()) { mutableListOf() }.add(f)
            }
        } catch (e: Exception) { }
        val groups = JSONArray()
        var dupFiles = 0
        val md = java.security.MessageDigest.getInstance("SHA-256")
        for ((size, files) in bySize) {
            if (files.size < 2 || groups.length() >= 200) continue
            // ハッシュは512MBまで
            if (size > 512L * 1024 * 1024) continue
            val byHash = HashMap<String, MutableList<File>>()
            for (f in files) {
                try {
                    md.reset()
                    f.inputStream().use { ins ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = ins.read(buf)
                            if (n < 0) break
                            md.update(buf, 0, n)
                        }
                    }
                    val hex = md.digest().joinToString("") { "%02x".format(it) }
                    byHash.getOrPut(hex) { mutableListOf() }.add(f)
                } catch (e: Exception) { }
            }
            for ((hash, dups) in byHash) {
                if (dups.size < 2) continue
                val arr = JSONArray()
                dups.sortedByDescending { it.lastModified() }.forEach { f ->
                    arr.put(JSONObject()
                        .put("path", FileOps.relOf(f))
                        .put("name", f.name)
                        .put("size", f.length())
                        .put("mtime", f.lastModified()))
                }
                dupFiles += dups.size
                groups.put(JSONObject()
                    .put("hash", hash.take(12))
                    .put("size", size)
                    .put("wasted", size * (dups.size - 1))
                    .put("files", arr))
                if (groups.length() >= 200) break
            }
        }
        return json(JSONObject()
            .put("ok", true)
            .put("scanned", scanned)
            .put("groups", groups.length())
            .put("dupFiles", dupFiles)
            .put("items", groups))
    }

    // ---------- dupes modes: similar / empty / largest ----------

    private val imageExts = setOf("jpg","jpeg","png","webp","gif","bmp","heic","heif")

    /** aHash(8x8)による類似画像検出。ハミング距離<=10を同一グループとみなす */
    private fun apiDupesSimilar(base: File): Response {
        data class Im(val f: File, val hash: Long)
        val imgs = mutableListOf<Im>()
        var scanned = 0
        try {
            base.walkTopDown().forEach { f ->
                if (!f.isFile || f.extension.lowercase() !in imageExts) return@forEach
                if (scanned > 5000) return@forEach
                scanned++
                val h = avgHash(f) ?: return@forEach
                imgs.add(Im(f, h))
            }
        } catch (e: Exception) { }
        // ハミング距離でクラスタリング（単純貪欲）
        val used = BooleanArray(imgs.size)
        val groups = JSONArray()
        var pairCount = 0
        for (i in imgs.indices) {
            if (used[i] || groups.length() >= 100) continue
            val members = mutableListOf(imgs[i])
            used[i] = true
            for (k in i + 1 until imgs.size) {
                if (used[k]) continue
                if (hamming(imgs[i].hash, imgs[k].hash) <= 10) {
                    members.add(imgs[k]); used[k] = true
                }
            }
            if (members.size < 2) continue
            val arr = JSONArray()
            members.sortedByDescending { it.f.lastModified() }.forEach { m ->
                arr.put(JSONObject().put("path", FileOps.relOf(m.f))
                    .put("name", m.f.name).put("size", m.f.length())
                    .put("mtime", m.f.lastModified()))
            }
            val wasted = members.sumOf { it.f.length() } - members.maxOf { it.f.length() }
            groups.put(JSONObject().put("size", members.sumOf { it.f.length() })
                .put("wasted", wasted).put("files", arr))
            pairCount += members.size
        }
        return json(JSONObject().put("ok", true).put("scanned", scanned)
            .put("groups", groups.length()).put("dupFiles", pairCount)
            .put("items", groups))
    }

    /** 8x8に縮小して平均値との比較で64bitハッシュを作る */
    private fun avgHash(f: File): Long? {
        return try {
            val opts = BitmapFactory.Options().apply {
                inSampleSize = 8; inPreferredConfig = Bitmap.Config.RGB_565
            }
            var bmp = BitmapFactory.decodeFile(f.path, opts) ?: return null
            if (bmp.width != 8 || bmp.height != 8) {
                val nb = Bitmap.createScaledBitmap(bmp, 8, 8, true)
                if (nb != bmp) bmp.recycle()
                bmp = nb
            }
            var sum = 0L
            val px = IntArray(64)
            bmp.getPixels(px, 0, 8, 0, 0, 8, 8)
            px.forEach { p ->
                val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255
                sum += (r * 299 + g * 587 + b * 114) / 1000
            }
            val avg = sum / 64
            var h = 0L
            px.forEachIndexed { i, p ->
                val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255
                val lum = (r * 299 + g * 587 + b * 114) / 1000
                if (lum >= avg) h = h or (1L shl i)
            }
            bmp.recycle()
            h
        } catch (e: Exception) { null }
    }

    private fun hamming(a: Long, b: Long) = java.lang.Long.bitCount(a xor b)

    /** 空フォルダ一覧 */
    private fun apiDupesEmpty(base: File): Response {
        val dirs = JSONArray()
        var scanned = 0
        try {
            base.walkTopDown().forEach { f ->
                if (!f.isDirectory || f == base) return@forEach
                if (scanned > 20000) return@forEach
                scanned++
                val has = try { f.listFiles()?.isNotEmpty() == true } catch (e: Exception) { true }
                if (!has) {
                    dirs.put(JSONObject().put("path", FileOps.relOf(f))
                        .put("name", f.name).put("mtime", f.lastModified()))
                }
            }
        } catch (e: Exception) { }
        return json(JSONObject().put("ok", true).put("scanned", scanned)
            .put("groups", dirs.length()).put("items", dirs))
    }

    /** 大きいファイルTOP-N */
    private fun apiDupesLargest(base: File, limit: Int): Response {
        val files = mutableListOf<File>()
        var scanned = 0
        try {
            base.walkTopDown().forEach { f ->
                if (!f.isFile) return@forEach
                if (scanned > 30000) return@forEach
                scanned++
                files.add(f)
            }
        } catch (e: Exception) { }
        val arr = JSONArray()
        files.sortedByDescending { it.length() }.take(limit.coerceIn(1, 500)).forEach { f ->
            arr.put(JSONObject().put("path", FileOps.relOf(f)).put("name", f.name)
                .put("size", f.length()).put("mtime", f.lastModified()))
        }
        return json(JSONObject().put("ok", true).put("scanned", scanned)
            .put("groups", arr.length()).put("items", arr))
    }

    // ---------- remote fetch proxy (RSS/JSON/株価など外部HTTP取得) ----------

    private fun apiFetch(session: IHTTPSession): Response {
        val url = param(session, "url")
        if (!url.startsWith("http://") && !url.startsWith("https://"))
            return jsonError(Status.BAD_REQUEST, "bad url")
        return try {
            val conn = java.net.URL(url).openConnection() as java.net.HttpURLConnection
            conn.connectTimeout = 8000
            conn.readTimeout = 12000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "SevTabOS/2.9")
            val code = conn.responseCode
            if (code !in 200..299) return jsonError(Status.INTERNAL_ERROR, "http $code")
            val bytes = conn.inputStream.use { ins ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val n = ins.read(buf)
                    if (n < 0 || total > 2 * 1024 * 1024) break
                    out.write(buf, 0, n); total += n
                }
                out.toByteArray()
            }
            conn.disconnect()
            val ct = conn.contentType ?: "text/plain"
            // 上流がcharsetを明示していれば尊重（Shift_JISフィード等）。
            // text系でcharset未指定ならUTF-8を補う
            val isText = ct.startsWith("text") || ct.contains("xml") ||
                ct.contains("json") || ct.contains("javascript")
            val outCt = if (isText && !ct.contains("charset", ignoreCase = true))
                "$ct; charset=utf-8" else ct
            newFixedLengthResponse(Status.OK, outCt,
                ByteArrayInputStream(bytes), bytes.size.toLong())
        } catch (e: Exception) {
            jsonError(Status.INTERNAL_ERROR, e.message ?: "fetch failed")
        }
    }

    // ---------- 家計簿 ----------

    private fun kakeiboFile() = java.io.File(ctx.filesDir, "kakeibo.json")

    private fun apiKakeibo(session: IHTTPSession): Response {
        if (session.method == Method.GET) {
            val items = JSONArray()
            try {
                if (kakeiboFile().exists()) {
                    val j = JSONObject(kakeiboFile().readText())
                    val arr = j.optJSONArray("items") ?: JSONArray()
                    for (i in 0 until arr.length()) items.put(arr.get(i))
                }
            } catch (e: Exception) { }
            return json(JSONObject().put("ok", true).put("items", items)
                .put("budget", Prefs.kakeiboBudget(ctx)))
        }
        val body = String(readBody(session), utf8)
        val j = try { JSONObject(body) } catch (e: Exception) { JSONObject() }
        if (j.has("budget")) {
            Prefs.setKakeiboBudget(ctx, j.optInt("budget", 0))
            return json(JSONObject().put("ok", true)
                .put("budget", Prefs.kakeiboBudget(ctx)))
        }
        val items = JSONArray()
        try {
            if (kakeiboFile().exists()) {
                val old = JSONObject(kakeiboFile().readText())
                val arr = old.optJSONArray("items")
                if (arr != null) for (i in 0 until arr.length()) items.put(arr.get(i))
            }
        } catch (e: Exception) { }
        var added = false
        when (j.optString("action")) {
            "add" -> {
                items.put(JSONObject()
                    .put("t", System.currentTimeMillis())
                    .put("amount", j.optDouble("amount", 0.0))
                    .put("cat", j.optString("cat", "その他"))
                    .put("memo", j.optString("memo", "")))
                added = true
            }
            "del" -> {
                val idx = j.optInt("idx", -1)
                if (idx in 0 until items.length()) items.remove(idx)
            }
            "clear" -> while (items.length() > 0) items.remove(0)
        }
        try {
            kakeiboFile().writeText(JSONObject().put("items", items).toString())
        } catch (e: Exception) { }
        // 月予算超過チェック
        if (added) {
            val budget = Prefs.kakeiboBudget(ctx)
            if (budget > 0) {
                val cal = java.util.Calendar.getInstance()
                var total = 0.0
                for (i in 0 until items.length()) {
                    val it = items.optJSONObject(i) ?: continue
                    val d = java.util.Date(it.optLong("t", 0))
                    cal.time = d
                    if (cal.get(java.util.Calendar.MONTH) ==
                        java.util.Calendar.getInstance().get(java.util.Calendar.MONTH) &&
                        cal.get(java.util.Calendar.YEAR) ==
                        java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)) {
                        total += it.optDouble("amount", 0.0)
                    }
                }
                if (total > budget) {
                    Quake.notify(ctx, I18n.t(ctx, "家計簿"),
                        I18n.tf(ctx, "今月の支出が予算を超えました（¥{0} / 予算¥{1}）",
                            "%,.0f".format(total), "%,.0f".format(budget.toDouble())))
                }
            }
        }
        return json(JSONObject().put("ok", true).put("items", items)
            .put("budget", Prefs.kakeiboBudget(ctx)))
    }

    // ---------- RSS記事保存 ----------

    private fun readerFile() = java.io.File(ctx.filesDir, "reader.json")

    private fun apiReader(session: IHTTPSession): Response {
        if (session.method == Method.GET) {
            val items = JSONArray()
            try {
                if (readerFile().exists()) {
                    val j = JSONObject(readerFile().readText())
                    val arr = j.optJSONArray("items") ?: JSONArray()
                    for (i in 0 until arr.length()) items.put(arr.get(i))
                }
            } catch (e: Exception) { }
            return json(JSONObject().put("ok", true).put("items", items))
        }
        val body = String(readBody(session), utf8)
        val j = try { JSONObject(body) } catch (e: Exception) { JSONObject() }
        val items = JSONArray()
        try {
            if (readerFile().exists()) {
                val old = JSONObject(readerFile().readText())
                val arr = old.optJSONArray("items")
                if (arr != null) for (i in 0 until arr.length()) items.put(arr.get(i))
            }
        } catch (e: Exception) { }
        when (j.optString("action")) {
            "add" -> items.put(JSONObject()
                .put("t", System.currentTimeMillis())
                .put("title", j.optString("title").take(300))
                .put("link", j.optString("link").take(1000))
                .put("desc", j.optString("desc").take(1000)))
            "del" -> {
                val idx = j.optInt("idx", -1)
                if (idx in 0 until items.length()) items.remove(idx)
            }
        }
        try {
            readerFile().writeText(JSONObject().put("items", items).toString())
        } catch (e: Exception) { }
        return json(JSONObject().put("ok", true).put("items", items))
    }

    // ---------- 音声文字起こし（OpenAI互換 /audio/transcriptions へ転送） ----------

    private fun apiTranscribe(session: IHTTPSession): Response {
        val url = Prefs.transcribeUrl(ctx).trim()
        if (url.isEmpty()) return jsonError(Status.BAD_REQUEST, "transcribe url not set")
        if (!url.startsWith("http://") && !url.startsWith("https://"))
            return jsonError(Status.BAD_REQUEST, "bad url")
        val audio = readBody(session)
        if (audio.isEmpty()) return jsonError(Status.BAD_REQUEST, "empty audio")
        return try {
            val boundary = "----SevTabOS" + System.currentTimeMillis()
            val out = java.io.ByteArrayOutputStream()
            fun part(name: String, value: String) {
                out.write("--$boundary\r\nContent-Disposition: form-data; name=\"$name\"\r\n\r\n$value\r\n".toByteArray())
            }
            part("model", "whisper-1")
            part("language", "ja")
            part("response_format", "json")
            out.write("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"memo.webm\"\r\nContent-Type: audio/webm\r\n\r\n".toByteArray())
            out.write(audio)
            out.write("\r\n--$boundary--\r\n".toByteArray())
            val bodyBytes = out.toByteArray()
            val conn = java.net.URL(url).openConnection() as java.net.HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = 10000
            conn.readTimeout = 60000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            conn.outputStream.use { it.write(bodyBytes) }
            val code = conn.responseCode
            val resp = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.readText() ?: ""
            conn.disconnect()
            if (code !in 200..299) return jsonError(Status.INTERNAL_ERROR, "http $code: ${resp.take(200)}")
            val rj = try { JSONObject(resp) } catch (e: Exception) { JSONObject() }
            json(JSONObject().put("ok", true).put("text", rj.optString("text", "")))
        } catch (e: Exception) {
            jsonError(Status.INTERNAL_ERROR, e.message ?: "transcribe failed")
        }
    }

    // ---------- 文字起こしAPI設定 ----------

    private fun apiTranscribeUrl(session: IHTTPSession): Response {
        if (session.method == Method.POST) {
            val body = String(readBody(session), utf8)
            val j = try { JSONObject(body) } catch (e: Exception) { JSONObject() }
            if (j.has("url")) Prefs.setTranscribeUrl(ctx, j.optString("url"))
        }
        return json(JSONObject().put("ok", true)
            .put("url", Prefs.transcribeUrl(ctx)))
    }

    // ---------- TTS読み上げ ----------

    private fun apiSpeak(session: IHTTPSession): Response {
        val body = String(readBody(session), utf8)
        val j = try { JSONObject(body) } catch (e: Exception) { JSONObject() }
        val text = j.optString("text").trim().take(500)
        if (text.isEmpty()) return jsonError(Status.BAD_REQUEST, "empty")
        Quake.speakTts(ctx, text)
        return json(JSONObject().put("ok", true))
    }

    // ---------- 画面OFF（離席検知用） ----------

    private fun apiScreenOff(session: IHTTPSession): Response {
        try {
            Runtime.getRuntime().exec(arrayOf("su","-c","input keyevent 223"))
        } catch (e: Exception) { }
        return json(JSONObject().put("ok", true))
    }

    // ---------- BBS / 伝言板 ----------

    private fun bbsFile() = java.io.File(ctx.filesDir, "bbs.jsonl")

    private fun apiBbs(session: IHTTPSession): Response {
        if (session.method == Method.GET) {
            val arr = JSONArray()
            try {
                if (bbsFile().exists()) {
                    bbsFile().readLines().takeLast(300).forEach { line ->
                        try { arr.put(JSONObject(line)) } catch (e: Exception) { }
                    }
                }
            } catch (e: Exception) { }
            return json(JSONObject().put("ok", true).put("items", arr))
        }
        val body = String(readBody(session), utf8)
        val j = try { JSONObject(body) } catch (e: Exception) { JSONObject() }
        val text = j.optString("text").trim().take(2000)
        if (text.isEmpty()) return jsonError(Status.BAD_REQUEST, "empty")
        val name = j.optString("name").trim().ifEmpty { "anon" }.take(40)
        try {
            bbsFile().appendText(JSONObject()
                .put("t", System.currentTimeMillis())
                .put("name", name)
                .put("to", j.optString("to").trim().take(40))
                .put("text", text).toString() + "\n")
            // 500行制限
            val lines = bbsFile().readLines()
            if (lines.size > 500) bbsFile().writeText(lines.takeLast(500).joinToString("\n") + "\n")
        } catch (e: Exception) { }
        return json(JSONObject().put("ok", true))
    }

    // ---------- GPS current location ----------

    private fun apiLocation(session: IHTTPSession): Response {
        val fine = androidx.core.content.ContextCompat.checkSelfPermission(ctx,
            android.Manifest.permission.ACCESS_FINE_LOCATION) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        val coarse = androidx.core.content.ContextCompat.checkSelfPermission(ctx,
            android.Manifest.permission.ACCESS_COARSE_LOCATION) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) {
            return json(JSONObject().put("ok", false)
                .put("error", "location permission denied"))
        }
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE)
            as? android.location.LocationManager ?: return jsonError(Status.INTERNAL_ERROR, "no lm")
        var best: android.location.Location? = null
        for (p in listOf(android.location.LocationManager.GPS_PROVIDER,
            android.location.LocationManager.NETWORK_PROVIDER,
            android.location.LocationManager.PASSIVE_PROVIDER)) {
            try {
                @Suppress("MissingPermission")
                val l = lm.getLastKnownLocation(p) ?: continue
                if (best == null || l.time > best!!.time ||
                    (l.time == best!!.time && l.accuracy < best!!.accuracy)) best = l
            } catch (e: Exception) { }
        }
        val l = best ?: return json(JSONObject().put("ok", false).put("error", "no fix"))
        return json(JSONObject().put("ok", true)
            .put("lat", l.latitude).put("lon", l.longitude)
            .put("acc", if (l.hasAccuracy()) l.accuracy.toDouble() else JSONObject.NULL)
            .put("alt", if (l.hasAltitude()) l.altitude else JSONObject.NULL)
            .put("provider", l.provider ?: "")
            .put("at", l.time)
            .put("ageSec", ((System.currentTimeMillis() - l.time) / 1000).toInt()))
    }

    // ---------- TOTP 2FA ----------

    private fun pendingTotp() = Prefs.totpPending(ctx)

    private fun apiTotp(session: IHTTPSession): Response {
        if (!isAdmin(session)) return jsonError(Status.FORBIDDEN, "admin only")
        if (session.method == Method.GET) {
            val pend = pendingTotp()
            return json(JSONObject()
                .put("enabled", Prefs.totpEnabled(ctx))
                .put("pending", pend.isNotEmpty())
                .put("secret", if (pend.isNotEmpty()) pend
                    else Prefs.totpSecret(ctx).ifEmpty { JSONObject.NULL })
                .put("uri", if (pend.isNotEmpty())
                    Totp.provisioningUri(pend, Prefs.authUser(ctx))
                    else JSONObject.NULL))
        }
        val body = String(readBody(session), utf8)
        val j = try { JSONObject(body) } catch (e: Exception) { JSONObject() }
        when (j.optString("action")) {
            "setup" -> {
                if (Prefs.totpEnabled(ctx)) {
                    return jsonError(Status.CONFLICT, "already enabled")
                }
                val sec = Totp.newSecret()
                Prefs.setTotpPending(ctx, sec)
                return json(JSONObject().put("ok", true)
                    .put("secret", sec)
                    .put("uri", Totp.provisioningUri(sec, Prefs.authUser(ctx))))
            }
            "enable" -> {
                val sec = pendingTotp().ifEmpty { Prefs.totpSecret(ctx) }
                if (sec.isEmpty()) return jsonError(Status.BAD_REQUEST, "run setup first")
                if (!Totp.verify(sec, j.optString("code"))) {
                    return jsonError(Status.BAD_REQUEST, "invalid code")
                }
                Prefs.setTotpSecret(ctx, sec)
                Prefs.setTotpEnabled(ctx, true)
                Prefs.setTotpPending(ctx, "")
                return json(JSONObject().put("ok", true).put("enabled", true))
            }
            "disable" -> {
                if (!Totp.verify(Prefs.totpSecret(ctx), j.optString("code"))) {
                    return jsonError(Status.BAD_REQUEST, "invalid code")
                }
                Prefs.setTotpEnabled(ctx, false)
                Prefs.setTotpSecret(ctx, "")
                Prefs.setTotpPending(ctx, "")
                return json(JSONObject().put("ok", true).put("enabled", false))
            }
        }
        return jsonError(Status.BAD_REQUEST, "action required")
    }

    // ---------- SSE push events ----------

    private fun apiEvents(session: IHTTPSession): Response {
        val pin = java.io.PipedInputStream(256 * 1024)
        val pout = java.io.PipedOutputStream(pin)
        SseHub.add(pout)
        try {
            pout.write(":ok\n\n".toByteArray())
            pout.flush()
        } catch (e: Exception) { }
        val resp = newChunkedResponse(Status.OK,
            "text/event-stream; charset=utf-8", pin)
        resp.addHeader("Cache-Control", "no-cache")
        resp.addHeader("X-Accel-Buffering", "no")
        return resp
    }

    private fun apiNotifClear(): Response {
        NotifStore.clear()
        return json(JSONObject().put("ok", true))
    }

    private fun apiNotifOpen(): Response {
        try {
            suExec("am start -a android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS", 8000)
        } catch (e: Exception) { }
        return json(JSONObject().put("ok", true))
    }

    // ---------- notification actions ----------

    private fun apiNotifAction(session: IHTTPSession): Response {
        if (!isAdmin(session)) return jsonError(Status.FORBIDDEN, "admin only")
        val body = String(readBody(session), utf8)
        val j = try { JSONObject(body) } catch (e: Exception) { JSONObject() }
        val key = j.optString("key")
        val idx = if (j.has("idx")) j.optInt("idx") else j.optInt("action", -2)
        if (key.isEmpty() || idx == -2) {
            return jsonError(Status.BAD_REQUEST, "key/action required")
        }
        if (j.has("text")) {
            val ok = NotifStore.performText(key, idx, j.optString("text"))
            return if (ok) json(JSONObject().put("ok", true))
            else jsonError(Status.NOT_FOUND, "reply unavailable")
        }
        val ok = NotifStore.perform(key, idx)
        return if (ok) json(JSONObject().put("ok", true))
        else jsonError(Status.NOT_FOUND, "action unavailable")
    }

    // ---------- app update ----------

    private fun apiUpdateCheck(): Response = json(Updater.check(ctx))

    private fun apiUpdate(session: IHTTPSession): Response {
        if (!isAdmin(session)) return jsonError(Status.FORBIDDEN, "admin only")
        val body = String(readBody(session), utf8)
        val j = try { JSONObject(body) } catch (e: Exception) { JSONObject() }
        return when (j.optString("action")) {
            "download" -> {
                val url = j.optString("url").ifEmpty { Updater.latest?.optString("url") ?: "" }
                if (url.isEmpty()) jsonError(Status.BAD_REQUEST, "no url")
                else { Updater.download(ctx, url); json(JSONObject().put("ok", true)) }
            }
            "install" -> json(Updater.install(ctx))
            else -> jsonError(Status.BAD_REQUEST, "action required")
        }
    }

    // ---------- settings export/import ----------

    private fun apiSettingsExport(session: IHTTPSession): Response {
        if (!isAdmin(session)) return jsonError(Status.FORBIDDEN, "admin only")
        val bytes = Prefs.exportJson(ctx).toByteArray(utf8)
        val r = newFixedLengthResponse(Status.OK, "application/json; charset=utf-8",
            ByteArrayInputStream(bytes), bytes.size.toLong())
        r.addHeader("Content-Disposition",
            "attachment; filename=\"sevtabos-settings.json\"")
        return r
    }

    private fun apiSettingsImport(session: IHTTPSession): Response {
        if (!isAdmin(session)) return jsonError(Status.FORBIDDEN, "admin only")
        val body = String(readBody(session), utf8)
        if (body.length > 512 * 1024) return jsonError(Status.BAD_REQUEST, "too large")
        return if (Prefs.importJson(ctx, body)) {
            json(JSONObject().put("ok", true))
        } else jsonError(Status.BAD_REQUEST, "invalid json")
    }

    // ---------- share (tablet -> phone via QR) ----------

    private fun serveShare(session: IHTTPSession): Response {
        if (param(session, "t") != sendToken) {
            return newFixedLengthResponse(Status.FORBIDDEN, "text/html; charset=utf-8",
                "<!DOCTYPE html><meta charset='utf-8'><p>無効なリンクです</p>")
        }
        val kind = param(session, "k")
        val text = java.net.URLDecoder.decode(param(session, "text"), "UTF-8")
        val head = """<!DOCTYPE html><html><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<style>body{font-family:sans-serif;max-width:480px;margin:24px auto;padding:0 16px}
.box{background:#f5f7fa;border:1px solid #ddd;border-radius:10px;padding:16px;white-space:pre-wrap;word-break:break-all;font-size:15px}
button,a.btn{margin-top:12px;padding:10px 24px;font-size:16px}
a.btn{display:inline-block;background:#1E88E5;color:#fff;border-radius:8px;text-decoration:none}</style></head><body>"""
        val esc = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        val html = if (kind == "url" && text.matches(Regex("^https?://[^\\s]+$"))) {
            head + "<h3>タブレットからリンクが送られました</h3>" +
                "<a class=\"btn\" href=\"$esc\">開く</a>" +
                "<div class=\"box\">$esc</div></body></html>"
        } else {
            head + "<h3>タブレットからテキストが送られました</h3>" +
                "<div class=\"box\" id=\"t\">$esc</div>" +
                "<button onclick=\"navigator.clipboard?.writeText(document.getElementById('t').textContent);this.textContent='コピーしました'\">コピー</button>" +
                "</body></html>"
        }
        return newFixedLengthResponse(Status.OK, "text/html; charset=utf-8", html)
    }

    /** /sdcard 上の .py を python3 で常駐実行。戻り値は {ok,name,log} */
    private fun apiPyRun(session: IHTTPSession): Response {
        if (!LinuxManager.isInstalled(ctx)) {
            return jsonError(Status.BAD_REQUEST, "Alpine Linux が未インストールです")
        }
        val body = String(readBody(session), utf8)
        val rel = try { JSONObject(body).optString("file") } catch (e: Exception) { "" }
        if (!rel.matches(Regex("^[A-Za-z0-9_./\\-]+\\.py$")) || rel.contains("..")) {
            return jsonError(Status.BAD_REQUEST, "bad file (sdcard内の.pyを指定)")
        }
        val base = android.os.Environment.getExternalStorageDirectory().canonicalFile
        val f = File(base, rel.replace('\\', '/')).canonicalFile
        if (!f.path.startsWith(base.path + File.separator) || !f.isFile || !f.name.endsWith(".py")) {
            return jsonError(Status.BAD_REQUEST, "file not found")
        }
        val relNorm = f.relativeTo(base).path.replace('\\', '/')
        synchronized(pyProcs) {
            val old = pyProcs[relNorm]
            if (old != null && procAlive(old)) {
                return json(JSONObject().put("ok", false).put("running", true)
                    .put("name", relNorm))
            }
        }
        val guest = "/sdcard/$relNorm"
        val guestLog = guest.removeSuffix(".py") + ".log"
        val cmd = "exec python3 -u \"$guest\" >>\"$guestLog\" 2>&1"
        return try {
            // tkinter等のX11アプリ用にXvfb+x11vncを自動起動しDISPLAYを設定
            ensureX11()
            val pb = LinuxManager.shellBuilder(ctx, cmd)
            pb.environment()["DISPLAY"] = ":99"
            val p = pb.start()
            // 出力はゲスト側でログファイルにリダイレクト済み
            Thread {
                try { p.inputStream.copyTo(ByteArrayOutputStream()) } catch (e: Exception) { }
            }.apply { isDaemon = true }.start()
            synchronized(pyProcs) { pyProcs[relNorm] = p }
            json(JSONObject().put("ok", true).put("name", relNorm)
                .put("log", relNorm.removeSuffix(".py") + ".log"))
        } catch (e: Exception) {
            jsonError(Status.INTERNAL_ERROR, e.message ?: "run failed")
        }
    }

    private fun apiPyList(): Response {
        val arr = JSONArray()
        synchronized(pyProcs) {
            pyProcs.forEach { (name, p) ->
                arr.put(JSONObject().put("name", name).put("alive", procAlive(p))
                    .put("log", name.removeSuffix(".py") + ".log"))
            }
        }
        return json(JSONObject().put("procs", arr))
    }

    private fun apiPyStop(session: IHTTPSession): Response {
        val body = String(readBody(session), utf8)
        val name = try { JSONObject(body).optString("name") } catch (e: Exception) { "" }
        val p: Process?
        synchronized(pyProcs) { p = pyProcs.remove(name) }
        if (p == null) return jsonError(Status.NOT_FOUND, "not running")
        // ゲスト内pythonを確実にkill（proot孤児化防止）→ prootも終了する
        try {
            val guest = "/sdcard/$name"
            suExec("for f in /proc/[0-9]*/cmdline; do " +
                "if grep -q '$guest' \"\$f\" 2>/dev/null; then " +
                "kill -9 \$(basename \$(dirname \$f)) 2>/dev/null; fi; done", 8000)
        } catch (e: Exception) { }
        try { p.destroy() } catch (e: Exception) { }
        return json(JSONObject().put("ok", true))
    }

    /** rootワンショット実行（Magisk su） */
    private fun apiSu(session: IHTTPSession): Response {
        val cmd = param(session, "cmd")
        if (cmd.isBlank() || cmd.length > 4000) {
            return jsonError(Status.BAD_REQUEST, "cmd required")
        }
        return try {
            val (code, out) = suExec(cmd, 60_000)
            json(JSONObject().put("code", code).put("out", String(out).takeLast(8000)))
        } catch (e: Exception) {
            jsonError(Status.INTERNAL_ERROR, "su が利用できません: ${e.message}")
        }
    }

    // ---------- web terminal (persistent shell) ----------

    private var shellProc: Process? = null
    private var shellOut: java.io.OutputStreamWriter? = null
    private var shellMode = -1 // 0=sh, 1=su, 2=alpine
    private val shellText = StringBuilder()
    private val shellLock = Any()

    private fun shellAppend(s: String) {
        synchronized(shellText) {
            if (shellText.length > 200_000) shellText.delete(0, shellText.length / 2)
            shellText.append(s)
        }
    }

    private fun killShellLocked() {
        try { shellOut?.close() } catch (e: Exception) { }
        try { shellProc?.destroy() } catch (e: Exception) { }
        shellProc = null
        shellOut = null
        shellMode = -1
    }

    private fun ensureShellLocked(mode: Int) {
        if (shellProc != null && procAlive(shellProc!!) && shellMode == mode) return
        killShellLocked()
        val pb = when (mode) {
            2 -> {
                if (!LinuxManager.isInstalled(ctx)) {
                    throw RuntimeException("Alpine Linux が未インストールです")
                }
                LinuxManager.shellBuilder(ctx)
            }
            1 -> ProcessBuilder("su")
            else -> ProcessBuilder("sh")
        }
        if (mode != 2) pb.redirectErrorStream(true)
        val p = pb.start()
        shellProc = p
        shellMode = mode
        shellOut = java.io.OutputStreamWriter(p.outputStream)
        synchronized(shellText) { shellText.setLength(0) }
        Thread {
            try {
                p.inputStream.bufferedReader().forEachLine { shellAppend(it + "\n") }
            } catch (e: Exception) { }
            shellAppend("[process exited]\n")
        }.apply { isDaemon = true }.start()

        if (mode == 1) {
            // su が使えるかプローブ確認
            val probe = "__PROBE_${System.nanoTime()}__"
            shellOut!!.write("echo $probe\n")
            shellOut!!.flush()
            val deadline = System.currentTimeMillis() + 3000
            while (System.currentTimeMillis() < deadline) {
                val ok = synchronized(shellText) {
                    shellText.length > probe.length + 32 &&
                        shellText.substring(shellText.length - probe.length - 64)
                            .contains(probe)
                }
                if (ok) return
                Thread.sleep(50)
            }
            killShellLocked()
            throw RuntimeException("su が利用できません")
        }
    }

    private fun apiExec(session: IHTTPSession): Response {
        val body = String(readBody(session), utf8)
        var cmd = ""
        var root = false
        var linux = false
        try {
            val j = JSONObject(body)
            cmd = j.optString("cmd")
            root = j.optString("root") == "1" || j.optBoolean("root")
            linux = j.optString("linux") == "1" || j.optBoolean("linux")
        } catch (e: Exception) {
            cmd = body.trim()
        }
        if (cmd.isEmpty()) return jsonError(Status.BAD_REQUEST, "empty cmd")
        if (cmd.length > 4000) return jsonError(Status.BAD_REQUEST, "cmd too long")

        return try {
            synchronized(shellLock) {
                ensureShellLocked(when {
                    linux -> 2
                    root -> 1
                    else -> 0
                })
                val marker = "__DONE_${System.nanoTime()}__"
                val startPos = synchronized(shellText) { shellText.length }
                shellOut!!.write("$cmd\necho $marker\n")
                shellOut!!.flush()

                var endPos = -1
                val deadline = System.currentTimeMillis() + 15_000
                while (System.currentTimeMillis() < deadline) {
                    val found = synchronized(shellText) {
                        val idx = shellText.substring(startPos).indexOf(marker)
                        if (idx >= 0) startPos + idx else -1
                    }
                    if (found >= 0) { endPos = found; break }
                    // プロセスが死んだ場合は少し待って打ち切り
                    if (shellProc != null && !procAlive(shellProc!!)) {
                        Thread.sleep(300)
                        break
                    }
                    Thread.sleep(60)
                }
                val out = if (endPos >= 0) {
                    synchronized(shellText) {
                        shellText.substring(startPos, endPos).trimEnd()
                    }
                } else {
                    // 15秒を超えたコマンド(apk等)はシェル内で実行継続する。
                    // 誤解を招く表示は付けず、ここまでの出力だけ返す
                    synchronized(shellText) {
                        shellText.substring(startPos).trimEnd()
                    }
                }
                json(JSONObject().put("out", out.takeLast(200_000)))
            }
        } catch (e: Exception) {
            killShellQuietly()
            jsonError(Status.INTERNAL_ERROR, e.message ?: "exec failed")
        }
    }

    // Process.isAlive() は API 26+ のため exitValue() で互換判定
    private fun procAlive(p: Process): Boolean = try {
        p.exitValue()
        false
    } catch (e: IllegalThreadStateException) {
        true
    } catch (e: Exception) {
        false
    }

    private fun killShellQuietly() {
        synchronized(shellLock) { killShellLocked() }
    }

    override fun stop() {
        killShellQuietly()
        synchronized(pyProcs) {
            pyProcs.values.forEach { try { it.destroy() } catch (e: Exception) { } }
            pyProcs.clear()
        }
        try { x11Proc?.destroy() } catch (e: Exception) { }
        x11Proc = null
        super.stop()
    }

    // ---------- auth api ----------

    private fun apiAuth(session: IHTTPSession): Response {
        val u = sessionUser(session)
        val names = JSONArray()
        Prefs.userList(ctx).forEach { names.put(it.optString("name")) }
        return json(JSONObject()
            .put("setupDone", Prefs.setupDone(ctx))
            .put("enabled", Prefs.authEnabled(ctx))
            .put("device", Prefs.deviceName(ctx))
            .put("users", names)
            .put("user", u?.name ?: JSONObject.NULL)
            .put("role", u?.role ?: JSONObject.NULL)
            .put("google", GoogleAuth.enabled())
            .put("googleWeb", GoogleAuth.webEnabled())
            .put("totpRequired", Prefs.totpEnabled(ctx)))
    }

    private fun apiLogin(session: IHTTPSession): Response {
        val body = String(readBody(session), utf8)
        val j = try { JSONObject(body) } catch (e: Exception) { JSONObject() }
        val name = j.optString("user").trim()
        val pass = j.optString("pass")
        val u = if (name.isEmpty() || pass.isEmpty()) null
            else Prefs.verifyUser(ctx, name, pass)
        if (u == null) return jsonError(Status.UNAUTHORIZED, "invalid user or password")
        if (Prefs.totpEnabled(ctx)) {
            val code = j.optString("totp").filter { it.isDigit() }
            if (!Totp.verify(Prefs.totpSecret(ctx), code)) {
                val r = newFixedLengthResponse(Status.UNAUTHORIZED, "application/json; charset=utf-8",
                    JSONObject().put("error", "totp_required").toString())
                return r
            }
        }
        val r = json(JSONObject().put("ok", true)
            .put("user", u.optString("name"))
            .put("role", u.optString("role")))
        r.addHeader("Set-Cookie",
            newSessionCookie(u.optString("name"), u.optString("role")))
        return r
    }

    private fun apiAbout(): Response {
        var ramMB = 0L
        try {
            File("/proc/meminfo").readLines().forEach { l ->
                if (l.startsWith("MemTotal:")) {
                    ramMB = l.split(Regex("\\s+"))[1].toLong() / 1024
                }
            }
        } catch (e: Exception) {}
        return json(JSONObject()
            .put("name", "SevTabOS")
            .put("version", BuildConfig.VERSION_NAME)
            .put("build", BuildConfig.VERSION_CODE)
            .put("device", Prefs.deviceName(ctx))
            .put("model", Build.MODEL)
            .put("android", Build.VERSION.RELEASE)
            .put("sdk", Build.VERSION.SDK_INT)
            .put("ramMB", ramMB))
    }

    private fun apiReset(session: IHTTPSession): Response {
        if (!isAdmin(session)) return jsonError(Status.FORBIDDEN, "admin only")
        Prefs.resetAll(ctx)
        sessions.clear()
        val r = json(JSONObject().put("ok", true))
        r.addHeader("Set-Cookie", clearSessionCookie(session))
        return r
    }

    private fun apiSetup(session: IHTTPSession): Response {
        if (Prefs.setupDone(ctx)) return jsonError(Status.FORBIDDEN, "already setup")
        val body = String(readBody(session), utf8)
        val j = try { JSONObject(body) } catch (e: Exception) { JSONObject() }
        val name = j.optString("user").trim()
        val pass = j.optString("pass")
        val gflow = j.optString("googleFlow").takeIf { it.isNotEmpty() && it != "null" } ?: ""
        if (gflow.isNotEmpty()) {
            // Googleログイン経由のセットアップ（パスワードはランダム生成）
            val p = GoogleAuth.pending[gflow]
            val id = p?.identity
            if (p == null || id == null || p.purpose != "setup") {
                return jsonError(Status.GONE, "google auth expired")
            }
            var uname = name.ifEmpty {
                id.optString("name").ifEmpty { id.optString("email").substringBefore("@") }
            }.replace(Regex("[^\\w\\-ぁ-んァ-ヶ一-龥]"), "_").take(24).ifBlank { "user" }
            var final = uname
            var n = 2
            while (Prefs.userList(ctx).any { it.optString("name") == final }) {
                final = "${uname}_$n"; n++
            }
            if (!Prefs.addUserGoogle(ctx, final, id.optString("sub"),
                    id.optString("email"), "admin")) {
                return jsonError(Status.BAD_REQUEST, "user create failed")
            }
            Prefs.setSetupDone(ctx, true)
            applySetupPrefs(j)
            GoogleAuth.remove(gflow)
            val r = json(JSONObject().put("ok", true).put("user", final).put("role", "admin"))
            r.addHeader("Set-Cookie", newSessionCookie(final, "admin"))
            return r
        }
        if (name.isEmpty() || pass.length < 4) {
            return jsonError(Status.BAD_REQUEST, "ユーザー名と4文字以上のパスワードを入力してください")
        }
        Prefs.addUser(ctx, name, pass, "admin")
        Prefs.setSetupDone(ctx, true)
        applySetupPrefs(j)
        val r = json(JSONObject().put("ok", true).put("user", name).put("role", "admin"))
        r.addHeader("Set-Cookie", newSessionCookie(name, "admin"))
        return r
    }

    // セットアップウィザードからの任意設定を適用
    private fun applySetupPrefs(j: JSONObject) {
        j.optString("region").takeIf { it == "OTHER" }?.let { Prefs.setRegion(ctx, it) }
        if (j.has("quakeEnabled")) Prefs.setQuakeEnabled(ctx, j.optBoolean("quakeEnabled"))
        if (j.has("eewSound")) Prefs.setQuakeEewSound(ctx, j.optBoolean("eewSound"))
        if (j.has("collectEnabled")) Prefs.setCollectEnabled(ctx, j.optBoolean("collectEnabled"))
        if (j.has("collectUrl")) Prefs.setCollectUrl(ctx, j.optString("collectUrl"))
        if (j.has("collectSec")) Prefs.setCollectSec(ctx, j.optInt("collectSec", 60))
        j.optString("lang").takeIf { it.isNotEmpty() }?.let { Prefs.setLang(ctx, it) }
    }

    private fun apiLogout(session: IHTTPSession): Response {
        val r = json(JSONObject().put("ok", true))
        r.addHeader("Set-Cookie", clearSessionCookie(session))
        return r
    }

    private fun usersListJson(me: String?): JSONObject {
        val arr = JSONArray()
        Prefs.userList(ctx).forEach { u ->
            arr.put(JSONObject()
                .put("name", u.optString("name"))
                .put("role", u.optString("role"))
                .put("google", u.optString("googleEmail")))
        }
        return JSONObject()
            .put("users", arr)
            .put("me", me ?: JSONObject.NULL)
            .put("setupDone", Prefs.setupDone(ctx))
    }

    private fun apiUsers(session: IHTTPSession): Response {
        val me = sessionUser(session)?.name
        if (session.method == Method.GET) {
            if (!isAdmin(session)) return jsonError(Status.FORBIDDEN, "admin only")
            return json(usersListJson(me))
        }
        val body = String(readBody(session), utf8)
        val j = try { JSONObject(body) } catch (e: Exception) { JSONObject() }
        val action = j.optString("action")
        val name = j.optString("name").trim()
        // 自分のパスワード変更は一般ユーザーも可
        val selfPass = action == "pass" && name.isNotEmpty() && name == me
        if (!isAdmin(session) && !selfPass) {
            return jsonError(Status.FORBIDDEN, "admin only")
        }
        when (action) {
            "add" -> {
                if (!Prefs.addUser(ctx, name, j.optString("pass"),
                        j.optString("role", "user"))) {
                    return jsonError(Status.BAD_REQUEST, "追加失敗（重複または入力不足）")
                }
            }
            "remove" -> {
                if (name == me) {
                    return jsonError(Status.BAD_REQUEST, "自分自身は削除できません")
                }
                val list = Prefs.userList(ctx)
                val target = list.firstOrNull { it.optString("name") == name }
                val admins = list.count { it.optString("role") == "admin" }
                if (target?.optString("role") == "admin" && admins <= 1) {
                    return jsonError(Status.BAD_REQUEST, "最後の管理者は削除できません")
                }
                if (!Prefs.removeUser(ctx, name)) {
                    return jsonError(Status.NOT_FOUND, "not found")
                }
            }
            "pass" -> {
                if (!Prefs.setUserPass(ctx, name, j.optString("pass"))) {
                    return jsonError(Status.BAD_REQUEST, "変更失敗")
                }
            }
            "ungoogle" -> {
                Prefs.unlinkGoogle(ctx, name)
            }
            else -> return jsonError(Status.BAD_REQUEST, "unknown action")
        }
        return json(usersListJson(me))
    }

    // ---------- system ----------

    private fun apiSystem(): Response {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val mi = android.app.ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val root = FileOps.root
        val stat = android.os.StatFs(root.path)
        val battery = try {
            val bi = ctx.registerReceiver(null,
                android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
            val level = bi?.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = bi?.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100) ?: 100
            val temp = bi?.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
            JSONObject().put("level", if (scale > 0) level * 100 / scale else -1)
                .put("temp", temp / 10.0)
        } catch (e: Exception) {
            JSONObject().put("level", -1).put("temp", -1.0)
        }
        return json(JSONObject()
            .put("device", Prefs.deviceName(ctx))
            .put("availMem", mi.availMem).put("totalMem", mi.totalMem)
            .put("freeStorage", stat.availableBytes).put("totalStorage", stat.totalBytes)
            .put("battery", battery)
            .put("port", port))
    }
}

/** SSE (Server-Sent Events) ハブ: 開いているクライアントへイベントをブロードキャスト */
object SseHub {
    private val clients = java.util.concurrent.CopyOnWriteArrayList<java.io.PipedOutputStream>()
    @Volatile private var hbThread: Thread? = null

    fun add(out: java.io.PipedOutputStream) {
        clients.add(out)
        if (hbThread == null) {
            hbThread = Thread({
                while (true) {
                    Thread.sleep(25_000)
                    broadcastRaw(":hb\n\n")
                }
            }).apply { isDaemon = true; name = "sse-hb"; start() }
        }
    }

    fun remove(out: java.io.PipedOutputStream) { clients.remove(out) }

    private fun broadcastRaw(s: String) {
        val b = s.toByteArray(Charsets.UTF_8)
        val dead = mutableListOf<java.io.PipedOutputStream>()
        for (c in clients) {
            try {
                c.write(b)
                c.flush()
            } catch (e: Exception) { dead.add(c) }
        }
        clients.removeAll(dead)
    }

    fun broadcast(event: String, data: String) {
        val safe = data.replace("\n", " ")
        broadcastRaw("event: $event\ndata: $safe\n\n")
    }
}
