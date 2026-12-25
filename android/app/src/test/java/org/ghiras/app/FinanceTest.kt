package org.ghiras.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.ghiras.app.data.Cloud
import org.ghiras.app.data.Endpoints
import org.ghiras.app.data.Secrets
import org.ghiras.app.data.User
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.YearMonth
import org.robolectric.annotation.Config as RConfig

@RunWith(RobolectricTestRunner::class)
@RConfig(sdk = [34], application = Application::class)
class FinanceTest {
    private val mem = object : Secrets { val m = HashMap<String, String>(); override fun put(name: String, value: String?) { if (value == null) m.remove(name) else m[name] = value }; override fun get(name: String) = m[name]; override fun clear() = m.clear() }
    private fun cloud(role: String = "accountant") = Cloud(ApplicationProvider.getApplicationContext(), Endpoints(worker = "http://127.0.0.1:9"), mem).also { it.offlineSession(User("u1", "u", "ساجد", role, ""), ByteArray(32) { i -> i.toByte() }) }
    private fun orphan(c: Cloud, code: String, extra: Map<String, Any?> = emptyMap()) = c.store.put("orphans", JSONObject(mapOf("id" to "o$code", "code" to code, "nameAr" to "يتيم $code") + extra), force = true).let { "o$code" }
    private val m = YearMonth.now().minusMonths(1).toString()

    @Test fun convertUsesDatedRateDirectAndInverse() {
        val c = cloud(); val f = c.finance
        c.store.put("fxRates", JSONObject().put("id", "r1").put("pair", "USD/ILS").put("rate", 3.7).put("date", "2026-01-01"), force = true)
        c.store.put("fxRates", JSONObject().put("id", "r2").put("pair", "ILS/EUR").put("rate", 0.25).put("date", "2026-01-01"), force = true)
        val u = f.convert(JSONObject().put("amount", 100).put("currency", "USD").put("receivedDate", "2026-02-01").put("fee", 9))!!
        assertTrue(u.rated); assertEquals(370.0, u.value, 0.0); assertEquals(361.0, u.net, 0.0)
        assertEquals(4.0, f.rateFor("EUR", "2026-02-01")!!.rate, 0.0)
        assertFalse(f.convert(JSONObject().put("amount", 100).put("currency", "USD").put("receivedDate", "2025-12-01"))!!.rated)
        val t = f.totals(listOf(JSONObject().put("amount", 100).put("currency", "USD").put("receivedDate", "2026-02-01"), JSONObject().put("amount", 50).put("currency", "JOD").put("receivedDate", "2026-02-01")))
        assertEquals(370.0, t.base, 0.0); assertEquals(50.0, t.unrated["JOD"]!!, 0.0)
    }
    @Test fun recordCreatesRevisionsAndValidates() {
        val c = cloud(); val f = c.finance; val id = orphan(c, "7")
        val d = YearMonth.parse(m).atEndOfMonth().toString()
        val a = f.record(id, m, "received", 100.0, "USD", d, 9.0, "", "bank", "TX1", "")
        assertEquals(1, a.getInt("rev")); assertTrue(a.isNull("supersedes"))
        val b = f.record(id, m, "pending", 120.0, "USD", "", null, "", "", "", "")
        assertEquals(2, b.getInt("rev")); assertEquals(a.getString("id"), b.getString("supersedes"))
        assertEquals("pending", f.monthRecords(m)[id]!!.getString("status"))
        assertEquals("ساجد", b.getJSONObject("recordedBy").getString("name"))
        assertEquals("حدّد تاريخ الاستلام", runCatching { f.record(id, m, "received", 1.0, "USD", "", null, "", "", "", "") }.exceptionOrNull()?.message)
        assertEquals("تاريخ الاستلام في المستقبل", runCatching { f.record(id, m, "received", 1.0, "USD", LocalDate.now().plusDays(2).toString(), null, "", "", "", "") }.exceptionOrNull()?.message)
        assertNotNull(runCatching { f.record(id, m, "notArrived", null, "USD", "", null, "", "", "", "") }.getOrNull())
        assertEquals(3, c.store.outbox().count { it.store == "sponsorships" })
    }
    @Test fun viewerCannotRecord() {
        val c = cloud("viewer"); val id = orphan(c, "8")
        assertTrue(runCatching { c.finance.record(id, m, "pending", 10.0, "USD", "", null, "", "", "", "") }.isFailure)
    }
    @Test fun rowsTakeDefaultsFromLinkThenOrphanFile() {
        val c = cloud(); val f = c.finance
        val a = orphan(c, "1", mapOf("sponsorUSD" to 75, "walletType" to "palpay")); val b = orphan(c, "2"); orphan(c, "3")
        c.store.put("orphanDonor", JSONObject().put("id", "l1").put("orphanId", b).put("donorId", "d1").put("amount", 200).put("currency", "ILS").put("active", 1).put("startMonth", "2020-01"), force = true)
        val rows = f.rows(m).associateBy { it.o.optString("id") }
        assertEquals(setOf(a, b), rows.keys)
        assertEquals(75.0, rows[a]!!.amount!!, 0.0); assertEquals("palpay", rows[a]!!.method); assertEquals("implicit", rows[a]!!.src)
        assertEquals("ILS", rows[b]!!.currency); assertEquals("d1", rows[b]!!.donorId); assertEquals("link", rows[b]!!.src)
    }
}
