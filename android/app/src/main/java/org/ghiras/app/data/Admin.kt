package org.ghiras.app.data

import org.ghiras.app.core.Crypto
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigInteger
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPrivateKeySpec
import java.security.spec.ECPublicKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

// الطلبات والتسجيل والسلة والإعدادات: منقولة من applyChange/openUnlock، RegBox/approveReg، restore، finance settings في الويب
class Admin(private val cloud: Cloud) {
    companion object {
        val CR_LABEL = mapOf("unlock" to "فتح الملف للتعديل", "contactPhone" to "رقم التواصل", "whatsapp" to "واتساب", "address" to "العنوان", "walletType" to "نوع الحساب", "accountNumber" to "رقم الحساب", "guardianName" to "اسم الوصي", "other" to "طلب آخر")
        val CR_ST = mapOf("pending" to "قيد المراجعة", "applied" to "تم التنفيذ", "rejected" to "مرفوض")
        val REG_KINDS = listOf("portrait", "birthCert", "guardianId", "guardianship", "deathFather", "deathMother")
        val REG_FIELDS = listOf("nameAr", "nid", "dob", "martyrName", "martyrDate", "guardianName", "guardianRelation", "guardianNid", "contactPhone", "whatsapp", "walletType", "accountNumber")
        val REG_ST = mapOf("pending" to "قيد المراجعة", "approved" to "معتمد", "rejected" to "مرفوض")
        private const val REG_AB = "ABCDEFGHJKMNPQRSTVWXYZ23456789"
        val UNLOCK_H = listOf(24, 48, 72, 168)
        fun fmtCode(c: String) = if (c.length > 4) c.take(4) + "-" + c.drop(4) else c
        fun newCode(): String { val sb = StringBuilder(); while (sb.length < 8) { val x = Crypto.rand(1)[0].toInt() and 0xff; if (x < 240) sb.append(REG_AB[x % 30]) }; return sb.toString() }
    }
    private val st get() = cloud.store
    private val me get() = cloud.user.value ?: throw IllegalStateException("الجلسة مقفلة")
    private fun keys() = cloud.keys ?: throw IllegalStateException("الجلسة مقفلة")
    private fun live(s: String) = st.list(s).filter { it.optInt("_del") != 1 }

    // ── طلبات الأيتام ──
    fun requests() = live("changeRequests").sortedWith(compareBy<JSONObject> { if (it.optString("status", "pending") == "pending") 0 else 1 }.thenByDescending { it.optString("_hlc") })
    fun crValue(cr: JSONObject) = if (cr.optString("field") == "accountNumber") cloud.repo.open("changeRequests", "secret", cr) else cr.optString("value")
    fun applyChange(cr: JSONObject) {
        val f = cr.optString("field"); val id = cr.optString("orphanId")
        if (f != "other") { val v = if (f == "accountNumber") cloud.repo.open("changeRequests", "secret", cr) else cr.optString("value"); require(v.isNotBlank()) { "القيمة المطلوبة فارغة" }
            OrphansLogic(cloud).save(mapOf(f to v), id, setOf(f), "طلب تعديل من اليتيم") }
        cloud.repo.save("changeRequests", mapOf("status" to "applied", "reviewedBy" to me.name, "reviewedAt" to System.currentTimeMillis()), cr.optString("id"))
    }
    fun markDone(id: String) = cloud.repo.save("changeRequests", mapOf("status" to "applied", "reviewedBy" to me.name, "reviewedAt" to System.currentTimeMillis()), id)
    fun reject(id: String, note: String) = cloud.repo.save("changeRequests", mapOf("status" to "rejected", "reviewNote" to note.trim().take(300), "reviewedBy" to me.name, "reviewedAt" to System.currentTimeMillis()), id)
    fun unlock(orphanId: String, hours: Int, crId: String?) {
        val h = if (hours in UNLOCK_H) hours else 48
        cloud.repo.save("orphans", mapOf("selfUntil" to System.currentTimeMillis() + h * 3600_000L), orphanId, reason = "فتح التعديل لليتيم")
        if (crId != null) cloud.repo.save("changeRequests", mapOf("status" to "applied", "reviewNote" to "فُتح التعديل $h ساعة", "reviewedBy" to me.name, "reviewedAt" to System.currentTimeMillis()), crId)
    }

    // ── التسجيل: رموز لمرة واحدة وطلبات مشفّرة بمفتاح الجمعية العام ──
    data class Code(val h: String, val plain: String, val label: String, val exp: Long, val revoked: Boolean, val by: String)
    fun codes(): List<Code> = live("regCodes").filter { !it.optString("code").startsWith("~") }.map { r ->
        Code(r.optString("code"), runCatching { Crypto.dec(keys().aes, r.optString("secret"), "regcode|" + r.optString("code")) }.getOrDefault(""), r.optString("label"), r.optLong("exp"), r.optInt("revoked") == 1, r.optString("by")) }.sortedByDescending { it.exp }
    private fun regKeyRec() = live("regCodes").filter { it.optString("code").startsWith("~key:") }.maxByOrNull { it.optLong("createdAt") }
    val regReady get() = regKeyRec() != null
    fun makeCodes(n: Int, days: Int, label: String): List<Pair<String, Long>> {
        require(regReady) { "يُفعّل مدير النظام التسجيل أولاً من الموقع" }
        val exp = System.currentTimeMillis() + days * 86_400_000L; val items = (1..n.coerceIn(1, 50)).map { val c = newCode(); Triple(c, Crypto.hex(Crypto.sha256("reg|${cloud.endpoint.org}|$c".toByteArray())), exp) }
        cloud.wk("/v1/reg/codes", JSONObject().put("add", JSONArray().apply { items.forEach { put(JSONObject().put("h", it.second).put("exp", it.third)) } }).put("revoke", JSONArray()))
        for ((c, h, x) in items) cloud.repo.save("regCodes", mapOf("code" to h, "secret" to Crypto.enc(keys().aes, c, "regcode|$h"), "label" to label.trim().take(60), "exp" to x, "createdAt" to System.currentTimeMillis(), "by" to me.name), h, title = "رمز تسجيل")
        return items.map { it.first to it.third }
    }
    fun revokeCode(h: String) { cloud.wk("/v1/reg/codes", JSONObject().put("add", JSONArray()).put("revoke", JSONArray().put(h)))
        cloud.repo.save("regCodes", mapOf("revoked" to 1, "revokedAt" to System.currentTimeMillis()), h, title = "رمز تسجيل") }
    fun shareText(code: String, exp: Long) = "${org.ghiras.app.Config.NAME}\nتسجيل يتيم جديد:\n١. حمّل تطبيق «${org.ghiras.app.Config.NAME}» وافتحه\n٢. اضغط «تسجيل يتيم جديد»\n٣. أدخل الرمز: ${fmtCode(code)}\nالرمز صالح حتى ${java.time.Instant.ofEpochMilli(exp).atZone(java.time.ZoneId.systemDefault()).toLocalDate()} ويُستخدم مرة واحدة."
    fun regRequests() = live("regRequests").sortedWith(compareBy<JSONObject> { if (it.optString("status", "pending") == "pending") 0 else 1 }.thenByDescending { it.optLong("submittedAt") })

    private val ecSpec: ECParameterSpec by lazy { AlgorithmParameters.getInstance("EC").apply { init(ECGenParameterSpec("secp256r1")) }.getParameterSpec(ECParameterSpec::class.java) }
    private fun bi(b64: String) = BigInteger(1, Crypto.unb64u(b64))
    // نفس RegBox.open: ECDH P-256 ثم AES-GCM بالسرّ المشترك مباشرة، AAD = "<aad>|<tag>"
    private fun opener(env: JSONObject, aad: String): (ByteArray, String) -> ByteArray {
        val kid = env.optString("kid"); val r = st.get("regCodes", "~key:$kid") ?: throw IllegalArgumentException("مفتاح التسجيل لهذا الطلب غير موجود على الجهاز؛ زامن ثم أعد المحاولة")
        val d = Crypto.dec(keys().aes, r.optString("priv"), "regkey|$kid"); val kf = KeyFactory.getInstance("EC")
        val priv = kf.generatePrivate(ECPrivateKeySpec(bi(d), ecSpec)); val e = env.getJSONObject("e")
        val pub = kf.generatePublic(ECPublicKeySpec(ECPoint(bi(e.getString("x")), bi(e.getString("y"))), ecSpec))
        val ka = KeyAgreement.getInstance("ECDH").apply { init(priv); doPhase(pub, true) }; val key = SecretKeySpec(ka.generateSecret().copyOf(32), "AES")
        return { bytes, tag -> Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes, 0, 12)); updateAAD("$aad|$tag".toByteArray()); doFinal(bytes, 12, bytes.size - 12) } }
    }
    fun payload(r: JSONObject): JSONObject { val env = r.getJSONObject("env"); val dec = opener(env, "reg|" + r.optString("code")); return JSONObject(String(dec(Crypto.unb64u(env.getString("p")), "p"))) }
    fun approve(r: JSONObject): Pair<JSONObject, String?> {
        require(me.role == "admin") { "اعتماد طلبات التسجيل لمدير النظام" }
        val env = r.getJSONObject("env"); val dec = opener(env, "reg|" + r.optString("code")); val p = JSONObject(String(dec(Crypto.unb64u(env.getString("p")), "p")))
        val bi = Crypto.blind(keys().hmac, "nid", p.optString("nid")); live("orphans").firstOrNull { bi != null && it.optString("nidIdx") == bi }?.let { throw IllegalArgumentException("رقم هوية الطفل مسجّل مسبقاً لليتيم OR${it.optString("code")}") }
        val photos = REG_KINDS.filter { p.optJSONObject("photos")?.has(it) == true }.mapNotNull { k -> cloud.regMedia(r.optString("id"), k)?.let { k to dec(it, k) } }
        val vals = REG_FIELDS.associateWith { p.optString(it) } + mapOf("whatsappSame" to (if (p.optBoolean("waSame")) "1" else ""), "status" to "review")
        val o = OrphansLogic(cloud).save(vals.filterValues { it.isNotEmpty() }, null, setOf("nid", "guardianNid", "accountNumber"), "اعتماد طلب تسجيل")
        val oid = o.getString("id")
        for ((k, b) in photos) { val ph = p.getJSONObject("photos").optJSONObject(k); cloud.media.put(oid, k, b, ph?.optInt("w") ?: 0, ph?.optInt("h") ?: 0, ph?.optString("mime")?.ifEmpty { null } ?: "image/webp", ph?.optInt("size") ?: b.size) }
        cloud.repo.save("orphans", mapOf("approvedBy" to me.name, "approvedAt" to System.currentTimeMillis(), "regRef" to r.optString("id").take(8).uppercase()) + (p.optString("thumb").takeIf { it.startsWith("data:image/") }?.let { mapOf("thumb" to it) } ?: emptyMap()), oid, reason = "اعتماد طلب تسجيل")
        val pw = runCatching { cloud.accounts.create("or${o.optString("code")}@ghras.ps", o.optString("nameAr"), "orphan", Accounts.ORPHAN_PW, o.optString("code")); Accounts.ORPHAN_PW }.getOrNull()
        cloud.repo.save("regRequests", mapOf("status" to "approved", "orphanId" to oid, "orphanCode" to o.optString("code"), "reviewedBy" to me.name, "reviewedAt" to System.currentTimeMillis()), r.optString("id"))
        cloud.regMediaDrop(r.optString("id"), REG_KINDS); return o to pw
    }
    fun rejectReg(id: String, note: String) { cloud.repo.save("regRequests", mapOf("status" to "rejected", "reviewNote" to note.trim().take(300), "reviewedBy" to me.name, "reviewedAt" to System.currentTimeMillis()), id)
        if (me.role == "admin") cloud.regMediaDrop(id, REG_KINDS) }

    // ── سلة المحذوفات ──
    fun trash() = st.list("trash").sortedByDescending { it.optLong("at") }
    fun restore(key: String) {
        require(me.role == "admin") { "الاستعادة لمدير النظام" }
        val t = st.get("trash", key) ?: throw IllegalArgumentException("العنصر لم يعد في السلة"); val s = t.optString("store"); val rec = JSONObject(t.getJSONObject("rec").toString())
        val id = rec.optString(Repo.KEYPATH[s] ?: "id"); require(st.get(s, id) == null) { "يوجد سجل بنفس المعرّف؛ تعذّرت الاستعادة" }
        val hlc = cloud.clock.now(); rec.put("_hlc", hlc).put("_at", System.currentTimeMillis()).put("_by", me.id); rec.remove("_del")
        st.put(s, rec, force = true); st.enqueue(s, id, if (s == "orphans") id else rec.optString("orphanId"), hlc); st.delete("trash", key)
        st.audit(hlc, JSONObject().put("at", hlc).put("ts", System.currentTimeMillis()).put("userId", me.id).put("userName", me.name).put("action", "restore").put("entity", s).put("entityId", id).put("title", rec.optString("nameAr").ifEmpty { rec.optString("name") }).put("dev", "android"))
        cloud.touch(hlc)
    }

    // ── إعدادات المال (finance.*) والعملات ──
    fun setSetting(key: String, value: Any) = cloud.repo.save("settings", mapOf("key" to key, "value" to value), key, title = key)
    fun addCurrency(code: String, name: String, symbol: String) {
        val c = code.trim().uppercase(); require(Regex("^[A-Z]{3}$").matches(c)) { "رمز العملة ثلاثة أحرف لاتينية (مثل JOD)" }; require(name.isNotBlank()) { "أدخل اسم العملة" }
        require(st.get("currencies", c) == null) { "العملة موجودة" }
        cloud.repo.save("currencies", mapOf("code" to c, "name" to name.trim().take(30), "symbol" to symbol.trim().take(4).ifEmpty { c }, "active" to 1, "order" to 10 + live("currencies").size), c, title = c)
    }
    fun saveAidType(id: String?, name: String, unit: String, active: Boolean) { require(name.isNotBlank()) { "أدخل اسم النوع" }
        cloud.repo.save("aidTypes", mapOf("name" to name.trim().take(40), "unit" to unit.trim().take(20), "active" to if (active) 1 else 0, "order" to (id?.let { st.get("aidTypes", it)?.optInt("order") } ?: (10 + live("aidTypes").size))), id) }
}
