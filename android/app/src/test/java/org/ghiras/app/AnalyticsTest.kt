package org.ghiras.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.ghiras.app.data.Cloud
import org.ghiras.app.data.Endpoints
import org.ghiras.app.data.Secrets
import org.ghiras.app.data.User
import org.ghiras.app.data.Analytics
import org.ghiras.app.data.QueryParser
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.YearMonth
import org.robolectric.annotation.Config as RConfig

@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@RConfig(sdk = [34], application = Application::class)
class AnalyticsTest {
    private val mem = object : Secrets { val m = HashMap<String, String>(); override fun put(name: String, value: String?) { if (value == null) m.remove(name) else m[name] = value }; override fun get(name: String) = m[name]; override fun clear() = m.clear() }
    private fun cloud(role: String = "accountant") = Cloud(ApplicationProvider.getApplicationContext(), Endpoints(worker = "http://127.0.0.1:9"), mem).also { it.offlineSession(User("u1", "u", "ساجد", role, ""), ByteArray(32) { i -> i.toByte() }) }
    private fun orphan(c: Cloud, code: String, extra: Map<String, Any?> = emptyMap()) = c.store.put("orphans", JSONObject(mapOf("id" to "o$code", "code" to code, "nameAr" to "يتيم $code") + extra), force = true).let { "o$code" }
    private val m = YearMonth.now().minusMonths(1).toString()

    private val all: (String) -> Boolean = { true }
    @Test fun missingAndOverdue() {
        val c = cloud(); val a = orphan(c, "1", mapOf("sponsorUSD" to 50)); val b = orphan(c, "2", mapOf("sponsorUSD" to 50))
        val m0 = YearMonth.now(); val start = m0.minusMonths(3).toString()
        for (id in listOf(a, b)) c.finance.record(id, start, "received", 50.0, "USD", YearMonth.parse(start).atEndOfMonth().toString(), 0.0, "", "", "", "")
        c.finance.record(a, m0.toString(), "received", 50.0, "USD", LocalDate.now().toString(), 0.0, "", "", "", "")
        val an = c.analytics; val S = an.load(all)
        assertEquals(listOf(b), an.missing(S, m0.toString(), Analytics.Filter()).map { it.o.getString("id") })
        val ov = an.overdue(S, 2, Analytics.Filter())
        assertEquals(1, ov.size); assertEquals(b, ov[0].o.getString("id")); assertEquals(3, ov[0].n)
        assertTrue(an.alerts(S, Analytics.Filter()).getValue("missed2").any { it.o.getString("id") == b })
        assertEquals(2, an.stats(S, Analytics.preset(6), Analytics.Filter()).spon)
        assertEquals(a, an.top(S, "sponsorship", "orphans", 5, Analytics.preset(6), Analytics.Filter())[0].k)
    }
    @Test fun parserUnderstandsArabic() {
        val q1 = QueryParser.parse("من لم يستلم هذا الشهر في خانيونس"); assertEquals("missing", q1.type); assertEquals(1, q1.preset); assertEquals("خانيونس", q1.region)
        val q2 = QueryParser.parse("المتأخرون أكثر من شهرين"); assertEquals("overdue", q2.type); assertEquals(2, q2.over)
        val q3 = QueryParser.parse("أعلى 5 متبرعين آخر 12 شهراً"); assertEquals("top", q3.type); assertEquals(5, q3.n); assertEquals("donors", q3.target); assertEquals(12, q3.preset)
        val q4 = QueryParser.parse("يتيمات الأبوين أقل من 10 سنوات"); assertEquals("f", q4.gender); assertEquals("both", q4.loss); assertEquals(9, q4.ageMax)
        assertEquals("noPhoto", QueryParser.parse("بدون صورة").alert)
    }
    @Test fun docsProduceFiles() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val d = org.ghiras.app.core.Doc("تقرير", "فترة", "", listOf("العدد" to "3"), listOf(org.ghiras.app.core.Sec("جدول", listOf(org.ghiras.app.core.Col("الاسم", .6f), org.ghiras.app.core.Col("المبلغ", .4f, true)), listOf(listOf("أحمد", 120.5), listOf("سارة", 80)), listOf("الإجمالي", 200.5))), "t")
        val x = org.ghiras.app.core.Docs.xlsx(ctx, d); assertTrue(x.length() > 500)
        val names = java.util.zip.ZipFile(x).use { z -> z.entries().toList().map { it.name } }; assertTrue("xl/worksheets/sheet1.xml" in names)
        val pg = org.ghiras.app.core.Docs.pages(ctx, d.copy(sections = d.sections + List(3) { i -> d.sections[0].copy(title = "جدول ${i + 2}", rows = List(18) { listOf("مستفيد رقم $it", it * 10.0) }) }))
        assertTrue(pg.size >= 2)
        System.getenv("SHOTS_DIR")?.let { dir -> java.io.FileOutputStream(java.io.File(dir, "n_pdf_p1.png")).use { pg[0].compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
    }
}
