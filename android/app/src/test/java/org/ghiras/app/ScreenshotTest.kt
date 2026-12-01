package org.ghiras.app

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.ghiras.app.data.Cloud
import org.ghiras.app.data.Endpoints
import org.ghiras.app.data.Secrets
import org.ghiras.app.data.User
import org.ghiras.app.ui.AppRoot
import org.ghiras.app.ui.GhirasTheme
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

// لقطات الشاشات الأساسية ببيانات تجريبية (SHOTS_DIR=مجلد الإخراج)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@org.robolectric.annotation.Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class ScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val dir get() = System.getenv("SHOTS_DIR").orEmpty()
    // رسم شجرة العرض مباشرة (أثبت من captureToImage تحت Robolectric)
    private fun shot(name: String) {
        val v = rule.activity.window.decorView.rootView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { v.draw(android.graphics.Canvas(b)) }
        File(dir).mkdirs(); File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private val mem = object : Secrets { val m = HashMap<String, String>(); override fun put(name: String, value: String?) { if (value == null) m.remove(name) else m[name] = value }; override fun get(name: String) = m[name]; override fun clear() = m.clear() }
    private fun seeded(): Cloud {
        val c = Cloud(ApplicationProvider.getApplicationContext(), Endpoints(worker = "http://127.0.0.1:9"), mem)
        val names = listOf("محمد أحمد", "سارة خالد", "علي سعيد", "ليان محمود", "يوسف عمر", "مريم حسن")
        val m = LocalDate.now().toString().take(7)
        names.forEachIndexed { i, n -> c.store.put("orphans", JSONObject().put("id", "o$i").put("nameAr", n).put("code", "${1001 + i}").put("region", "غزة").put("status", "active").put("dob", "2015-0${i + 1}-04").put("gender", if (i % 2 == 0) "m" else "f").put("lossType", "father").put("_hlc", "1")) }
        listOf("سلة غذائية", "كسوة", "حقيبة مدرسية").forEachIndexed { i, t -> c.store.put("aidTypes", JSONObject().put("id", "t$i").put("name", t).put("unit", "قطعة").put("_hlc", "1")) }
        for (i in 0..3) c.store.put("orphanDonor", JSONObject().put("id", "l$i").put("orphanId", "o$i").put("_hlc", "1"))
        c.store.put("sponsorships", JSONObject().put("id", "s1").put("orphanId", "o0").put("month", m).put("status", "received").put("amount", 100).put("currency", "USD").put("_hlc", "1"))
        c.store.put("aid", JSONObject().put("id", "a1").put("orphanId", "o0").put("typeName", "سلة غذائية").put("date", LocalDate.now().toString()).put("qty", 1).put("_hlc", "1"))
        c.store.put("followups", JSONObject().put("id", "f1").put("orphanId", "o1").put("due", LocalDate.now().minusDays(3).toString()).put("status", "open").put("note", "زيارة منزلية").put("_hlc", "1"))
        c.state.value = c.state.value.copy(status = "ok")
        return c
    }
    private val admin = User("u1", "admin", "ساجد", "admin", "")
    private fun render(name: String, wait: String, content: @androidx.compose.runtime.Composable (Cloud) -> Unit) {
        assumeTrue(dir.isNotEmpty()); val c = seeded()
        rule.setContent { GhirasTheme { androidx.compose.material3.Surface(color = org.ghiras.app.ui.LocalPal.current.bg) { content(c) } } }
        rule.waitUntil(8000) { rule.onAllNodesWithText(wait, substring = true).fetchSemanticsNodes().isNotEmpty() }
        rule.mainClock.advanceTimeBy(1200); rule.waitForIdle(); shot(name)
    }
    @Test fun login() = render("android_login", "تسجيل الدخول") { AppRoot(it) {} }
    @Test fun home() = render("android_home", "ينتظر انتباهك") { c -> c.user.value = admin; AppRoot(c) {} }
    @Test fun orphans() = render("android_orphans", "سارة خالد") { c -> org.ghiras.app.ui.OrphansScreen(c, c.state.value) {} }
    @Test fun orphan() = render("android_orphan", "المساعدات") { c -> org.ghiras.app.ui.OrphanScreen(c, admin, c.state.value, "o0", {}, {}) }
}
