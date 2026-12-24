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
class LedgerTest {
    private val mem = object : Secrets { val m = HashMap<String, String>(); override fun put(name: String, value: String?) { if (value == null) m.remove(name) else m[name] = value }; override fun get(name: String) = m[name]; override fun clear() = m.clear() }
    private fun cloud(role: String = "accountant") = Cloud(ApplicationProvider.getApplicationContext(), Endpoints(worker = "http://127.0.0.1:9"), mem).also { it.offlineSession(User("u1", "u", "ساجد", role, ""), ByteArray(32) { i -> i.toByte() }) }
    private fun orphan(c: Cloud, code: String, extra: Map<String, Any?> = emptyMap()) = c.store.put("orphans", JSONObject(mapOf("id" to "o$code", "code" to code, "nameAr" to "يتيم $code") + extra), force = true).let { "o$code" }
    private val m = YearMonth.now().minusMonths(1).toString()

    @Test fun donorDuplicateAndPhoneNormalized() {
        val c = cloud(); val l = c.ledger
        val d = l.saveDonor(mapOf("name" to "أبو أحمد", "phone" to "+970 59-123 4567"), null)
        assertEquals("+970591234567", d.getString("phone")); assertEquals(1, d.getInt("active"))
        assertEquals("يوجد متبرع بهذا الاسم", runCatching { l.saveDonor(mapOf("name" to "ابو احمد"), null) }.exceptionOrNull()?.message)
        assertEquals("قطر", l.saveDonor(mapOf("name" to "أبو أحمد", "country" to "قطر"), d.getString("id")).getString("country"))
    }
    @Test fun expenseValidatesAndTotals() {
        val c = cloud(); val l = c.ledger
        assertEquals("أدخل المبلغ", runCatching { l.saveExpense(mapOf("date" to LocalDate.now().toString(), "amount" to "0", "desc" to "x"), null) }.exceptionOrNull()?.message)
        assertEquals("اكتب البيان", runCatching { l.saveExpense(mapOf("date" to LocalDate.now().toString(), "amount" to "5"), null) }.exceptionOrNull()?.message)
        l.saveExpense(mapOf("date" to LocalDate.now().toString(), "amount" to "40", "desc" to "مواصلات", "cat" to "transport"), null)
        assertEquals(1, l.expenses(YearMonth.now().toString()).size)
        assertEquals("ILS", l.expenses(YearMonth.now().toString())[0].getString("currency"))
    }
    @Test fun donorSumUsesLatestRevision() {
        val c = cloud(); val id = orphan(c, "5"); val d = c.ledger.saveDonor(mapOf("name" to "كفيل"), null).getString("id")
        c.store.put("orphanDonor", JSONObject().put("id", "l").put("orphanId", id).put("donorId", d).put("active", 1), force = true)
        c.finance.record(id, m, "pending", 100.0, "ILS", "", null, d, "", "", "")
        c.finance.record(id, m, "received", 100.0, "ILS", YearMonth.parse(m).atEndOfMonth().toString(), 0.0, d, "", "", "")
        val s = c.ledger.donorSum(d)
        assertEquals(1, s.kids.size); assertEquals(1, s.recs.size); assertEquals(100.0, s.total.base, 0.0)
    }
}
