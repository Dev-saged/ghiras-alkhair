package org.ghiras.app.data

import org.ghiras.app.core.Crypto
import org.ghiras.app.core.Text
import org.json.JSONArray
import org.json.JSONObject

// طبقة الكتابة الأصلية: نفس repo.save/seal/project في الويب — دمج، تشفير الحساس بفهرس أعمى، ساعة منطقية، طابور رفع، وسجل تدقيق
class Repo(private val cloud: Cloud) {
    private val st get() = cloud.store

    data class Sens(val kind: String, val cap: String)
    companion object {
        val SENSITIVE: Map<String, Map<String, Sens>> = mapOf(
            "orphans" to mapOf("nid" to Sens("nid", "pii.nid"), "motherNid" to Sens("nid", "pii.nid")),
            "guardians" to mapOf("nid" to Sens("nid", "pii.nid")),
            "wallets" to mapOf("number" to Sens("wallet", "pii.wallet")),
            "regRequests" to mapOf("nid" to Sens("nid", "pii.nid"), "guardianNid" to Sens("nid", "pii.nid")),
            "changeRequests" to mapOf("secret" to Sens("wallet", "pii.wallet")),
        )
        val NAME_FIELDS = mapOf("staff" to listOf("name"), "projects" to listOf("name"), "orphans" to listOf("nameAr", "nameEn"), "guardians" to listOf("nameAr", "nameEn"), "donors" to listOf("name"), "aidTypes" to listOf("name"), "programs" to listOf("name"), "tags" to listOf("name"))
        val KEYPATH = mapOf("currencies" to "code", "regCodes" to "code", "settings" to "key")
        val META = setOf("_hlc", "_at", "_by", "_v", "_created", "_createdBy")
        val KIDS = setOf("wallets", "sponsorships", "aid", "followups", "orphanDonor")
        val FLAT = setOf("donors", "aidTypes", "currencies", "fxRates", "letterheads", "programs", "tags", "changeRequests", "regCodes", "regRequests", "settings", "staff", "staffPay", "projects", "expenses")
        const val DATA_V = 1
        fun kp(s: String) = KEYPATH[s] ?: "id"
        fun aad(s: String, f: String, id: String) = "$s|$f|$id"
        fun sensVal(raw: String): String { val r = raw.trim().take(64); return if (Regex("[A-Za-z]").containsMatchIn(r)) r.uppercase().replace(Regex("\\s"), "") else Text.normDigits(r).ifEmpty { r } }
        private fun brief(v: Any?): Any? = when (v) { null, JSONObject.NULL -> JSONObject.NULL; is String -> v.take(120); is JSONObject, is JSONArray -> v.toString().take(120); else -> v }
        private fun same(a: Any?, b: Any?) = (a?.toString() ?: "null") == (b?.toString() ?: "null")
    }

    private fun need(cap: String) { val u = cloud.user.value ?: throw IllegalStateException("انتهت الجلسة"); require(org.ghiras.app.ui.Caps(u.role).can(cap)) { "لا تملك صلاحية هذا الإجراء" } }
    private fun writeCap(s: String) = when (s) {
        "orphans", "guardians" -> "orphans.write"; "sponsorships", "wallets", "orphanDonor", "currencies", "fxRates" -> "finance.write"
        "aid", "aidTypes" -> "aid.write"; "followups" -> "followups.write"; "donors" -> "donors.write"; "staff", "staffPay" -> "staff.write"
        "projects" -> "projects.write"; "expenses" -> "expenses.write"; "changeRequests" -> "changes.create"; "regCodes", "regRequests" -> "reg.write"; else -> "settings.write"
    }

    // قراءة حقل حساس: يُفك فقط لمن يملك الصلاحية، وإلا يُخفى إلا آخره
    fun open(s: String, f: String, rec: JSONObject?, reveal: Boolean = true): String {
        val tok = rec?.optString(f + "Enc").orEmpty(); val k = cloud.keys
        if (tok.isEmpty() || k == null) return ""
        val plain = runCatching { Crypto.dec(k.aes, tok, aad(s, f, rec!!.optString(kp(s)))) }.getOrDefault("")
        val cap = SENSITIVE[s]?.get(f)?.cap; val u = cloud.user.value
        val ok = reveal && cap != null && u != null && org.ghiras.app.ui.Caps(u.role).can(cap)
        return if (ok) plain else maskTail(plain)
    }
    fun maskTail(v: String) = if (v.length <= 3) "•••" else "•".repeat(minOf(6, v.length - 3)) + v.takeLast(3)

    // حفظ: input حقول خام (الحساسة نصاً عادياً)، والنتيجة السجل كما يُخزَّن
    fun save(s: String, input: Map<String, Any?>, id: String? = null, reason: String = "", title: String? = null): JSONObject {
        need(writeCap(s))
        val u = cloud.user.value!!; val key = kp(s)
        val rid = id ?: (input[key] as? String)?.ifEmpty { null } ?: Crypto.uuid()
        val old = st.get(s, rid); val rec = JSONObject(old?.toString() ?: "{}")
        val spec = SENSITIVE[s].orEmpty()
        for ((k, v) in input) {
            if (k in META || k == "nameN" || k.endsWith("Enc") || k.endsWith("Idx") || k in spec || k in setOf("__proto__", "constructor", "prototype")) continue
            rec.put(k, when (v) { null -> JSONObject.NULL; is String -> v.trim().take(if (s == "letterheads" && k == "logo") 280_000 else 20_000); is Map<*, *> -> JSONObject(v); is List<*> -> JSONArray(v); else -> v })
        }
        rec.put(key, rid)
        val keys = cloud.keys
        for ((f, sp) in spec) {
            if (f !in input) continue
            rec.remove(f); val raw = (input[f] as? String).orEmpty().trim()
            if (raw.isEmpty()) { rec.remove(f + "Enc"); rec.remove(f + "Idx"); continue }
            require(keys != null) { "مفاتيح التشفير غير متاحة — سجّل الدخول من جديد" }
            val v = sensVal(raw)
            rec.put(f + "Enc", Crypto.enc(keys.aes, v, aad(s, f, rid)))
            Crypto.blind(keys.hmac, sp.kind, v)?.let { rec.put(f + "Idx", it) } ?: rec.remove(f + "Idx")
        }
        NAME_FIELDS[s]?.let { fs -> rec.put("nameN", Text.normalizeAr(fs.joinToString(" ") { rec.optString(it) })) }
        val hlc = cloud.clock.now(); val now = System.currentTimeMillis()
        if (old == null) { rec.put("_created", hlc); rec.put("_createdBy", u.id) }
        rec.put("_hlc", hlc).put("_at", now).put("_by", u.id).put("_v", DATA_V)
        val changes = JSONArray()
        for ((f, _) in spec) if (f in input && !same(old?.opt(f + "Idx"), rec.opt(f + "Idx"))) changes.put(JSONObject().put("f", f).put("o", if (old?.has(f + "Idx") == true) "•••" else JSONObject.NULL).put("n", if (rec.has(f + "Idx")) maskTail(sensVal((input[f] as? String).orEmpty())) else JSONObject.NULL).put("s", 1))
        for (k in (old?.keys()?.asSequence()?.toSet().orEmpty() + rec.keys().asSequence().toSet())) {
            if (k in META || k == "nameN" || k == key || k.endsWith("Enc") || k.endsWith("Idx")) continue
            if (!same(old?.opt(k), rec.opt(k))) changes.put(JSONObject().put("f", k).put("o", brief(old?.opt(k))).put("n", brief(rec.opt(k))))
        }
        st.put(s, rec, force = true)
        st.enqueue(s, rid, oidOf(s, rec), hlc)
        audit(if (old == null) "create" else "update", s, rid, changes, hlc, now, reason, title ?: titleOf(s, rec))
        cloud.touch(hlc); return rec
    }

    // حذف: سجل شاهد يُرفع ثم يُزال محلياً (السجل الأصلي يُحفظ في سلة المحذوفات كما في الويب)
    fun remove(s: String, id: String, reason: String = "") {
        need(writeCap(s).replace(".write", ".delete").let { if (s in setOf("sponsorships", "aid", "wallets", "orphanDonor", "followups", "staffPay", "guardians")) writeCap(s) else it })
        val u = cloud.user.value!!; val old = st.get(s, id) ?: return
        val hlc = cloud.clock.now(); val now = System.currentTimeMillis()
        st.put("trash", JSONObject().put("key", "$s:$id").put("id", "$s:$id").put("store", s).put("rec", old).put("at", now).put("by", u.id).put("_hlc", hlc), force = true)
        st.tomb(s, id, oidOf(s, old), hlc)
        audit("delete", s, id, JSONArray(), hlc, now, reason, titleOf(s, old))
        cloud.touch(hlc)
    }

    private fun oidOf(s: String, r: JSONObject) = when { s == "orphans" -> r.optString("id"); s == "guardians" || s in KIDS -> r.optString("orphanId"); else -> "" }
    private fun titleOf(s: String, r: JSONObject) = r.optString("nameAr").ifEmpty { r.optString("name").ifEmpty { r.optString("title").ifEmpty { r.optString("typeName").ifEmpty { r.optString("month") } } } }
    private fun audit(action: String, s: String, id: String, changes: JSONArray, hlc: String, now: Long, reason: String, title: String) {
        val u = cloud.user.value!!
        st.audit(hlc, JSONObject().put("at", hlc).put("ts", now).put("userId", u.id).put("userName", u.name).put("action", action).put("entity", s).put("entityId", id).put("title", title).put("changes", changes).put("reason", reason.take(300)).put("dev", "android"))
    }
}
