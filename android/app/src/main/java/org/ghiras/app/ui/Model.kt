package org.ghiras.app.ui

import org.ghiras.app.data.Store
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

// الأقسام والصلاحيات منقولة حرفياً من ROUTES/ROLE_CAPS/ROUTE_NEED في الموقع
data class Route(val id: String, val title: String, val icon: String, val group: String, val primary: Boolean = false, val lead: String = "")

val ROUTES = listOf(
    Route("dashboard", "الرئيسية", "home", "ops", true),
    Route("orphans", "الأيتام", "orphans", "ops", true, "ملف كامل لكل يتيم برمزه وبياناته ومرفقاته."),
    Route("sponsorships", "الكفالات", "sponsor", "ops", true, "ربط كل يتيم بكافله ومتابعة دورات الصرف."),
    Route("aid", "المساعدات", "aid", "ops", true, "توزيع المساعدات وتوثيق أثر كل دفعة."),
    Route("registration", "التسجيل", "idcard", "ops", lead = "رموز التسجيل وطلبات الأسر الجديدة."),
    Route("requests", "الطلبات", "doc", "ops", lead = "طلبات الأيتام لفتح ملفاتهم أو تعديل بياناتهم."),
    Route("donors", "المتبرعون", "donors", "ops", lead = "الكافلون والمتبرعون وسجل عطائهم."),
    Route("reports", "التقارير", "reports", "insight", lead = "قراءة واضحة للصرف والكفالات عبر الزمن."),
    Route("staff", "الموظفون", "staff", "admin", lead = "فريق العمل ومكافآتهم وكل ما استفادوه."),
    Route("projects", "المشاريع", "project", "admin", lead = "المشاريع وجهاتها الممولة ومستفيدوها."),
    Route("expenses", "المصروفات", "expense", "admin", lead = "المصاريف التشغيلية حسب البند والشهر."),
    Route("followups", "المتابعات", "followups", "insight", lead = "متابعة دورية لأحوال الأيتام وأسرهم."),
    Route("accounts", "الحسابات", "accounts", "system", lead = "أعضاء الفريق وصلاحياتهم."),
    Route("settings", "الإعدادات", "settings", "system"),
    Route("backup", "النسخ الاحتياطي", "backup", "system", lead = "حماية بيانات الأيتام من الضياع."),
)
val GROUPS = listOf("ops" to "العمليات", "insight" to "المتابعة والتحليل", "admin" to "الإدارة والمالية", "system" to "النظام")

private val DOMAINS = listOf("orphans", "finance", "donors", "aid", "followups", "reports", "settings", "reg", "changes", "users", "audit", "trash", "backup", "staff", "projects", "expenses")
val ROLE_CAPS: Map<String, Set<String>> = mapOf(
    "admin" to (DOMAINS.flatMap { listOf("$it.read", "$it.write", "$it.delete") } + listOf("pii.nid", "pii.wallet", "changes.create", "changes.review", "users.manage", "backup.manage", "audit.read", "trash.restore", "app.settings")).toSet(),
    "officer" to setOf("orphans.read", "orphans.write", "orphans.delete", "followups.read", "followups.write", "followups.delete", "aid.read", "aid.write", "donors.read", "reports.read", "reg.read", "reg.write", "pii.nid", "changes.create", "changes.review", "projects.read", "projects.write", "app.settings"),
    "accountant" to setOf("orphans.read", "finance.read", "finance.write", "aid.read", "aid.write", "donors.read", "donors.write", "donors.delete", "followups.read", "reports.read", "pii.wallet", "staff.read", "staff.write", "projects.read", "projects.write", "expenses.read", "expenses.write", "app.settings"),
    "viewer" to setOf("orphans.read", "finance.read", "aid.read", "donors.read", "followups.read", "reports.read", "projects.read", "expenses.read", "app.settings"),
    "orphan" to setOf("self.read", "changes.create"),
)
private val ROUTE_NEED = mapOf("requests" to "changes.review", "settings" to "app.settings", "staff" to "staff.read", "projects" to "projects.read", "expenses" to "expenses.read", "registration" to "reg.read", "orphans" to "orphans.read", "sponsorships" to "finance.read", "aid" to "aid.read", "donors" to "donors.read", "reports" to "reports.read", "followups" to "followups.read", "accounts" to "users.manage", "backup" to "backup.manage")

class Caps(role: String) {
    private val set = ROLE_CAPS[role] ?: emptySet()
    fun can(c: String) = c in set
    fun allowed(r: Route) = ROUTE_NEED[r.id]?.let(::can) ?: true
}

val ROLE_LABEL = mapOf("admin" to "مدير النظام", "officer" to "مسؤول حالات", "accountant" to "محاسب", "viewer" to "مطّلع", "orphan" to "يتيم / وصي")
val ROLE_TITLE = mapOf("admin" to "مركز إدارة الجمعية", "officer" to "مكتب الحالات والمتابعة", "accountant" to "المكتب المالي", "viewer" to "لوحة المتابعة")

// ── التاريخ بالأسلوب نفسه: ميلادي بأسماء أشهر عربية وأرقام لاتينية ──
val MONTHS_AR = listOf("يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو", "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر")
fun monthKey(d: LocalDate = LocalDate.now()) = "%04d-%02d".format(d.year, d.monthValue)
fun monthName(m: String) = m.split("-").let { (y, mo) -> "${MONTHS_AR[mo.toInt() - 1]} $y" }
fun greeting(h: Int = java.time.LocalTime.now().hour) = if (h < 5) "طابت ليلتكم" else if (h < 12) "صباح الخير" else "مساء الخير"
fun longDate(d: LocalDate = LocalDate.now()) = "${d.dayOfWeek.getDisplayName(TextStyle.FULL, Locale("ar"))} ${d.dayOfMonth} ${MONTHS_AR[d.monthValue - 1]} ${d.year}"
fun nf(n: Number) = java.text.NumberFormat.getIntegerInstance(Locale.US).format(n)

// ── لمحة اليوم ومركز القيادة: نفس حسابات stats() و queue() في الموقع ──
private val SP_LEGACY = mapOf("pending" to "notArrived", "paid" to "received", "arrived" to "received")
fun spStatus(s: String) = SP_LEGACY[s] ?: s

data class Stats(val orphans: Int, val sponsorships: Int?, val monthILS: Int?, val followups: Int?)
data class QItem(val key: String, val icon: String, val tone: Tone, val label: String, val n: Int, val route: String?)
data class Activity(val what: String, val title: String, val who: String, val at: Long)

class Dash(private val st: Store, private val caps: Caps, private val today: LocalDate = LocalDate.now()) {
    private val m = monthKey(today)
    private val t = today.toString(); private val in7 = today.plusDays(7).toString()

    private fun latestByOrphan(month: String): Collection<JSONObject> {
        val latest = HashMap<String, JSONObject>()
        for (r in st.list("sponsorships")) if (r.optString("month") == month && r.optInt("_del") != 1) {
            val o = r.optString("orphanId"); val p = latest[o]; if (p == null || r.optLong("rev") > p.optLong("rev")) latest[o] = r
        }
        return latest.values
    }

    fun stats(): Stats {
        val fin = caps.can("finance.read")
        var active = 0; var ils = 0.0
        if (fin) for (r in latestByOrphan(m)) { val s = spStatus(r.optString("status")); if (s != "notArrived") active++; if (s == "received") ils += r.optDouble("netBase", r.optDouble("amountILSNet", 0.0)).let { if (it.isNaN()) 0.0 else it } }
        val fu = if (caps.can("followups.read")) st.list("followups").count { val d = it.optString("due"); d in t..in7 && it.optString("status") != "done" } else null
        return Stats(st.count("orphans"), if (fin) active else null, if (fin) Math.round(ils).toInt() else null, fu)
    }

    fun queue(): List<QItem> {
        val out = mutableListOf<QItem>(); val rep = caps.can("reports.read")
        if (caps.can("finance.read")) {
            val got = latestByOrphan(m).filter { spStatus(it.optString("status")) == "received" }.map { it.optString("orphanId") }.toSet()
            val sponsored = st.list("orphanDonor").filter { it.optInt("_del") != 1 && it.optString("status", "active") == "active" }.map { it.optString("orphanId") }.toSet()
            out += QItem("miss", "alert", Tone.Bad, "لم يستلم كفالة ${monthName(m)}", (sponsored - got).size, if (rep) "reports" else "sponsorships")
        }
        if (caps.can("followups.read")) {
            val fu = st.list("followups").filter { it.optString("status") != "done" && it.optString("due").isNotEmpty() }
            out += QItem("late", "followups", Tone.Bad, "متابعات متأخرة", fu.count { it.optString("due") < t }, "followups")
            out += QItem("soon", "calendar", Tone.Warn, "متابعات خلال أسبوع", fu.count { it.optString("due") in t..in7 }, "followups")
        }
        if (caps.can("changes.review")) out += QItem("req", "doc", Tone.Info, "طلبات تعديل من الأيتام", st.list("changeRequests").count { it.optString("status", "pending") == "pending" }, "requests")
        if (caps.can("reg.read")) out += QItem("reg", "idcard", Tone.Info, "طلبات تسجيل جديدة", st.list("regRequests").count { it.optString("status", "pending") == "pending" }, "registration")
        if (caps.can("orphans.read")) {
            val os = st.list("orphans").filter { it.optInt("_del") != 1 }
            out += QItem("incomplete", "orphans", Tone.Info, "ملف غير مكتمل", os.count { o -> listOf("nameAr", "dob", "guardianName", "phone").any { o.optString(it).isBlank() } }, if (rep) "reports" else "orphans")
            if (caps.can("finance.read")) { val w = st.list("wallets").map { it.optString("orphanId") }.toSet(); out += QItem("noWallet", "sponsor", Tone.Warn, "بلا حساب استلام", os.count { it.optString("id") !in w }, if (rep) "reports" else null) }
        }
        return out.sortedWith(compareByDescending<QItem> { it.n > 0 }.thenByDescending { it.n })
    }

    fun activity(limit: Int = 5): List<Activity> = st.list("audit").sortedByDescending { it.optLong("ts", it.optLong("at")) }.take(limit).map {
        Activity("${ACTION_LABEL[it.optString("action")] ?: it.optString("action")}${STORE_LABEL[it.optString("entity")]?.let { e -> " · $e" } ?: ""}", it.optString("title"), it.optString("userName"), it.optLong("ts", it.optLong("at")))
    }
}

val ACTION_LABEL = mapOf("create" to "إضافة", "update" to "تعديل", "delete" to "حذف", "restore" to "استعادة", "purge" to "حذف نهائي", "login" to "تسجيل دخول", "logout" to "تسجيل خروج", "password" to "تغيير كلمة المرور", "export" to "تصدير", "import" to "استيراد", "receipt" to "إصدار إيصال", "document" to "إصدار مستند", "sync" to "مزامنة سحابية")
val STORE_LABEL = mapOf("orphans" to "الأيتام", "sponsorships" to "الكفالات", "aid" to "المساعدات", "followups" to "المتابعات", "donors" to "المتبرعون", "staff" to "الموظفون", "projects" to "المشاريع", "expenses" to "المصروفات", "users" to "الحسابات", "guardians" to "الأوصياء", "wallets" to "الحسابات المالية")

fun relTime(at: Long, now: Long = System.currentTimeMillis()): String {
    val s = (now - at) / 1000
    return when { at <= 0 -> ""; s < 60 -> "الآن"; s < 3600 -> "قبل ${s / 60} دقيقة"; s < 86400 -> "قبل ${s / 3600} ساعة"; s < 86400 * 30 -> "قبل ${s / 86400} يوم"; else -> java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString() }
}
