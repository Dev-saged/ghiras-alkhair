package org.ghiras.app.data

import org.ghiras.app.core.Col
import org.ghiras.app.core.Doc
import org.ghiras.app.core.Sec
import org.ghiras.app.core.Table
import org.ghiras.app.core.Text
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

// الاستيراد من Excel كما في الويب (codeImportDlg وOrphans.plan): معاينة أولاً، ثم يُحفظ الصحيح ويُذكر سبب الباقي
class Importer(private val cloud: Cloud) {
    enum class Kind(val title: String, val noun: String, val cap: String) { Orphans("استيراد الأيتام", "ملف يتيم", "orphans.write"), Aid("استيراد المساعدات", "مساعدة", "aid.write"), Sponsor("استيراد الكفالات", "سجل كفالة", "finance.write") }
    // status: new · update · skip · error
    class Item(val row: Int, val status: String, val code: String, val name: String, val notes: List<String>, val run: (() -> JSONObject?)? = null)
    data class C(val k: String, val l: String, val req: Boolean = false, val hint: String = "", val syn: List<String> = emptyList())
    class Result(val done: Int, val errors: List<Triple<Int, String, String>>, val accounts: Int)

    private val st get() = cloud.store
    private fun live(s: String) = st.list(s).filter { it.optInt("_del") != 1 }
    private fun n(v: Any?) = Text.normalizeAr(Table.text(v))
    private fun can(c: String) = cloud.user.value?.let { org.ghiras.app.ui.Caps(it.role).can(c) } == true

    fun columns(k: Kind): List<C> = when (k) {
        Kind.Orphans -> OrphanSchema.FIELDS.map { f -> C(f.k, f.l, f.req, OrphanSchema.OPTS[f.k]?.joinToString(" / ") { it.second } ?: when (f.type) { "date" -> "YYYY-MM-DD"; "nid" -> "9 أرقام"; "donor" -> "اسم المتبرع كما في النظام"; else -> "" }, SYN[f.k].orEmpty()) }
        Kind.Aid -> listOf(C("code", "كود اليتيم", true, "الرقم فقط أو بصيغة OR604"), C("date", "التاريخ", true, "YYYY-MM-DD"), C("type", "نوع المساعدة", true, cloud.ledger.aidTypes().joinToString(" / ") { it.optString("name") }), C("qty", "الكمية", hint = "رقم، اختياري"),
            C("value", "القيمة", hint = "إلزامية للمساعدة النقدية"), C("currency", "العملة", hint = "افتراضي ${cloud.finance.base}"), C("donor", "الجهة المانحة", hint = "اسم المتبرع كما في النظام، اختياري"), C("source", "المصدر / الحملة"), C("note", "ملاحظة"))
        Kind.Sponsor -> listOf(C("code", "كود اليتيم", true, "الرقم فقط أو بصيغة OR604"), C("month", "الشهر", true, "YYYY-MM"), C("status", "الحالة", true, Finance.SP_KEYS.joinToString(" / ") { Finance.SP_LABEL[it].orEmpty() }), C("amount", "المبلغ", hint = "إلزامي إلا إذا الحالة «لم تصل»"),
            C("currency", "العملة", true, "USD / ILS"), C("donor", "الكافل / المتبرع", hint = "اسم كما في النظام، اختياري"), C("method", "طريقة الصرف", hint = Finance.METHODS.joinToString(" / ") { it.second }), C("receivedDate", "تاريخ الاستلام", hint = "إلزامي إذا الحالة «مستلمة»"), C("txnNo", "رقم التحويل"), C("note", "ملاحظة"))
    }
    fun template(k: Kind) = Doc("قالب", sections = listOf(Sec("البيانات", columns(k).map { Col(it.l + if (it.req) " *" else "", .24f) }, emptyList()),
        Sec("دليل الأعمدة", listOf(Col("العمود", .24f), Col("إلزامي", .12f), Col("ملاحظات", .64f)), columns(k).map { listOf(it.l, if (it.req) "نعم" else "—", it.hint) })), name = "قالب ${k.title}")

    // مطابقة العناوين: تطابق تام ثم احتواء، وكل حقل لعمود واحد
    private fun hkey(v: Any?) = n(v).filter { it.isLetterOrDigit() || it == '#' }
    fun autoMap(k: Kind, head: List<Any>): List<String> {
        val cols = columns(k).map { c -> c.k to (c.syn + c.l + c.k).map(::hkey).filter { it.isNotEmpty() } }; val hits = ArrayList<Triple<Int, String, Int>>()
        head.forEachIndexed { i, h -> val hk = hkey(Table.text(h).replace("*", "")); if (hk.isNotEmpty()) for ((ck, keys) in cols) { val s = if (hk in keys) 3 else if (hk.length >= 4 && keys.any { it.length >= 4 && (it in hk || hk in it) }) 2 else 0; if (s > 0) hits += Triple(i, ck, s) } }
        val map = MutableList(head.size) { "" }; val used = HashSet<String>()
        for ((i, ck, _) in hits.sortedByDescending { it.third }) if (map[i].isEmpty() && used.add(ck)) map[i] = ck
        return map
    }
    fun headerRow(k: Kind, rows: List<List<Any>>) = rows.take(15).indices.maxByOrNull { i -> autoMap(k, rows[i]).count { it.isNotEmpty() } * 100 - i } ?: 0

    fun plan(k: Kind, rows: List<List<Any>>, head: Int, map: List<String>, update: Boolean = true): List<Item> {
        val body = rows.drop(head + 1).mapIndexed { i, r -> head + 2 + i to map.withIndex().filter { it.value.isNotEmpty() }.associate { (c, key) -> key to (r.getOrNull(c) ?: "") } }
        return when (k) { Kind.Orphans -> planOrphans(body, update); Kind.Aid -> planByCode(body, ::aidRow); Kind.Sponsor -> planByCode(body, ::spRow) }
    }

    private fun planByCode(body: List<Pair<Int, Map<String, Any>>>, f: (Int, JSONObject, Map<String, Any>) -> Item): List<Item> {
        val by = live("orphans").associateBy { it.optString("code") }
        return body.map { (row, c) -> val code = Text.normDigits(Table.text(c["code"])); val o = by[code]
            when { code.isEmpty() -> Item(row, "error", Table.text(c["code"]), "", listOf("بلا كود يتيم")); o == null -> Item(row, "error", code, "", listOf("الكود غير موجود"))
                else -> runCatching { f(row, o, c) }.getOrElse { Item(row, "error", code, o.optString("nameAr"), listOf(it.message ?: "صف غير صالح")) } } }
    }
    private fun byName(l: List<JSONObject>, v: Any?): JSONObject? { val q = n(v); if (q.isEmpty()) return null; return l.firstOrNull { n(it.optString("name")) == q } ?: l.firstOrNull { val x = n(it.optString("name")); x.isNotEmpty() && (q in x || x in q) } }
    private fun byLabel(l: List<Pair<String, String>>, v: Any?): String { val q = n(v); return if (q.isEmpty()) "" else l.firstOrNull { n(it.first) == q || n(it.second) == q }?.first.orEmpty() }
    private fun donor(v: Any?, warn: MutableList<String>): String { if (n(v).isEmpty() || !can("donors.read")) return ""; val d = byName(live("donors"), v); if (d == null) warn += "لم يُعثر على متبرع باسم «${Table.text(v)}»"; return d?.optString("id").orEmpty() }
    private fun num(v: Any?): Double? { if (v is Double) return v; val s = n(v).replace(",", "").replace("٬", "").replace("٫", "."); if (s.isEmpty()) return null; return requireNotNull(s.replace(Regex("[^0-9.\\-]"), "").toDoubleOrNull()) { "رقم غير صالح «${Table.text(v)}»" } }
    private fun day(v: Any?, label: String): String = requireNotNull(Table.date(v)) { "$label غير صالح «${Table.text(v)}»" }.first
    private fun cur(v: Any?) = Table.text(v).uppercase().ifEmpty { cloud.finance.base }.also { c -> require(cloud.finance.currencies().any { it.first == c }) { "عملة غير معروفة «$c»" } }

    private fun aidRow(row: Int, o: JSONObject, c: Map<String, Any>): Item {
        val warn = ArrayList<String>(); val t = requireNotNull(byName(cloud.ledger.aidTypes(), c["type"])) { "نوع المساعدة «${Table.text(c["type"])}» غير معروف" }
        val date = day(c["date"], "التاريخ"); require(date.isNotEmpty()) { "حدّد تاريخ التسليم" }; require(date <= LocalDate.now().toString()) { "التاريخ في المستقبل" }
        val value = num(c["value"]); require(!Cloud.isCash(t) || value != null) { "المساعدة النقدية تتطلب قيمة" }; val qty = num(c["qty"]); val cr = if (value != null) cur(c["currency"]) else ""; val d = donor(c["donor"], warn)
        return Item(row, "new", o.optString("code"), o.optString("nameAr"), warn) { cloud.addAid(o.getString("id"), t.getString("id"), date, qty, Table.text(c["note"]), value, cr, d, Table.text(c["source"])) }
    }
    private fun spRow(row: Int, o: JSONObject, c: Map<String, Any>): Item {
        val warn = ArrayList<String>(); val stt = byLabel(Finance.SP_KEYS.map { it to Finance.SP_LABEL[it].orEmpty() }, c["status"]); require(stt.isNotEmpty()) { "حالة «${Table.text(c["status"])}» غير معروفة" }
        val m = c["month"].let { v -> if (v is Double) day(v, "الشهر").take(7) else n(v).replace('/', '-').let { s -> Regex("^(\\d{4})-(\\d{1,2})$").find(s)?.destructured?.let { (y, mo) -> "$y-${mo.padStart(2, '0')}" } ?: Table.date(v)?.first?.take(7).orEmpty() } }
        require(Regex("^\\d{4}-(0[1-9]|1[0-2])$").matches(m)) { "صيغة الشهر يجب أن تكون YYYY-MM" }
        val a = num(c["amount"]); require(a != null || stt == "notArrived") { "أدخل المبلغ" }; val rd = day(c["receivedDate"], "تاريخ الاستلام"); require(stt != "received" || rd.isNotEmpty()) { "حدّد تاريخ الاستلام" }
        val cr = cur(c["currency"]); val d = donor(c["donor"], warn); val id = o.getString("id"); if (cloud.finance.monthRecords(m).containsKey(id)) warn += "للشهر سجل سابق؛ تُحفظ مراجعة جديدة"
        return Item(row, "new", o.optString("code"), o.optString("nameAr"), warn) { cloud.finance.record(id, m, stt, a, cr, rd, cloud.finance.fee, d, byLabel(Finance.METHODS, c["method"]), Table.text(c["txnNo"]), Table.text(c["note"])) }
    }

    private fun planOrphans(body: List<Pair<Int, Map<String, Any>>>, update: Boolean): List<Item> {
        val logic = OrphansLogic(cloud); val all = live("orphans"); val by = all.associateBy { it.optString("code") }; val nids = all.filter { it.optString("nidIdx").isNotEmpty() }.associateBy { it.optString("nidIdx") }
        var next = logic.nextCode(); val seenC = HashSet<String>(); val seenN = HashSet<String>(); val fin = can("finance.write"); val donors = if (can("donors.read")) live("donors") else emptyList()
        return body.map { (row, raw) ->
            val v = HashMap<String, String>(); val err = ArrayList<String>(); val warn = ArrayList<String>()
            for ((k, x) in raw) { if (x == "") continue; val f = OrphanSchema.OF[k] ?: continue; if (f.fin && !fin) continue
                when (f.type) {
                    "date" -> Table.date(x).let { d -> if (d == null) err += "${f.l} غير صالح" else { v[k] = d.first; if (d.second) warn += "${f.l} ملتبس بين اليوم والشهر — اعتُمد ${d.first}" } }
                    "enum" -> { val e = byLabel(OrphanSchema.OPTS[k].orEmpty(), x).ifEmpty { ENUM[k]?.get(n(x)).orEmpty() }; if (e.isEmpty()) warn += "${f.l}: «${Table.text(x)}» غير معروف" else v[k] = e }
                    "nid" -> v[k] = Text.normDigits(Table.text(x)); "donor" -> { val d = byName(donors, x); if (d != null) v[k] = d.optString("id") else warn += "لم يُعثر على متبرع باسم «${Table.text(x)}»" }
                    "code" -> v[k] = OrphanSchema.normCode(Text.normalizeAr(Table.text(x))); else -> v[k] = Table.text(x) } }
            v["nameAr"]?.let { v["nameAr"] = it.replace(Regex("^\\s*(الطفله|الطفلة|الطفل)\\s+"), "").take(80) }
            val ph = v["contactPhone"].orEmpty(); val wa = v["whatsapp"].orEmpty()
            if (ph.isEmpty() && wa.isNotEmpty()) v["contactPhone"] = wa; if (wa.isEmpty() && ph.isNotEmpty()) v["whatsapp"] = ph
            if (ph.isNotEmpty() || wa.isNotEmpty()) v["whatsappSame"] = if (OrphanSchema.normPhone(v["contactPhone"]) == OrphanSchema.normPhone(v["whatsapp"])) "1" else ""
            if (v["guardianRelation"].isNullOrEmpty() && !v["guardianName"].isNullOrEmpty() && n(v["guardianName"]) == n(v["motherName"])) v["guardianRelation"] = "mother"
            if (v["nameAr"].isNullOrEmpty()) err += "اسم الطفل مفقود"
            if (v["code"].isNullOrEmpty()) { while (by.containsKey(next.toString()) || next.toString() in seenC) next++; v["code"] = (next++).toString(); warn += "رمز مولَّد ${v["code"]}" }
            OrphanSchema.check(v).forEach { (k, m) -> err += "${OrphanSchema.OF[k]?.l}: $m" }
            var status = "new"; var target: JSONObject? = null; val code = v.getValue("code")
            if (!seenC.add(code)) { status = "skip"; warn += "رمز مكرر داخل الملف" }
            val nid = v["nid"].orEmpty(); if (nid.isNotEmpty() && !seenN.add(nid) && status != "skip") { status = "skip"; warn += "رقم هوية مكرر داخل الملف" }
            if (status == "new") { target = by[code] ?: cloud.keys?.let { ks -> org.ghiras.app.core.Crypto.blind(ks.hmac, "nid", nid) }?.let { nids[it] }
                if (target != null) { status = if (update) "update" else "skip"; warn += "موجود مسبقاً: ${target!!.optString("nameAr")} (OR${target!!.optString("code")})" } }
            if (err.isNotEmpty()) status = "error"
            val t = target?.optString("id")
            Item(row, status, target?.optString("code") ?: code, v["nameAr"].orEmpty(), err + warn, if (status == "new" || status == "update") ({
                val dirty = listOf("nid", "guardianNid", "motherNid", "accountNumber").filter { !v[it].isNullOrEmpty() }.toSet() + (if (t == null) emptySet() else v.keys)
                logic.save(if (t == null) v else v - "code", t, dirty, "استيراد") }) else null)
        }
    }

    // الحفظ خارج خيط الواجهة؛ كل صف مستقل، والإيقاف يحفظ ما تم
    fun commit(items: List<Item>, accounts: Boolean, stop: () -> Boolean, tick: (Int, Int, String) -> Unit): Result {
        val todo = items.filter { it.run != null }; var done = 0; val errs = ArrayList<Triple<Int, String, String>>(); val fresh = ArrayList<JSONObject>()
        for ((i, x) in todo.withIndex()) { if (stop()) break; runCatching { x.run!!() }.onSuccess { r -> done++; if (x.status == "new" && r != null) fresh += r }.onFailure { errs += Triple(x.row, x.name, it.message ?: "تعذّر الحفظ") }; tick(i + 1, todo.size, "السجلات") }
        var acc = 0
        if (accounts && fresh.isNotEmpty()) { val have = cloud.accounts.users().map { it.optString("orphanId") }.toSet()
            for ((i, o) in fresh.withIndex()) { if (stop()) break; if (o.optString("id") !in have) runCatching { cloud.accounts.create("or${o.optString("code")}@ghras.ps", o.optString("nameAr"), "orphan", Accounts.ORPHAN_PW, o.optString("code")); acc++ }.onFailure { errs += Triple(0, o.optString("nameAr"), "الحساب: ${it.message}") }; tick(i + 1, fresh.size, "حسابات الأيتام") } }
        return Result(done, errs, acc)
    }
    fun errorsDoc(items: List<Item>, r: Result) = Doc("أخطاء الاستيراد", sections = listOf(Sec("الأخطاء", listOf(Col("الصف", .1f), Col("الاسم", .35f), Col("السبب", .55f)), items.filter { it.status == "error" }.map { listOf(it.row, it.name.ifEmpty { it.code }, it.notes.joinToString("، ")) } + r.errors.map { listOf(it.first, it.second, it.third) })), name = "أخطاء الاستيراد ${LocalDate.now()}")

    // كشف مستفيدي المشروع كما في readBeneficiaries
    fun beneficiaries(b: ByteArray, file: String): JSONObject {
        val rows = Table.read(b).first().rows
        val hi = rows.take(10).indices.maxByOrNull { i -> rows[i].count { it is String && it.isNotBlank() && !Regex("^[\\d\\s\\-+/.]+$").matches(it.trim()) } * 100 - i } ?: 0
        val head = rows[hi].take(10).mapIndexed { i, h -> Table.text(h).take(40).ifEmpty { "عمود ${i + 1}" } }; val body = rows.drop(hi + 1); val keep = JSONArray(); var size = 0
        for (r in body) { val o = JSONArray(); head.indices.forEach { i -> val v = r.getOrNull(i) ?: ""; if (v is Double) o.put(if (v % 1.0 == 0.0) v.toLong() else v) else o.put(v.toString().take(80)) }; size += o.toString().length; if (size > 600_000) break; keep.put(o) }
        return JSONObject().put("head", JSONArray(head)).put("rows", keep).put("count", body.size).put("file", file.take(80)).put("at", System.currentTimeMillis())
    }

    private companion object {
        val SYN: Map<String, List<String>> = mapOf(
            "code" to listOf("م", "#", "الرمز", "رمز", "الكود", "كود", "code", "رقم اليتيم", "رمز اليتيم", "orphan code"),
            "nameAr" to listOf("اسم اليتيم", "اسم الطفل", "الاسم", "الاسم الرباعي", "اسم اليتيم رباعي", "اسم الطفل رباعي", "الاسم كامل", "الاسم الكامل", "name of the orphan child", "orphan name", "child name", "name"),
            "nameEn" to listOf("name of the orphan child in en", "الاسم بالانجليزي", "الاسم بالانجليزيه", "english name", "name en"),
            "nid" to listOf("id number", "رقم الهويه", "رقم هويه اليتيم", "هويه اليتيم", "هويه الطفل", "رقم هويه الطفل", "national id", "الهويه", "رقم الهويه للطفل"),
            "dob" to listOf("date of birth", "تاريخ الميلاد", "تاريخ الولاده", "الميلاد", "dob", "birth date"),
            "gender" to listOf("الجنس", "gender", "sex"),
            "status" to listOf("الحاله", "status", "حاله الكفاله"),
            "martyrName" to listOf("اسم الشهيد", "اسم الاب", "اسم الاب الشهيد", "اسم المتوفى", "father name", "martyr name"),
            "martyrDate" to listOf("تاريخ الاستشهاد", "تاريخ الوفاه", "تاريخ استشهاد", "martyrdom date", "date of death"),
            "lossType" to listOf("نوع الفقد", "نوع اليتم", "loss type"),
            "guardianName" to listOf("اسم الوصي", "guardian's name", "guardian name", "الوصي"),
            "guardianRelation" to listOf("صله القرابه", "صله الوصي", "القرابه", "relation", "relationship"),
            "guardianNid" to listOf("guardian's id number", "رقم هويه الوصي", "هويه الوصي", "guardian id"),
            "contactPhone" to listOf("رقم التواصل", "الهاتف", "رقم الهاتف", "رقم الجوال", "الجوال", "جوال الوصي", "رقم جوال الوصي", "phone", "mobile", "contact"),
            "whatsapp" to listOf("رقم الواتساب", "الواتساب", "واتساب", "whatsapp number", "whatsapp", "رقم الواتس"),
            "walletType" to listOf("بنك/محفظه", "بنك محفظه", "نوع الحساب", "نوع المحفظه", "bank/wallet", "wallet type"),
            "provider" to listOf("اسم البنك", "البنك", "اسم المحفظه", "provider", "bank name"),
            "accountNumber" to listOf("رقم الحساب", "رقم المحفظه", "account number", "iban", "رقم الايبان"),
            "holderName" to listOf("صاحب الحساب", "اسم صاحب الحساب", "account holder", "holder"),
            "donorId" to listOf("المرسل", "الكافل", "المتبرع", "الجهه المرسله", "sender", "donor", "sponsor"),
            "sponsorUSD" to listOf("اليواس", "المبلغ بالدولار", "usd", "amount usd", "مبلغ الكفاله"),
            "region" to listOf("المنطقه", "المحافظه", "region", "governorate"),
            "housing" to listOf("السكن", "نوع السكن", "housing"),
            "city" to listOf("المدينه", "city"),
            "residence" to listOf("مكان الاقامه الحالي", "مكان الاقامه الحالى", "مكان الاقامه", "العنوان", "السكن الحالي", "location", "address"),
            "birthPlace" to listOf("مكان الولاده", "مكان الميلاد", "place of birth"),
            "motherName" to listOf("اسم الام", "اسم ام اليتيم", "mother name"),
            "motherNid" to listOf("رقم هويه الام", "رقم هويه ام اليتيم", "هويه الام", "mother id"),
            "guardianNameEn" to listOf("guardian's name en", "guardian name en"),
            "listNo" to listOf("رقم القائمه", "القائمه", "list no"),
            "story" to listOf("نبذه عن معاناه اليتيم", "نبذه", "القصه", "story"),
            "needs" to listOf("احتياجات اليتيم", "الاحتياجات", "needs"),
            "notes" to listOf("ملاحظات", "notes", "ملاحظه"),
        )
        // OPT_ALIAS في الويب
        val ENUM: Map<String, Map<String, String>> = mapOf(
            "walletType" to mapOf("جوالباي" to "jawwalpay", "بنك" to "bank"), "gender" to mapOf("male" to "m", "female" to "f", "بنت" to "f", "ولد" to "m"),
            "lossType" to mapOf("اب" to "father", "الاب" to "father", "ام" to "mother", "الام" to "mother", "الابوين" to "both", "ابوين" to "both"),
            "guardianRelation" to mapOf("ام" to "mother", "والده" to "mother", "الوالده" to "mother", "جد" to "grandfather", "جده" to "grandmother", "عم" to "uncle", "خال" to "maternalUncle", "عمه" to "aunt", "خاله" to "maternalAunt", "اخ" to "brother", "اخت" to "sister"),
            "status" to mapOf("فعال" to "active", "مكفول" to "active"),
        )
    }
}
