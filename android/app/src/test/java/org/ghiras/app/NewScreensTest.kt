package org.ghiras.app

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.toArgb
import org.ghiras.app.data.*
import org.ghiras.app.ui.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

// لقطات الشاشات الجديدة على أصغر هاتف، والخط الكبير، واللوحي، والوضع الأفقي
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h780dp-xhdpi")
class NewScreensTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val notes = listOf("المزامنة تعمل وحدها في الخلفية، وصورة أو سجل مرفوض لا يوقف الباقي.", "مجلد مرتب على هاتفك لكل ملفات التطبيق.", "التحديث ينزل ويُثبَّت من داخل التطبيق.")
    private fun shot(name: String, wait: String, dark: Boolean = false, role: String = "admin", up: UpState = UpState(checkedAt = System.currentTimeMillis() - 7200_000), sync: SyncState? = null, bars: androidx.core.view.WindowInsetsCompat? = null, end: Boolean = false, set: (AppState) -> Unit = {}) {
        val dir = System.getenv("SHOTS_DIR").orEmpty(); assumeTrue(dir.isNotEmpty())
        val c = ScreenshotTest::class.java.getDeclaredMethod("seeded").apply { isAccessible = true }.invoke(ScreenshotTest()) as Cloud
        val u = Updater(ApplicationProvider.getApplicationContext()); u.init(); u.state.value = up; sync?.let { c.state.value = it.copy(rev = 1) }
        val st = AppState(c, dark) {}; c.user.value = User("u1", "admin", "ساجد", role, ""); set(st)
        rule.setContent { CompositionLocalProvider(LocalUpdater provides u) { GhirasRoot(st) } }
        // أشرطة نظام مُحاكاة: تُمرَّر للواجهة كما يمررها أندرويد 15
        bars?.let { ins -> rule.runOnUiThread { androidx.core.view.WindowCompat.setDecorFitsSystemWindows(rule.activity.window, false)
            androidx.core.view.ViewCompat.dispatchApplyWindowInsets(rule.activity.findViewById<android.view.ViewGroup>(android.R.id.content).getChildAt(0), ins) } }
        rule.waitUntil(10000) { rule.onAllNodesWithText(wait, substring = true).fetchSemanticsNodes().isNotEmpty() }; rule.mainClock.advanceTimeBy(2500); rule.waitForIdle()
        if (end) { repeat(12) { rule.onAllNodes(androidx.compose.ui.test.hasScrollAction()).onFirst().performTouchInput { swipeUp(durationMillis = 150) }; rule.mainClock.advanceTimeBy(600) }; rule.mainClock.advanceTimeBy(2500); rule.waitForIdle() }
        val v = rule.activity.window.decorView.rootView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); rule.runOnUiThread { v.draw(android.graphics.Canvas(b)) }
        File(dir).mkdirs(); File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun rel(ph: UpPhase, got: Long, msg: String = "") = UpState(ph, Release("3.3.0", "https://x/a.apk", "", 3_400_000, notes, ""), got, 3_400_000, msg)
    private val ok = SyncState("ok", 0, System.currentTimeMillis() - 120_000)

    @Test fun barLoading() = shot("s_bar_load", "لمحة", up = rel(UpPhase.Loading, 1_900_000))
    @Test fun barReady() = shot("s_bar_ready", "لمحة", dark = true, up = rel(UpPhase.Ready, 3_400_000))
    @Test fun sheetFound() = shot("s_up_found", "نزّل", up = rel(UpPhase.Found, 0)) { it.update = true }
    @Test fun sheetLoading() = shot("s_up_load", "إيقاف", up = rel(UpPhase.Loading, 1_900_000)) { it.update = true }
    @Test fun sheetReady() = shot("s_up_ready", "ثبّت", dark = true, up = rel(UpPhase.Ready, 3_400_000)) { it.update = true }
    @Test fun sheetLatest() = shot("s_up_none", "أحدث") { it.update = true }
    @Test fun syncSheet() = shot("s_sync", "زامن الآن", sync = SyncState("offline", 4, System.currentTimeMillis() - 900_000)) { it.sync = true }
    @Test fun folderSheet() = shot("s_folder", "افتح المجلد") { it.folder = true }
    @Test fun meSheet() = shot("s_me", "مجلد التطبيق") { it.me = true }
    @Test fun settings() = shot("s_settings", "تحديث التطبيق") { it.route = "settings" }
    @Test @Config(qualifiers = "w320dp-h568dp-xhdpi") fun tinyHome() = shot("s_320_home", "نزرع", sync = SyncState("ok", 12, 1), up = rel(UpPhase.Ready, 3_400_000))
    @Test @Config(qualifiers = "w320dp-h568dp-xhdpi") fun tinyUpdate() = shot("s_320_up", "نزّل", up = rel(UpPhase.Found, 0)) { it.update = true }
    @Test @Config(qualifiers = "w320dp-h568dp-xhdpi") fun tinyOrphans() = shot("s_320_orphans", "غير مكتمل") { it.route = "orphans" }
    @Test fun bigFontHome() { RuntimeEnvironment.setFontScale(2f); shot("s_f200_home", "نزرع", up = rel(UpPhase.Ready, 3_400_000)) }
    @Test fun bigFontUpdate() { RuntimeEnvironment.setFontScale(2f); shot("s_f200_up", "إيقاف", up = rel(UpPhase.Loading, 1_900_000)) { it.update = true } }
    @Test fun bigFontOrphans() { RuntimeEnvironment.setFontScale(2f); shot("s_f200_orphans", "غير مكتمل") { it.route = "orphans" } }
    @Test @Config(qualifiers = "w1000dp-h700dp-mdpi") fun tabletHome() = shot("s_tab_home", "لمحة", up = rel(UpPhase.Loading, 1_900_000))
    @Test @Config(qualifiers = "w1000dp-h700dp-mdpi") fun tabletOrphans() = shot("s_tab_orphans", "غير مكتمل") { it.route = "orphans" }
    @Test @Config(qualifiers = "w780dp-h360dp-land-xhdpi") fun landscape() = shot("s_land_up", "نزّل", up = rel(UpPhase.Found, 0)) { it.update = true }
    @Test @Config(qualifiers = "w320dp-h700dp-xhdpi") fun tinyGate() = shot("s_320_gate", "تسجيل الدخول") { it.cloud.user.value = null }
    @Test fun bigFontGate() { RuntimeEnvironment.setFontScale(1.6f); shot("s_f160_gate", "تسجيل الدخول") { it.cloud.user.value = null } }
    @Test @Config(qualifiers = "w320dp-h900dp-xhdpi") fun tinySettings() = shot("s_320_settings", "تحديث التطبيق") { it.route = "settings" }
    @Test @Config(qualifiers = "w320dp-h900dp-xhdpi") fun tinySponsor() = shot("s_320_sponsor", "تسجيل جماعي") { it.route = "sponsorships" }
    @Test @Config(qualifiers = "w320dp-h900dp-xhdpi") fun tinyProfile() = shot("s_320_profile", "بيانات الطفل") { it.route = "orphans"; it.sub = "o:o4" }
    @Test @Config(qualifiers = "w320dp-h900dp-xhdpi") fun tinyReports() = shot("s_320_reports", "الاستلام") { it.route = "reports" }
    @Test @Config(qualifiers = "w320dp-h900dp-xhdpi") fun tinyBackup() = shot("s_320_backup", "نسخة على الهاتف") { it.route = "backup" }
    @Test fun bigFontSponsor() { RuntimeEnvironment.setFontScale(1.6f); shot("s_f160_sponsor", "تسجيل جماعي") { it.route = "sponsorships" } }
    // ── حدود النظام: شريط حالة 24dp، أزرار تنقل 48dp، لوحة مفاتيح، أفقي ──
    private fun ins(top: Int = 48, bottom: Int = 96, right: Int = 0, ime: Int = 0) = WindowInsetsCompat.Builder()
        .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, top, 0, 0)).setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, right, bottom))
        .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, maxOf(ime, if (ime > 0) bottom else 0))).setVisible(WindowInsetsCompat.Type.ime(), ime > 0).build()
    @Test fun barsOrphansEnd() = shot("b_orphans_end", "غير مكتمل", bars = ins(), end = true) { it.route = "orphans" }
    @Test fun barsHomeDark() = shot("b_home_dark", "لمحة", dark = true, bars = ins())
    @Test fun barsSheet() = shot("b_sheet", "افتح المجلد", bars = ins()) { it.folder = true }
    @Test fun barsGesture() = shot("b_gesture", "غير مكتمل", bars = ins(bottom = 32), end = true) { it.route = "orphans" }
    @Test fun barsKeyboard() = shot("b_keyboard", "تسجيل الدخول", bars = ins(ime = 560)) { it.cloud.user.value = null }
    @Test @Config(qualifiers = "w780dp-h360dp-land-xhdpi") fun barsLand() = shot("b_land", "غير مكتمل", bars = ins(top = 48, bottom = 0, right = 96)) { it.route = "orphans" }
    // حارس دائم: الرأس تحت حزام الحالة والشريط السفلي فوق حزام التنقل، في كل بناء
    @Test fun barsGuard() {
        val c = ScreenshotTest::class.java.getDeclaredMethod("seeded").apply { isAccessible = true }.invoke(ScreenshotTest()) as Cloud
        val st = AppState(c, false) {}; c.user.value = User("u1", "admin", "ساجد", "admin", ""); st.route = "orphans"
        rule.setContent { GhirasRoot(st) }
        rule.runOnUiThread { androidx.core.view.WindowCompat.setDecorFitsSystemWindows(rule.activity.window, false)
            androidx.core.view.ViewCompat.dispatchApplyWindowInsets(rule.activity.findViewById<android.view.ViewGroup>(android.R.id.content).getChildAt(0), ins()) }
        rule.waitUntil(10000) { rule.onAllNodesWithText("المزيد").fetchSemanticsNodes().isNotEmpty() }; rule.mainClock.advanceTimeBy(1500); rule.waitForIdle()
        val h = rule.activity.window.decorView.height
        val top = rule.onAllNodesWithText(org.ghiras.app.Config.NAME).fetchSemanticsNodes().minOf { it.boundsInWindow.top }
        val dock = rule.onAllNodesWithText("المزيد").fetchSemanticsNodes().maxOf { it.boundsInWindow.bottom }
        org.junit.Assert.assertTrue("الرأس تحت شريط الحالة: $top", top >= 48f)
        org.junit.Assert.assertTrue("الشريط السفلي تحت أزرار التنقل: $dock من $h", dock <= h - 96f)
        // الحزامان صلبان: لا يُرسم شيء من التطبيق تحت الأشرطة
        val v = rule.activity.window.decorView.rootView; val bm = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); rule.runOnUiThread { v.draw(android.graphics.Canvas(bm)) }
        val sb = statusBand(false).toArgb(); val nb = navBand(false).toArgb()
        for (x in 0 until bm.width step 7) { for (y in 2 until 46 step 5) org.junit.Assert.assertEquals("حزام الحالة ($x,$y)", sb, bm.getPixel(x, y))
            for (y in h - 94 until h - 2 step 7) org.junit.Assert.assertEquals("حزام التنقل ($x,$y)", nb, bm.getPixel(x, y)) }
    }
    // ── 3.2 ──
    private fun pic(name: String, wait: String, set: (AppState) -> Unit = {}, ui: @androidx.compose.runtime.Composable (AppState) -> Unit) {
        val dir = System.getenv("SHOTS_DIR").orEmpty(); assumeTrue(dir.isNotEmpty()); val c = ScreenshotTest::class.java.getDeclaredMethod("seeded").apply { isAccessible = true }.invoke(ScreenshotTest()) as Cloud
        val st = AppState(c, false) {}; c.user.value = User("u1", "admin", "ساجد", "admin", ""); set(st)
        rule.setContent { val host = androidx.compose.runtime.remember { SheetHost() }; GhirasTheme(false) { CompositionLocalProvider(LocalToast provides st.toast, LocalSheets provides host) { ui(st); SheetLayer(host) } } }
        rule.waitUntil(10000) { rule.onAllNodesWithText(wait, substring = true).fetchSemanticsNodes().isNotEmpty() }; rule.mainClock.advanceTimeBy(2500); rule.waitForIdle()
        val v = rule.activity.window.decorView.rootView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); rule.runOnUiThread { v.draw(android.graphics.Canvas(b)) }; File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun xl() = javaClass.classLoader!!.getResourceAsStream("orphans.xlsx")!!.use { it.readBytes() } to "كشف الوسطى.xlsx"
    @Test fun importStart() = pic("t_imp_start", "تنزيل القالب") { ImportSheet(it, Importer.Kind.Orphans) {} }
    @Test fun importPreview() = pic("t_imp_prev", "ملف آخر") { ImportSheet(it, Importer.Kind.Orphans, xl()) {} }
    @Test fun cashAid() = pic("t_cash", "القيمة", { it.cloud.repo.save("aidTypes", mapOf("name" to "أ نقدي", "cash" to 1, "active" to 1, "order" to 0)) }) { androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(16.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) { AidMoneyFields(it, it.cloud.ledger.aidTypes().first { t -> Cloud.isCash(t) }, androidx.compose.runtime.remember { AidMoney("ILS") }); InvoiceSlot(it, "", null) {}; BensSlot(it, null) {}; LetterheadSection(it) } }
    @Test @Config(qualifiers = "w320dp-h640dp-xhdpi") fun importTiny() = pic("t_imp_320", "تنزيل القالب") { ImportSheet(it, Importer.Kind.Aid) {} }
    @Test fun tools() = pic("t_tools", "بطاقات") { OrphanTools(it, true, {}, it.cloud.store.list("orphans"), Caps("admin")) {} }
    @Test fun letterheads() = pic("t_lh", "ترويسة جديدة", { it.cloud.letterheads.save(null, mapOf("name" to "الرسمية", "org" to "جمعية غراس الخير", "tagline" to "نزرع الخير في كل مكان", "phones" to "059-710-5591"), emptyMap(), ""); it.cloud.letterheads.save(null, mapOf("name" to "الشريك", "org" to "مؤسسة الندى", "tagline" to "بطاقة اليتيم"), mapOf("primary" to "#0e4a5c", "accent" to "#2a8c9c"), "") }) { androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(16.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp)) { LetterheadSection(it) } }
    @Test fun orphansWithTools() = shot("t_orphans", "غير مكتمل") { it.route = "orphans" }
    @Test fun sponsorsWithTools() = shot("t_sponsors", "تسجيل جماعي") { it.route = "sponsorships" }
    @Test fun docSheet() { val dir = System.getenv("SHOTS_DIR").orEmpty(); assumeTrue(dir.isNotEmpty()); val ctx = ApplicationProvider.getApplicationContext<Application>(); val c = ScreenshotTest::class.java.getDeclaredMethod("seeded").apply { isAccessible = true }.invoke(ScreenshotTest()) as Cloud
        val ph = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).apply { android.graphics.Canvas(this).drawColor(0xFF8FB996.toInt()) }; org.ghiras.app.core.Docs.head = { org.ghiras.app.core.Docs.Head("مؤسسة الندى", "بطاقة اليتيم", "059-710-5591  ·  info@alnada.org", 0xFF0E4A5C.toInt(), 0xFF2A8C9C.toInt(), logo = ph, stamp = ph, sign = ph) }
        try { val d = orphanCard(AppState(c, false) {}, c.store.list("orphans").first()).copy(photo = ph, seal = true); org.ghiras.app.core.Docs.pages(ctx, d, 1.2f).first().let { b -> File(dir, "t_doc.png").outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o) } } } finally { org.ghiras.app.core.Docs.head = { null } } }
}
