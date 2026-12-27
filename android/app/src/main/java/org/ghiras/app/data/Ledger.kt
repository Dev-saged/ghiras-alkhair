package org.ghiras.app.data

import org.ghiras.app.core.Text
import org.json.JSONObject
import java.time.LocalDate

// المتبرعون والمصروفات وسجل المساعدات: نفس مخططات الموقع (DONOR_SCHEMA وexpenseSchema وVIEWS.aid)
class Ledger(private val cloud: Cloud) {
    private val st get() = cloud.store
    companion object {
        val DONOR_KIND = listOf("person" to "فرد", "org" to "مؤسسة", "partner" to "جهة شريكة", "group" to "مجموعة")
        val EXP_CATS = listOf(Triple("stationery", "قرطاسية ومطبوعات", "doc"), Triple("transport", "مواصلات", "swap"), Triple("admin", "مصاريف إدارية", "settings"), Triple("ops", "مصاريف تشغيلية", "box"), Triple("services", "خدمات واتصالات", "phone"), Triple("other", "أخرى", "coins"))
    }
    private fun live(s: String) = st.list(s).filter { it.optInt("_del") != 1 }

    fun expCats(): List<Triple<String, String, String>> {
        val extra = runCatching { org.json.JSONArray(st.get("settings", "finance.expCats")?.opt("value")?.toString() ?: "[]") }.getOrNull()
        val ex = (0 until (extra?.length() ?: 0)).mapNotNull { extra!!.optJSONObject(it) }.map { Triple(it.optString("k").take(24), it.optString("l").take(40), "coins") }
        return EXP_CATS + ex.filter { e -> EXP_CATS.none { it.first == e.first } }
    }

    fun donors() = live("donors").sortedBy { it.optString("nameN") }
    fun saveDonor(v: Map<String, String>, id: String?): JSONObject {
        val name = v["name"].orEmpty().trim(); require(name.isNotEmpty()) { "أدخل اسم المتبرع" }
        if (id == null) require(live("donors").none { it.optString("nameN") == Text.normalizeAr(name) }) { "يوجد متبرع بهذا الاسم" }
        val email = v["email"].orEmpty().trim(); require(email.isEmpty() || Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$").matches(email)) { "بريد إلكتروني غير صالح" }
        return cloud.repo.save("donors", mapOf("name" to name.take(80), "kind" to (v["kind"]?.takeIf { k -> DONOR_KIND.any { it.first == k } } ?: "person"), "country" to v["country"].orEmpty().take(40),
            "phone" to v["phone"].orEmpty().replace(Regex("[^\\d+]"), "").take(24), "email" to email.take(80), "note" to v["note"].orEmpty().take(400), "active" to if (v["active"] == "0") 0 else 1), id)
    }
    // ملخص المتبرع: الأيتام المرتبطون وما استُلم منه (آخر مراجعة لكل يتيم وشهر)
    data class DonorSum(val kids: List<JSONObject>, val recs: List<JSONObject>, val total: Finance.Totals)
    fun donorSum(id: String): DonorSum {
        val links = live("orphanDonor").filter { it.optString("donorId") == id && it.optInt("active", 1) != 0 }.map { it.optString("orphanId") }.toSet()
        val kids = live("orphans").filter { it.optString("id") in links || it.optString("donorId") == id }
        val recs = st.list("sponsorships").filter { it.optString("donorId") == id }.groupBy { it.optString("orphanId") + "|" + it.optString("month") }.values.map { g -> g.maxBy { it.optInt("rev") } }.sortedByDescending { it.optString("month") }
        return DonorSum(kids, recs, cloud.finance.totals(recs.filter { Finance.status(it.optString("status")) == "received" }))
    }

    fun expenses(month: String) = live("expenses").filter { it.optString("date").startsWith(month) }.sortedByDescending { it.optString("date") }
    fun saveExpense(v: Map<String, String>, id: String?): JSONObject {
        val date = v["date"].orEmpty(); require(Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(date)) { "حدّد التاريخ" }; require(date <= LocalDate.now().toString()) { "التاريخ في المستقبل" }
        val amt = v["amount"]?.toDoubleOrNull(); require(amt != null && amt > 0 && amt <= 1e7) { "أدخل المبلغ" }
        val desc = v["desc"].orEmpty().trim(); require(desc.isNotEmpty()) { "اكتب البيان" }
        val cur = v["currency"].orEmpty().ifEmpty { "ILS" }; require(cloud.finance.currencies().any { it.first == cur }) { "عملة غير معروفة" }
        return cloud.repo.save("expenses", mapOf("date" to date, "cat" to (v["cat"]?.takeIf { c -> expCats().any { it.first == c } } ?: "other"), "amount" to amt, "currency" to cur,
            "desc" to desc.take(120), "payee" to v["payee"].orEmpty().take(80), "method" to (v["method"]?.ifEmpty { null } ?: "cash")) + (v["invoiceId"]?.let { mapOf("invoiceId" to it) } ?: emptyMap()), id)
    }

    fun aidTypes() = live("aidTypes").filter { it.optInt("active", 1) != 0 }.sortedBy { it.optInt("order", 99) }
    fun aid(month: String) = live("aid").filter { it.optString("date").startsWith(month) }.sortedByDescending { it.optString("date") + it.optString("_hlc") }
}
