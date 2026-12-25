package org.ghiras.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.ghiras.app.data.Cloud
import org.ghiras.app.data.Endpoints
import org.ghiras.app.data.Secrets
import org.ghiras.app.data.User
import org.ghiras.app.data.Accounts
import org.ghiras.app.data.Admin
import org.ghiras.app.core.Crypto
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
class AdminTest {
    private val mem = object : Secrets { val m = HashMap<String, String>(); override fun put(name: String, value: String?) { if (value == null) m.remove(name) else m[name] = value }; override fun get(name: String) = m[name]; override fun clear() = m.clear() }
    private fun cloud(role: String = "accountant") = Cloud(ApplicationProvider.getApplicationContext(), Endpoints(worker = "http://127.0.0.1:9"), mem).also { it.offlineSession(User("u1", "u", "ساجد", role, ""), ByteArray(32) { i -> i.toByte() }) }
    private fun orphan(c: Cloud, code: String, extra: Map<String, Any?> = emptyMap()) = c.store.put("orphans", JSONObject(mapOf("id" to "o$code", "code" to code, "nameAr" to "يتيم $code") + extra), force = true).let { "o$code" }
    private val m = YearMonth.now().minusMonths(1).toString()

    @Test fun passwordRulesLikeWeb() {
        assertEquals("كلمة المرور يجب ألا تقل عن 8 أحرف", runCatching { Accounts.pwPolicy("abc") }.exceptionOrNull()?.message)
        assertEquals("كلمة المرور ضعيفة؛ امزج الحروف بالأرقام", runCatching { Accounts.pwPolicy("abcdefgh") }.exceptionOrNull()?.message)
        Accounts.pwPolicy("Ghiras@2026"); Accounts.pwPolicy(Accounts.tempPassword())
        assertEquals("ahmad.1", Accounts.normUser(" Ahmad.1 ")); assertTrue(runCatching { Accounts.normUser("أحمد") }.isFailure)
        assertEquals("ABCD-EFGH", Admin.fmtCode("ABCDEFGH")); assertEquals(8, Admin.newCode().length)
    }
    @Test fun trashRestoreRoundTrip() {
        val c = cloud("admin"); val d = c.ledger.saveDonor(mapOf("name" to "كفيل"), null).getString("id")
        c.repo.remove("donors", d); assertNull(c.store.get("donors", d))
        val t = c.admin.trash().first { it.optString("store") == "donors" }
        c.admin.restore(t.optString("key")); assertEquals("كفيل", c.store.get("donors", d)!!.getString("name")); assertTrue(c.admin.trash().none { it.optString("store") == "donors" })
    }
    @Test fun changeRequestApplyAndUnlock() {
        val c = cloud("admin"); val id = orphan(c, "9", mapOf("contactPhone" to "970591111111"))
        val cr = c.repo.save("changeRequests", mapOf("orphanId" to id, "field" to "contactPhone", "value" to "0592222222", "status" to "pending"))
        c.admin.applyChange(cr)
        assertEquals("970592222222", c.store.get("orphans", id)!!.getString("contactPhone")); assertEquals("applied", c.store.get("changeRequests", cr.getString("id"))!!.getString("status"))
        c.admin.unlock(id, 24, null); assertTrue(c.store.get("orphans", id)!!.getLong("selfUntil") > System.currentTimeMillis() + 23 * 3600_000L)
    }
    @Test fun registrationPayloadOpensWithEcdh() {
        val c = cloud("admin")
        val kpg = java.security.KeyPairGenerator.getInstance("EC").apply { initialize(java.security.spec.ECGenParameterSpec("secp256r1")) }
        val org = kpg.generateKeyPair(); val eph = kpg.generateKeyPair()
        fun b64(b: java.math.BigInteger) = Crypto.b64u(b.toByteArray().let { if (it.size > 32) it.copyOfRange(it.size - 32, it.size) else ByteArray(32 - it.size) + it })
        val pub = org.public as java.security.interfaces.ECPublicKey; val priv = org.private as java.security.interfaces.ECPrivateKey; val ep = eph.public as java.security.interfaces.ECPublicKey
        val kid = "abc123"
        c.store.put("regCodes", JSONObject().put("code", "~key:$kid").put("kid", kid).put("pub", JSONObject().put("x", b64(pub.w.affineX)).put("y", b64(pub.w.affineY))).put("priv", Crypto.enc(c.keys!!.aes, b64(priv.s), "regkey|$kid")).put("createdAt", 1), force = true)
        val ka = javax.crypto.KeyAgreement.getInstance("ECDH").apply { init(eph.private); doPhase(pub, true) }; val key = javax.crypto.spec.SecretKeySpec(ka.generateSecret(), "AES")
        val iv = Crypto.rand(12); val ct = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding").run { init(javax.crypto.Cipher.ENCRYPT_MODE, key, javax.crypto.spec.GCMParameterSpec(128, iv)); updateAAD("reg|H1|p".toByteArray()); doFinal(JSONObject().put("nameAr", "سارة").toString().toByteArray()) }
        val r = JSONObject().put("id", "r1").put("code", "H1").put("env", JSONObject().put("kid", kid).put("e", JSONObject().put("x", b64(ep.w.affineX)).put("y", b64(ep.w.affineY))).put("p", Crypto.b64u(iv + ct)))
        assertEquals("سارة", c.admin.payload(r).getString("nameAr"))
    }
    @Test fun portalSelfSaveAndStaffApply() {
        val staff = cloud("admin"); val id = orphan(staff, "21", mapOf("nameAr" to "سارة"))
        val o = staff.store.get("orphans", id)!!
        val kid = cloud("orphan"); kid.offlineSession(User("o1", "or21@ghras.ps", "سارة", "orphan", id), ByteArray(32) { i -> i.toByte() })
        kid.store.put("orphans", JSONObject(o.toString()), force = true)
        val saved = kid.portal.selfSave(mapOf("contactPhone" to "0597777777", "residence" to "المواصي"), mapOf("guardianNid" to "401234570"), false)
        assertEquals("970597777777", saved.getString("contactPhone")); assertEquals(1, saved.getInt("gnid")); assertTrue(kid.store.outbox().any { it.store == "selfSubs" })
        val sub = kid.portal.sub(id)!!
        assertEquals(1, staff.portal.applySub(sub, java.time.Instant.now().toString()))
        val after = staff.store.get("orphans", id)!!
        assertEquals("970597777777", after.getString("contactPhone")); assertEquals("المواصي", after.getString("residence")); assertEquals(sub.getString("_hlc"), after.getString("selfHlc"))
        assertEquals(0, staff.portal.applySub(sub, java.time.Instant.now().toString()))
        val r = kid.portal.request("unlock", "", "نريد تحديث العنوان"); assertEquals("pending", r.getString("status"))
    }
    @Test fun portalEnvelopeOpensOnTeamDevice() {
        val c = cloud("admin")
        val kpg = java.security.KeyPairGenerator.getInstance("EC").apply { initialize(java.security.spec.ECGenParameterSpec("secp256r1")) }; val okp = kpg.generateKeyPair()
        fun b64(b: java.math.BigInteger) = Crypto.b64u(b.toByteArray().let { if (it.size > 32) it.copyOfRange(it.size - 32, it.size) else ByteArray(32 - it.size) + it })
        val pub = okp.public as java.security.interfaces.ECPublicKey; val x = b64(pub.w.affineX); val y = b64(pub.w.affineY); val kid = Crypto.hex(Crypto.sha256("$x.$y".toByteArray())).take(12)
        c.store.put("regCodes", JSONObject().put("code", "~key:$kid").put("kid", kid).put("pub", JSONObject().put("x", x).put("y", y)).put("priv", Crypto.enc(c.keys!!.aes, b64((okp.private as java.security.interfaces.ECPrivateKey).s), "regkey|$kid")).put("createdAt", 1), force = true)
        val rp = org.ghiras.app.data.RegPortal(org.ghiras.app.data.Endpoints(worker = "http://127.0.0.1:9", org = "test-org"))
        val (env, ph) = rp.envelope(JSONObject().put("nameAr", "مريم").put("nid", "401234562"), mapOf("portrait" to org.ghiras.app.data.RegPortal.Photo(byteArrayOf(1, 2, 3), 1, 1)), JSONObject().put("kid", kid).put("x", x).put("y", y), "ABCDEFGH")
        val h = Crypto.hex(Crypto.sha256("reg|test-org|ABCDEFGH".toByteArray()))
        val got = c.admin.payload(JSONObject().put("id", "r9").put("code", h).put("env", env))
        assertEquals("مريم", got.getString("nameAr")); assertTrue(ph.getString("portrait").length > 10)
    }
    @Test fun mediaEncryptedRoundTrip() {
        val c = cloud("admin"); val id = orphan(c, "11"); val bytes = ByteArray(5000) { (it % 251).toByte() }
        val m = c.media.put(id, "birthCert", bytes, 10, 10)
        assertFalse(c.mediaFile(m.getString("id")).readBytes().contentEquals(bytes)); assertArrayEquals(bytes, c.media.read(m.getString("id")))
        assertEquals(setOf("birthCert"), c.media.of(id).keys); assertTrue(c.store.outbox().any { it.store == "media" })
    }
}
