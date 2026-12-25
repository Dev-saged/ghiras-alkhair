package org.ghiras.app.data

import org.ghiras.app.core.Text
import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth

// محرك التحليلات منقول من createAnalytics في الويب (٣٤): آخر مراجعة لكل يتيم وشهر، الكفالة الضمنية، التتابع، التنبيهات
class Analytics(private val cloud: Cloud) {
    data class Snap(val fin: Boolean, val aidR: Boolean, val orphans: List<JSONObject>, val oById: Map<String, JSONObject>, val recs: List<JSONObject>, val byO: Map<String, Map<String, JSONObject>>,
                    val aid: List<JSONObject>, val donors: Map<String, JSONObject>, val links: List<JSONObject>, val lk: Map<String, List<JSONObject>>, val mk: Map<String, Set<String>>, val types: Map<String, JSONObject>,
                    val nids: Map<String, String>, val gnids: Set<String>, val wal: Map<String, String>)
    data class Range(val from: String, val to: String)
    data class Filter(val region: String = "", val status: String = "", val loss: String = "", val gender: String = "", val ageMin: Int? = null, val ageMax: Int? = null, val code: String = "", val donorId: String = "", val q: String = "")
    data class Exp(val amount: Double, val currency: String, val value: Double?, val donorId: String)
    data class Miss(val o: JSONObject, val s: JSONObject?, val st: String, val exp: Exp?, val last: String)
    data class Over(val o: JSONObject, val n: Int, val last: String, val exp: Exp?, val due: Double?)
    data class Top(val k: String, val label: String, val o: JSONObject?, val value: Double, val count: Int, val unrated: Map<String, Double>)
    data class Stats(val months: List<String>, val orphans: Int, val spon: Int, val by: Map<String, Int>, val recv: Finance.Totals, val series: List<Triple<String, Double, Int>>, val aidCount: Int, val aidT: Finance.Totals,
                     val byType: List<Pair<String, Int>>, val byRegion: List<Pair<String, Int>>, val byStatus: List<Pair<String, Int>>, val byLoss: List<Pair<String, Int>>, val byDonor: List<Pair<String, Double>>)
    data class Alert(val o: JSONObject, val note: String)
    data class OStmt(val o: JSONObject, val rows: List<Triple<String, JSONObject?, Exp?>>, val recv: Finance.Totals, val aid: List<JSONObject>, val missed: Int)
    data class DStmt(val d: JSONObject, val sp: List<JSONObject>, val recv: Finance.Totals, val kids: List<JSONObject>)

    companion object {
        val ALERT_KINDS = listOf(
            listOf("missed1", "فاته شهر", "calendar", "warn"), listOf("missed2", "فاته شهران فأكثر", "alert", "bad"), listOf("noPhone", "بلا رقم تواصل", "phone", "warn"), listOf("noWallet", "بلا حساب استلام", "sponsor", "warn"),
            listOf("noPhoto", "بلا صورة شخصية", "camera", "info"), listOf("noDocs", "مرفقات ناقصة", "doc", "info"), listOf("incomplete", "ملف غير مكتمل", "orphans", "info"), listOf("conflict", "تعارض في البيانات", "shield", "bad"))
        fun months(from: String, to: String): List<String> { val out = ArrayList<String>(); var m = YearMonth.parse(from); val e = YearMonth.parse(to); while (m <= e && out.size < 120) { out += m.toString(); m = m.plusMonths(1) }; return out }
        fun preset(n: Int) = YearMonth.now().let { Range(it.minusMonths((n - 1).toLong()).toString(), it.toString()) }
        private fun code(o: JSONObject?) = o?.optString("code")?.toIntOrNull() ?: Int.MAX_VALUE
    }
    private val fin get() = cloud.finance
    private fun ok(s: JSONObject?) = s != null && Finance.status(s.optString("status")) == "received"
    private fun live(s: String) = cloud.store.list(s).filter { it.optInt("_del") != 1 }

    fun load(caps: (String) -> Boolean): Snap {
        val f = caps("finance.read"); val a = caps("aid.read"); val dn = caps("donors.read")
        val orphans = live("orphans")
        val rec = HashMap<String, JSONObject>()
        if (f) for (s in live("sponsorships")) { val k = s.optString("orphanId") + "|" + s.optString("month"); val p = rec[k]; if (p == null || s.optInt("rev") > p.optInt("rev")) rec[k] = s }
        val byO = rec.values.groupBy { it.optString("orphanId") }.mapValues { (_, v) -> v.associateBy { it.optString("month") } }
        val links = if (dn || f) live("orphanDonor") else emptyList()
        val mk = live("media").groupBy { it.optString("orphanId") }.mapValues { (_, v) -> v.map { it.optString("kind") }.toSet() }
        return Snap(f, a, orphans, orphans.associateBy { it.optString("id") }, rec.values.toList(), byO, if (a) live("aid") else emptyList(), if (dn) live("donors").associateBy { it.optString("id") } else emptyMap(),
            links, links.filter { it.optInt("active", 1) != 0 }.groupBy { it.optString("orphanId") }, mk, live("aidTypes").associateBy { it.optString("id") },
            orphans.mapNotNull { o -> o.optString("nidIdx").ifEmpty { null }?.let { o.optString("id") to it } }.toMap(), live("guardians").mapNotNull { it.optString("nidIdx").ifEmpty { null } }.toSet(),
            live("wallets").mapNotNull { w -> w.optString("numberIdx").ifEmpty { null }?.let { w.optString("orphanId") to it } }.toMap())
    }

    fun recOf(S: Snap, oid: String, m: String) = S.byO[oid]?.get(m)
    private fun activeIn(l: JSONObject, m: String) = l.optInt("active", 1) != 0 && l.optString("status", "active") != "ended" && (l.optString("startMonth").isEmpty() || l.optString("startMonth") <= m) && (l.optString("endMonth").isEmpty() || l.optString("endMonth") >= m)
    private fun linkFor(S: Snap, oid: String, m: String) = S.lk[oid].orEmpty().filter { activeIn(it, m) }.maxByOrNull { it.optString("startMonth") }
    fun expected(S: Snap, o: JSONObject, m: String): Exp? {
        val l = linkFor(S, o.optString("id"), m); val amount = l?.optDouble("amount")?.takeIf { !it.isNaN() } ?: o.optDouble("sponsorUSD").takeIf { !it.isNaN() && it > 0 } ?: return null
        val cur = l?.optString("currency")?.ifEmpty { null } ?: "USD"; val c = fin.convert(JSONObject().put("amount", amount).put("currency", cur).put("month", m))
        return Exp(amount, cur, c?.takeIf { it.rated }?.value, l?.optString("donorId") ?: o.optString("donorId"))
    }
    fun startOf(S: Snap, o: JSONObject): String {
        val ms = S.byO[o.optString("id")]?.keys.orEmpty(); val ls = S.lk[o.optString("id")].orEmpty().map { it.optString("startMonth") }.filter { it.isNotEmpty() }
        val c = o.optString("_created").takeIf { it.isNotEmpty() }?.let { runCatching { java.time.Instant.ofEpochMilli(it.substringBefore('.').toLong(36)).atZone(java.time.ZoneId.systemDefault()).let { z -> YearMonth.from(z).toString() } }.getOrNull() }
        return (ms + ls + listOfNotNull(c)).minOrNull() ?: YearMonth.now().toString()
    }
    fun sponsored(S: Snap, o: JSONObject) = o.optString("status") !in setOf("suspended", "graduated") && (S.lk[o.optString("id")].orEmpty().isNotEmpty() || o.optDouble("sponsorUSD", 0.0) > 0 || S.byO[o.optString("id")]?.values?.any(::ok) == true)
    fun matches(S: Snap, o: JSONObject, f: Filter): Boolean {
        if (f.region.isNotEmpty() && o.optString("region") != f.region) return false
        if (f.status.isNotEmpty() && o.optString("status", "active").ifEmpty { "active" } != f.status) return false
        if (f.loss.isNotEmpty() && o.optString("lossType") != f.loss) return false
        if (f.gender.isNotEmpty() && o.optString("gender") != f.gender) return false
        if (f.ageMin != null || f.ageMax != null) { val a = OrphanSchema.age(o.optString("dob")) ?: return false; if ((f.ageMin != null && a.first < f.ageMin) || (f.ageMax != null && a.first > f.ageMax)) return false }
        if (f.code.isNotEmpty() && o.optString("code") != f.code) return false
        if (f.donorId.isNotEmpty() && o.optString("donorId") != f.donorId && S.lk[o.optString("id")].orEmpty().none { it.optString("donorId") == f.donorId }) return false
        if (f.q.isNotEmpty() && !Text.normalizeAr("${o.optString("nameAr")} ${o.optString("nameEn")} ${o.optString("guardianName")} or${o.optString("code")}").contains(Text.normalizeAr(f.q))) return false
        return true
    }
    fun scope(S: Snap, f: Filter) = S.orphans.filter { matches(S, it, f) }
    fun lastRecv(S: Snap, oid: String, before: String) = S.byO[oid].orEmpty().filter { (m, s) -> m <= before && ok(s) }.keys.maxOrNull().orEmpty()
    fun streak(S: Snap, o: JSONObject, end: String): Int { val st = startOf(S, o); var n = 0; var m = YearMonth.parse(end); while (m.toString() >= st && n < 60) { if (ok(recOf(S, o.optString("id"), m.toString()))) break; n++; m = m.minusMonths(1) }; return n }

    fun missing(S: Snap, m: String, f: Filter) = scope(S, f).mapNotNull { o ->
        if (!sponsored(S, o) || m < startOf(S, o)) return@mapNotNull null; val s = recOf(S, o.optString("id"), m); if (ok(s)) return@mapNotNull null
        Miss(o, s, s?.let { Finance.status(it.optString("status")) } ?: "none", expected(S, o, m), lastRecv(S, o.optString("id"), m))
    }.sortedBy { code(it.o) }
    fun overdue(S: Snap, n: Int, f: Filter, end: String = YearMonth.now().toString()) = scope(S, f).mapNotNull { o ->
        if (!sponsored(S, o)) return@mapNotNull null; val k = streak(S, o, end); if (k < n) return@mapNotNull null; val e = expected(S, o, end)
        Over(o, k, lastRecv(S, o.optString("id"), end), e, e?.value?.let { Finance.r2(it * k) })
    }.sortedWith(compareByDescending<Over> { it.n }.thenBy { code(it.o) })

    private fun aidRec(a: JSONObject) = JSONObject().put("amount", a.optDouble("value")).put("currency", a.optString("currency")).put("date", a.optString("date")).put("base", a.optString("base")).put("rate", a.optDouble("rate", 0.0))
    private fun inR(m: String, R: Range) = m >= R.from && m <= R.to
    fun stats(S: Snap, R: Range, f: Filter): Stats {
        val ms = months(R.from, R.to); val os = scope(S, f); val ids = os.map { it.optString("id") }.toSet()
        val recs = S.recs.filter { it.optString("orphanId") in ids && inR(it.optString("month"), R) }; val by = Finance.SP_KEYS.associateWith { k -> recs.filter { Finance.status(it.optString("status")) == k } }
        val spon = os.filter { sponsored(S, it) }; val recv = fin.totals(by.getValue("received"))
        val series = ms.map { m -> val rs = by.getValue("received").filter { it.optString("month") == m }; Triple(m, fin.totals(rs).base, rs.size) }
        val aid = S.aid.filter { it.optString("orphanId") in ids && inR(it.optString("date").take(7), R) }
        val reg = os.groupingBy { it.optString("region").ifEmpty { "غير محدد" } }.eachCount().toList().sortedByDescending { it.second }
        val stl = mapOf("active" to "نشط", "review" to "قيد المراجعة", "suspended" to "موقوف", "graduated" to "متخرج"); val ll = mapOf("father" to "يتيم الأب", "mother" to "يتيم الأم", "both" to "يتيم الأبوين")
        return Stats(ms, os.size, spon.size, by.mapValues { it.value.size }, recv, series, aid.size, fin.totals(aid.filter { !it.isNull("value") && it.has("value") }.map(::aidRec)),
            aid.groupBy { S.types[it.optString("typeId")]?.optString("name") ?: it.optString("typeName").ifEmpty { "—" } }.map { it.key to it.value.size }.sortedByDescending { it.second },
            reg, os.groupingBy { stl[it.optString("status", "active").ifEmpty { "active" }] ?: it.optString("status") }.eachCount().toList().sortedByDescending { it.second },
            os.groupingBy { ll[it.optString("lossType")] ?: "غير محدد" }.eachCount().toList().sortedByDescending { it.second },
            by.getValue("received").filter { it.optString("donorId").isNotEmpty() }.groupBy { it.optString("donorId") }.map { (k, g) -> (S.donors[k]?.optString("name") ?: "—") to fin.totals(g).base }.sortedByDescending { it.second })
    }
    fun top(S: Snap, metric: String, target: String, n: Int, R: Range, f: Filter): List<Top> {
        val ids = scope(S, f).map { it.optString("id") }.toSet(); val acc = LinkedHashMap<String, Pair<MutableList<JSONObject>, MutableList<JSONObject>>>()
        fun key(x: JSONObject) = if (target == "donors") x.optString("donorId") else x.optString("orphanId")
        fun add(k: String, sp: Boolean, x: JSONObject) { if (k.isEmpty()) return; val e = acc.getOrPut(k) { mutableListOf<JSONObject>() to mutableListOf() }; (if (sp) e.first else e.second) += x }
        if (metric != "aid") S.recs.forEach { if (it.optString("orphanId") in ids && inR(it.optString("month"), R) && ok(it)) add(key(it), true, it) }
        if (metric != "sponsorship") S.aid.forEach { if (it.optString("orphanId") in ids && inR(it.optString("date").take(7), R)) add(key(it), false, it) }
        return acc.map { (k, e) -> val ts = fin.totals(e.first); val ta = fin.totals(e.second.filter { it.has("value") && !it.isNull("value") }.map(::aidRec)); val un = HashMap(ts.unrated); ta.unrated.forEach { (c, v) -> un[c] = Finance.r2((un[c] ?: 0.0) + v) }
            val o = if (target == "donors") null else S.oById[k]
            Top(k, o?.optString("nameAr") ?: S.donors[k]?.optString("name") ?: "—", o, Finance.r2(ts.base + ta.base), e.first.size + e.second.size, un)
        }.sortedWith(compareByDescending<Top> { it.value }.thenByDescending { it.count }).take(n)
    }
    fun orphanStatement(S: Snap, oid: String, R: Range): OStmt? {
        val o = S.oById[oid] ?: return null; val rows = months(R.from, R.to).map { m -> Triple(m, recOf(S, oid, m), expected(S, o, m)) }
        val aid = S.aid.filter { it.optString("orphanId") == oid && inR(it.optString("date").take(7), R) }.sortedBy { it.optString("date") }
        return OStmt(o, rows, fin.totals(rows.mapNotNull { it.second }.filter(::ok)), aid, rows.count { !ok(it.second) && it.third != null && it.first >= startOf(S, o) })
    }
    fun donorStatement(S: Snap, did: String, R: Range): DStmt? {
        val d = S.donors[did] ?: return null; val sp = S.recs.filter { it.optString("donorId") == did && inR(it.optString("month"), R) }.sortedWith(compareBy<JSONObject> { it.optString("month") }.thenBy { code(S.oById[it.optString("orphanId")]) })
        val kids = (S.links.filter { it.optString("donorId") == did && it.optInt("active", 1) != 0 }.map { it.optString("orphanId") } + S.orphans.filter { it.optString("donorId") == did }.map { it.optString("id") }).toSet()
        return DStmt(d, sp, fin.totals(sp.filter(::ok)), kids.mapNotNull { S.oById[it] }.sortedBy(::code))
    }
    fun alerts(S: Snap, f: Filter): Map<String, List<Alert>> {
        val out = ALERT_KINDS.associate { it[0] to ArrayList<Alert>() }; val prev = YearMonth.now().minusMonths(1).toString(); val today = LocalDate.now().toString()
        val nidG = S.nids.entries.groupBy({ it.value }, { it.key }); val walG = S.wal.entries.groupBy({ it.value }, { it.key })
        fun c(id: String) = "OR${S.oById[id]?.optString("code") ?: "?"}"
        for (o in scope(S, f)) { val id = o.optString("id"); fun add(k: String, n: String) { out.getValue(k) += Alert(o, n) }
            if (S.fin && sponsored(S, o) && prev >= startOf(S, o)) { val k = streak(S, o, prev); val l = lastRecv(S, id, prev).ifEmpty { "لا يوجد" }; if (k == 1) add("missed1", "آخر استلام: $l") else if (k >= 2) add("missed2", "$k أشهر متتالية · آخر استلام: $l") }
            if (o.optString("contactPhone").isEmpty() && o.optString("whatsapp").isEmpty()) add("noPhone", "لا رقم تواصل ولا واتساب")
            if (o.optString("walletType").isEmpty() || o.optString("acct").isEmpty()) add("noWallet", if (o.optString("walletType").isEmpty()) "نوع الحساب غير محدد" else "رقم الحساب غير مسجل")
            val md = S.mk[id].orEmpty(); if ("portrait" !in md) add("noPhoto", "لا صورة شخصية")
            val miss = listOf("birthCert" to "شهادة الميلاد", "guardianId" to "هوية الوصي").filter { it.first !in md }; if (miss.isNotEmpty()) add("noDocs", miss.joinToString("، ") { it.second })
            val mf = OrphanSchema.missing(o); if (mf.isNotEmpty()) add("incomplete", "${OrphanSchema.pct(o)}% · ناقص: " + mf.joinToString("، ") { k -> OrphanSchema.FIELDS.firstOrNull { it.k == k }?.l ?: k })
            val iss = ArrayList<String>(); val a = OrphanSchema.age(o.optString("dob"))
            S.nids[id]?.let { ni -> nidG[ni]?.filter { it != id }?.takeIf { it.isNotEmpty() }?.let { iss += "رقم الهوية مكرر مع ${it.joinToString("، ") { x -> c(x) }}" }; if (ni in S.gnids) iss += "رقم هوية الطفل يطابق هوية وصي مسجل" }
            S.wal[id]?.let { wi -> walG[wi]?.filter { it != id && S.oById[it]?.optString("guardianId") != o.optString("guardianId") }?.takeIf { it.isNotEmpty() }?.let { iss += "رقم الحساب مشترك مع ${it.joinToString("، ") { x -> c(x) }} لوصي مختلف" } }
            if (o.optString("dob").isNotEmpty() && o.optString("dob") > today) iss += "تاريخ الميلاد في المستقبل"
            else if (a != null && a.first >= 18 && o.optString("status", "active").ifEmpty { "active" } == "active") iss += "العمر ${a.first} سنة والملف ما زال نشطاً"
            if (o.optString("martyrDate").isNotEmpty() && o.optString("martyrDate") > today) iss += "تاريخ الاستشهاد في المستقبل"
            if (S.fin) for (m in listOf(YearMonth.now().toString(), prev)) { val s = recOf(S, id, m); val l = linkFor(S, id, m)
                if (ok(s) && l != null && l.optDouble("amount", 0.0) > 0 && l.optString("currency") == s!!.optString("currency") && kotlin.math.abs(s.optDouble("amount") - l.optDouble("amount")) / l.optDouble("amount") > .25) iss += "مبلغ $m يختلف عن رابط الكفالة" }
            if (iss.isNotEmpty()) add("conflict", iss.joinToString(" · "))
        }
        return out.mapValues { (_, v) -> v.sortedBy { code(it.o) } }
    }
}

// الاستعلام الذكي (٣٥): محلل قواعد عربي يحوّل الجملة إلى نوع تقرير ومرشحات
object QueryParser {
    data class Q(var type: String? = null, var preset: Int? = null, var from: String = "", var to: String = "", var region: String = "", var status: String = "", var loss: String = "", var gender: String = "",
                 var ageMin: Int? = null, var ageMax: Int? = null, var code: String = "", var q: String = "", var donorId: String = "", var n: Int? = null, var metric: String? = null, var target: String = "orphans", var over: Int? = null, var alert: String = "", var subject: String = "")
    private val MN = listOf(listOf("يناير", "كانون الثاني"), listOf("فبراير", "شباط"), listOf("مارس", "اذار"), listOf("ابريل", "نيسان"), listOf("مايو", "ايار"), listOf("يونيو", "حزيران"), listOf("يوليو", "تموز"), listOf("اغسطس", "اب"), listOf("سبتمبر", "ايلول"), listOf("اكتوبر", "تشرين الاول"), listOf("نوفمبر", "تشرين الثاني"), listOf("ديسمبر", "كانون الاول")).map { l -> l.map(Text::normalizeAr) }
    private val NW = mapOf("واحد" to 1, "شهر" to 1, "اثنين" to 2, "اثنان" to 2, "شهرين" to 2, "شهران" to 2, "ثلاث" to 3, "ثلاثه" to 3, "اربع" to 4, "اربعه" to 4, "خمس" to 5, "خمسه" to 5, "ست" to 6, "سته" to 6, "سبع" to 7, "سبعه" to 7, "ثمان" to 8, "ثمانيه" to 8, "تسع" to 9, "تسعه" to 9, "عشر" to 10, "عشره" to 10, "عشرين" to 20, "خمسين" to 50)
    private fun num(w: String?) = if (w.isNullOrEmpty()) null else w.toIntOrNull() ?: NW[w]
    private val NUMRX = "(\\d+|${NW.keys.joinToString("|")})"
    private val MONRX = MN.flatten().filter { it != "اب" }.sortedByDescending { it.length }.joinToString("|")
    private fun monIdx(w: String) = MN.indexOfFirst { w in it }
    private fun mk(y: Int, m: Int) = "%d-%02d".format(y, m)

    fun parse(text: String, donors: List<JSONObject> = emptyList(), orphans: List<JSONObject> = emptyList()): Q {
        val out = Q(); val raw = text.trim().take(200); var t = " " + Text.normalizeAr(raw).replace(Regex("[؟?!،,.:؛]"), " ").replace(Regex("\\s+"), " ") + " "
        fun take(rx: Regex, fn: (MatchResult) -> Unit): Boolean { val m = rx.find(t) ?: return false; fn(m); t = t.substring(0, m.range.first) + " " + t.substring(m.range.last + 1); return true }
        val y0 = LocalDate.now().year; val now = YearMonth.now()
        take(Regex("\\s(?:or\\s?|رمز\\s|الرمز\\s|رقم\\s)(\\d{1,6})\\s")) { out.code = it.groupValues[1].toInt().toString() }
        take(Regex("\\sمن\\s(?:شهر\\s)?($MONRX|اب)(?:\\s(20\\d\\d))?\\s(?:الي|حتي|لغايه|ل)\\s(?:شهر\\s)?($MONRX|اب)(?:\\s(20\\d\\d))?\\s")) { m -> val g = m.groupValues
            var ya = (g[2].ifEmpty { g[4] }.ifEmpty { "$y0" }).toInt(); val yb = (g[4].ifEmpty { g[2] }.ifEmpty { "$y0" }).toInt(); val a = monIdx(g[1]) + 1; val b = monIdx(g[3]) + 1
            if (g[2].isEmpty() && g[4].isEmpty() && a > b) ya = yb - 1; out.preset = 0; out.from = mk(ya, a); out.to = mk(yb, b) } ||
        take(Regex("\\s(?:اخر|خلال|لاخر|اخر ال)\\s$NUMRX?\\s?(اشهر|شهور|شهرا|شهر|شهرين|شهران|سنه|سنتين|عام)\\s")) { m -> val u = m.groupValues[2]
            var n = num(m.groupValues[1]) ?: when { u == "شهرين" || u == "شهران" -> 2; u == "سنتين" -> 24; Regex("سنه|عام").containsMatchIn(u) -> 12; else -> 1 }
            if (Regex("سنه|عام").containsMatchIn(u) && m.groupValues[1].isNotEmpty()) n *= 12
            val p = if (n in listOf(1, 3, 6, 12)) n else 0; out.preset = p; if (p == 0) { val r = Analytics.preset(minOf(n, 60)); out.from = r.from; out.to = r.to } } ||
        take(Regex("\\s(?:هذا الشهر|الشهر الحالي|الشهر الجاري)\\s")) { out.preset = 1 } ||
        take(Regex("\\s(?:الشهر الماضي|الشهر السابق|الشهر المنصرم)\\s")) { out.preset = 0; out.from = now.minusMonths(1).toString(); out.to = out.from } ||
        take(Regex("\\s(?:هذه السنه|هذا العام|السنه الحاليه|العام الحالي)\\s")) { out.preset = 0; out.from = "$y0-01"; out.to = now.toString() } ||
        take(Regex("\\s(?:السنه الماضيه|العام الماضي|السنه السابقه|العام السابق)\\s")) { out.preset = 0; out.from = "${y0 - 1}-01"; out.to = "${y0 - 1}-12" } ||
        take(Regex("\\s(?:شهر\\s)?($MONRX)(?:\\s(20\\d\\d))?\\s|\\sشهر\\s(اب)(?:\\s(20\\d\\d))?\\s")) { m -> val g = m.groupValues; val w = g[1].ifEmpty { g[3] }; val y = g[2].ifEmpty { g[4] }.ifEmpty { "$y0" }.toInt(); out.preset = 0; out.from = mk(y, monIdx(w) + 1); out.to = out.from } ||
        take(Regex("\\s(?:عام|سنه|لعام)?\\s?(20\\d\\d)\\s")) { m -> val y = m.groupValues[1]; out.preset = 0; out.from = "$y-01"; out.to = if (y == "$y0") now.toString() else "$y-12" }
        take(Regex("\\s(?:عمر|اعمار|اعمارهم|عمرهم|سن|بعمر|باعمار)\\s(?:بين|من)\\s(\\d+)\\s(?:و|الي|حتي|-)\\s?(\\d+)\\s")) { m -> val a = m.groupValues[1].toInt(); val b = m.groupValues[2].toInt(); out.ageMin = minOf(a, b); out.ageMax = maxOf(a, b) } ||
            take(Regex("\\s(?:اقل|اصغر|دون|تحت)\\s(?:من\\s)?(\\d+)\\s(?:سنه|سنوات|عام|اعوام|سنين)\\s")) { out.ageMax = maxOf(0, it.groupValues[1].toInt() - 1) }
        take(Regex("\\s(?:اكبر|اكثر|فوق)\\s(?:من\\s)?(\\d+)\\s(?:سنه|سنوات|عام|اعوام|سنين)\\s")) { out.ageMin = it.groupValues[1].toInt() + 1 }
        take(Regex("\\s(?:لم\\s(?:يستلم|يستلموا|تستلم|يصل|تصل|تصله|تصلهم|يتسلم)|غير\\s(?:مستلم|المستلمين|المستلمه)|ما\\s(?:استلم|استلموا|وصل)|بدون\\sاستلام|لم\\sيكفل)\\S*\\s")) { out.type = "missing"; if (out.preset == null && out.from.isEmpty()) out.preset = 1 }
        if (out.type == null) take(Regex("\\s(?:ال)?(?:متاخر|متاخرين|متاخرون|منقطع|منقطعين|انقطاع|انقطعت)\\S*(?:\\s(?:عن\\s)?(?:الاستلام|الكفاله))?(?:\\s(?:اكثر\\sمن|منذ|لمده|ب|اكثر)?\\s?$NUMRX?\\s?(?:اشهر|شهور|شهرا|شهر|شهرين|شهران)?)?\\s")) { m ->
            out.type = "overdue"; val n = num(m.groupValues[1]) ?: if (Regex("شهرين|شهران").containsMatchIn(m.value)) 2 else null; if (n != null) out.over = minOf(24, n) }
        if (out.type == null) take(Regex("\\s(?:ال)?(?:اعلي|اكثر|اكبر|افضل|top|ترتيب)\\s?$NUMRX?\\s")) { m -> out.type = "top"; val n = num(m.groupValues[1]); if (n != null && n != 1) out.n = minOf(100, n) }
        if (out.type == null) take(Regex("\\s(?:كشف|كشوف|كشف حساب|حساب)\\s")) { out.type = "statement" }
        if (out.type == null) {
            val ak = listOf(Regex("فاته\\s(?:شهرين|شهران)|شهرين متتاليين") to "missed2", Regex("فاته\\sشهر|فاتهم شهر") to "missed1", Regex("(?:بدون|بلا|ليس لهم|ينقصه)\\s(?:صوره|صور|الصوره)") to "noPhoto", Regex("(?:بدون|بلا)\\s(?:هاتف|رقم|جوال|تواصل|واتساب)") to "noPhone",
                Regex("(?:بدون|بلا)\\s(?:محفظه|حساب|بنك)") to "noWallet", Regex("مرفقات|شهاده ميلاد|هويه الوصي") to "noDocs", Regex("غير\\sمكتمل|ناقص|ناقصه|نواقص|غير كامل") to "incomplete", Regex("تعارض|تناقض|اخطاء|مكرر") to "conflict")
            for ((rx, k) in ak) if (rx.containsMatchIn(t)) { out.type = "alerts"; out.alert = k; t = rx.replace(t, " "); break }
            if (out.type == null && Regex("\\s(?:تنبيه|تنبيهات|مشاكل)\\s").containsMatchIn(t)) out.type = "alerts"
        }
        if (out.type == null && Regex("\\s(?:احصاء|احصائيات|ملخص|اجمالي|كم|عدد|مجموع)\\S*\\s").containsMatchIn(t)) out.type = "stats"
        if (Regex("\\s(?:بال|لل|ال|ب|و)?مساعد\\S*\\s").containsMatchIn(t)) out.metric = "aid" else if (Regex("\\s(?:اجمالي|الاجمالي|المجموع|الكل|كلي)\\s").containsMatchIn(t)) out.metric = "total"
        val donorRx = Regex("\\s(?:بال|لل|ال|ل)?(?:متبرع|متبرعين|متبرعون|كافل|كافلين|كفلاء|داعم|داعمين|مانح|مانحين)\\S*\\s")
        if (out.type == "top" && donorRx.containsMatchIn(t)) { out.target = "donors"; t = donorRx.replace(t, " ") }
        val reg = OrphanSchema.deriveRegion(t); if (reg.isNotEmpty()) out.region = reg
        when { Regex("\\s(?:يتيمات|اليتيمات)\\s").containsMatchIn(t) -> out.gender = "f"; Regex("\\s(?:اناث|الاناث|بنات|البنات|الفتيات|انثي)\\s").containsMatchIn(t) -> out.gender = "f"; Regex("\\s(?:ذكور|الذكور|اولاد|الاولاد|الصبيان|ذكر)\\s").containsMatchIn(t) -> out.gender = "m" }
        when { Regex("\\s(?:ايتام|يتيم|يتيمه|يتيمات|يتامي|فاقدي|فاقد)?\\s?(?:ال)?ابوين\\s").containsMatchIn(t) -> out.loss = "both"; Regex("\\s(?:ايتام|يتيم|يتيمه|يتيمات|يتامي|فاقدي|فاقد)\\s(?:ال)?ام\\s").containsMatchIn(t) -> out.loss = "mother"; Regex("\\s(?:ايتام|يتيم|يتيمه|يتيمات|يتامي|فاقدي|فاقد)\\s(?:ال)?اب\\s").containsMatchIn(t) -> out.loss = "father" }
        when { Regex("\\s(?:نشط|النشطين|النشطه|فعال|الفعاله)\\s").containsMatchIn(t) -> out.status = "active"; Regex("\\s(?:موقوف|الموقوفين|الموقوفه|موقوفه)\\s").containsMatchIn(t) -> out.status = "suspended"; Regex("\\s(?:متخرج|المتخرجين|متخرجون)\\s").containsMatchIn(t) -> out.status = "graduated"; Regex("\\s(?:قيد المراجعه|ملفات المراجعه)\\s").containsMatchIn(t) -> out.status = "review" }
        donors.map { it to Text.normalizeAr(it.optString("name")) }.filter { (_, n) -> n.length >= 3 && t.contains(" " + n.split(" ")[0]) }.sortedByDescending { it.second.length }.firstOrNull { t.contains(it.second) }?.let { (d, n) -> out.donorId = d.optString("id"); t = t.replace(n, " "); if (out.type == "statement") out.subject = "d:" + d.optString("id") }
        Regex("\\s(\\d{1,3})\\s").find(t)?.let { val n = it.groupValues[1].toInt(); if (out.type == "top" && out.n == null) out.n = minOf(100, n) else if (out.type == "overdue" && out.over == null) out.over = minOf(24, n) }
        if (out.type == "statement" && out.code.isNotEmpty() && out.subject.isEmpty()) orphans.firstOrNull { it.optString("code") == out.code }?.let { out.subject = "o:" + it.optString("id"); out.code = "" }
        val rest = t.replace(Regex("\\s(?:من|في|الذين|اللذين|التي|الي|على|عن|هم|هل|ما|ماذا|اعرض|اظهر|عرض|قائمه|الايتام|ايتام|يتيم|اليتيم|الاطفال|طفل|كفاله|الكفاله|الكفالات|كفالات|الشهر|شهر|اشهر|و|او|مع|لي|لهم|بين|حسب|خلال|اكثر|كل|جميع|سنه|سنوات|عمر)(?=\\s)"), " ").replace(Regex("\\s+"), " ").trim()
        if (rest.isNotEmpty() && out.type == null && out.region.isEmpty() && out.code.isEmpty() && out.preset == null && out.gender.isEmpty() && out.loss.isEmpty()) out.q = raw
        return out
    }
}
