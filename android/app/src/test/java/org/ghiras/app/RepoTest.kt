package org.ghiras.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.ghiras.app.core.Crypto
import org.ghiras.app.data.Cloud
import org.ghiras.app.data.Endpoints
import org.ghiras.app.data.Repo
import org.ghiras.app.data.Secrets
import org.ghiras.app.data.User
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config as RConfig

@RunWith(RobolectricTestRunner::class)
@RConfig(sdk = [34], application = Application::class)
class RepoTest {
    private val mem = object : Secrets { val m = HashMap<String, String>(); override fun put(name: String, value: String?) { if (value == null) m.remove(name) else m[name] = value }; override fun get(name: String) = m[name]; override fun clear() = m.clear() }
    private val mk = ByteArray(32) { it.toByte() }
    private fun cloud(role: String) = Cloud(ApplicationProvider.getApplicationContext(), Endpoints(worker = "http://127.0.0.1:9"), mem).also { it.offlineSession(User("u1", "u", "ساجد", role, ""), mk) }

    @Test fun saveEncryptsSensitiveAndQueues() {
        val c = cloud("admin")
        val o = c.repo.save("orphans", mapOf("nameAr" to "محمد أحمد", "code" to "1001", "nid" to "123456789"))
        assertFalse(o.has("nid")); assertTrue(o.getString("nidEnc").startsWith("g1."))
        val k = Crypto.derive(mk)
        assertEquals("123456789", Crypto.dec(k.aes, o.getString("nidEnc"), "orphans|nid|${o.getString("id")}"))
        assertEquals(Crypto.blind(k.hmac, "nid", "123456789"), o.getString("nidIdx"))
        assertEquals("محمد احمد", o.getString("nameN"))
        assertEquals(1, c.store.outbox().size); assertEquals(1, c.store.auditOut().size)
        assertEquals("123456789", c.repo.open("orphans", "nid", o))
    }
    @Test fun updateKeepsFieldsAndAdvancesClock() {
        val c = cloud("admin")
        val a = c.repo.save("donors", mapOf("name" to "كفيل"))
        val b = c.repo.save("donors", mapOf("country" to "السعودية"), id = a.getString("id"))
        assertEquals("كفيل", b.getString("name")); assertTrue(b.getString("_hlc") > a.getString("_hlc")); assertEquals(a.getString("_created"), b.getString("_created"))
    }
    @Test fun viewerCannotWrite() {
        val c = cloud("viewer")
        assertThrows(IllegalArgumentException::class.java) { c.repo.save("orphans", mapOf("nameAr" to "س")) }
    }
    @Test fun officerSeesMaskedWallet() {
        val c = cloud("admin"); val w = c.repo.save("wallets", mapOf("orphanId" to "o1", "number" to "0599123456"))
        c.user.value = User("u2", "off", "أحمد", "officer", "")
        assertEquals("••••••456", c.repo.open("wallets", "number", w))
    }
    @Test fun removeLeavesTombstoneAndTrash() {
        val c = cloud("admin"); val a = c.repo.save("aid", mapOf("orphanId" to "o1", "typeName" to "طرد"))
        c.repo.remove("aid", a.getString("id"))
        assertNull(c.store.get("aid", a.getString("id")))
        assertEquals("del", c.store.outbox().last().op); assertNotNull(c.store.get("trash", "aid:${a.getString("id")}"))
    }
    @Test fun settingsUseKeyPath() {
        val c = cloud("admin"); c.repo.save("settings", mapOf("key" to "finance.base", "value" to "ILS"))
        assertEquals("ILS", c.store.get("settings", "finance.base")?.getString("value"))
    }
    @Test fun sensValNormalizes() { assertEquals("123", Repo.sensVal(" ١٢٣ ")); assertEquals("PS12AB", Repo.sensVal("ps12 ab")) }
}
