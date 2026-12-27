package org.ghiras.app.data

import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth

// المتابعات والموظفون والمشاريع: نفس مخططات الموقع (VIEWS.followups، STAFF_SCHEMA، PROJECT_SCHEMA)
class Team(private val cloud: Cloud) {
    private val st get() = cloud.store
    companion object {
        val FU_TYPE = listOf("visit" to "زيارة منزلية", "call" to "اتصال هاتفي", "assessment" to "تقييم احتياجات", "school" to "متابعة دراسية", "health" to "متابعة صحية", "other" to "أخرى")
        val MARITAL = listOf("single" to "أعزب / عزباء", "married" to "متزوج / متزوجة", "divorced" to "مطلق / مطلقة", "widowed" to "أرمل / أرملة")
        val PAY_TYPE = listOf("reward" to "مكافأة شهرية", "bonus" to "مكافأة إضافية", "aid" to "مساعدة", "advance" to "سلفة", "other" to "أخرى")
        fun label(l: List<Pair<String, String>>, k: String) = l.firstOrNull { it.first == k }?.second ?: ""
        private val WHAT = mapOf("visit" to "زيارة منزلية", "call" to "اتصال", "assessment" to "تقييم احتياجات", "school" to "متابعة دراسية", "health" to "متابعة صحية")
        fun waMsg(f: JSONObject, name: String, gender: String) = "السلام عليكم ورحمة الله، نود إعلامكم بموعد ${WHAT[f.optString("type")] ?: "متابعة"} تخص ${if (gender == "f") "الطفلة" else "الطفل"}${if (name.isNotEmpty()) " $name" else ""} بتاريخ ${f.optString("due")}.\nنرجو التكرّم بالتواصل معنا لتأكيد الموعد، وشكراً لكم."
    }
    private fun live(s: String) = st.list(s).filter { it.optInt("_del") != 1 }
    private val today get() = LocalDate.now().toString()

    // ── المتابعات ──
    fun followups(tab: String): List<JSONObject> = live("followups").filter { f ->
        if (tab == "done") f.optString("status") == "done" else f.optString("status") != "done" && (if (tab == "late") f.optString("due") < today else f.optString("due") >= today)
    }.let { r -> if (tab == "done") r.sortedByDescending { it.optString("doneAt").ifEmpty { it.optString("due") } } else r.sortedBy { it.optString("due") } }
    fun addFollowup(orphanId: String, type: String, due: String, note: String): JSONObject {
        require(Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(due)) { "حدد موعد المتابعة" }
        require(st.get("orphans", orphanId) != null) { "اليتيم غير موجود" }
        return cloud.repo.save("followups", mapOf("orphanId" to orphanId.take(80), "type" to (type.takeIf { t -> FU_TYPE.any { it.first == t } } ?: "visit"), "due" to due, "note" to note.trim().take(500), "status" to "open", "assignee" to cloud.user.value?.id))
    }
    fun doneFollowup(id: String) = cloud.repo.save("followups", mapOf("status" to "done", "doneAt" to today), id)

    // ── الموظفون ──
    fun staff() = live("staff").sortedWith(compareByDescending<JSONObject> { it.optInt("active", 1) != 0 }.thenBy { it.optString("name") })
    fun pays(staffId: String? = null, month: String? = null) = live("staffPay").filter { (staffId == null || it.optString("staffId") == staffId) && (month == null || it.optString("month") == month) }
        .sortedWith(compareByDescending<JSONObject> { it.optString("month") }.thenByDescending { it.optString("paidDate") })
    private fun phone(s: String?) = OrphanSchema.normPhone(s)
    fun saveStaff(v: Map<String, String>, id: String?): JSONObject {
        val name = v["name"].orEmpty().trim(); require(name.isNotEmpty()) { "أدخل الاسم" }
        val ph = phone(v["phone"]); require(ph.length in 9..15) { "أدخل رقم الجوال" }
        val wa = phone(v["whatsapp"]).ifEmpty { ph }; val rw = v["reward"]?.toDoubleOrNull(); require(rw != null && rw >= 0 && rw <= 1e6) { "أدخل قيمة المكافأة" }
        val fam = v["family"]?.toIntOrNull()?.coerceIn(0, 99)
        return cloud.repo.save("staff", mapOf("name" to name.take(80), "phone" to ph, "whatsapp" to wa, "marital" to (v["marital"]?.takeIf { m -> MARITAL.any { it.first == m } } ?: "single"),
            "family" to fam, "reward" to rw, "job" to v["job"].orEmpty().take(60), "active" to if (v["active"] == "0") 0 else 1, "note" to v["note"].orEmpty().take(300)), id)
    }
    fun pay(staffId: String, month: String, type: String, amount: Double?, currency: String, paidDate: String, method: String, note: String): JSONObject {
        val s = st.get("staff", staffId) ?: throw IllegalArgumentException("الموظف غير موجود")
        require(Regex("^\\d{4}-(0[1-9]|1[0-2])$").matches(month)) { "حدد الشهر" }; require(amount != null && amount > 0 && amount <= 1e6) { "أدخل المبلغ" }
        require(paidDate.isNotEmpty() && paidDate <= today) { "تاريخ الصرف غير صالح" }
        return cloud.repo.save("staffPay", mapOf("staffId" to staffId, "staffName" to s.optString("name"), "month" to month, "type" to (type.takeIf { t -> PAY_TYPE.any { it.first == t } } ?: "reward"),
            "amount" to amount, "currency" to currency, "paidDate" to paidDate, "method" to method, "note" to note.trim().take(300)))
    }
    fun paidReward(staffId: String, month: String) = pays(staffId, month).any { it.optString("type") == "reward" }
    // صرف مكافآت الشهر لمن لم يُصرف له (openStaffBatch)
    fun batchRewards(month: String, amounts: Map<String, Double>, paidDate: String): Int {
        var n = 0; for ((id, a) in amounts) { if (a <= 0 || paidReward(id, month)) continue; pay(id, month, "reward", a, "ILS", paidDate, "cash", ""); n++ }; return n
    }
    fun range(months: Int): Pair<String, String> { val to = YearMonth.now(); return to.minusMonths((months - 1).toLong()).toString() to to.toString() }

    // ── المشاريع ──
    fun projects() = live("projects").sortedByDescending { it.optString("date") }
    fun saveProject(v: Map<String, String>, id: String?, bens: JSONObject? = null): JSONObject {
        val name = v["name"].orEmpty().trim(); require(name.isNotEmpty()) { "أدخل اسم المشروع" }
        val funder = v["funder"].orEmpty().trim(); require(funder.isNotEmpty()) { "أدخل الجهة الممولة" }
        val date = v["date"].orEmpty(); require(Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(date)) { "حدّد تاريخ التنفيذ" }
        val ap = v["approved"]?.toDoubleOrNull(); require(ap != null && ap >= 0 && ap <= 1e9) { "أدخل قيمة الاعتماد" }
        val ex = v["exec"]?.toDoubleOrNull() ?: 0.0; require(ex >= 0) { "مبلغ التنفيذ غير صالح" }
        val old = id?.let { st.get("projects", it) }
        return cloud.repo.save("projects", mapOf("name" to name.take(100), "funder" to funder.take(80), "date" to date, "currency" to v["currency"].orEmpty().ifEmpty { "USD" }, "approved" to ap, "exec" to ex,
            "benCount" to (v["benCount"]?.toIntOrNull()?.coerceIn(0, 9_999_999) ?: (bens ?: old?.optJSONObject("bens"))?.optInt("count") ?: 0), "note" to v["note"].orEmpty().take(400)) + (if (bens != null) mapOf("bens" to bens) else emptyMap()), id)
    }
}
