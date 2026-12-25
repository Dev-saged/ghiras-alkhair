package org.ghiras.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.ghiras.app.data.Cloud
import org.ghiras.app.data.Endpoints
import org.ghiras.app.data.Secrets
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.LocalDate

// توافق حقيقي مع الويب عبر الـWorker ومحاكيات Firebase (يشغّله backend/tests/android.e2e.mjs)
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34], application = Application::class)
class InteropTest {
    @Test fun androidReadsWebDataAndWritesBack() {
        val path = System.getenv("INTEROP_CFG").orEmpty(); assumeTrue(path.isNotEmpty())
        val j = JSONObject(File(path).readText()); val cfg = j.getJSONObject("cfg")
        val mem = object : Secrets { val m = HashMap<String, String>(); override fun put(name: String, value: String?) { if (value == null) m.remove(name) else m[name] = value }; override fun get(name: String) = m[name]; override fun clear() = m.clear() }
        val c = Cloud(ApplicationProvider.getApplicationContext(), Endpoints(cfg.getString("worker"), cfg.getString("fsBase") , cfg.getString("idBase"), cfg.getString("stBase"), cfg.getString("project"), cfg.getString("apiKey"), cfg.getString("org")), mem)
        c.login(j.getString("user"), j.getString("pw"))
        assertEquals("admin", c.user.value?.role)
        runBlocking { c.sync() }
        assertEquals(c.state.value.msg, "ok", c.state.value.status)
        val o = c.store.get("orphans", j.getString("orphanId")); assertNotNull("orphan pulled", o); assertEquals(j.getString("orphanName"), o!!.getString("nameAr"))
        assertNotNull("web aid pulled", c.store.get("aid", j.getString("webAidId")))
        assertNotNull("sponsorship pulled", c.store.byOrphan("sponsorships", j.getString("orphanId")).firstOrNull())
        assertTrue(c.store.count("aidTypes") > 0)
        val type = c.store.list("aidTypes").first { it.optInt("active", 1) != 0 }.getString("id")
        val rec = c.addAid(j.getString("orphanId"), type, LocalDate.now().toString(), 2.0, "من تطبيق الأندرويد")
        assertTrue(c.state.value.pending > 0)
        runBlocking { c.sync() }
        assertEquals(0, c.store.pending())
        // الرمز الحساس يبقى مشفّراً ويُفك بمفتاح الجمعية على الأندرويد
        val nidTok = o.optString("nidEnc"); if (nidTok.isNotEmpty()) assertEquals(j.getString("nid"), org.ghiras.app.core.Crypto.dec(c.keys!!.aes, nidTok, "orphans|nid|${j.getString("orphanId")}"))
        // كتابة عامة من التطبيق: يتيم جديد برقم هوية مشفّر، وصي، متبرع، وحذف مساعدة الويب
        val no = c.repo.save("orphans", mapOf("nameAr" to "سارة من التطبيق", "code" to "4002", "dob" to "2016-05-05", "gender" to "f", "lossType" to "father", "nid" to "401234575"))
        c.repo.save("guardians", mapOf("id" to no.getString("id"), "orphanId" to no.getString("id"), "nameAr" to "أم سارة", "nid" to "401234583"))
        val dn = c.repo.save("donors", mapOf("name" to "كفيل من التطبيق", "kind" to "individual", "active" to 1))
        c.repo.remove("aid", j.getString("webAidId"))
        runBlocking { c.sync() }
        assertEquals(0, c.store.pending())
        File(path.replace(".json", ".out.json")).writeText(JSONObject().put("aidId", rec.getString("id")).put("uid", c.user.value!!.id).put("newOrphan", no.getString("id")).put("donor", dn.getString("id")).toString())
    }
}
