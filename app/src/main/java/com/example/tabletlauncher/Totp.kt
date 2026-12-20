package com.example.tabletlauncher

import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.floor

/** RFC 6238 TOTP（SHA-1, 30秒, 6桁）＋ Base32 */
object Totp {

    private const val B32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    fun base32Encode(data: ByteArray): String {
        val sb = StringBuilder()
        var buffer = 0; var bits = 0
        for (b in data) {
            buffer = (buffer shl 8) or (b.toInt() and 0xff)
            bits += 8
            while (bits >= 5) {
                sb.append(B32[(buffer shr (bits - 5)) and 0x1f])
                bits -= 5
            }
        }
        if (bits > 0) sb.append(B32[(buffer shl (5 - bits)) and 0x1f])
        return sb.toString()
    }

    fun base32Decode(s: String): ByteArray {
        val clean = s.uppercase().filter { it in B32 }
        val out = java.io.ByteArrayOutputStream()
        var buffer = 0; var bits = 0
        for (c in clean) {
            buffer = (buffer shl 5) or B32.indexOf(c)
            bits += 5
            if (bits >= 8) {
                out.write((buffer shr (bits - 8)) and 0xff)
                bits -= 8
            }
        }
        return out.toByteArray()
    }

    private fun hotp(secret: ByteArray, counter: Long, digits: Int = 6): String {
        val msg = ByteArray(8)
        var c = counter
        for (i in 7 downTo 0) { msg[i] = (c and 0xff).toByte(); c = c shr 8 }
        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(secret, "HmacSHA1"))
        val h = mac.doFinal(msg)
        val off = h[h.size - 1].toInt() and 0x0f
        val code = ((h[off].toInt() and 0x7f) shl 24) or
            ((h[off + 1].toInt() and 0xff) shl 16) or
            ((h[off + 2].toInt() and 0xff) shl 8) or
            (h[off + 3].toInt() and 0xff)
        val mod = floor(Math.pow(10.0, digits.toDouble())).toLong()
        return "%0${digits}d".format(code % mod)
    }

    fun code(secretB32: String, timeMs: Long = System.currentTimeMillis()): String {
        val key = try { base32Decode(secretB32) } catch (e: Exception) { return "" }
        if (key.isEmpty()) return ""
        return hotp(key, timeMs / 30_000L)
    }

    /** ±1ステップ（時計ずれ許容）で検証 */
    fun verify(secretB32: String, code: String, timeMs: Long = System.currentTimeMillis()): Boolean {
        val c = code.filter { it.isDigit() }
        if (c.length != 6) return false
        val key = try { base32Decode(secretB32) } catch (e: Exception) { return false }
        if (key.isEmpty()) return false
        val t = timeMs / 30_000L
        return (t - 1..t + 1).any { hotp(key, it) == c }
    }

    fun newSecret(): String {
        val b = ByteArray(20)
        java.security.SecureRandom().nextBytes(b)
        return base32Encode(b)
    }

    fun provisioningUri(secret: String, account: String): String {
        val label = java.net.URLEncoder.encode("SevTabOS:$account", "UTF-8")
        val iss = java.net.URLEncoder.encode("SevTabOS", "UTF-8")
        return "otpauth://totp/$label?secret=$secret&issuer=$iss&digits=6&period=30"
    }
}
