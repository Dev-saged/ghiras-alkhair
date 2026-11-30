package org.ghiras.app.core

import java.security.MessageDigest
import java.security.SecureRandom
import java.text.Normalizer
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

// مطابق لـSec في الويب بايتاً ببايت (contract/vectors.json)
object Crypto {
    private val rnd = SecureRandom()
    fun rand(n: Int) = ByteArray(n).also { rnd.nextBytes(it) }
    fun b64u(b: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(b)
    fun unb64u(s: String): ByteArray = Base64.getUrlDecoder().decode(s.trimEnd('='))
    fun b64std(b: ByteArray): String = Base64.getEncoder().encodeToString(b)
    fun unb64std(s: String): ByteArray = Base64.getDecoder().decode(s)
    fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    fun sha256(b: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(b)
    fun uuid(): String = java.util.UUID.randomUUID().toString()

    class PassKeys(val auth: String, val verifier: String, val kek: ByteArray)

    // PBKDF2-SHA256 → 512 بت: أول 256 للتحقق، وآخر 256 مفتاح التغليف
    fun passKeys(pw: String, salt: ByteArray, iter: Int): PassKeys {
        val chars = Normalizer.normalize(pw, Normalizer.Form.NFKC).toCharArray()
        val bits = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(chars, salt, iter, 512)).encoded
        chars.fill('\u0000')
        val a = bits.copyOfRange(0, 32)
        return PassKeys(hex(a), hex(sha256(a)), bits.copyOfRange(32, 64)).also { bits.fill(0) }
    }

    fun hmac(key: ByteArray, data: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); doFinal(data) }

    // HKDF-SHA256 (RFC 5869)
    fun hkdf(ikm: ByteArray, salt: ByteArray, info: ByteArray, len: Int): ByteArray {
        val prk = hmac(salt, ikm); val out = java.io.ByteArrayOutputStream(); var t = ByteArray(0); var i = 1
        while (out.size() < len) { t = hmac(prk, t + info + byteArrayOf(i.toByte())); out.write(t); i++ }
        return out.toByteArray().copyOf(len)
    }

    class Keys(val aes: ByteArray, val hmac: ByteArray)
    fun derive(mk: ByteArray): Keys {
        val salt = "ghiras-alkhair".toByteArray()
        return Keys(hkdf(mk, salt, "ghiras/aes-gcm/v1".toByteArray(), 32), hkdf(mk, salt, "ghiras/blind-index/v1".toByteArray(), 32))
    }

    private fun gcm(mode: Int, key: ByteArray, iv: ByteArray, aad: String, data: ByteArray): ByteArray =
        Cipher.getInstance("AES/GCM/NoPadding").run { init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv)); updateAAD(aad.toByteArray()); doFinal(data) }

    // رمز الحقل: g1.<iv>.<ct+tag>
    fun encBytes(key: ByteArray, bytes: ByteArray, aad: String, iv: ByteArray = rand(12)) = "g1.${b64u(iv)}.${b64u(gcm(Cipher.ENCRYPT_MODE, key, iv, aad, bytes))}"
    fun decBytes(key: ByteArray, tok: String, aad: String): ByteArray {
        val p = tok.split("."); require(p.size == 3 && p[0] == "g1") { "صيغة تشفير غير معروفة" }
        return gcm(Cipher.DECRYPT_MODE, key, unb64u(p[1]), aad, unb64u(p[2]))
    }
    fun enc(key: ByteArray, s: String, aad: String) = encBytes(key, s.toByteArray(), aad)
    fun dec(key: ByteArray, tok: String, aad: String) = String(decBytes(key, tok, aad))

    // ثنائي خام للوسائط: [1][iv12][ct]
    fun encRaw(key: ByteArray, bytes: ByteArray, aad: String): ByteArray { val iv = rand(12); return byteArrayOf(1) + iv + gcm(Cipher.ENCRYPT_MODE, key, iv, aad, bytes) }
    fun decRaw(key: ByteArray, buf: ByteArray, aad: String): ByteArray { require(buf.isNotEmpty() && buf[0] == 1.toByte()) { "صيغة ملف مشفّر غير معروفة" }; return gcm(Cipher.DECRYPT_MODE, key, buf.copyOfRange(1, 13), aad, buf.copyOfRange(13, buf.size)) }

    fun blind(hmacKey: ByteArray, kind: String, value: String?): String? {
        val n = Text.normBI(kind, value); if (n.isEmpty()) return null
        return b64u(hmac(hmacKey, "$kind:$n".toByteArray()).copyOf(16))
    }
}
