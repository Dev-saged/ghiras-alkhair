package org.ghiras.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.ghiras.app.core.*
import org.ghiras.app.data.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

// أدوات المكتب: قراءة Excel، الاستيراد، الترويسات، الفواتير، المساعدة النقدية
@RunWith(AndroidJUnit4::class)
class ImportTest {
    private lateinit var c: Cloud; private val ctx get() = ApplicationProvider.getApplicationContext<Application>(); private val im get() = c.importer
    @Before fun up() { TestEnv.clean(); c = Cloud(ctx, Endpoints("http://127.0.0.1:1", "http://127.0.0.1:1", "http://127.0.0.1:1", "http://127.0.0.1:1", "demo", "k", "org"), MemSecrets().apply { put("session", FakeCloud.session()) }); assertTrue(c.restore())
        for ((k, n) in listOf("USD" to "دولار", "ILS" to "شيكل")) c.repo.save("currencies", mapOf("code" to k, "name" to n, "active" to 1), k) }
    private fun res(n: String) = javaClass.classLoader!!.getResourceAsStream(n)!!.use { it.readBytes() }
    private fun orphan(code: String, name: String) = OrphansLogic(c).save(mapOf("code" to code, "nameAr" to name), null, emptySet())
    private fun plan(k: Importer.Kind, rows: List<List<Any>>, update: Boolean = true) = im.headerRow(k, rows).let { h -> im.plan(k, rows, h, im.autoMap(k, rows[h]), update) }
    private fun type(name: String, cash: Int) = c.repo.save("aidTypes", mapOf("name" to name, "cash" to cash, "active" to 1, "unit" to "طرد"))

    @Test fun realWorkbookFromExcel() {
        val rows = Table.read(res("orphans.xlsx")).first().rows; val p = plan(Importer.Kind.Orphans, rows)
        assertEquals("يتجاوز سطر العنوان", listOf("new", "new", "skip", "error", "error"), p.map { it.status })
        val r = im.commit(p, false, { false }) { _, _, _ -> }; assertEquals(r.errors.toString(), 2, r.done)
        val s = c.store.list("orphans").first { it.optString("code") == "5001" }; assertEquals("سارة أحمد محمود عيسى", s.getString("nameAr")); assertEquals("2016-03-09", s.getString("dob")); assertEquals("f", s.getString("gender")); assertEquals("2023-11-15", s.getString("martyrDate")); assertEquals("100000009", c.repo.open("orphans", "nid", s)); assertFalse("الهوية لا تُحفظ نصاً", s.toString().contains("100000009"))
        val l = c.store.list("orphans").first { it.optString("nameAr").startsWith("ليث") }; assertEquals("5002", "5002".takeIf { l.optString("code").toInt() > 0 }); assertEquals("grandfather", l.getString("guardianRelation")); assertTrue(p[1].notes.any { "ملتبس" in it })
    }
    @Test fun reimportUpdatesOrSkips() {
        val o = orphan("7", "عمر سعيد"); val rows = listOf(listOf<Any>("الرمز", "اسم الطفل", "المدينة"), listOf<Any>("OR7", "عمر سعيد", "النصيرات"))
        assertEquals("skip", plan(Importer.Kind.Orphans, rows, false).single().status); val p = plan(Importer.Kind.Orphans, rows); assertEquals("update", p.single().status); im.commit(p, false, { false }) { _, _, _ -> }
        assertEquals(1, c.store.count("orphans")); assertEquals("النصيرات", c.store.get("orphans", o.getString("id"))!!.getString("city"))
    }
    @Test fun templateRoundTrip() {
        orphan("12", "منى رامي"); type("طرد غذائي", 0)
        for (k in Importer.Kind.entries) { val d = im.template(k); val s = Table.read(Docs.xlsx(ctx, d).readBytes()); assertEquals("كل أعمدة القالب معروفة", im.columns(k).map { it.k }, im.autoMap(k, s.first().rows.first())) }
    }
    @Test fun aidImportChecksEachRow() {
        orphan("12", "منى رامي"); type("طرد غذائي", 0); type("مساعدة نقدية", 1); val t = LocalDate.now().toString()
        val rows = Table.csv("كود اليتيم,التاريخ,نوع المساعدة,الكمية,القيمة,العملة,ملاحظة\nOR12,$t,طرد غذائي,2,,,\"شتاء، 2026\"\n12,$t,مساعدة نقدية,,150,ILS,\n12,$t,مساعدة نقدية,,,,\n99,$t,طرد غذائي,1,,,\n12,2099-01-01,طرد غذائي,1,,,\n12,$t,شيء آخر,1,,,")
        val p = plan(Importer.Kind.Aid, rows); assertEquals(listOf("new", "new", "error", "error", "error", "error"), p.map { it.status }); assertEquals(2, im.commit(p, false, { false }) { _, _, _ -> }.done)
        val a = c.store.list("aid"); assertEquals(150.0, a.first { it.optInt("value") > 0 }.getDouble("value"), .0); assertTrue(a.first { it.optInt("value") > 0 }.isNull("qty")); assertEquals("شتاء، 2026", a.first { it.isNull("value") }.getString("note"))
    }
    @Test fun sponsorImportAndMonths() {
        orphan("12", "منى رامي"); val rows = listOf(listOf<Any>("كود اليتيم", "الشهر", "الحالة", "المبلغ", "العملة", "تاريخ الاستلام"), listOf<Any>(12.0, "2026-05", "مستلمة", 50.0, "USD", "2026-05-20"), listOf<Any>(12.0, "2026/6", "لم تصل", "", "USD", ""), listOf<Any>(12.0, "مايو", "مستلمة", 50.0, "USD", "2026-05-20"), listOf<Any>(12.0, "2026-07", "مستلمة", 50.0, "USD", ""))
        val p = plan(Importer.Kind.Sponsor, rows); assertEquals(listOf("new", "new", "error", "error"), p.map { it.status }); im.commit(p, false, { false }) { _, _, _ -> }
        assertEquals("received", c.finance.monthRecords("2026-05").values.single().getString("status")); assertEquals("notArrived", c.finance.monthRecords("2026-06").values.single().getString("status"))
    }
    @Test fun cashAidNeedsValue() { val o = orphan("1", "س ص"); val t = type("نقدي", 1); val d = LocalDate.now().toString(); assertTrue(runCatching { c.addAid(o.getString("id"), t.getString("id"), d, null, "") }.isFailure); assertEquals("USD", c.addAid(o.getString("id"), t.getString("id"), d, null, "", 20.0, "USD").getString("currency")) }
    @Test fun badFilesAreRefused() { for (b in listOf(ByteArray(0), "PK\u0003\u0004xx".toByteArray(), byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 1, 2, 3))) assertTrue(runCatching { Table.read(b) }.isFailure) }
    @Test fun dates() { assertEquals("2023-10-07" to false, Table.date("2023/10/7")); assertEquals("2023-07-10" to true, Table.date("10/7/2023")); assertEquals("2024-02-29", Table.date("٢٩/٢/٢٠٢٤")!!.first); assertNull(Table.date("31/2/2024")); assertEquals("2016-03-09", Table.date(42438.0)!!.first) }
    @Test fun beneficiariesSheet() { val j = im.beneficiaries("كشف توزيع\nالاسم,الهوية\nأحمد,1\nسعاد,2".toByteArray(), "كشف.csv"); assertEquals(2, j.getInt("count")); assertEquals("الاسم", j.getJSONArray("head").getString(0)) }
    @Test fun letterheadDrivesDocuments() {
        val lh = c.letterheads; assertNull(lh.head()); val v = mapOf("name" to "الأولى", "org" to "جمعية الندى", "phones" to "0599، 0598", "email" to "a@b.co")
        val a = lh.save(null, v, mapOf("primary" to "#0e4a5c"), Letterheads.logo(android.graphics.Bitmap.createBitmap(900, 500, android.graphics.Bitmap.Config.ARGB_8888))); assertTrue("أول ترويسة هي المستعملة", lh.isDefault(a)); assertEquals("جمعية الندى", lh.head()!!.org); assertNotNull(lh.head()!!.logo); assertEquals(2, a.getJSONArray("phones").length())
        val b = lh.save(null, v + mapOf("name" to "ثانية", "org" to "شريك"), emptyMap(), ""); assertFalse(lh.isDefault(b)); lh.setDefault(b.getString("id")); assertEquals("شريك", lh.head()!!.org)
        assertTrue(runCatching { lh.save(null, v, emptyMap(), "") }.isFailure); assertTrue(runCatching { lh.save(null, v + mapOf("name" to "ج", "website" to "javascript:1"), emptyMap(), "") }.isFailure)
    }
    @Test fun invoiceIsEncryptedAndLinked() {
        val (b, w, h) = Media.compress(android.graphics.Bitmap.createBitmap(2000, 1500, android.graphics.Bitmap.Config.ARGB_8888), "invoice"); val id = c.media.putInvoice(b, w, h); assertTrue(id.startsWith("inv:")); assertArrayEquals(b, c.media.read(id)); assertFalse(c.mediaFile(id).readBytes().contentEquals(b))
        val x = c.ledger.saveExpense(mapOf("date" to LocalDate.now().toString(), "amount" to "30", "desc" to "قرطاسية", "currency" to "ILS", "invoiceId" to id), null); assertEquals(id, x.getString("invoiceId"))
        c.ledger.saveExpense(mapOf("date" to LocalDate.now().toString(), "amount" to "31", "desc" to "قرطاسية", "currency" to "ILS"), x.getString("id")); assertEquals("التعديل لا يفقد الفاتورة", id, c.store.get("expenses", x.getString("id"))!!.getString("invoiceId"))
    }
    @Test fun manyCardsInOnePdf() { org.junit.Assume.assumeFalse("PdfDocument على أندرويد فقط", android.os.Build.FINGERPRINT.contains("robolectric")); val f = Docs.pdf(ctx, (1..5).map { Doc("بطاقة $it", sections = listOf(Sec("أ", listOf(Col("ب", 1f)), listOf(listOf("ج"))))) }, "بطاقات"); assertTrue(f.length() > 1000); assertTrue(f.name.endsWith(".pdf")) }
}
