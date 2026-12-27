package org.ghiras.app

import org.ghiras.app.data.Endpoints
import org.ghiras.app.data.Secrets
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

class MemSecrets : Secrets { val m = ConcurrentHashMap<String, String>(); override fun put(name: String, value: String?) { if (value == null) m.remove(name) else m[name] = value }; override fun get(name: String) = m[name]; override fun clear() = m.clear() }

// خادم محلي صغير يحاكي الـWorker وFirestore وأعطالهما (اختبارات الوحدة والمحاكي)
class FakeCloud {
    val commits = CopyOnWriteArrayList<String>(); val puts = CopyOnWriteArrayList<String>(); val ranges = CopyOnWriteArrayList<String>()
    @Volatile var pulse = JSONObject(); @Volatile var docs = HashMap<String, JSONArray>(); @Volatile var fail = HashMap<String, Int>(); @Volatile var session = "new"; @Volatile var logins = 0; @Volatile var down = false
    @Volatile var file = ByteArray(300_000) { (it % 251).toByte() }
    private val ss = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1")); private val live = CopyOnWriteArrayList<Socket>()
    val base = "http://127.0.0.1:${ss.localPort}"
    val endpoints get() = Endpoints("$base/w", "$base/fs/v1", "$base/id", "$base/st", "demo", "k", "org")
    init { thread(isDaemon = true) { while (!ss.isClosed) { val s = runCatching { ss.accept() }.getOrNull() ?: break; if (dead) { s.close(); continue }; live += s; thread(isDaemon = true) { runCatching { serve(s) }; s.close(); live -= s } } } }
    fun stop() { ss.close(); live.forEach { it.close() } }
    // انقطاع حقيقي يبقي المنفذ محجوزاً: لا يرد على أي اتصال، ولا يأخذ المنفذَ خادمٌ آخر
    @Volatile var dead = false; private set
    fun cut() { dead = true; live.forEach { it.close() } }
    private fun serve(s: Socket) {
        val i = BufferedInputStream(s.getInputStream()); val o = s.getOutputStream()
        fun line(): String? { val b = StringBuilder(); while (true) { val c = i.read(); if (c < 0) return null; if (c == 10) return b.toString().trimEnd('\r'); b.append(c.toChar()) } }
        while (true) {
            val req = line() ?: return; if (dead) return; if (req.isEmpty()) continue; val h = HashMap<String, String>()
            while (true) { val l = line() ?: return; if (l.isEmpty()) break; h[l.substringBefore(':').lowercase()] = l.substringAfter(':').trim() }
            val body = ByteArray(h["content-length"]?.toInt() ?: 0); var n = 0; while (n < body.size) { val r = i.read(body, n, body.size - n); if (r < 0) return; n += r }
            val (code, out) = if (down) 503 to "{}".toByteArray() else handle(req.split(' ')[1].substringBefore('?'), h, body)
            o.write("HTTP/1.1 $code X\r\nContent-Length: ${out.size}\r\n\r\n".toByteArray()); o.write(out); o.flush()
        }
    }
    private fun j(o: Any, code: Int = 200) = code to o.toString().toByteArray()
    private fun handle(p: String, h: Map<String, String>, body: ByteArray): Pair<Int, ByteArray> = when {
        p.endsWith("/v1/token") -> j(JSONObject().put("id_token", "t").put("refresh_token", "r").put("expires_in", 3600))
        p.endsWith("/v1/login") -> { logins++; j(JSONObject().put("token", "x").put("session", session)) }
        p.contains("signInWithCustomToken") -> j(JSONObject().put("idToken", "t").put("refreshToken", "r"))
        p.endsWith("/v1/media/put") -> { val id = h["x-media"].orEmpty(); if (h["x-session"] != session) j(JSONObject().put("error", "EXPIRED"), 401) else if ("bad" in id) j(JSONObject().put("error", "TOO_LARGE"), 413) else { puts += id; j(JSONObject().put("ok", true)) } }
        p.endsWith("/v1/media/get") -> if (JSONObject(String(body)).optString("session") != session) j(JSONObject().put("error", "EXPIRED"), 401) else 200 to byteArrayOf(1, 2, 3)
        p.startsWith("/w/") -> j(JSONObject())
        p.endsWith("/meta/pulse") -> j(JSONObject().put("name", "x/meta/pulse").put("fields", pulse))
        p.endsWith(":commit") -> { val s = String(body); if ("مرفوض" in s) j(JSONObject().put("error", JSONObject().put("status", "INVALID_ARGUMENT")), 400) else { commits += s; j(JSONObject()) } }
        p.endsWith(":runQuery") -> { val c = JSONObject(String(body)).getJSONObject("structuredQuery").getJSONArray("from").getJSONObject(0).getString("collectionId"); fail[c]?.let { j(JSONObject(), it) } ?: j(docs[c] ?: JSONArray()) }
        p.endsWith("/app.apk") -> { val r = h["range"]; ranges += r ?: "كامل"; val from = r?.removePrefix("bytes=")?.removeSuffix("-")?.toInt() ?: 0; (if (from > 0) 206 else 200) to file.copyOfRange(from, file.size) }
        else -> j(JSONObject(), 404)
    }
    companion object {
        fun session(role: String = "admin") = JSONObject().put("mk", org.ghiras.app.core.Crypto.b64u(ByteArray(32) { 7 })).put("auth", "a").put("refresh", "r").put("wses", "old").put("user", JSONObject().put("id", "u1").put("username", "admin").put("role", role)).toString()
        fun row(coll: String, id: String, d: JSONObject) = JSONObject().put("document", JSONObject().put("name", "p/$coll/$id").put("updateTime", "1").put("fields", JSONObject().put("d", JSONObject().put("stringValue", d.toString())).put("ts", JSONObject().put("timestampValue", "2026-12-01T00:00:00Z"))))
        fun count(n: Int) = JSONObject().put("integerValue", "$n")
    }
}
