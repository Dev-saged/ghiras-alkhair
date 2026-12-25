package org.ghiras.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.ghiras.app.data.Cloud
import org.ghiras.app.data.Endpoints
import org.ghiras.app.data.Secrets
import org.ghiras.app.data.User
import org.ghiras.app.data.Team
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
class TeamTest {
    private val mem = object : Secrets { val m = HashMap<String, String>(); override fun put(name: String, value: String?) { if (value == null) m.remove(name) else m[name] = value }; override fun get(name: String) = m[name]; override fun clear() = m.clear() }
    private fun cloud(role: String = "accountant") = Cloud(ApplicationProvider.getApplicationContext(), Endpoints(worker = "http://127.0.0.1:9"), mem).also { it.offlineSession(User("u1", "u", "ساجد", role, ""), ByteArray(32) { i -> i.toByte() }) }
    private fun orphan(c: Cloud, code: String, extra: Map<String, Any?> = emptyMap()) = c.store.put("orphans", JSONObject(mapOf("id" to "o$code", "code" to code, "nameAr" to "يتيم $code") + extra), force = true).let { "o$code" }
    private val m = YearMonth.now().minusMonths(1).toString()

    @Test fun followupTabsAndDone() {
        val c = cloud("officer"); val t = c.team; val id = orphan(c, "4")
        t.addFollowup(id, "call", LocalDate.now().minusDays(3).toString(), "")
        val nx = t.addFollowup(id, "visit", LocalDate.now().plusDays(3).toString(), "زيارة")
        assertEquals(1, t.followups("late").size); assertEquals(1, t.followups("next").size)
        t.doneFollowup(nx.getString("id"))
        assertEquals(0, t.followups("next").size); assertEquals("done", t.followups("done")[0].getString("status"))
        assertEquals("حدد موعد المتابعة", runCatching { t.addFollowup(id, "visit", "", "") }.exceptionOrNull()?.message)
        assertTrue(Team.waMsg(nx, "سارة", "f").contains("الطفلة سارة"))
    }
    @Test fun staffPayAndBatch() {
        val c = cloud(); val t = c.team
        val s = t.saveStaff(mapOf("name" to "أحمد", "phone" to "0591234567", "reward" to "500", "family" to "5"), null)
        assertEquals("970591234567", s.getString("phone")); assertEquals("970591234567", s.getString("whatsapp")); assertEquals(5, s.getInt("family"))
        assertEquals("أدخل رقم الجوال", runCatching { t.saveStaff(mapOf("name" to "x", "phone" to "12", "reward" to "1"), null) }.exceptionOrNull()?.message)
        val m = YearMonth.now().toString()
        assertEquals(1, t.batchRewards(m, mapOf(s.getString("id") to 500.0), LocalDate.now().toString()))
        assertTrue(t.paidReward(s.getString("id"), m)); assertEquals(0, t.batchRewards(m, mapOf(s.getString("id") to 500.0), LocalDate.now().toString()))
        assertEquals("أحمد", t.pays(s.getString("id"))[0].getString("staffName"))
    }
    @Test fun projectValidation() {
        val c = cloud("officer"); val t = c.team
        assertEquals("أدخل الجهة الممولة", runCatching { t.saveProject(mapOf("name" to "سلال", "date" to "2026-01-01", "approved" to "100"), null) }.exceptionOrNull()?.message)
        val p = t.saveProject(mapOf("name" to "سلال", "funder" to "جهة", "date" to "2026-01-01", "approved" to "1000", "exec" to "1200", "benCount" to "40"), null)
        assertEquals(1200.0, p.getDouble("exec"), 0.0); assertEquals(40, p.getInt("benCount")); assertEquals(1, t.projects().size)
    }
}
