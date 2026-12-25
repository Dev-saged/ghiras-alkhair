package org.ghiras.app.data

import org.ghiras.app.core.Text
import org.json.JSONObject
import java.time.LocalDate
import java.time.Period

// منطق الأيتام منقول من ORPHAN_FIELDS/createOrphans في الويب: الحقول نفسها، المطلوب نفسه، الاكتمال نفسه
object OrphanSchema {
    data class F(val k: String, val l: String, val sec: String, val req: Boolean = false, val type: String = "text", val max: Int = 120, val sens: Boolean = false, val fin: Boolean = false, val ltr: Boolean = false)
    val FIELDS = listOf(
        F("code", "الرمز", "child", true, "code"), F("nameAr", "اسم الطفل", "child", true, max = 80), F("nameEn", "الاسم بالإنجليزية", "child", max = 80, ltr = true),
        F("nid", "رقم هوية الطفل", "child", true, "nid", sens = true), F("dob", "تاريخ الميلاد", "child", true, "date"), F("gender", "الجنس", "child", type = "enum"), F("status", "الحالة", "child", type = "enum"),
        F("martyrName", "اسم الشهيد", "loss", true, max = 80), F("martyrDate", "تاريخ الاستشهاد", "loss", true, "date"), F("lossType", "نوع الفقد", "loss", type = "enum"),
        F("guardianName", "اسم الوصي", "guardian", true, max = 80), F("guardianRelation", "صلة القرابة", "guardian", true, "enum"), F("guardianNid", "رقم هوية الوصي", "guardian", true, "nid", sens = true),
        F("contactPhone", "رقم التواصل", "guardian", true, "phone"), F("whatsapp", "واتساب", "guardian", true, "phone"),
        F("walletType", "نوع الحساب", "finance", true, "enum", fin = true), F("provider", "اسم البنك / المحفظة", "finance", max = 60, fin = true), F("accountNumber", "رقم الحساب", "finance", true, "account", sens = true, fin = true),
        F("holderName", "صاحب الحساب", "finance", max = 80, fin = true), F("donorId", "المتبرع المرسل", "finance", true, "donor"), F("sponsorUSD", "مبلغ الكفالة ($)", "finance", type = "number", fin = true),
        F("region", "المنطقة", "home", type = "region"), F("housing", "السكن", "home", type = "enum"), F("city", "المدينة", "home", max = 60), F("residence", "مكان الإقامة الحالي", "home", max = 200),
        F("birthPlace", "مكان الولادة", "extra", max = 60), F("motherName", "اسم الأم", "extra", max = 80), F("motherNid", "رقم هوية الأم", "extra", type = "nid", sens = true),
        F("guardianNameEn", "اسم الوصي بالإنجليزية", "extra", max = 80, ltr = true), F("listNo", "رقم القائمة", "extra", max = 20), F("story", "نبذة عن المعاناة", "extra", type = "long"), F("needs", "الاحتياجات", "extra", type = "long"), F("notes", "ملاحظات", "extra", type = "long"),
    )
    val OF = FIELDS.associateBy { it.k }
    val SECTIONS = listOf(Triple("child", "بيانات الطفل", "orphans"), Triple("loss", "الشهيد والفقد", "leaf"), Triple("guardian", "الوصي والتواصل", "user"), Triple("finance", "الحساب والكفالة", "sponsor"), Triple("home", "السكن والمنطقة", "home"), Triple("extra", "بيانات إضافية", "doc"))
    val OPTS = mapOf(
        "gender" to listOf("m" to "ذكر", "f" to "أنثى"),
        "status" to listOf("active" to "نشط", "review" to "قيد المراجعة", "suspended" to "موقوف", "graduated" to "متخرج"),
        "lossType" to listOf("father" to "يتيم الأب", "mother" to "يتيم الأم", "both" to "يتيم الأبوين"),
        "guardianRelation" to listOf("mother" to "الأم", "grandfather" to "الجد", "grandmother" to "الجدة", "uncle" to "العم", "maternalUncle" to "الخال", "aunt" to "العمة", "maternalAunt" to "الخالة", "brother" to "الأخ", "sister" to "الأخت", "other" to "أخرى"),
        "walletType" to listOf("bank" to "بنك فلسطين", "jawwalpay" to "جوال باي", "palpay" to "بال باي"),
        "housing" to listOf("house" to "منزل", "rented" to "منزل مستأجر", "relatives" to "عند الأقارب", "tent" to "خيمة", "shelter" to "مركز إيواء", "damaged" to "منزل متضرر"),
    )
    val REGIONS = listOf("غزة", "الشمال", "الوسطى", "خانيونس", "رفح")
    val REQ = FIELDS.filter { it.req }.map { it.k }
    fun optLabel(k: String, v: String?) = OPTS[k]?.firstOrNull { it.first == v }?.second ?: v.orEmpty()

    private fun empty(v: Any?) = v == null || v == JSONObject.NULL || v.toString().isEmpty()
    private fun filled(o: JSONObject, k: String) = when (k) {
        "guardianNid" -> o.optInt("gnid") == 1 || !empty(o.opt("guardianNid")); "accountNumber" -> o.optInt("acct") == 1 || !empty(o.opt("accountNumber"))
        "nid" -> o.has("nidEnc") || !empty(o.opt("nid")); else -> !empty(o.opt(k))
    }
    fun pct(o: JSONObject) = Math.round(REQ.count { filled(o, it) } * 100f / REQ.size)
    fun missing(o: JSONObject) = REQ.filter { !filled(o, it) }

    fun age(dob: String?): Pair<Int, Int>? = runCatching { val p = Period.between(LocalDate.parse(dob), LocalDate.now()); if (p.years < 0) null else p.years to p.months }.getOrNull()
    private fun yl(y: Int) = when { y == 1 -> "سنة"; y == 2 -> "سنتان"; y <= 10 -> "$y سنوات"; else -> "$y سنة" }
    private fun ml(m: Int) = when { m == 1 -> "شهر"; m == 2 -> "شهران"; m <= 10 -> "$m أشهر"; else -> "$m شهراً" }
    fun ageLabel(a: Pair<Int, Int>?) = when { a == null -> "—"; a.first == 0 -> if (a.second > 0) ml(a.second) else "حديث الولادة"; a.second > 0 -> "${yl(a.first)} و${ml(a.second)}"; else -> yl(a.first) }
    fun ageShort(a: Pair<Int, Int>?) = when { a == null -> ""; a.first == 0 -> ml(maxOf(1, a.second)); else -> yl(a.first) }
    fun normCode(v: String?): String { val s = v.orEmpty().trim().take(20).uppercase().replace(Regex("^OR[-\\s]?"), "").replace(Regex("[^0-9A-Z-]"), ""); return if (Regex("^\\d+$").matches(s)) s.toInt().toString() else s }
    fun normPhone(v: String?): String {
        var d = Text.normDigits(v); if (d.isEmpty()) return ""; d = d.removePrefix("00"); if (Regex("^0(97[02])").containsMatchIn(d)) d = d.substring(1)
        return when { Regex("^97[02]\\d{9}$").matches(d) -> d; Regex("^0\\d{9}$").matches(d) -> "970" + d.substring(1); Regex("^5\\d{8}$").matches(d) -> "970$d"; else -> d }
    }
    fun fmtPhone(v: String?): String { val d = v.orEmpty(); return if (Regex("^97[02]\\d{9}$").matches(d)) "0" + d.substring(3, 6) + "-" + d.substring(6, 9) + "-" + d.substring(9) else d }
    fun deriveRegion(text: String): String { val t = Text.normalizeAr(text); return when {
        t.isEmpty() -> ""; "رفح" in t -> "رفح"; Regex("خانيونس|خان يونس|مواصي").containsMatchIn(t) -> "خانيونس"; Regex("النصيرات|دير البلح|البريج|المغازي|الزوايده|الوسطي").containsMatchIn(t) -> "الوسطى"
        Regex("جباليا|بيت لاهيا|بيت حانون|الشمال").containsMatchIn(t) -> "الشمال"; Regex("غزه|الرمال|الشجاعيه|الزيتون|تل الهوا|الشيخ رضوان|النصر").containsMatchIn(t) -> "غزة"; else -> "" } }

    // نفس Orphans.check: أخطاء تمنع الحفظ
    fun check(v: Map<String, String>): Map<String, String> = buildMap {
        for (k in listOf("nid", "guardianNid", "motherNid")) { val s = v[k].orEmpty(); if (s.isEmpty() || '•' in s) continue; if (!Text.nidValid(s)) put(k, "رقم هوية غير صحيح") }
        for (k in listOf("dob", "martyrDate")) { val s = v[k].orEmpty(); if (s.isNotEmpty() && runCatching { LocalDate.parse(s) > LocalDate.now() }.getOrDefault(true)) put(k, "تاريخ غير صحيح") }
        for (k in listOf("contactPhone", "whatsapp")) { val s = normPhone(v[k]); if (s.isNotEmpty() && s.length < 9) put(k, "رقم غير صحيح") }
    }
}

// حفظ ملف اليتيم كما في Orphans.save: الوصي سجل مستقل بالفهرس الأعمى، والمحفظة إصدارات
class OrphansLogic(private val cloud: Cloud) {
    private val st get() = cloud.store
    private val repo get() = cloud.repo
    fun nextCode() = (st.list("orphans").maxOfOrNull { it.optString("code").toIntOrNull() ?: 0 } ?: 0) + 1
    fun currentWallet(oid: String) = st.byOrphan("wallets", oid).maxByOrNull { it.optInt("version") }
    fun guardian(o: JSONObject) = o.optString("guardianId").takeIf { it.isNotEmpty() }?.let { st.get("guardians", it) }

    fun save(vals: Map<String, String>, id: String?, dirty: Set<String>, reason: String = ""): JSONObject {
        val old = id?.let { st.get("orphans", it) }; require(id == null || old != null) { "الملف غير موجود" }
        require(vals["nameAr"]?.trim().orEmpty().ifEmpty { old?.optString("nameAr").orEmpty() }.isNotEmpty()) { "اسم الطفل مطلوب" }
        OrphanSchema.check(vals.filterKeys { it in dirty || id == null }).entries.firstOrNull()?.let { throw IllegalArgumentException("${OrphanSchema.OF[it.key]?.l ?: it.key}: ${it.value}") }
        val code = old?.optString("code") ?: OrphanSchema.normCode(vals["code"]).ifEmpty { nextCode().toString() }
        val newId = id ?: org.ghiras.app.core.Crypto.uuid()
        var guardianId = old?.optString("guardianId")?.ifEmpty { null }; var gnid = old?.optInt("gnid") ?: 0
        val gName = (vals["guardianName"] ?: old?.optString("guardianName").orEmpty()).trim().take(80)
        val phone = OrphanSchema.normPhone(vals["contactPhone"] ?: old?.optString("contactPhone"))
        if ("guardianNid" in dirty) {
            val gv = Text.normDigits(vals["guardianNid"])
            if (gv.isNotEmpty()) {
                val bi = cloud.keys?.let { org.ghiras.app.core.Crypto.blind(it.hmac, "nid", gv) }
                val hit = bi?.let { b -> st.list("guardians").firstOrNull { it.optString("nidIdx") == b } }
                guardianId = if (hit != null) { if (gName.isNotEmpty() && gName != hit.optString("nameAr")) repo.save("guardians", mapOf("nameAr" to gName), hit.getString("id")); hit.getString("id") }
                else repo.save("guardians", mapOf("nameAr" to gName, "nid" to gv, "phone" to phone, "orphanId" to newId)).getString("id")
                gnid = 1
            } else gnid = 0
        } else if (gName.isNotEmpty() && guardianId == null) guardianId = repo.save("guardians", mapOf("nameAr" to gName, "phone" to phone, "orphanId" to newId)).getString("id")
        else if (gName.isNotEmpty() && guardianId != null && gName != old?.optString("guardianName")) repo.save("guardians", mapOf("nameAr" to gName), guardianId)
        val rec = linkedMapOf<String, Any?>("code" to code)
        for (f in OrphanSchema.FIELDS) {
            if (f.k in setOf("code", "guardianNid", "accountNumber", "donorId") || f.fin || f.k !in vals) continue
            val raw = vals[f.k].orEmpty()
            if (f.sens) { if (f.k in dirty) rec[f.k] = Text.normDigits(raw); continue }
            rec[f.k] = when (f.type) { "phone" -> OrphanSchema.normPhone(raw); "long" -> raw.trim().take(2000); "number" -> raw.filter { it.isDigit() || it == '.' }.toDoubleOrNull()?.takeIf { it > 0 }; "code" -> OrphanSchema.normCode(raw); else -> raw.trim().take(f.max) }
        }
        rec["guardianId"] = guardianId; rec["gnid"] = gnid; rec["guardianName"] = gName
        vals["whatsappSame"]?.let { rec["whatsappSame"] = it == "1" }
        if ((rec["whatsappSame"] as? Boolean) ?: old?.optBoolean("whatsappSame") == true) rec["whatsapp"] = rec["contactPhone"] ?: old?.optString("contactPhone").orEmpty()
        if ((rec["region"] as? String).isNullOrEmpty() && old?.optString("region").isNullOrEmpty()) OrphanSchema.deriveRegion("${vals["residence"].orEmpty()} ${vals["city"].orEmpty()}").takeIf { it.isNotEmpty() }?.let { rec["region"] = it }
        vals["donorId"]?.let { rec["donorId"] = it.ifEmpty { null } }
        val fin = org.ghiras.app.ui.Caps(cloud.user.value!!.role).can("finance.write")
        val walletTouched = fin && (listOf("walletType", "provider", "holderName").any { it in vals && vals[it].orEmpty().trim() != old?.optString(it).orEmpty() } || "accountNumber" in dirty)
        var number = ""
        if (walletTouched) {
            if ("accountNumber" in dirty) number = vals["accountNumber"].orEmpty().trim().take(40)
            else if (old?.optInt("acct") == 1) { val cur = currentWallet(id!!); number = repo.open("wallets", "number", cur); require(number.isNotEmpty() && '•' !in number) { "أعد إدخال رقم الحساب لتعديل بيانات المحفظة" } }
            for (k in listOf("walletType", "provider", "holderName")) if (k in vals) rec[k] = vals[k].orEmpty().trim()
            rec["acct"] = if (number.isNotEmpty()) 1 else 0
        }
        if (fin && "sponsorUSD" in vals) rec["sponsorUSD"] = vals["sponsorUSD"].orEmpty().filter { it.isDigit() || it == '.' }.toDoubleOrNull()?.takeIf { it > 0 }
        val merged = JSONObject(old?.toString() ?: "{}").apply { rec.forEach { (k, v) -> put(k, v ?: JSONObject.NULL) }; if ("nid" in dirty) put("nid", rec["nid"]) }
        rec["pct"] = OrphanSchema.pct(merged)
        val saved = repo.save("orphans", rec, newId, reason)
        if (walletTouched && (number.isNotEmpty() || rec["walletType"] != null)) {
            val prev = currentWallet(saved.getString("id"))
            repo.save("wallets", mapOf("orphanId" to saved.getString("id"), "type" to (rec["walletType"] ?: old?.optString("walletType").orEmpty()), "provider" to (rec["provider"] ?: old?.optString("provider").orEmpty()),
                "holderName" to (rec["holderName"] ?: old?.optString("holderName").orEmpty()), "version" to (prev?.optInt("version") ?: 0) + 1, "supersedes" to prev?.optString("id"), "validFrom" to LocalDate.now().toString()) + (if (number.isNotEmpty()) mapOf("number" to number) else emptyMap()))
        }
        return saved
    }

    // بحث موحّد: الاسم المطبّع، الرمز، الهاتف، أو رقم الهوية عبر الفهرس الأعمى
    fun search(q: String, all: List<JSONObject>): List<JSONObject> {
        val t = q.trim(); if (t.isEmpty()) return all
        val n = Text.normalizeAr(t); val d = Text.normDigits(t); val c = OrphanSchema.normCode(t)
        val bi = if (d.length == 9) cloud.keys?.let { org.ghiras.app.core.Crypto.blind(it.hmac, "nid", d) } else null
        return all.filter { o -> o.optString("nameN").contains(n) || (c.isNotEmpty() && o.optString("code") == c) || (d.length >= 4 && (o.optString("contactPhone").contains(d) || o.optString("whatsapp").contains(d))) || (bi != null && o.optString("nidIdx") == bi) }
    }
}
