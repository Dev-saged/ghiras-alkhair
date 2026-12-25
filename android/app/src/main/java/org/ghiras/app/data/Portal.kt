package org.ghiras.app.data

import org.ghiras.app.core.Crypto
import org.ghiras.app.core.Text
import org.json.JSONObject

// بوابة اليتيم: selfSave/selfSub من الويب، وتطبيقها على أجهزة الفريق كما في applySelfSub
class Portal(private val cloud: Cloud) {
    companion object {
        val SELF_FIELDS = listOf("nameAr", "nameEn", "dob", "gender", "martyrName", "martyrDate", "lossType", "guardianName", "guardianRelation", "contactPhone", "whatsapp", "whatsappSame", "walletType", "provider", "holderName", "region", "housing", "city", "residence", "birthPlace", "motherName", "guardianNameEn", "story", "needs")
        val SELF_SECRET = listOf("nid", "motherNid", "guardianNid", "accountNumber")
        val SELF_REQ = listOf("nameAr", "nid", "dob", "gender", "martyrName", "martyrDate", "lossType", "guardianName", "guardianRelation", "guardianNid", "contactPhone", "whatsapp", "walletType", "accountNumber", "region", "residence")
        val CR_FIELDS = listOf("unlock" to "فتح الملف للتعديل", "contactPhone" to "رقم التواصل", "whatsapp" to "واتساب", "address" to "العنوان", "walletType" to "نوع الحساب", "accountNumber" to "رقم الحساب", "guardianName" to "اسم الوصي", "other" to "طلب آخر")
        fun editable(o: JSONObject?) = o != null && (o.optInt("selfLock") != 1 || o.optLong("selfUntil") > System.currentTimeMillis())
    }
    private val st get() = cloud.store
    private fun keys() = cloud.keys ?: throw IllegalStateException("الجلسة مقفلة")

    fun me(): JSONObject? = cloud.user.value?.orphanId?.takeIf { it.isNotEmpty() }?.let { st.get("orphans", it) }
    fun latest(store: String, oid: String) = st.list(store).filter { it.optString("orphanId") == oid && it.optInt("_del") != 1 }
    fun sponsorMonths(oid: String) = latest("sponsorships", oid).groupBy { it.optString("month") }.map { (_, g) -> g.maxBy { it.optInt("rev") } }.sortedByDescending { it.optString("month") }
    fun aid(oid: String) = latest("aid", oid).sortedByDescending { it.optString("date") }
    fun myRequests(oid: String) = st.list("changeRequests").filter { it.optString("orphanId") == oid && it.optInt("_del") != 1 }.sortedByDescending { it.optString("_hlc") }
    fun missing(o: JSONObject): List<String> { val s = o.optJSONObject("_selfS") ?: JSONObject()
        return SELF_REQ.filter { f -> when (f) { "nid" -> !o.has("nidIdx") && !s.has("nid"); "guardianNid" -> o.optInt("gnid") != 1 && !s.has("guardianNid"); "accountNumber" -> o.optInt("acct") != 1 && !s.has("accountNumber"); else -> o.optString(f).isEmpty() } } }

    fun selfSave(input: Map<String, String>, secrets: Map<String, String>, confirm: Boolean): JSONObject {
        val u = cloud.user.value ?: throw IllegalStateException("الجلسة مقفلة"); require(u.role == "orphan") { "لا صلاحية" }
        val oid = u.orphanId; val old = st.get("orphans", oid) ?: throw IllegalArgumentException("لم يُربط حسابك بملف بعد")
        require(editable(old)) { "ملفك مقفل؛ اطلب فتح التعديل من الإدارة" }
        val rec = JSONObject(old.toString()); val sec = old.optJSONObject("_selfS")?.let { JSONObject(it.toString()) } ?: JSONObject(); var changed = 0
        for (f in SELF_FIELDS) { if (f !in input) continue
            val raw = input.getValue(f); val v: Any = when (f) { "whatsappSame" -> raw == "1" || raw == "true"; "contactPhone", "whatsapp" -> OrphanSchema.normPhone(raw); else -> raw.trim().take(2000) }
            if (rec.opt(f)?.toString() != v.toString()) { rec.put(f, v); changed++ } }
        for (f in SELF_SECRET) { val r = secrets[f]?.trim()?.take(40).orEmpty(); if (r.isEmpty() || '•' in r) continue
            val v = if (f == "accountNumber") r.uppercase().replace(Regex("[\\s-]"), "") else Text.normDigits(r); if (v.isEmpty()) continue
            sec.put(f, Crypto.enc(keys().aes, v, "self|$f|$oid")); changed++
            when (f) { "nid", "motherNid" -> { rec.put(f + "Enc", Crypto.enc(keys().aes, v, Repo.aad("orphans", f, oid))); Crypto.blind(keys().hmac, "nid", v)?.let { rec.put(f + "Idx", it) } }; "guardianNid" -> rec.put("gnid", 1); else -> rec.put("acct", 1) } }
        rec.put("_selfS", sec)
        if (confirm) { rec.put("selfLock", 1).put("selfAt", System.currentTimeMillis()).put("selfUntil", 0); changed++ }
        if (changed == 0) return old
        rec.put("nameN", Text.normalizeAr("${rec.optString("nameAr")} ${rec.optString("nameEn")}")); rec.put("pct", OrphanSchema.pct(rec))
        val hlc = cloud.clock.now(); rec.put("_hlc", hlc).put("_at", System.currentTimeMillis()).put("_by", u.id)
        st.put("orphans", rec, force = true); st.enqueue("selfSubs", oid, oid, hlc)
        st.audit(hlc, JSONObject().put("at", hlc).put("ts", System.currentTimeMillis()).put("userId", u.id).put("userName", u.name).put("action", "update").put("entity", "orphans").put("entityId", oid).put("title", rec.optString("nameAr")).put("reason", "تحديث ذاتي").put("dev", "android"))
        cloud.touch(hlc); return rec
    }
    // ما يُرفع لوثيقة selfSubs (selfSub في الويب)
    fun sub(oid: String): JSONObject? { val o = st.get("orphans", oid) ?: return null; val v = JSONObject()
        for (f in SELF_FIELDS) if (o.has(f)) v.put(f, o.get(f)); for (f in listOf("nidEnc", "nidIdx", "motherNidEnc", "motherNidIdx", "thumb", "gnid", "acct")) if (o.has(f) && !o.isNull(f)) v.put(f, o.get(f))
        return JSONObject().put("id", oid).put("o", v).put("s", o.optJSONObject("_selfS") ?: JSONObject()).put("confirm", if (o.optInt("selfLock") == 1) 1 else 0).put("at", o.optLong("selfAt")).put("_hlc", o.optString("_hlc")) }

    // على أجهزة الفريق: تطبيق التحديث الذاتي ما دام الملف مفتوحاً بحسب وقت الخادم
    fun applySub(sub: JSONObject, ts: String?): Int {
        val u = cloud.user.value ?: return 0; val caps = org.ghiras.app.ui.Caps(u.role); if (!caps.can("orphans.write")) return 0
        val id = sub.optString("id"); val O = sub.optJSONObject("o") ?: return 0; val o = st.get("orphans", id) ?: return 0
        val h = sub.optString("_hlc"); val main = h > o.optString("selfHlc"); val wal = caps.can("finance.write") && h > o.optString("selfWHlc"); if (!main && !wal) return 0
        val at = ts?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() } ?: System.currentTimeMillis()
        if (o.optInt("selfLock") == 1 && o.optLong("selfUntil") < at) return 0
        cloud.clock.recv(h); val v = HashMap<String, String>(); val dirty = HashSet<String>(); val k = keys()
        fun open(tok: String?, aad: String) = tok?.takeIf { it.isNotEmpty() }?.let { runCatching { Crypto.dec(k.aes, it, aad) }.getOrNull() }.orEmpty()
        if (main) { for (f in SELF_FIELDS) if (O.has(f) && f !in setOf("walletType", "provider", "holderName")) v[f] = O.opt(f)?.toString().orEmpty()
            for (f in listOf("nid", "motherNid")) open(O.optString(f + "Enc"), "orphans|$f|$id").takeIf { it.isNotEmpty() }?.let { v[f] = it; dirty += f }
            open(sub.optJSONObject("s")?.optString("guardianNid"), "self|guardianNid|$id").takeIf { it.isNotEmpty() }?.let { v["guardianNid"] = it; dirty += "guardianNid" } }
        if (wal) { for (f in listOf("walletType", "provider", "holderName")) if (O.has(f)) v[f] = O.optString(f)
            open(sub.optJSONObject("s")?.optString("accountNumber"), "self|accountNumber|$id").takeIf { it.isNotEmpty() }?.let { v["accountNumber"] = it; dirty += "accountNumber" } }
        OrphansLogic(cloud).save(v, id, dirty, "تحديث من اليتيم")
        val lock = sub.optInt("confirm") == 1 && main && !(o.optInt("selfLock") == 1 && o.optLong("selfAt") >= sub.optLong("at"))
        cloud.repo.save("orphans", buildMap { if (main) put("selfHlc", h); if (wal) put("selfWHlc", h); if (lock) { put("selfLock", 1); put("selfAt", sub.optLong("at").takeIf { it > 0 } ?: System.currentTimeMillis()); put("selfUntil", 0) }
            O.optString("thumb").takeIf { main && it.startsWith("data:image/") }?.let { put("thumb", it) } }, id, reason = "تحديث من اليتيم")
        return 1
    }
    fun request(field: String, value: String, note: String): JSONObject {
        val u = cloud.user.value ?: throw IllegalStateException("الجلسة مقفلة"); require(CR_FIELDS.any { it.first == field }) { "اختر نوع الطلب" }
        require(field == "unlock" || field == "other" || value.isNotBlank()) { "أدخل القيمة المطلوبة" }; require(field != "other" || note.isNotBlank()) { "اكتب طلبك" }
        val base = mapOf("orphanId" to u.orphanId, "field" to field, "note" to note.trim().take(300), "status" to "pending", "requestedBy" to u.name)
        return cloud.repo.save("changeRequests", base + if (field == "accountNumber") mapOf("secret" to value.trim()) else mapOf("value" to value.trim().take(300)))
    }
}
