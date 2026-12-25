package org.ghiras.app

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
import org.ghiras.app.data.Cloud
import org.ghiras.app.data.Endpoints
import org.ghiras.app.data.Secrets
import org.ghiras.app.data.User
import org.ghiras.app.ui.AppState
import org.ghiras.app.ui.GhirasRoot
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

// لقطات للمقارنة مع الموقع بنفس البيانات التجريبية (SHOTS_DIR=مجلد الإخراج)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@org.robolectric.annotation.Config(sdk = [34], application = Application::class, qualifiers = "w412dp-h915dp-xxhdpi")
class ScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val dir get() = System.getenv("SHOTS_DIR").orEmpty()
    private fun shot(name: String) {
        val v = rule.activity.window.decorView.rootView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { v.draw(android.graphics.Canvas(b)) }
        File(dir).mkdirs(); File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private val mem = object : Secrets { val m = HashMap<String, String>(); override fun put(name: String, value: String?) { if (value == null) m.remove(name) else m[name] = value }; override fun get(name: String) = m[name]; override fun clear() = m.clear() }
    private fun j(vararg kv: Pair<String, Any>) = JSONObject().apply { kv.forEach { (k, v) -> put(k, v) }; put("_hlc", "1") }

    // نفس بيانات SEED في لقطات الموقع (8 أيتام، 5 كفالات الشهر الماضي و3 هذا الشهر)
    private fun seeded(): Cloud {
        val c = Cloud(ApplicationProvider.getApplicationContext(), Endpoints(worker = "http://127.0.0.1:9"), mem)
        val names = listOf("محمد أحمد", "سارة خالد", "علي سعيد", "ليان محمود", "يوسف عمر", "مريم حسن", "آدم ناصر", "جنى فادي")
        val m = LocalDate.now().toString().take(7); val pm = LocalDate.now().minusMonths(1).toString().take(7)
        names.forEachIndexed { i, n -> c.store.put("orphans", j("id" to "o$i", "nameAr" to n, "code" to "${1001 + i}", "region" to "غزة", "status" to "active", "dob" to "2015-0${1 + i % 9}-04", "gender" to if (i % 2 == 1) "female" else "male", "lossType" to "father")) }
        for (i in 0..4) { c.store.put("orphanDonor", j("id" to "l$i", "orphanId" to "o$i", "donorId" to "d1", "active" to 1)); c.store.put("sponsorships", j("id" to "p$i", "orphanId" to "o$i", "month" to pm, "status" to "received", "amount" to 100, "currency" to "USD", "netBase" to 360, "rev" to 1)) }
        for (i in 0..2) c.store.put("sponsorships", j("id" to "c$i", "orphanId" to "o$i", "month" to m, "status" to "received", "amount" to 100, "currency" to "USD", "netBase" to 360, "rev" to 1))
        c.store.put("sponsorships", j("id" to "c3", "orphanId" to "o3", "month" to m, "status" to "pending", "amount" to 150, "currency" to "USD", "rev" to 2, "donorId" to "d1", "method" to "bank"))
        c.store.put("donors", j("id" to "d1", "name" to "أبو عبدالله"))
        c.store.put("fxRates", j("id" to "r1", "pair" to "USD/ILS", "rate" to 3.65, "date" to "2025-01-01"))
        c.store.put("followups", j("id" to "f1", "orphanId" to "o1", "due" to LocalDate.now().minusDays(3).toString(), "status" to "open"))
        c.store.put("audit", j("id" to "a1", "action" to "create", "entity" to "orphans", "title" to "جنى فادي", "userName" to "ساجد", "ts" to System.currentTimeMillis() - 600_000))
        c.state.value = c.state.value.copy(status = "ok")
        return c
    }
    private val admin = User("u1", "admin", "ساجد", "admin", "")

    private fun render(name: String, wait: String, dark: Boolean = false, setup: (AppState) -> Unit = {}) {
        assumeTrue(dir.isNotEmpty()); val c = seeded()
        val st = AppState(c, dark) {}; setup(st)
        rule.setContent { GhirasRoot(st) }
        rule.waitUntil(10000) { rule.onAllNodesWithText(wait, substring = true).fetchSemanticsNodes().isNotEmpty() }
        rule.mainClock.advanceTimeBy(2500); rule.waitForIdle(); shot(name)
    }
    @Test fun gate() = render("n_gate", "تسجيل الدخول")
    @Test fun gateDark() = render("n_gate_dark", "تسجيل الدخول", true)
    @Test fun home() = render("n_home", "ينتظر قرارك") { it.cloud.user.value = admin }
    @Test fun homeDark() = render("n_home_dark", "ينتظر قرارك", true) { it.cloud.user.value = admin }
    @Test fun homeAccountant() = render("n_home_acc", "تحصيل هذا الشهر") { it.cloud.user.value = admin.copy(role = "accountant", name = "محاسب") }
    @Test fun homeOfficer() = render("n_home_off", "مهامك اليوم") { it.cloud.user.value = admin.copy(role = "officer", name = "موظف") }
    @Test fun more() = render("n_more", "كل الأقسام") { it.cloud.user.value = admin; it.more = true }
    @Test fun orphansList() = render("n_or_list", "غير مكتمل") { it.cloud.user.value = admin; it.route = "orphans" }
    @Test fun orphanProfile() = render("n_or_prof", "بيانات الطفل") { it.cloud.user.value = admin; it.route = "orphans"; it.sub = "o:o4" }
    @Test fun sponsorships() = render("n_sp_month", "تسجيل جماعي") { it.cloud.user.value = admin; it.route = "sponsorships" }
    @Test fun donors() = render("n_donors", "متبرع جديد") { it.cloud.user.value = admin; it.route = "donors" }
    @Test fun donorProfile() = render("n_donor_prof", "الأيتام المكفولون") { it.cloud.user.value = admin; it.route = "donors"; it.sub = "o:d1" }
    @Test fun expenses() = render("n_expenses", "إجمالي الشهر") { it.cloud.user.value = admin; it.route = "expenses"; it.cloud.store.put("expenses", j("id" to "e1", "date" to LocalDate.now().toString(), "cat" to "transport", "amount" to 60, "currency" to "ILS", "desc" to "مواصلات توزيع الكفالات")); it.cloud.store.put("expenses", j("id" to "e2", "date" to LocalDate.now().toString(), "cat" to "stationery", "amount" to 25, "currency" to "ILS", "desc" to "طباعة إيصالات")) }
    @Test fun aid() = render("n_aid", "تسليم") { it.cloud.user.value = admin; it.route = "aid"; it.cloud.store.put("aidTypes", j("id" to "t1", "name" to "طرد غذائي", "unit" to "طرد")); it.cloud.store.put("aid", j("id" to "a1", "orphanId" to "o2", "typeId" to "t1", "typeName" to "طرد غذائي", "qty" to 1, "unit" to "طرد", "date" to LocalDate.now().toString())) }
    @Test fun followups() = render("n_followups", "قادمة") { it.cloud.user.value = admin; it.route = "followups" }
    @Test fun staff() = render("n_staff", "على رأس العمل") { it.cloud.user.value = admin; it.route = "staff"; it.cloud.store.put("staff", j("id" to "s1", "name" to "محمود الأغا", "phone" to "970591234567", "reward" to 600, "marital" to "married", "family" to 6, "active" to 1)); it.cloud.store.put("staff", j("id" to "s2", "name" to "هبة النجار", "phone" to "970599876543", "reward" to 450, "active" to 1)); it.cloud.store.put("staffPay", j("id" to "p1", "staffId" to "s1", "staffName" to "محمود الأغا", "month" to java.time.YearMonth.now().toString(), "type" to "reward", "amount" to 600, "currency" to "ILS", "paidDate" to LocalDate.now().toString())) }
    @Test fun projects() = render("n_projects", "قيمة الاعتماد") { it.cloud.user.value = admin; it.route = "projects"; it.cloud.store.put("projects", j("id" to "pj1", "name" to "طرود غذائية شتوية", "funder" to "مؤسسة الإغاثة", "date" to "2026-11-20", "currency" to "USD", "approved" to 12000, "exec" to 11400, "benCount" to 320)) }
    @Test fun reports() = render("n_reports", "اسأل بالعربية") { it.cloud.user.value = admin; it.route = "reports" }
    @Test fun portal() = render("n_portal", "مساعداتي") { it.cloud.user.value = User("u9", "or1004@ghras.ps", "ليان محمود", "orphan", "o4"); it.cloud.store.put("orphans", JSONObject(it.cloud.store.get("orphans", "o4").toString()).put("selfLock", 0), force = true) }
    @Test fun accounts() = render("n_accounts", "حسابات الأيتام") { it.cloud.user.value = admin; it.route = "accounts"; it.cloud.store.put("users", j("id" to "u2", "username" to "huda", "displayName" to "هدى حسن", "role" to "accountant", "active" to 1)); it.cloud.store.put("users", j("id" to "u3", "username" to "khaled", "displayName" to "خالد يوسف", "role" to "officer", "active" to 1, "mustChange" to 1)) }
    @Test fun settings() = render("n_settings", "الحساب والأمان") { it.cloud.user.value = admin; it.route = "settings" }
    @Test fun orphanForm() = render("n_or_form", "اكتمال الملف") { it.cloud.user.value = admin; it.route = "orphans"; it.sub = "e:o4" }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@org.robolectric.annotation.Config(sdk = [34], application = Application::class, qualifiers = "w412dp-h2600dp-xxhdpi")
class ScreenshotTallTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private fun full(name: String, tab: String, wait: String, dark: Boolean = false) {
        val dir = System.getenv("SHOTS_DIR").orEmpty(); assumeTrue(dir.isNotEmpty())
        val f = ScreenshotTest::class.java.getDeclaredMethod("seeded").apply { isAccessible = true }
        val c = f.invoke(ScreenshotTest()) as Cloud; val st = AppState(c, dark) {}; if (tab != "ov") st.route = tab; c.user.value = User("u1", "admin", "ساجد", "admin", "")
        rule.setContent { GhirasRoot(st) }
        rule.waitUntil(10000) { rule.onAllNodesWithText(wait).fetchSemanticsNodes().isNotEmpty() }
        rule.mainClock.advanceTimeBy(3000); rule.waitForIdle()
        val v = rule.activity.window.decorView.rootView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { v.draw(android.graphics.Canvas(b)) }
        File(dir).mkdirs(); File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    @Test fun ov() = full("n_full_ov", "ov", "لمحة اليوم")
    @Test fun reports() = full("n_full_reports", "reports", "الاستلام الشهري")
    @Test fun followups() = full("n_full_followups", "followups", "منجزة")
    @Test fun ovDark() = full("n_full_ov_dark", "ov", "لمحة اليوم", true)
}
