package org.ghiras.app

import android.content.pm.PackageManager
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.ghiras.app.data.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest

// على جهاز حقيقي أو محاكٍ: ما لا يُثبته Robolectric (خيط الواجهة، التخزين العام، التشفير، التثبيت)
@RunWith(AndroidJUnit4::class)
class DeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation(); private val ctx = inst.targetContext; private val args = InstrumentationRegistry.getArguments()

    @Test fun appOpens() { ActivityScenario.launch(MainActivity::class.java).use { s -> Thread.sleep(3000); s.onActivity { assertFalse(it.isFinishing) }; s.recreate(); Thread.sleep(1000); s.onActivity { assertFalse(it.isFinishing) } } }

    // سبب العطل الأصلي: الزر كان يشغّل الشبكة على خيط الواجهة فيرفضها أندرويد
    @Test fun syncWorksFromTheMainThread() {
        val srv = FakeCloud(); val c = Cloud(ctx, srv.endpoints, MemSecrets().apply { put("session", FakeCloud.session()) }); assertTrue(c.restore())
        srv.pulse = org.json.JSONObject().put("donors", FakeCloud.count(1)); srv.docs = hashMapOf("donors" to org.json.JSONArray().put(FakeCloud.row("donors", "d9", org.json.JSONObject().put("id", "d9").put("name", "من السحابة").put("_hlc", "1"))))
        c.repo.save("donors", mapOf("name" to "من الهاتف", "kind" to "individual", "active" to 1)); runBlocking { withContext(Dispatchers.Main) { c.sync(true) } }
        assertEquals(c.state.value.msg, "ok", c.state.value.status); assertEquals(0, c.store.pending()); assertTrue("من الهاتف" in srv.commits.joinToString()); assertNotNull(c.store.get("donors", "d9")); c.logout(true); srv.stop()
    }
    @Test fun secureStoreRoundTrip() { val s = SecureStore(ctx); s.put("probe", "قيمة سرية"); assertEquals("قيمة سرية", SecureStore(ctx).get("probe")); s.put("probe", null); assertNull(SecureStore(ctx).get("probe")) }

    @Test fun folderAcceptsEveryKindOfFile() {
        val names = mapOf(Folder.Kind.Docs to "تقرير.pdf", Folder.Kind.Photos to "صورة.jpg", Folder.Kind.Pending to "OR1001.ghiras", Folder.Kind.Backup to "نسخة.ghiras", Folder.Kind.Updates to "ghiras-alkhair-0.0.1.apk")
        for ((k, n) in names) { val f = File(Folder.dir(ctx, k), n); f.writeBytes(ByteArray(2000) { 1 }); assertTrue("$k", f.length() == 2000L); assertTrue("$k يظهر", f.parentFile!!.listFiles()!!.any { it.name == n }); val m = File(f.parentFile, "منقول-$n"); assertTrue("$k يُعاد تسميته", f.renameTo(m)); assertTrue("$k يُحذف", m.delete()) }
        inst.sendStatus(0, android.os.Bundle().apply { putString("root", Folder.root(ctx).path) })
        if (android.os.Build.VERSION.SDK_INT >= 30) assertTrue(Folder.root(ctx).path, "/Documents/" in Folder.root(ctx).path)
    }
    @Test fun savedFileOpensThroughProvider() { val f = File(ctx.cacheDir, "إيصال.pdf").apply { writeText("x") }; android.os.Looper.prepare(); val u = Files.save(ctx, f, "application/pdf"); assertEquals("x", ctx.contentResolver.openInputStream(u)!!.use { String(it.readBytes()) }); assertFalse(f.exists()) }

    // يُشغَّل وحده من ci/device.sh: ينزّل نسخة أعلى موقّعة بالمفتاح نفسه من خادم محلي ثم يثبّتها
    @Test fun selfUpdate() {
        val url = args.getString("updateUrl"); assumeTrue(url != null); assertTrue(ctx.packageManager.canRequestPackageInstalls())
        val up = (ctx.applicationContext as App).updater; up.init()
        // البصمة تُحسب أثناء القراءة: ذاكرة المحاكي القديم لا تتسع للملف كاملاً
        val md = MessageDigest.getInstance("SHA-256"); var size = 0L; val buf = ByteArray(64 * 1024)
        java.net.URL(url!!).openStream().use { inp -> while (true) { val n = inp.read(buf); if (n < 0) break; md.update(buf, 0, n); size += n } }
        val r = Release("99.0.0", url, org.ghiras.app.core.Crypto.hex(md.digest()), size, listOf("اختبار"), "")
        ActivityScenario.launch(MainActivity::class.java); up.state.value = UpState(UpPhase.Found, r, 0, r.size); up.download(true)
        val end = System.currentTimeMillis() + 60_000; while (up.state.value.phase != UpPhase.Ready && System.currentTimeMillis() < end) Thread.sleep(200)
        assertEquals(up.state.value.msg, UpPhase.Ready, up.state.value.phase); up.install(); Thread.sleep(40_000)
    }
}
