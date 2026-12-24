package org.ghiras.app.data

import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth

// منطق المال منقول من createFinance في الويب: العملة الأساس، أسعار الصرف المؤرخة، التحويل، والمراجعات الشهرية
class Finance(private val cloud: Cloud) {
    private val st get() = cloud.store
    companion object {
        val SP_KEYS = listOf("received", "pending", "review", "notArrived")
        val SP_LABEL = mapOf("received" to "مستلمة", "pending" to "قيد الانتظار", "review" to "قيد المراجعة", "notArrived" to "لم تصل")
        val METHODS = listOf("bank" to "تحويل بنكي", "wallet" to "محفظة إلكترونية", "jawwalpay" to "جوال باي", "palpay" to "بال باي", "exchange" to "صرافة", "cash" to "نقداً", "western" to "ويسترن يونيون", "other" to "أخرى")
        val CUR_SEED = listOf("USD" to "دولار أمريكي", "ILS" to "شيكل", "EUR" to "يورو")
        private val LEGACY = mapOf("pending" to "pending", "paid" to "received", "arrived" to "received", "due" to "pending", "held" to "notArrived", "cancelled" to "notArrived")
        fun status(s: String) = if (s in SP_KEYS) s else LEGACY[s] ?: s
        fun r2(v: Double) = Math.round(v * 100) / 100.0
        fun monthEnd(m: String) = YearMonth.parse(m).atEndOfMonth().toString()
    }

    private fun setting(k: String) = st.get("settings", k)?.opt("value")?.toString()
    val base get() = setting("finance.baseCurrency")?.takeIf { Regex("^[A-Z]{3}$").matches(it) } ?: "ILS"
    val fee get() = setting("finance.transferFeeILS")?.toDoubleOrNull()?.takeIf { it >= 0 } ?: 9.0
    fun currencies(): List<Pair<String, String>> { val c = st.list("currencies").filter { it.optInt("active", 1) != 0 }.sortedBy { it.optInt("order", 99) }.map { it.optString("code") to it.optString("name") }
        return (c + CUR_SEED).distinctBy { it.first } }
    private fun rates() = st.list("fxRates").filter { it.optDouble("rate", 0.0) > 0 && Regex("^[A-Z]{3}/[A-Z]{3}$").matches(it.optString("pair")) && it.optInt("_del") != 1 }
        .sortedWith(compareByDescending<JSONObject> { it.optString("date") }.thenByDescending { it.optString("_hlc") })

    data class Rate(val rate: Double, val date: String)
    fun rateFor(code: String, date: String = LocalDate.now().toString()): Rate? {
        val b = base; if (code == b) return Rate(1.0, date)
        for (x in rates()) { if (x.optString("date") > date) continue
            if (x.optString("pair") == "$code/$b") return Rate(x.getDouble("rate"), x.optString("date"))
            if (x.optString("pair") == "$b/$code") return Rate(Math.round(1 / x.getDouble("rate") * 1e4) / 1e4, x.optString("date")) }
        return null
    }
    data class Conv(val rated: Boolean, val amount: Double, val currency: String, val value: Double = 0.0, val net: Double = 0.0, val rate: Double = 0.0, val rateDate: String = "")
    fun convert(s: JSONObject): Conv? {
        val amt = s.optDouble("amount", Double.NaN); if (amt.isNaN()) return null
        val cur = s.optString("currency"); val b = base
        val date = s.optString("receivedDate").ifEmpty { s.optString("month").takeIf { it.isNotEmpty() }?.let(::monthEnd) ?: s.optString("date").ifEmpty { LocalDate.now().toString() } }
        val rt = when { cur == b -> Rate(1.0, date); s.optString("base") == b && s.optDouble("rate", 0.0) > 0 -> Rate(s.getDouble("rate"), s.optString("rateDate").ifEmpty { date }); else -> rateFor(cur, date) }
            ?: return Conv(false, amt, cur)
        val v = r2(amt * rt.rate); val f = maxOf(0.0, s.optDouble("fee", 0.0).let { if (it.isNaN()) 0.0 else it })
        return Conv(true, amt, cur, v, r2(maxOf(0.0, v - f)), rt.rate, rt.date)
    }
    data class Totals(val count: Int, val base: Double, val net: Double, val unrated: Map<String, Double>)
    fun totals(recs: List<JSONObject>): Totals {
        var n = 0; var b = 0.0; var nt = 0.0; val u = HashMap<String, Double>()
        for (s in recs) { val c = convert(s) ?: continue; n++; if (c.rated) { b = r2(b + c.value); nt = r2(nt + c.net) } else u[c.currency] = r2((u[c.currency] ?: 0.0) + c.amount) }
        return Totals(n, b, nt, u)
    }
    fun monthRecords(m: String): Map<String, JSONObject> = st.list("sponsorships").filter { it.optString("month") == m && it.optInt("_del") != 1 }.groupBy { it.optString("orphanId") }.mapValues { (_, v) -> v.maxBy { it.optInt("rev") } }
    private fun activeIn(l: JSONObject, m: String) = l.optInt("active", 1) != 0 && l.optString("status", "active") != "ended" && (l.optString("startMonth").isEmpty() || l.optString("startMonth") <= m) && (l.optString("endMonth").isEmpty() || l.optString("endMonth") >= m)

    // صفوف الشهر كما في batchRows: كل يتيم له ربط فعّال أو كفالة ضمنية أو سجل
    data class Row(val o: JSONObject, val src: String, val rec: JSONObject?, val donorId: String, val amount: Double?, val currency: String, val method: String, val status: String)
    fun rows(m: String): List<Row> {
        val cur = monthRecords(m); val act = HashMap<String, JSONObject>()
        for (l in st.list("orphanDonor")) { if (l.optInt("_del") == 1 || !activeIn(l, m)) continue; val p = act[l.optString("orphanId")]; if (p == null || l.optString("startMonth") > p.optString("startMonth")) act[l.optString("orphanId")] = l }
        return st.list("orphans").filter { it.optInt("_del") != 1 }.mapNotNull { o ->
            val rec = cur[o.optString("id")]; val l = act[o.optString("id")]
            val src = when { l != null -> "link"; o.optDouble("sponsorUSD", 0.0) > 0 -> "implicit"; rec != null -> "record"; else -> return@mapNotNull null }
            val dDonor = l?.optString("donorId") ?: o.optString("donorId"); val dAmt = (l?.optDouble("amount") ?: o.optDouble("sponsorUSD")).takeIf { !it.isNaN() && it > 0 }
            val dCur = l?.optString("currency")?.ifEmpty { null } ?: "USD"; val dMethod = l?.optString("method")?.ifEmpty { null } ?: o.optString("walletType")
            if (rec != null) Row(o, src, rec, rec.optString("donorId").ifEmpty { dDonor }, rec.optDouble("amount"), rec.optString("currency").ifEmpty { dCur }, rec.optString("method").ifEmpty { dMethod }, status(rec.optString("status")))
            else Row(o, src, null, dDonor, dAmt, dCur, dMethod, "none")
        }.sortedBy { it.o.optString("code").toIntOrNull() ?: Int.MAX_VALUE }
    }

    // تسجيل مراجعة جديدة للشهر (prepare + recordSponsorship)
    fun record(orphanId: String, month: String, status: String, amount: Double?, currency: String, receivedDate: String, fee: Double?, donorId: String, method: String, txnNo: String, note: String): JSONObject {
        require(status in SP_KEYS) { "اختر حالة الكفالة" }; require(Regex("^\\d{4}-(0[1-9]|1[0-2])$").matches(month)) { "صيغة الشهر يجب أن تكون YYYY-MM" }
        require(currencies().any { it.first == currency }) { "عملة غير معروفة" }
        require(amount != null || status == "notArrived") { "أدخل المبلغ" }; if (amount != null) require(amount in 0.0..1e7) { "المبلغ خارج النطاق المنطقي" }
        require(status != "received" || receivedDate.isNotEmpty()) { "حدّد تاريخ الاستلام" }; require(receivedDate.isEmpty() || receivedDate <= LocalDate.now().toString()) { "تاريخ الاستلام في المستقبل" }
        if (fee != null) require(fee in 0.0..1e5) { "العمولة غير منطقية" }
        val o = st.get("orphans", orphanId) ?: throw IllegalArgumentException("اليتيم غير موجود")
        val rec = JSONObject().put("orphanId", orphanId).put("month", month).put("orphanCode", o.optString("code")).put("amount", amount ?: 0.0).put("currency", currency).put("donorId", donorId.take(80)).put("method", method)
            .put("receivedDate", receivedDate).put("status", status).put("txnNo", txnNo.trim().take(60)).put("noticeId", "").put("note", note.trim().take(300)).put("fee", fee ?: 0.0).put("base", base)
        convert(rec)?.takeIf { it.rated }?.let { rec.put("rate", it.rate).put("rateDate", it.rateDate).put("amountBase", it.value).put("netBase", it.net) }
        val prev = st.list("sponsorships").filter { it.optString("orphanId") == orphanId && it.optString("month") == month }.maxByOrNull { it.optInt("rev") }
        val u = cloud.user.value!!
        val input = rec.keys().asSequence().associateWith { rec.get(it) } + mapOf("rev" to (prev?.optInt("rev") ?: 0) + 1, "supersedes" to prev?.optString("id"), "recordedBy" to JSONObject().put("id", u.id).put("name", u.name), "recordedAt" to System.currentTimeMillis())
        return cloud.repo.save("sponsorships", input, org.ghiras.app.core.Crypto.uuid(), title = "$month · مراجعة ${(prev?.optInt("rev") ?: 0) + 1}")
    }

    fun addRate(pair: String, rate: Double, date: String): JSONObject {
        require(Regex("^[A-Z]{3}/[A-Z]{3}$").matches(pair)) { "زوج العملات غير صالح" }; require(rate > 0 && rate < 1e6) { "سعر غير منطقي" }; require(date <= LocalDate.now().toString()) { "التاريخ في المستقبل" }
        return cloud.repo.save("fxRates", mapOf("pair" to pair, "rate" to rate, "date" to date, "source" to "manual"))
    }
}
