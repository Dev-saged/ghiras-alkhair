package org.ghiras.app

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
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
    private fun shot(name: String, wait: String, dark: Boolean = false, role: String = "admin", up: UpState = UpState(checkedAt = System.currentTimeMillis() - 7200_000), sync: SyncState? = null, set: (AppState) -> Unit = {}) {
        val dir = System.getenv("SHOTS_DIR").orEmpty(); assumeTrue(dir.isNotEmpty())
        val c = ScreenshotTest::class.java.getDeclaredMethod("seeded").apply { isAccessible = true }.invoke(ScreenshotTest()) as Cloud
        val u = Updater(ApplicationProvider.getApplicationContext()); u.init(); u.state.value = up; sync?.let { c.state.value = it.copy(rev = 1) }
        val st = AppState(c, dark) {}; c.user.value = User("u1", "admin", "ساجد", role, ""); set(st)
        rule.setContent { CompositionLocalProvider(LocalUpdater provides u) { GhirasRoot(st) } }
        rule.waitUntil(10000) { rule.onAllNodesWithText(wait, substring = true).fetchSemanticsNodes().isNotEmpty() }; rule.mainClock.advanceTimeBy(2500); rule.waitForIdle()
        val v = rule.activity.window.decorView.rootView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); rule.runOnUiThread { v.draw(android.graphics.Canvas(b)) }
        File(dir).mkdirs(); File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun rel(ph: UpPhase, got: Long, msg: String = "") = UpState(ph, Release("3.1.0", "https://x/a.apk", "", 3_400_000, notes, ""), got, 3_400_000, msg)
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
}
