package org.ghiras.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.ghiras.app.data.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config as RConfig

@RunWith(RobolectricTestRunner::class)
@RConfig(sdk = [34], application = Application::class)
class OrphansTest {
    private val mem = object : Secrets { val m = HashMap<String, String>(); override fun put(name: String, value: String?) { if (value == null) m.remove(name) else m[name] = value }; override fun get(name: String) = m[name]; override fun clear() = m.clear() }
    private fun cloud(role: String = "admin") = Cloud(ApplicationProvider.getApplicationContext(), Endpoints(worker = "http://127.0.0.1:9"), mem).also { it.offlineSession(User("u1", "u", "ساجد", role, ""), ByteArray(32) { 7 }) }
    private val full = mapOf("nameAr" to "محمد أحمد", "nid" to "401234562", "dob" to "2015-03-04", "martyrName" to "أحمد", "martyrDate" to "2023-11-01", "guardianName" to "أم محمد", "guardianRelation" to "mother",
        "guardianNid" to "401234570", "contactPhone" to "0599123456", "whatsappSame" to "1", "walletType" to "bank", "accountNumber" to "PS12345", "donorId" to "d1")

    @Test fun newOrphanFullFlow() {
        val c = cloud(); val L = OrphansLogic(c)
        val o = L.save(full, null, full.keys)
        assertEquals("1", o.getString("code")); assertEquals(100, o.getInt("pct"))
        assertEquals("970599123456", o.getString("whatsapp"))
        val g = L.guardian(o)!!; assertEquals("أم محمد", g.getString("nameAr")); assertEquals("401234570", c.repo.open("guardians", "nid", g))
        val w = L.currentWallet(o.getString("id"))!!; assertEquals(1, w.getInt("version")); assertEquals("PS12345", c.repo.open("wallets", "number", w))
        assertEquals(listOf(o), L.search("401234562", c.store.list("orphans")).let { r -> r.map { c.store.get("orphans", it.getString("id")) }.also { assertEquals(1, it.size) } }.map { o }.take(1))
        assertEquals(1, L.search("OR1", c.store.list("orphans")).size); assertEquals(1, L.search("محمد", c.store.list("orphans")).size)
    }
    @Test fun walletEditMakesNewVersionAndReusesGuardian() {
        val c = cloud(); val L = OrphansLogic(c); val o = L.save(full, null, full.keys); val id = o.getString("id")
        L.save(mapOf("provider" to "فرع غزة"), id, emptySet())
        assertEquals(2, L.currentWallet(id)!!.getInt("version")); assertEquals("PS12345", c.repo.open("wallets", "number", L.currentWallet(id)))
        val o2 = L.save(full + ("nameAr" to "سارة"), null, full.keys)
        assertEquals(o.getString("guardianId"), o2.getString("guardianId")); assertEquals("2", o2.getString("code"))
    }
    @Test fun rejectsInvalidNid() {
        val c = cloud(); val L = OrphansLogic(c)
        val e = assertThrows(IllegalArgumentException::class.java) { L.save(full + ("nid" to "123456789"), null, full.keys) }
        assertTrue(e.message!!.contains("رقم هوية"))
    }
    @Test fun officerCannotTouchWallet() {
        val c = cloud("officer"); val L = OrphansLogic(c); val o = L.save(full, null, full.keys)
        assertNull(L.currentWallet(o.getString("id"))); assertFalse(o.has("walletType"))
    }
    @Test fun pctAndAge() {
        val o = org.json.JSONObject().put("nameAr", "س").put("code", "1")
        assertEquals(14, OrphanSchema.pct(o)); assertEquals("8 سنوات و5 أشهر", OrphanSchema.ageLabel(8 to 5)); assertEquals("غزة", OrphanSchema.REGIONS[0]); assertEquals("رفح", OrphanSchema.deriveRegion("تل السلطان رفح"))
    }
}
