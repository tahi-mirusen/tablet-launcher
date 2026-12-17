package com.example.tabletlauncher

import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

/**
 * Googleログイン（OAuth 2.0 for TV and Limited-Input Devices / デバイスフロー）
 *
 * 有効化には Google Cloud で「TV・入力制限デバイス」型のOAuthクライアントを作成し、
 * gradle.properties に GOOGLE_OAUTH_CLIENT_ID / GOOGLE_OAUTH_CLIENT_SECRET を設定する。
 * 未設定の場合は機能自体が無効（enabled()=false）。
 */
object GoogleAuth {

    private const val DEVICE_CODE_URL = "https://oauth2.googleapis.com/device/code"
    private const val TOKEN_URL = "https://oauth2.googleapis.com/token"
    private const val USERINFO_URL = "https://openidconnect.googleapis.com/v1/userinfo"
    private const val SCOPE = "openid email profile"
    private const val GRANT = "urn:ietf:params:oauth:grant-type:device_code"

    class Pending(
        val deviceCode: String,
        val userCode: String,
        val verifyUrl: String,
        val intervalSec: Int,
        val expiresAt: Long,
        val purpose: String,          // "login" / "setup" / "link:<username>"
        var identity: JSONObject? = null
    )

    val pending = ConcurrentHashMap<String, Pending>()

    fun enabled(): Boolean =
        BuildConfig.GOOGLE_CLIENT_ID.isNotEmpty() && BuildConfig.GOOGLE_CLIENT_SECRET.isNotEmpty()

    private fun postForm(url: String, params: Map<String, String>): JSONObject? {
        var conn: HttpURLConnection? = null
        return try {
            conn = URL(url).openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = 15_000
            conn.readTimeout = 20_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            val body = params.entries.joinToString("&") {
                "${URLEncoder.encode(it.key, "UTF-8")}=${URLEncoder.encode(it.value, "UTF-8")}"
            }
            OutputStreamWriter(conn.outputStream).use { it.write(body) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.readText() ?: return null
            JSONObject(text)
        } catch (e: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    /** デバイスコードを取得して保留フローを開始。失敗時null */
    fun start(purpose: String): JSONObject? {
        if (!enabled()) return null
        val j = postForm(DEVICE_CODE_URL, mapOf(
            "client_id" to BuildConfig.GOOGLE_CLIENT_ID,
            "client_secret" to BuildConfig.GOOGLE_CLIENT_SECRET,
            "scope" to SCOPE
        )) ?: return null
        val deviceCode = j.optString("device_code")
        val userCode = j.optString("user_code")
        val verifyUrl = j.optString("verification_url")
        if (deviceCode.isEmpty() || userCode.isEmpty()) return null
        val flow = java.util.UUID.randomUUID().toString().replace("-", "")
        val ttl = j.optInt("expires_in", 1800).coerceAtLeast(60)
        pending[flow] = Pending(
            deviceCode, userCode, verifyUrl,
            j.optInt("interval", 5).coerceAtLeast(3),
            System.currentTimeMillis() + ttl * 1000L,
            purpose
        )
        // 古いフローの掃除
        val now = System.currentTimeMillis()
        pending.entries.removeIf { it.value.expiresAt < now }
        return JSONObject()
            .put("flow", flow)
            .put("userCode", userCode)
            .put("verificationUrl", verifyUrl)
            .put("expiresIn", ttl)
            .put("interval", j.optInt("interval", 5).coerceAtLeast(3))
    }

    /**
     * ポーリング1回分。返り値:
     *  {status:"pending"|"expired"|"denied"|"error"}
     *  {status:"authed", name, email, picture}  … identity確定（セッション未作成）
     */
    fun poll(flow: String): JSONObject {
        val p = pending[flow] ?: return JSONObject().put("status", "expired")
        if (System.currentTimeMillis() > p.expiresAt) {
            pending.remove(flow)
            return JSONObject().put("status", "expired")
        }
        if (p.identity != null) {
            val id = p.identity!!
            return JSONObject().put("status", "authed")
                .put("name", id.optString("name"))
                .put("email", id.optString("email"))
                .put("picture", id.optString("picture"))
        }
        val j = postForm(TOKEN_URL, mapOf(
            "client_id" to BuildConfig.GOOGLE_CLIENT_ID,
            "client_secret" to BuildConfig.GOOGLE_CLIENT_SECRET,
            "device_code" to p.deviceCode,
            "grant_type" to GRANT
        )) ?: return JSONObject().put("status", "error")
        val err = j.optString("error")
        when (err) {
            "authorization_pending" -> return JSONObject().put("status", "pending")
            "slow_down" -> return JSONObject().put("status", "pending").put("slowDown", true)
            "access_denied" -> { pending.remove(flow); return JSONObject().put("status", "denied") }
            "expired_token" -> { pending.remove(flow); return JSONObject().put("status", "expired") }
        }
        val token = j.optString("access_token")
        if (token.isEmpty()) return JSONObject().put("status", "error")
        // userinfo 取得
        var conn: HttpURLConnection? = null
        val info = try {
            conn = URL(USERINFO_URL).openConnection() as HttpURLConnection
            conn.connectTimeout = 15_000
            conn.readTimeout = 20_000
            conn.setRequestProperty("Authorization", "Bearer $token")
            JSONObject(conn.inputStream.bufferedReader().readText())
        } catch (e: Exception) {
            null
        } finally {
            conn?.disconnect()
        } ?: return JSONObject().put("status", "error")
        p.identity = info
        return JSONObject().put("status", "authed")
            .put("name", info.optString("name"))
            .put("email", info.optString("email"))
            .put("picture", info.optString("picture"))
    }

    /** 認証済みidentityを取り出す（setup完了・リンク確定時） */
    fun identity(flow: String): JSONObject? = pending[flow]?.identity

    fun remove(flow: String) { pending.remove(flow) }

    // ---------- Web OAuth（サイト経由の認証コードフロー） ----------
    //
    // 公式サイト(HTTPS)をredirect_uriに使うため、コード入力不要の
    // 通常のGoogleログイン画面が使える。サイトの google-callback.html が
    // codeをタブレットへ中継し、ここでtoken交換する。

    const val WEB_REDIRECT_URI =
        "https://tahi-mirusen.github.io/tablet-launcher/google-callback.html"
    private const val AUTH_URL = "https://accounts.google.com/o/oauth2/v2/auth"

    fun webEnabled(): Boolean =
        BuildConfig.GOOGLE_WEB_CLIENT_ID.isNotEmpty() &&
            BuildConfig.GOOGLE_WEB_CLIENT_SECRET.isNotEmpty()

    /** Webフロー開始。flow/stateを発行してGoogle認証URLを返す。失敗時null */
    fun webBegin(purpose: String, host: String): JSONObject? {
        if (!webEnabled() || (purpose != "login" && purpose != "setup")) return null
        val flow = java.util.UUID.randomUUID().toString().replace("-", "")
        // state = flow + "." + base64url(http://host)。callbackページがタブレットURLを復元する用
        val tabletBase = "http://$host"
        val b64 = android.util.Base64.encodeToString(
            tabletBase.toByteArray(Charsets.UTF_8),
            android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING
        )
        val state = "$flow.$b64"
        pending[flow] = Pending("", "", "", 5,
            System.currentTimeMillis() + 10 * 60_000L, purpose)
        val now = System.currentTimeMillis()
        pending.entries.removeIf { it.value.expiresAt < now }
        val url = AUTH_URL + "?" + listOf(
            "client_id" to BuildConfig.GOOGLE_WEB_CLIENT_ID,
            "redirect_uri" to WEB_REDIRECT_URI,
            "response_type" to "code",
            "scope" to SCOPE,
            "state" to state,
            "access_type" to "online",
            "prompt" to "select_account"
        ).joinToString("&") { "${URLEncoder.encode(it.first, "UTF-8")}=${URLEncoder.encode(it.second, "UTF-8")}" }
        return JSONObject().put("flow", flow).put("state", state).put("authUrl", url)
    }

    /**
     * Webフロー完了。codeをtoken交換してidentityを保留フローに紐付ける。
     * 成功時はリダイレクト先パス（"/setup?gflow=.." or "/login?gflow=.."）、失敗時null
     */
    fun webFinish(state: String, code: String): String? {
        if (!webEnabled()) return null
        val flow = state.substringBefore(".")
        val p = pending[flow] ?: return null
        if (System.currentTimeMillis() > p.expiresAt ||
            (p.purpose != "login" && p.purpose != "setup")) return null
        val j = postForm(TOKEN_URL, mapOf(
            "client_id" to BuildConfig.GOOGLE_WEB_CLIENT_ID,
            "client_secret" to BuildConfig.GOOGLE_WEB_CLIENT_SECRET,
            "code" to code,
            "grant_type" to "authorization_code",
            "redirect_uri" to WEB_REDIRECT_URI
        )) ?: return null
        val token = j.optString("access_token")
        if (token.isEmpty()) return null
        var conn: HttpURLConnection? = null
        val info = try {
            conn = URL(USERINFO_URL).openConnection() as HttpURLConnection
            conn.connectTimeout = 15_000
            conn.readTimeout = 20_000
            conn.setRequestProperty("Authorization", "Bearer $token")
            JSONObject(conn.inputStream.bufferedReader().readText())
        } catch (e: Exception) {
            null
        } finally {
            conn?.disconnect()
        } ?: return null
        p.identity = info
        return if (p.purpose == "setup") "/setup?via=site&gflow=$flow"
               else "/login?gflow=$flow"
    }
}
