package org.ghiras.app

import org.ghiras.app.core.Crypto
import org.ghiras.app.core.Hlc
import org.ghiras.app.core.Text
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

// يفشل البناء إن انحرف الأندرويد عن صيغة البيانات المشتركة مع الويب
class ContractTest {
    private val v = JSONObject(listOf("../../contract/vectors.json", "../contract/vectors.json").map(::File).first { it.exists() }.readText())
    private fun arr(k: String) = v.getJSONArray(k).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
    private fun unhex(h: String) = h.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    @Test fun b64u() = arr("b64u").forEach { assertEquals(it.getString("b64u"), Crypto.b64u(unhex(it.getString("hex")))); assertEquals(it.getString("hex"), Crypto.hex(Crypto.unb64u(it.getString("b64u")))) }

    @Test fun passKeysAndUnwrap() = arr("passKeys").forEach {
        val k = Crypto.passKeys(it.getString("password"), Crypto.unb64u(it.getString("saltB64u")), it.getInt("iterations"))
        assertEquals(it.getString("auth"), k.auth); assertEquals(it.getString("verifier"), k.verifier)
        assertEquals(it.getString("wrapPlain"), String(Crypto.decBytes(k.kek, it.getString("wrapToken"), it.getString("wrapAad"))))
    }

    @Test fun hkdfFieldsAndBlind() {
        val h = v.getJSONObject("hkdf"); val keys = Crypto.derive(Crypto.unb64u(h.getString("masterB64u")))
        h.getJSONArray("fields").let { a -> for (i in 0 until a.length()) a.getJSONObject(i).let { f -> assertEquals(f.getString("plain"), Crypto.dec(keys.aes, f.getString("token"), f.getString("aad"))) } }
        h.getJSONArray("blind").let { a -> for (i in 0 until a.length()) a.getJSONObject(i).let { b -> assertEquals(if (b.isNull("index")) null else b.getString("index"), Crypto.blind(keys.hmac, b.getString("kind"), b.getString("value"))) } }
    }

    @Test fun encryptRoundTripReadableByWebFormat() {
        val k = Crypto.rand(32); val t = Crypto.enc(k, "مرحبا", "orphans|nid|x")
        assertTrue(t.startsWith("g1.")); assertEquals("مرحبا", Crypto.dec(k, t, "orphans|nid|x"))
        assertEquals("abc", String(Crypto.decRaw(k, Crypto.encRaw(k, "abc".toByteArray(), "m|1"), "m|1")))
    }

    @Test fun normalizeAr() = arr("normalizeAr").forEach { assertEquals(it.getString("in"), it.getString("out"), Text.normalizeAr(it.getString("in"))) }
    @Test fun normBI() = arr("normBI").forEach { assertEquals(it.getString("out"), Text.normBI(it.getString("kind"), it.getString("in"))) }
    @Test fun nidValid() = arr("nidValid").forEach { assertEquals(it.getBoolean("out"), Text.nidValid(it.getString("in"))) }
    @Test fun kidField() = arr("kidField").forEach { assertEquals(it.getString("field"), Text.kidField(it.getString("store"), it.getString("id"))) }
    @Test fun monthName() = arr("monthName").forEach { assertEquals(it.getString("out"), Text.monthName(it.getString("in"))) }
    @Test fun verCmp() = arr("verCmp").forEach { assertEquals(it.getInt("out"), Text.verCmp(it.getString("a"), it.getString("b"))) }
    @Test fun sniffImage() = arr("sniffImage").forEach { assertEquals(it.getString("out"), Text.sniffImage(unhex(it.getString("hex")))) }
    @Test fun canPush() = arr("canPush").forEach { assertEquals("${it.getString("role")} ${it.getString("store")} ${it.getString("id")}", it.getBoolean("out"), Text.canPush(it.getString("role"), it.getString("store"), it.getString("id"))) }

    @Test fun hlc() {
        val o = v.getJSONObject("hlc").getJSONArray("order"); for (i in 1 until o.length()) assertTrue(o.getString(i) > o.getString(i - 1))
        val c = Hlc("n1", "00000000a.0003.n0"); assertTrue(c.now() > "00000000a.0003.n0")
        val a = c.now(); val b = c.recv("zzzzzzzzz.0000.n9"); assertTrue(b > a && b.startsWith("zzzzzzzzz.0001"))
    }
}
