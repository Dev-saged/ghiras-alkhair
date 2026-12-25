package org.ghiras.app.data

import android.graphics.Bitmap
import org.ghiras.app.Config
import org.ghiras.app.core.Crypto
import org.ghiras.app.core.Text
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

// بوابة التسجيل العامة (RegPortal): رمز لمرة واحدة ← حجز ← تشفير البيانات والصور بمفتاح الجمعية العام على الجهاز ← إرسال
class RegPortal(private val ep: Endpoints = Endpoints()) {
    companion object {
        val REQ = listOf("portrait", "birthCert", "guardianId"); val OPT = listOf("guardianship", "deathFather", "deathMother")
        val LIM = mapOf("portrait" to (900 to .2), "birthCert" to (1600 to .3), "guardianId" to (1600 to .3), "guardianship" to (1600 to .3), "deathFather" to (1600 to .3), "deathMother" to (1600 to .3))
        fun normCode(v: String) = Text.normDigits(v).uppercase().replace(Regex("[^0-9A-Z]"), "").take(8)
        fun acct(v: String) = Text.normDigits(v).replace(Regex("[\\s-]+"), "").uppercase().take(40)
        fun compress(src: Bitmap, kind: String): Triple<ByteArray, Int, Int> { val (mx, mb) = LIM.getValue(kind); var max = mx; var out: ByteArray; var bm: Bitmap
            while (true) { val sc = minOf(1f, max.toFloat() / maxOf(src.width, src.height)); bm = if (sc < 1f) Bitmap.createScaledBitmap(src, (src.width * sc).toInt().coerceAtLeast(1), (src.height * sc).toInt().coerceAtLeast(1), true) else src
                var q = 80; do { out = ByteArrayOutputStream().also { bm.compress(Bitmap.CompressFormat.JPEG, q, it) }.toByteArray(); q -= 10 } while (out.size > mb * 1048576 * 1.25 && q >= 40)
                if (out.size <= mb * 1048576 * 1.25 || max < 500) break; max = (max * .72).toInt() }
            require(out.size <= 820_000) { "تعذّر تصغير الصورة بما يكفي؛ جرّب صورة أخرى" }; return Triple(out, bm.width, bm.height) }
    }
    data class Photo(val bytes: ByteArray, val w: Int, val h: Int)
    var code = ""; private set; private var token = ""; private var key: JSONObject? = null; var until = 0L; private set
    private fun post(path: String, body: JSONObject, timeout: Int = 30000) = Http.call(ep.worker + path, body = body.put("org", ep.org).toString().toByteArray(), timeout = timeout).let { r ->
        val j = runCatching { r.json() }.getOrDefault(JSONObject()); if (r.status !in 200..299) throw CloudError(j.optString("error").ifEmpty { "HTTP_${r.status}" }, r.status); j }

    fun verify(raw: String) {
        val c = normCode(raw); require(c.length == 8) { "الرمز من 8 خانات" }
        val r = post("/v1/reg/verify", JSONObject().put("code", c).put("token", if (c == code) token else ""))
        val k = r.optJSONObject("k") ?: throw CloudError("NOKEY", 0)
        require(Regex("^[\\w-]{43}$").matches(k.optString("x")) && Regex("^[\\w-]{43}$").matches(k.optString("y"))) { Msg.of("NOKEY") }
        require(Crypto.hex(Crypto.sha256("${k.optString("x")}.${k.optString("y")}".toByteArray())).take(12) == k.optString("kid")) { Msg.of("NOKEY") }
        code = c; token = r.getString("token"); until = r.optLong("until").takeIf { it > 0 } ?: (System.currentTimeMillis() + 20 * 60_000); key = k
    }
    fun validate(v: Map<String, String>, photos: Map<String, Photo>): String? {
        for (k in Admin.REG_FIELDS) if (v[k].isNullOrBlank()) return "أكمل «${OrphanSchema.FIELDS.firstOrNull { it.k == k }?.l ?: k}»"
        for (k in listOf("nid", "guardianNid")) if (!Regex("^\\d{9}$").matches(Text.normDigits(v[k]))) return "رقم الهوية يجب أن يتكون من 9 أرقام"
        if (Text.normDigits(v["nid"]) == Text.normDigits(v["guardianNid"])) return "رقم هوية الوصي يطابق رقم هوية الطفل"
        for (k in listOf("dob", "martyrDate")) { val d = v[k].orEmpty(); if (!Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(d)) return "التاريخ غير صالح"; if (d > java.time.LocalDate.now().toString()) return "التاريخ في المستقبل" }
        for (k in listOf("contactPhone", "whatsapp")) if (Text.normDigits(v[k]).length < 9) return "رقم الهاتف غير مكتمل"
        if (!Regex("^[A-Za-z0-9]{4,40}$").matches(acct(v["accountNumber"].orEmpty()))) return "رقم الحساب: أرقام وأحرف لاتينية فقط"
        REQ.firstOrNull { it !in photos }?.let { return "أضف ${Media.SPEC[it]?.label}" }
        return null
    }
    private val spec: ECParameterSpec by lazy { AlgorithmParameters.getInstance("EC").apply { init(ECGenParameterSpec("secp256r1")) }.getParameterSpec(ECParameterSpec::class.java) }
    private fun b64(b: BigInteger) = Crypto.b64u(b.toByteArray().let { if (it.size > 32) it.copyOfRange(it.size - 32, it.size) else ByteArray(32 - it.size) + it })
    // الظرف المشفّر نفسه الذي يبنيه RegBox.seal في الويب
    internal fun envelope(payload: JSONObject, photos: Map<String, Photo>, k: JSONObject, code: String): Pair<JSONObject, JSONObject> {
        val pub = KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(ECPoint(BigInteger(1, Crypto.unb64u(k.getString("x"))), BigInteger(1, Crypto.unb64u(k.getString("y")))), spec))
        val eph = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val aes = SecretKeySpec(KeyAgreement.getInstance("ECDH").apply { init(eph.private); doPhase(pub, true) }.generateSecret().copyOf(32), "AES")
        val aad = "reg|" + Crypto.hex(Crypto.sha256("reg|${ep.org}|$code".toByteArray()))
        fun enc(b: ByteArray, tag: String): ByteArray { val iv = Crypto.rand(12); return iv + Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.ENCRYPT_MODE, aes, GCMParameterSpec(128, iv)); updateAAD("$aad|$tag".toByteArray()); doFinal(b) } }
        val e = eph.public as ECPublicKey
        val env = JSONObject().put("v", 1).put("kid", k.getString("kid")).put("e", JSONObject().put("x", b64(e.w.affineX)).put("y", b64(e.w.affineY))).put("p", Crypto.b64u(enc(payload.toString().toByteArray(), "p")))
        val ph = JSONObject(); photos.forEach { (kd, p) -> ph.put(kd, Crypto.b64std(enc(p.bytes, kd))) }
        return env to ph
    }
    fun submit(v: Map<String, String>, waSame: Boolean, photos: Map<String, Photo>, thumb: String?): String {
        validate(v, photos)?.let { throw IllegalArgumentException(it) }; val k = key ?: throw CloudError("RESERVATION", 0)
        val payload = JSONObject(); for (f in Admin.REG_FIELDS) payload.put(f, when (f) { "nid", "guardianNid" -> Text.normDigits(v[f]); "contactPhone", "whatsapp" -> OrphanSchema.normPhone(v[f]); "accountNumber" -> acct(v[f].orEmpty()); else -> v[f].orEmpty().trim().take(80) })
        payload.put("waSame", waSame).put("thumb", thumb ?: JSONObject.NULL).put("photos", JSONObject().apply { photos.forEach { (kd, p) -> put(kd, JSONObject().put("mime", "image/jpeg").put("w", p.w).put("h", p.h).put("size", p.bytes.size)) } })
        val (env, ph) = envelope(payload, photos, k, code)
        val r = post("/v1/reg/submit", JSONObject().put("code", code).put("token", token).put("env", env).put("photos", ph), 120_000)
        code = ""; token = ""; key = null; return r.optString("ref")
    }
}
