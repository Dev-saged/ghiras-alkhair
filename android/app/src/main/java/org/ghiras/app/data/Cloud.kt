package org.ghiras.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.ghiras.app.BuildConfig
import org.ghiras.app.Config
import org.ghiras.app.core.Crypto
import org.ghiras.app.core.Hlc
import org.ghiras.app.core.Text
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

data class User(val id: String, val username: String, val name: String, val role: String, val orphanId: String, val must: Boolean = false) {
    val staff get() = role in setOf("admin", "officer", "accountant", "viewer")
    val writer get() = role in setOf("admin", "officer", "accountant")
    val roleTitle get() = when (role) { "admin" -> "مدير النظام"; "officer" -> "مسؤول حالات"; "accountant" -> "محاسب"; "viewer" -> "مطّلع"; else -> "يتيم / وصي" }
}
// عناوين السحابة قابلة للحقن (اختبار التوافق مع المحاكيات، أو جمعية أخرى)
data class Endpoints(val worker: String = Config.WORKER, val fsBase: String = Config.FS_BASE, val idBase: String = Config.ID_BASE, val stBase: String = Config.ST_BASE, val project: String = Config.PROJECT, val apiKey: String = Config.API_KEY, val org: String = Config.ORG)
data class SyncState(val status: String = "idle", val pending: Int = 0, val last: Long = 0, val msg: String = "", val rev: Long = 0)

// نسخة أصلية من محرك المزامنة في الويب وفق contract/schema.json: pulse ← الحد الأدنى ← رفع ← سحب بالدلتا
class Cloud(private val ctx: Context, private val ep: Endpoints = Endpoints(), private val sec: Secrets = SecureStore(ctx)) {
    val store = Store(ctx)
    val state = MutableStateFlow(SyncState())
    val user = MutableStateFlow<User?>(null)
    var keys: Crypto.Keys? = null; private set
    internal var mk: ByteArray? = null; private set
    private var idTok = ""; private var refresh = ""; private var exp = 0L; private var wses = ""; private var auth = ""
    private val mutex = Mutex()
    val clock: Hlc by lazy {
        val node = store.kv("node") ?: Crypto.hex(Crypto.rand(4)).also { store.kv("node", it) }
        Hlc(node, store.kv("hlc") ?: "")
    }

    // ── الجلسة ──
    fun restore(): Boolean {
        val j = sec.get("session")?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return false
        mk = Crypto.unb64u(j.getString("mk")); keys = Crypto.derive(mk!!); auth = j.optString("auth"); refresh = j.optString("refresh"); wses = j.optString("wses")
        user.value = userOf(j.getJSONObject("user")); bump(); return true
    }
    private fun userOf(u: JSONObject) = User(u.getString("id"), u.optString("username"), u.optString("displayName").ifEmpty { u.optString("username") }, u.optString("role", "viewer"), u.optString("orphanId").takeIf { it != "null" } ?: "", u.optInt("mustChange") == 1)
    private fun persist(mk: ByteArray, u: JSONObject) = sec.put("session", JSONObject().put("mk", Crypto.b64u(mk)).put("auth", auth).put("refresh", refresh).put("wses", wses).put("user", u).toString())

    private fun W(path: String, body: JSONObject = JSONObject()) = Http.json(ep.worker + path, body.put("org", ep.org))

    fun login(username: String, password: String) {
        val u = username.trim().lowercase()
        val s = W("/v1/salt", JSONObject().put("username", u))
        val pk = Crypto.passKeys(password, Crypto.unb64u(s.getString("salt")), s.getInt("iter"))
        auth = pk.auth
        val r = W("/v1/login", JSONObject().put("username", u).put("auth", pk.auth))
        val usr = r.getJSONObject("user")
        val mk = runCatching { Crypto.decBytes(pk.kek, r.getJSONObject("creds").getString("wrap"), "mk|" + usr.getString("id")) }.getOrElse { throw CloudError("MISMATCH", 0) }
        val k = Crypto.derive(mk)
        val kc = r.optString("keycheck"); if (kc.isNotEmpty() && runCatching { Crypto.dec(k.aes, kc, "keycheck") }.getOrNull() != "ghiras-ok") throw CloudError("MISMATCH", 0)
        if (store.kv("uid")?.let { it != usr.getString("id") } == true) store.wipe()
        store.kv("uid", usr.getString("id")); store.kv("lastUser", u); keys = k; this.mk = mk; exchange(r); user.value = userOf(usr); persist(mk, usr); bump()
    }
    // إعادة دخول صامتة بعد انتهاء جلسة الخادم (12 ساعة) بالمحقِّق المحفوظ مشفّراً
    private fun relogin() {
        val u = user.value ?: throw CloudError("EXPIRED", 401); if (auth.isEmpty()) throw CloudError("EXPIRED", 401)
        val r = W("/v1/login", JSONObject().put("username", u.username).put("auth", auth)); exchange(r)
        sec.get("session")?.let { j -> sec.put("session", JSONObject(j).put("wses", wses).put("refresh", refresh).toString()) }
    }
    private fun exchange(r: JSONObject) {
        val j = Http.json("${ep.idBase}/v1/accounts:signInWithCustomToken?key=${ep.apiKey}", JSONObject().put("token", r.getString("token")).put("returnSecureToken", true))
        idTok = j.getString("idToken"); refresh = j.getString("refreshToken"); exp = System.currentTimeMillis() + (j.optLong("expiresIn", 3600)) * 1000 - 60_000; wses = r.getString("session")
    }
    private fun ensure() {
        if (idTok.isNotEmpty() && System.currentTimeMillis() < exp) return
        if (refresh.isEmpty()) { relogin(); return }
        val res = Http.call("${ep.stBase}/v1/token?key=${ep.apiKey}", body = Http.form(mapOf("grant_type" to "refresh_token", "refresh_token" to refresh)), type = "application/x-www-form-urlencoded")
        if (res.status != 200) { relogin(); return }
        val j = res.json(); idTok = j.getString("id_token"); refresh = j.getString("refresh_token"); exp = System.currentTimeMillis() + j.optLong("expires_in", 3600) * 1000 - 60_000
    }
    // طلب موقّع بجلسة الخادم؛ انتهاء الجلسة يُعاد بصمت مرة واحدة
    internal fun wk(path: String, body: JSONObject): JSONObject = try { W(path, body.put("session", wses)) } catch (e: CloudError) { if (e.status == 401 && e.code != "DELETED" && e.code != "SUSPENDED") { relogin(); W(path, body.put("session", wses)) } else throw e }
    // التحقق من كلمة المرور الحالية بمطابقة المحقِّق المحفوظ (دون طلب دخول جديد)
    internal fun checkPassword(pw: String): Boolean { val u = user.value ?: return false; val s = W("/v1/salt", JSONObject().put("username", u.username))
        return Crypto.passKeys(pw, Crypto.unb64u(s.getString("salt")), s.getInt("iter")).auth == auth }
    // تعيين كلمة مرور المستخدم لنفسه (ومنها التغيير الإلزامي الأول): جلسة جديدة ومحقِّق جديد
    internal fun selfCreds(c: JSONObject, newAuth: String) {
        val r = wk("/v1/creds/self", JSONObject().put("creds", c)); auth = newAuth; exchange(r)
        val u = r.getJSONObject("user"); user.value = userOf(u); mk?.let { persist(it, u) }; bump()
    }
    fun logout(wipe: Boolean) { sec.clear(); keys = null; mk = null; user.value = null; idTok = ""; refresh = ""; wses = ""; auth = ""; if (wipe) store.wipe(); bump() }
    val linked get() = user.value != null

    // ── Firestore REST ──
    private val root = "${ep.fsBase}/projects/${ep.project}/databases/(default)/documents"
    private fun dname(coll: String, id: String) = "projects/${ep.project}/databases/(default)/documents/orgs/${ep.org}/$coll/$id"
    private fun fs(path: String, body: JSONObject?, method: String = "POST"): JSONObject { ensure(); return try { Http.json("$root$path", body, idTok, method) } catch (e: CloudError) { if (e.status == 401) { idTok = ""; ensure(); Http.json("$root$path", body, idTok, method) } else throw e } }
    private fun getDoc(coll: String, id: String): JSONObject? = try { fs("/orgs/${ep.org}/$coll/${java.net.URLEncoder.encode(id, "UTF-8")}", null, "GET") } catch (e: CloudError) { if (e.status == 404) null else throw e }
    private fun query(coll: String, since: String?, eq: Pair<String, String>? = null): List<JSONObject> {
        val f = JSONArray()
        if (since != null) f.put(JSONObject().put("fieldFilter", JSONObject().put("field", JSONObject().put("fieldPath", "ts")).put("op", "GREATER_THAN_OR_EQUAL").put("value", JSONObject().put("timestampValue", since))))
        if (eq != null) f.put(JSONObject().put("fieldFilter", JSONObject().put("field", JSONObject().put("fieldPath", eq.first)).put("op", "EQUAL").put("value", JSONObject().put("stringValue", eq.second))))
        val sq = JSONObject().put("from", JSONArray().put(JSONObject().put("collectionId", coll))).put("limit", 300)
        if (f.length() == 1) sq.put("where", f.get(0)) else if (f.length() > 1) sq.put("where", JSONObject().put("compositeFilter", JSONObject().put("op", "AND").put("filters", f)))
        if (since != null) sq.put("orderBy", JSONArray().put(JSONObject().put("field", JSONObject().put("fieldPath", "ts")).put("direction", "ASCENDING")))
        ensure()
        val r = Http.call("$root/orgs/${ep.org}:runQuery", body = JSONObject().put("structuredQuery", sq).toString().toByteArray(), headers = mapOf("Authorization" to "Bearer $idTok"))
        if (r.status !in 200..299) throw CloudError("HTTP_${r.status}", r.status)
        val a = JSONArray(r.text); return (0 until a.length()).mapNotNull { a.getJSONObject(it).optJSONObject("document") }
    }
    private fun commit(writes: JSONArray) { if (writes.length() > 0) fs(":commit", JSONObject().put("writes", writes)) }
    private fun fv(d: JSONObject?, k: String): Any? { val x = d?.optJSONObject("fields")?.optJSONObject(k) ?: return null
        return when { x.has("stringValue") -> x.getString("stringValue"); x.has("integerValue") -> x.getString("integerValue").toLong(); x.has("booleanValue") -> x.getBoolean("booleanValue"); x.has("timestampValue") -> x.getString("timestampValue"); else -> null } }
    private fun sv(v: String) = JSONObject().put("stringValue", v)
    private val tsXform get() = JSONArray().put(JSONObject().put("fieldPath", "ts").put("setToServerValue", "REQUEST_TIME"))
    private fun pulse(cnt: Map<String, Int>) = JSONObject().put("update", JSONObject().put("name", dname("meta", "pulse")).put("fields", JSONObject())).put("updateMask", JSONObject().put("fieldPaths", JSONArray()))
        .put("updateTransforms", JSONArray().apply { cnt.filter { it.value > 0 }.forEach { (k, n) -> put(JSONObject().put("fieldPath", k).put("increment", JSONObject().put("integerValue", n.toString()))) } })
    private fun tsKey(t: String): String { val m = Regex("^(.*?)(?:\\.(\\d+))?Z$").find(t) ?: return ""; return m.groupValues[1] + "." + m.groupValues[2].padEnd(9, '0') }

    // ── السحب ──
    private fun cursor() = runCatching { JSONObject(store.kv("cursor") ?: "") }.getOrElse { JSONObject().put("p", JSONObject()).put("t", JSONObject()) }
    private var minV = ""
    private fun appGate(pd: JSONObject?) {
        val cur = cursor(); val a = fv(pd, "app")?.toString()
        if (a != null && a != cur.getJSONObject("p").optString("~app")) { cur.getJSONObject("p").put("~min", fv(getDoc("meta", "app"), "min")?.toString() ?: "").put("~app", a); store.kv("cursor", cur.toString()) }
        minV = cur.getJSONObject("p").optString("~min")
    }
    val outdated get() = minV.isNotEmpty() && Text.verCmp(BuildConfig.VERSION_NAME, minV) < 0
    // نفس CLOUD_PULL في الموقع؛ ما لا تسمح به قواعد الدور يُتجاوز دون إيقاف البقية
    private fun pullColls(u: User): List<String> = if (!u.staff) emptyList() else listOf("settings", "currencies", "fxRates", "aidTypes", "letterheads", "programs", "tags", "donors", "users", "orphans", "changeRequests", "regCodes", "regRequests", "selfSubs", "staff", "staffPay", "projects", "expenses", "audit", "mediaIdx")
    fun lastUsername() = store.kv("lastUser") ?: ""
    private fun pull(pd: JSONObject?): Int {
        val u = user.value ?: return 0; val cnt = pd?.optJSONObject("fields")?.keys()?.asSequence()?.associateWith { fv(pd, it)?.toString() } ?: emptyMap()
        val cur = cursor(); val p = cur.getJSONObject("p"); val t = cur.getJSONObject("t"); var n = 0
        if (!u.staff && u.orphanId.isNotEmpty()) {
            val sig = listOf(cnt["orphans"], cnt["changeRequests"], cnt["mediaIdx"]).joinToString("|")
            if (p.optString("~self") != sig) {
                getDoc("orphans", u.orphanId)?.let { n += apply("orphans", it) }
                for (d in query("changeRequests", null, "oid" to u.orphanId)) n += apply("changeRequests", d)
                for (d in runCatching { query("mediaIdx", null, "oid" to u.orphanId) }.getOrDefault(emptyList())) n += runCatching { apply("mediaIdx", d) }.getOrDefault(0)
                for (c in listOf("aidTypes", "currencies")) for (d in query(c, null)) n += apply(c, d)
                p.put("~self", sig)
            }
        }
        for (coll in pullColls(u)) {
            val c = cnt[coll] ?: continue; if (c == p.optString(coll)) continue
            var since = t.optString(coll, "1970-01-01T00:00:00Z"); val seen = HashSet<String>()
            if (runCatching { for (g in 0 until 60) {
                val docs = query(coll, since); var fresh = 0
                for (d in docs) { if (!seen.add(d.getString("name") + "@" + d.optString("updateTime"))) continue; fresh++; n += apply(coll, d); val ts = fv(d, "ts")?.toString(); if (ts != null && tsKey(ts) > tsKey(since)) since = ts }
                if (docs.size < 300 || fresh == 0) break
            } }.isFailure) continue
            t.put(coll, since); p.put(coll, c); store.kv("cursor", cur.toString())
        }
        store.kv("cursor", cur.toString()); return n
    }
    private fun idOf(name: String) = java.net.URLDecoder.decode(name.substringAfterLast('/'), "UTF-8")
    private fun apply(coll: String, d: JSONObject): Int {
        val id = idOf(d.getString("name"))
        if (fv(d, "del") == true) return if (store.delete(if (coll == "mediaIdx") "media" else coll, id, fv(d, "h")?.toString() ?: "")) { if (coll == "mediaIdx") mediaFile(id).delete(); 1 } else 0
        if (coll == "orphans") return applyBundle(id, d)
        if (coll == "mediaIdx") return applyMedia(d)
        if (coll == "selfSubs") return runCatching { JSONObject(fv(d, "d")?.toString() ?: "") }.getOrNull()?.let { portal.applySub(it, fv(d, "ts")?.toString()) } ?: 0
        val v = runCatching { JSONObject(fv(d, "d")?.toString() ?: "") }.getOrNull() ?: return 0
        clock.recv(v.optString("_hlc")); return if (store.put(coll, v)) 1 else 0
    }
    // ملف اليتيم: o للملف، g للوصي، r_<حرف>_<معرّف> لكل سجل فرعي ({_del} للحذف)؛ وd للصيغة القديمة
    private fun applyBundle(oid: String, d: JSONObject): Int {
        var n = 0; val f = d.optJSONObject("fields") ?: return 0
        fun js(k: String) = runCatching { JSONObject(f.optJSONObject(k)?.optString("stringValue") ?: "") }.getOrNull()
        js("d")?.let { b ->
            b.optJSONObject("o")?.let { if (store.put("orphans", it)) n++ }; b.optJSONObject("g")?.let { if (store.put("guardians", it)) n++ }
            for ((st, k) in listOf("wallets" to "w", "sponsorships" to "sp", "aid" to "aid", "followups" to "fu", "orphanDonor" to "ln")) b.optJSONArray(k)?.let { a -> for (i in 0 until a.length()) if (store.put(st, a.getJSONObject(i))) n++ }
        }
        js("o")?.let { clock.recv(it.optString("_hlc")); if (store.put("orphans", it)) n++ }
        js("g")?.let { if (store.put("guardians", it)) n++ }
        for (k in f.keys()) {
            val m = Regex("^r_([a-z])_").find(k) ?: continue; val st = Text.KID_OF[m.groupValues[1]] ?: continue
            val r = js(k) ?: continue; clock.recv(r.optString("_hlc"))
            if (r.optInt("_del") == 1) { if (store.delete(st, r.optString("id"), r.optString("_hlc"))) n++ } else if (store.put(st, r)) n++
        }
        return n
    }

    // ── الوسائط: مشفّرة على الجهاز (encRaw)، والملف في R2 عبر الـWorker أو أجزاء Firestore في النسخ الأقدم ──
    fun mediaFile(id: String) = java.io.File(java.io.File(ctx.filesDir, "media").apply { mkdirs() }, id.replace(Regex("[^\\w.-]"), "_") + ".bin")
    private fun applyMedia(d: JSONObject): Int {
        val v = runCatching { JSONObject(fv(d, "d")?.toString() ?: "") }.getOrNull() ?: return 0; val id = v.optString("id"); if (id.isEmpty()) return 0
        val cur = store.get("media", id); if (cur != null && cur.optString("_hlc") >= v.optString("_hlc") && mediaFile(id).exists()) return 0
        val bytes: ByteArray = if (v.optInt("r2") == 1) {
            val r = Http.call(ep.worker + "/v1/media/get", body = JSONObject().put("org", ep.org).put("session", wses).put("id", id).toString().toByteArray(), timeout = 90000)
            if (r.status == 404 || r.status == 403) return 0; if (r.status !in 200..299) throw CloudError("HTTP_${r.status}", r.status); r.body
        } else { val n = v.optInt("n"); if (n <= 0) return 0
            val parts = (0 until minOf(64, n)).map { i -> getDoc("mediaChunks", "${id}__$i")?.optJSONObject("fields")?.optJSONObject("b")?.optString("bytesValue") ?: return 0 }
            parts.map { java.util.Base64.getDecoder().decode(it) }.fold(ByteArray(0)) { a, b -> a + b } }
        mediaFile(id).writeBytes(bytes); v.remove("n"); v.remove("r2"); clock.recv(v.optString("_hlc")); store.put("media", v, force = true); return 1
    }
    private fun pushMedia(e: Store.Out, w: JSONArray, cnt: HashMap<String, Int>) {
        val m = if (e.op == "del") null else store.get("media", e.id)
        if (m == null) { runCatching { Http.call(ep.worker + "/v1/media/del", body = JSONObject().put("org", ep.org).put("session", wses).put("id", e.id).toString().toByteArray(), timeout = 20000) }
            w.put(JSONObject().put("update", JSONObject().put("name", dname("mediaIdx", e.id)).put("fields", JSONObject().put("del", JSONObject().put("booleanValue", true)).put("h", sv(e.hlc)).put("oid", sv("")))).put("updateTransforms", tsXform)); cnt["mediaIdx"] = (cnt["mediaIdx"] ?: 0) + 1; return }
        val f = mediaFile(e.id); if (!f.exists()) return; val oid = if (m.optString("kind") == "notice") "" else m.optString("orphanId")
        val r = Http.call(ep.worker + "/v1/media/put", body = f.readBytes(), type = "application/octet-stream", headers = mapOf("X-Org" to ep.org, "X-Session" to wses, "X-Media" to e.id, "X-Oid" to oid), timeout = 90000)
        if (r.status !in 200..299) throw CloudError(runCatching { r.json().optString("error") }.getOrNull()?.ifEmpty { null } ?: "HTTP_${r.status}", r.status)
        w.put(JSONObject().put("update", JSONObject().put("name", dname("mediaIdx", e.id)).put("fields", JSONObject().put("d", sv(JSONObject(m.toString()).put("n", -1).put("r2", 1).toString())).put("h", sv(m.optString("_hlc"))).put("oid", sv(oid)))).put("updateTransforms", tsXform))
        cnt["mediaIdx"] = (cnt["mediaIdx"] ?: 0) + 1
    }
    // صور طلبات التسجيل المشفّرة بمفتاح التسجيل (تُحذف بعد البتّ)
    internal fun regMedia(rid: String, kind: String): ByteArray? { val b = getDoc("regMedia", "${rid}__$kind")?.optJSONObject("fields")?.optJSONObject("b") ?: return null
        return b.optString("bytesValue").takeIf { it.isNotEmpty() }?.let { java.util.Base64.getMimeDecoder().decode(it) } ?: b.optString("stringValue").takeIf { it.isNotEmpty() }?.let { Crypto.unb64u(it) } }
    internal fun regMediaDrop(rid: String, kinds: List<String>) = runCatching { commit(JSONArray().apply { kinds.forEach { put(JSONObject().put("delete", dname("regMedia", "${rid}__$it"))) } }) }

    // ── الرفع ──
    // رفع الطابور وفق العقد: ملف اليتيم (o/g/r_*) أو مستند مسطّح (d/h/del)
    private fun push(): Int {
        val u = user.value ?: return 0; val q = store.outbox(); if (q.isEmpty()) return 0
        val events = JSONArray(); val w = JSONArray(); val cnt = HashMap<String, Int>()
        val byOid = LinkedHashMap<String, MutableList<Store.Out>>()
        for (e in q) {
            if (!Text.canPush(u.role, e.store, e.id)) continue
            if (e.store == "media") { pushMedia(e, w, cnt); continue }
            if (e.store == "selfSubs") { portal.sub(e.id)?.let { sb -> w.put(JSONObject().put("update", JSONObject().put("name", dname("selfSubs", e.id)).put("fields", JSONObject().put("d", sv(sb.toString())).put("h", sv(sb.optString("_hlc"))).put("oid", sv(e.id)))).put("updateTransforms", tsXform)); cnt["selfSubs"] = (cnt["selfSubs"] ?: 0) + 1 }; continue }
            if (e.store == "orphans" || e.store == "guardians" || e.store in Repo.KIDS) { if (e.oid.isNotEmpty()) byOid.getOrPut(e.oid) { mutableListOf() }.add(e); continue }
            if (e.store !in Repo.FLAT) continue
            val r = if (e.op == "del") null else store.get(e.store, e.id)
            val fields = JSONObject().put("h", sv(r?.optString("_hlc") ?: e.hlc))
            if (r == null) fields.put("del", JSONObject().put("booleanValue", true)) else { fields.put("d", sv(r.toString())); fields.put("del", JSONObject().put("booleanValue", false)) }
            if (e.store == "changeRequests" && r != null) { fields.put("oid", sv(r.optString("orphanId"))); fields.put("st", sv(r.optString("status", "pending"))) }
            w.put(JSONObject().put("update", JSONObject().put("name", dname(e.store, e.id)).put("fields", fields)).put("updateTransforms", tsXform))
            cnt[e.store] = (cnt[e.store] ?: 0) + 1
        }
        for ((oid, es) in byOid) {
            val fields = JSONObject(); val mask = JSONArray(); var head: JSONObject? = null; var gone = false
            for (e in es) {
                val r = if (e.op == "del") null else store.get(e.store, e.id)
                when (e.store) {
                    "orphans" -> if (r == null) gone = true else { head = r; fields.put("o", sv(r.toString())); mask.put("o") }
                    "guardians" -> if (r != null) { fields.put("g", sv(r.toString())); mask.put("g") }
                    else -> { val k = Text.kidField(e.store, e.id)
                        fields.put(k, sv((r ?: JSONObject().put("_del", 1).put("s", e.store).put("id", e.id).put("_hlc", e.hlc)).toString())); mask.put(k)
                        if (r != null && e.store == "aid" && r.optString("_created") == r.optString("_hlc")) events.put(JSONObject().put("t", "aid").put("oid", oid)) }
                }
            }
            if (gone) { fields.put("del", JSONObject().put("booleanValue", true)); mask.put("del") }
            else if (head != null) { fields.put("del", JSONObject().put("booleanValue", false)); mask.put("del") }
            if (mask.length() == 0) continue
            fields.put("h", sv(es.maxOf { it.hlc })).put("oid", sv(oid)).put("v", JSONObject().put("integerValue", "2")); mask.put("h"); mask.put("oid"); mask.put("v")
            w.put(JSONObject().put("update", JSONObject().put("name", dname("orphans", oid)).put("fields", fields)).put("updateMask", JSONObject().put("fieldPaths", mask)).put("updateTransforms", tsXform))
            cnt["orphans"] = (cnt["orphans"] ?: 0) + 1
        }
        if (w.length() > 0) { w.put(pulse(cnt)); commit(w) }
        store.ack(q.map { it.seq })
        if (events.length() > 0) runCatching { W("/v1/notify", JSONObject().put("session", wses).put("events", events)) }
        return q.size
    }
    private fun pushAudit() {
        val u = user.value ?: return; if (!Text.canPush(u.role, "audit")) return
        val rows = store.auditOut(); if (rows.isEmpty()) return
        val w = JSONArray(); for ((_, r) in rows) { val at = r.getString("at")
            w.put(JSONObject().put("update", JSONObject().put("name", dname("audit", at.replace(Regex("[^\\w.-]"), "_"))).put("fields", JSONObject().put("d", sv(r.toString())).put("h", sv(at)).put("u", sv(u.id)))).put("updateTransforms", tsXform)) }
        w.put(pulse(mapOf("audit" to rows.size)))
        runCatching { commit(w); store.auditAck(rows.map { it.first }) }
    }

    suspend fun sync(): Int = mutex.withLock {
        if (!linked) return 0
        state.value = state.value.copy(status = "syncing", msg = "")
        try {
            val pd = getDoc("meta", "pulse"); appGate(pd)
            if (outdated) { val n = pull(pd); state.value = state.value.copy(status = "outdated", msg = "الحد الأدنى $minV", pending = store.pending()); bump(); return n }
            val p = push(); pushAudit(); val n = pull(pd)
            store.kv("hlc", clock.last)
            state.value = state.value.copy(status = "ok", last = System.currentTimeMillis(), pending = store.pending()); if (p + n > 0) bump(); n + p
        } catch (e: CloudError) {
            if (e.code == "ENDED" || e.code == "DELETED" || e.code == "SUSPENDED") logout(false)
            state.value = state.value.copy(status = if (e.status == 0) "offline" else "error", msg = e.message ?: "", pending = store.pending()); 0
        } catch (e: Exception) { state.value = state.value.copy(status = "error", msg = e.message ?: "", pending = store.pending()); 0 }
    }
    private fun bump() { state.value = state.value.copy(rev = state.value.rev + 1, pending = store.pending()) }
    // جلسة محلية بلا شبكة (اختبارات الوحدة)
    internal fun offlineSession(u: User, mk: ByteArray) { keys = Crypto.derive(mk); this.mk = mk; user.value = u }
    fun touch(hlc: String) { store.kv("hlc", hlc); bump() }
    val repo by lazy { Repo(this) }
    val finance by lazy { Finance(this) }
    val ledger by lazy { Ledger(this) }
    val team by lazy { Team(this) }
    val analytics by lazy { Analytics(this) }
    val accounts by lazy { Accounts(this) }
    val media by lazy { Media(this) }
    val admin by lazy { Admin(this) }
    val portal by lazy { Portal(this) }
    internal val endpoint get() = ep

    // ── الكتابة المحلية (مثل Finance.addAid في الويب) ──
    fun addAid(orphanId: String, typeId: String, date: String, qty: Double?, note: String): JSONObject {
        val u = user.value ?: throw IllegalStateException(); require(u.writer) { "لا تملك صلاحية تسجيل المساعدات" }
        val t = store.get("aidTypes", typeId) ?: throw IllegalArgumentException("نوع المساعدة غير موجود")
        require(date <= LocalDate.now().toString()) { "التاريخ في المستقبل" }
        if (qty != null) require(qty > 0 && qty <= 1e5) { "الكمية غير منطقية" }
        val hlc = clock.now(); val id = Crypto.uuid(); val now = System.currentTimeMillis()
        val rec = JSONObject().put("orphanId", orphanId).put("typeId", typeId).put("typeKey", t.optString("key")).put("typeName", t.optString("name")).put("date", date)
            .put("qty", qty ?: if (t.optBoolean("cash")) JSONObject.NULL else 1).put("unit", t.optString("unit")).put("value", JSONObject.NULL).put("currency", "").put("source", "").put("donorId", "").put("note", note.take(300)).put("batchId", "")
            .put("id", id).put("_hlc", hlc).put("_at", now).put("_by", u.id).put("_v", 1).put("_created", hlc).put("_createdBy", u.id)
        store.put("aid", rec, force = true); store.enqueue("aid", id, orphanId, hlc)
        store.audit(hlc, JSONObject().put("at", hlc).put("ts", now).put("userId", u.id).put("userName", u.name).put("action", "create").put("entity", "aid").put("entityId", id).put("title", t.optString("name"))
            .put("changes", JSONArray().put(JSONObject().put("f", "typeName").put("o", JSONObject.NULL).put("n", t.optString("name"))).put(JSONObject().put("f", "date").put("o", JSONObject.NULL).put("n", date))).put("reason", "").put("dev", "android"))
        store.kv("hlc", hlc); bump(); return rec
    }

    // ── الإشعارات ──
    fun registerPush(token: String) {
        val u = user.value ?: return
        val types = JSONArray().apply { (if (u.role == "orphan") listOf("aid", "sp") else if (u.role in setOf("admin", "officer")) listOf("cr", "reg") else emptyList()).forEach { put(it) } }
        if (types.length() == 0) return
        runCatching { W("/v1/push/sub", JSONObject().put("session", wses).put("kind", "fcm").put("sub", JSONObject().put("token", token)).put("types", types)) }
    }
}
