package org.ghiras.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.ghiras.app.BuildConfig
import org.ghiras.app.Config
import org.ghiras.app.core.Crypto
import org.ghiras.app.core.Hlc
import org.ghiras.app.core.Text
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

data class User(val id: String, val username: String, val name: String, val role: String, val orphanId: String, val must: Boolean = false) {
    val staff get() = role in setOf("admin", "officer", "accountant", "viewer")
    val writer get() = role in setOf("admin", "officer", "accountant")
    val roleTitle get() = when (role) { "admin" -> "مدير النظام"; "officer" -> "مسؤول حالات"; "accountant" -> "محاسب"; "viewer" -> "مطّلع"; else -> "يتيم / وصي" }
}
// عناوين السحابة قابلة للحقن (اختبار التوافق مع المحاكيات، أو جمعية أخرى)
data class Endpoints(val worker: String = Config.WORKER, val fsBase: String = Config.FS_BASE, val idBase: String = Config.ID_BASE, val stBase: String = Config.ST_BASE, val project: String = Config.PROJECT, val apiKey: String = Config.API_KEY, val org: String = Config.ORG)
// status: idle · syncing · ok · partial · offline · error · outdated · ended؛ step وصف ما يجري الآن
data class SyncState(val status: String = "idle", val pending: Int = 0, val last: Long = 0, val msg: String = "", val rev: Long = 0, val step: String = "", val photosLeft: Int = 0, val blocked: Int = 0) {
    val unfinished get() = status in setOf("offline", "error", "partial") || photosLeft > 0 || (status == "ok" && pending > blocked)
}

// نسخة أصلية من محرك المزامنة في الويب وفق contract/schema.json: pulse ← الحد الأدنى ← رفع ← سحب بالدلتا
private const val PAGE = 300
class Cloud(private val ctx: Context, private val ep: Endpoints = Endpoints(), private val sec: Secrets = SecureStore(ctx)) {
    val store = Store(ctx)
    val state = MutableStateFlow(SyncState())
    val user = MutableStateFlow<User?>(null)
    var keys: Crypto.Keys? = null; private set
    internal var mk: ByteArray? = null; private set
    private var idTok = ""; private var refresh = ""; private var exp = 0L; private var wses = ""; private var auth = ""
    private val mutex = Mutex()
    private val waiting = AtomicInteger(0); @Volatile private var wantManual = false
    // كل كتابة محلية تُعلن هنا فتلتقطها المزامنة التلقائية (AutoSync)
    val dirty = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val clock: Hlc by lazy {
        val node = store.kv("node") ?: Crypto.hex(Crypto.rand(4)).also { store.kv("node", it) }
        Hlc(node, store.kv("hlc") ?: "")
    }

    // ── الجلسة ──
    fun restore(): Boolean {
        val j = sec.get("session")?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return false
        mk = Crypto.unb64u(j.getString("mk")); keys = Crypto.derive(mk!!); auth = j.optString("auth"); refresh = j.optString("refresh"); wses = j.optString("wses")
        user.value = userOf(j.getJSONObject("user")); state.value = state.value.copy(last = store.kv("lastSync")?.toLongOrNull() ?: 0, blocked = blocked().length()); bump(); return true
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
        if (store.kv("uid")?.let { it != usr.getString("id") } == true) { store.wipe(); java.io.File(ctx.filesDir, "media").deleteRecursively() }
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
    @Synchronized private fun ensure() {
        if (idTok.isNotEmpty() && System.currentTimeMillis() < exp) return
        if (refresh.isEmpty()) { relogin(); return }
        val res = Http.call("${ep.stBase}/v1/token?key=${ep.apiKey}", body = Http.form(mapOf("grant_type" to "refresh_token", "refresh_token" to refresh)), type = "application/x-www-form-urlencoded")
        if (res.status >= 500 || res.status == 429) throw CloudError("UNAVAILABLE", res.status)
        if (res.status != 200) { relogin(); return }
        val j = res.json(); val nr = j.getString("refresh_token"); idTok = j.getString("id_token"); exp = System.currentTimeMillis() + j.optLong("expires_in", 3600) * 1000 - 60_000
        if (nr != refresh) { refresh = nr; sec.get("session")?.let { x -> sec.put("session", JSONObject(x).put("refresh", refresh).toString()) } }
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
    fun logout(wipe: Boolean) { sec.clear(); keys = null; mk = null; user.value = null; idTok = ""; refresh = ""; wses = ""; auth = ""; if (wipe) { store.wipe(); java.io.File(ctx.filesDir, "media").deleteRecursively() }; bump() }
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
        val sq = JSONObject().put("from", JSONArray().put(JSONObject().put("collectionId", coll))).put("limit", PAGE)
        if (f.length() == 1) sq.put("where", f.get(0)) else if (f.length() > 1) sq.put("where", JSONObject().put("compositeFilter", JSONObject().put("op", "AND").put("filters", f)))
        if (since != null) sq.put("orderBy", JSONArray().put(JSONObject().put("field", JSONObject().put("fieldPath", "ts")).put("direction", "ASCENDING")))
        ensure()
        val body = JSONObject().put("structuredQuery", sq).toString().toByteArray()
        fun go() = Http.call("$root/orgs/${ep.org}:runQuery", body = body, headers = mapOf("Authorization" to "Bearer $idTok"))
        var r = go(); if (r.status == 401) { idTok = ""; ensure(); r = go() }
        if (r.status !in 200..299) throw CloudError(if (r.status == 429) "RESOURCE_EXHAUSTED" else if (r.status >= 500) "UNAVAILABLE" else "HTTP_${r.status}", r.status)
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
        val due = pullColls(u).filter { val c = cnt[it]; c != null && c != p.optString(it) }
        if (due.isEmpty()) { store.kv("cursor", cur.toString()); return n }
        // تداخل دقيقة عند كل سحب: كتابتان متزامنتان قد تظهر الأقدم منهما متأخرة، فلا تفوتنا
        fun start(coll: String): String { val x = t.optString(coll); return if (x.isEmpty()) "1970-01-01T00:00:00Z" else runCatching { Instant.parse(x).minusSeconds(60).toString() }.getOrDefault(x) }
        // الصفحة الأولى من كل قسم تُجلب بالتوازي (المزامنة الأولى أسرع بأضعاف)، والتطبيق بالترتيب
        val pool = Executors.newFixedThreadPool(5)
        try {
            val first = due.associateWith { coll -> pool.submit(Callable { query(coll, start(coll)) }) }
            for ((i, coll) in due.withIndex()) {
                if (due.size > 4) step("تنزيل البيانات ${i + 1} من ${due.size}")
                try {
                    var docs = try { first.getValue(coll).get() } catch (e: ExecutionException) { throw e.cause ?: e }
                    var since = start(coll); val seen = HashSet<String>()
                    for (g in 0 until 200) {
                        var fresh = 0
                        store.batch { for (d in docs) { if (!seen.add(d.getString("name") + "@" + d.optString("updateTime"))) continue; fresh++; n += apply(coll, d); val ts = fv(d, "ts")?.toString(); if (ts != null && tsKey(ts) > tsKey(since)) since = ts } }
                        if (docs.size < PAGE || fresh == 0) break
                        docs = query(coll, since)
                    }
                    if (tsKey(since) > tsKey(t.optString(coll, "1970-01-01T00:00:00Z"))) t.put(coll, since)
                    p.put(coll, cnt[coll]); store.kv("cursor", cur.toString())
                } catch (e: CloudError) {
                    // 403: دور المستخدم لا يقرأ هذا القسم؛ غيرها فشل حقيقي يُعلن ويُعاد
                    if (e.status == 403) { p.put(coll, cnt[coll]); continue }
                    if (e.status == 0 || e.status == 401) throw e
                    failed += coll
                }
            }
        } finally { pool.shutdownNow() }
        store.kv("cursor", cur.toString()); return n
    }
    private val failed = ArrayList<String>()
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
    // السجل يُحفظ فوراً بعلامة _dl، والملف يُنزَّل بعد البيانات؛ فلا توقف صورة بطيئة وصول بقية الأقسام
    private fun applyMedia(d: JSONObject): Int {
        val v = runCatching { JSONObject(fv(d, "d")?.toString() ?: "") }.getOrNull() ?: return 0; val id = v.optString("id"); if (id.isEmpty()) return 0
        val cur = store.get("media", id); if (cur != null && cur.optString("_hlc") >= v.optString("_hlc") && (mediaFile(id).exists() || cur.optInt("_dl") == 1)) return 0
        clock.recv(v.optString("_hlc")); store.put("media", v.put("_dl", 1), force = true); return 1
    }
    fun photosWaiting(): List<JSONObject> { val now = System.currentTimeMillis(); return store.list("media").filter { it.optInt("_dl") == 1 && now - it.optLong("_gone") > 86_400_000L } }
    // نداء وسائط بجلسة الخادم، وتجديدها إن انتهت (12 ساعة)
    private fun mediaCall(path: String, body: () -> ByteArray, type: String = "application/json", headers: () -> Map<String, String> = { emptyMap() }): Http.Res {
        var r = Http.call(ep.worker + path, body = body(), type = type, headers = headers(), timeout = 90000)
        if (r.status == 401) { relogin(); r = Http.call(ep.worker + path, body = body(), type = type, headers = headers(), timeout = 90000) }
        return r
    }
    private fun idBody(id: String) = { JSONObject().put("org", ep.org).put("session", wses).put("id", id).toString().toByteArray() }
    private fun fail(r: Http.Res): CloudError = CloudError(runCatching { r.json().optString("error") }.getOrNull()?.ifEmpty { null } ?: "HTTP_${r.status}", r.status)
    private fun writeMedia(id: String, b: ByteArray) { val f = mediaFile(id); val tmp = java.io.File(f.path + ".tmp"); tmp.writeBytes(b); if (!tmp.renameTo(f)) { f.delete(); check(tmp.renameTo(f)) { "لا مساحة كافية على الجهاز" } } }
    // تنزيل ملف واحد؛ يُستدعى أيضاً حين يفتح المستخدم صورة لم تصل بعد
    fun fetchMedia(id: String): Boolean {
        val v = store.get("media", id) ?: return false; if (v.optInt("_dl") != 1) return mediaFile(id).exists()
        val bytes: ByteArray? = if (v.optInt("r2") == 1) { val r = mediaCall("/v1/media/get", idBody(id)); when { r.status in 200..299 -> r.body; r.status == 404 || r.status == 403 -> null; else -> throw fail(r) } }
        else { val n = v.optInt("n"); val parts = (0 until minOf(64, n)).map { i -> getDoc("mediaChunks", "${id}__$i")?.optJSONObject("fields")?.optJSONObject("b")?.optString("bytesValue")?.ifEmpty { null } }
            if (n <= 0 || parts.any { it == null }) null else java.io.ByteArrayOutputStream().also { o -> parts.forEach { x -> o.write(java.util.Base64.getDecoder().decode(x)) } }.toByteArray() }
        val now = store.get("media", id); if (now == null || now.optString("_hlc") != v.optString("_hlc")) return false
        if (bytes == null) { store.put("media", v.put("_gone", System.currentTimeMillis()), force = true); return false }
        writeMedia(id, bytes); v.remove("n"); v.remove("r2"); v.remove("_dl"); v.remove("_gone"); store.put("media", v, force = true); return true
    }
    private fun pullPhotos() {
        val q = photosWaiting(); if (q.isEmpty()) { state.value = state.value.copy(photosLeft = 0); return }
        val left = AtomicInteger(q.size); val pool = Executors.newFixedThreadPool(3); var err: CloudError? = null
        try {
            q.map { m -> pool.submit { if (err == null) try { fetchMedia(m.optString("id")); val l = left.decrementAndGet(); state.value = state.value.copy(photosLeft = l, step = "تنزيل الصور ${q.size - l} من ${q.size}"); if (l % 6 == 0) bump() } catch (e: CloudError) { if (e.status == 0 || e.status == 401 || e.status == 429) err = e } } }
                .forEach { runCatching { it.get() } }
        } finally { pool.shutdownNow() }
        state.value = state.value.copy(photosLeft = left.get()); bump(); err?.let { throw it }
    }
    // كل صورة تُرفع وتُؤكَّد وحدها: فشل واحدة لا يعيد غيرها ولا يوقف البيانات
    private fun pushPhotos(): Int {
        val u = user.value ?: return 0; val skip = blocked().keys().asSequence().toSet()
        val q = store.outbox(100_000).filter { it.store == "media" && it.seq.toString() !in skip }.groupBy { it.id }.values.toList(); var done = 0
        for ((i, es) in q.withIndex()) {
            val e = es.last(); val seqs = es.map { it.seq }
            if (!Text.canPush(u.role, "media", e.id)) { store.ack(seqs); continue }
            step("رفع الصور ${i + 1} من ${q.size}")
            try {
                val m = if (e.op == "del") null else store.get("media", e.id); val f = mediaFile(e.id); val fields: JSONObject
                if (m == null) {
                    val r = mediaCall("/v1/media/del", idBody(e.id)); if (r.status >= 500 || r.status == 429) throw fail(r)
                    fields = JSONObject().put("del", JSONObject().put("booleanValue", true)).put("h", sv(e.hlc)).put("oid", sv(""))
                } else {
                    if (!f.exists()) { store.ack(seqs); continue }
                    val oid = if (m.optString("kind") == "notice") "" else m.optString("orphanId")
                    val r = mediaCall("/v1/media/put", { f.readBytes() }, "application/octet-stream") { mapOf("X-Org" to ep.org, "X-Session" to wses, "X-Media" to e.id, "X-Oid" to oid) }
                    if (r.status !in 200..299) throw fail(r)
                    val clean = JSONObject(m.toString()).put("n", -1).put("r2", 1).apply { remove("_dl"); remove("_gone") }
                    fields = JSONObject().put("d", sv(clean.toString())).put("h", sv(m.optString("_hlc"))).put("oid", sv(oid))
                }
                commit(JSONArray().put(JSONObject().put("update", JSONObject().put("name", dname("mediaIdx", e.id)).put("fields", fields)).put("updateTransforms", tsXform)).put(pulse(mapOf("mediaIdx" to 1))))
                store.ack(seqs); done++; state.value = state.value.copy(pending = store.pending())
            } catch (x: CloudError) { if (temporary(x)) throw x; block(seqs, x) }
        }
        return done
    }

    // ── السجلات المرفوضة: تُعزل بسببها وتبقى محفوظة، وتُعاد يدوياً أو بعد 6 ساعات ──
    private fun temporary(e: CloudError) = e.status == 0 || e.status == 401 || e.status == 429 || e.status >= 500
    private fun blocked(): JSONObject = runCatching { JSONObject(store.kv("blocked") ?: "{}") }.getOrDefault(JSONObject())
    private fun block(seqs: List<Long>, e: CloudError) { val b = blocked(); seqs.forEach { b.put(it.toString(), JSONObject().put("m", e.message).put("at", System.currentTimeMillis())) }; store.kv("blocked", b.toString()) }
    private fun freeBlocked(all: Boolean) { val b = blocked(); if (b.length() == 0) return; val live = store.outbox(100_000).map { it.seq.toString() }.toSet(); val now = System.currentTimeMillis()
        b.keys().asSequence().toList().forEach { k -> if (all || k !in live || now - (b.optJSONObject(k)?.optLong("at") ?: 0) > 6 * 3600_000L) b.remove(k) }; store.kv("blocked", b.toString()) }
    fun blockedItems(): List<Pair<Store.Out, String>> { val b = blocked(); return if (b.length() == 0) emptyList() else store.outbox(100_000).mapNotNull { e -> b.optJSONObject(e.seq.toString())?.let { e to it.optString("m") } } }

    // صور طلبات التسجيل المشفّرة بمفتاح التسجيل (تُحذف بعد البتّ)
    internal fun regMedia(rid: String, kind: String): ByteArray? { val b = getDoc("regMedia", "${rid}__$kind")?.optJSONObject("fields")?.optJSONObject("b") ?: return null
        return b.optString("bytesValue").takeIf { it.isNotEmpty() }?.let { java.util.Base64.getMimeDecoder().decode(it) } ?: b.optString("stringValue").takeIf { it.isNotEmpty() }?.let { Crypto.unb64u(it) } }
    internal fun regMediaDrop(rid: String, kinds: List<String>) = runCatching { commit(JSONArray().apply { kinds.forEach { put(JSONObject().put("delete", dname("regMedia", "${rid}__$it"))) } }) }

    // ── الرفع ──
    // وحدة رفع = مستند واحد في السحابة وفق العقد: ملف اليتيم (o/g/r_*) أو مستند مسطّح (d/h/del)
    private class Unit1(val write: JSONObject, val coll: String, val seqs: List<Long>, val events: List<JSONObject> = emptyList()) { val size = write.toString().length }
    private fun push(): Int {
        val u = user.value ?: return 0; freeBlocked(false); val skip = blocked().keys().asSequence().toSet(); var done = 0
        val q = store.outbox(100_000).filter { it.store != "media" && it.seq.toString() !in skip }; if (q.isEmpty()) return 0
        val drop = q.filter { !Text.canPush(u.role, it.store, it.id) }; store.ack(drop.map { it.seq })
        var units = units(q - drop.toSet())
        val total = units.size
        while (units.isNotEmpty()) {
            var bytes = 0; val chunk = units.takeWhile { bytes += it.size; it === units[0] || bytes < 3_000_000 }.take(80); units = units.drop(chunk.size)
            if (total > 20) step("رفع البيانات ${total - units.size} من $total")
            done += send(chunk); state.value = state.value.copy(pending = store.pending())
        }
        return done
    }
    // عند رفض الخادم للدفعة تُقسم نصفين حتى يُعزل السجل المرفوض وحده ويمر الباقي
    private fun send(chunk: List<Unit1>): Int {
        try {
            val w = JSONArray(); chunk.forEach { w.put(it.write) }; w.put(pulse(chunk.groupingBy { it.coll }.eachCount())); commit(w)
        } catch (e: CloudError) {
            if (temporary(e)) throw e
            if (chunk.size == 1) { block(chunk[0].seqs, e); return 0 }
            return send(chunk.take(chunk.size / 2)) + send(chunk.drop(chunk.size / 2))
        }
        store.ack(chunk.flatMap { it.seqs })
        val ev = chunk.flatMap { it.events }; if (ev.isNotEmpty()) runCatching { wk("/v1/notify", JSONObject().put("events", JSONArray(ev))) }
        return chunk.size
    }
    private fun units(q: List<Store.Out>): List<Unit1> {
        val out = ArrayList<Unit1>(); val byOid = LinkedHashMap<String, MutableList<Store.Out>>(); val flat = LinkedHashMap<String, MutableList<Store.Out>>(); val dead = ArrayList<Long>()
        for (e in q) when {
            e.store == "orphans" || e.store == "guardians" || e.store in Repo.KIDS -> if (e.oid.isNotEmpty()) byOid.getOrPut(e.oid) { mutableListOf() }.add(e) else dead += e.seq
            e.store == "selfSubs" || e.store in Repo.FLAT -> flat.getOrPut(e.store + "|" + e.id) { mutableListOf() }.add(e)
            else -> dead += e.seq
        }
        store.ack(dead)
        for (es in flat.values) {
            val e = es.last(); val seqs = es.map { it.seq }; val fields: JSONObject
            if (e.store == "selfSubs") { val sb = portal.sub(e.id); if (sb == null) { store.ack(seqs); continue }
                fields = JSONObject().put("d", sv(sb.toString())).put("h", sv(sb.optString("_hlc"))).put("oid", sv(e.id)) }
            else {
                val r = if (e.op == "del") null else store.get(e.store, e.id)
                fields = JSONObject().put("h", sv(r?.optString("_hlc") ?: e.hlc))
                if (r == null) fields.put("del", JSONObject().put("booleanValue", true)) else { fields.put("d", sv(r.toString())); fields.put("del", JSONObject().put("booleanValue", false)) }
                if (e.store == "changeRequests" && r != null) { fields.put("oid", sv(r.optString("orphanId"))); fields.put("st", sv(r.optString("status", "pending"))) }
            }
            out += Unit1(JSONObject().put("update", JSONObject().put("name", dname(e.store, e.id)).put("fields", fields)).put("updateTransforms", tsXform), e.store, seqs)
        }
        for ((oid, es) in byOid) {
            val fields = JSONObject(); val mask = LinkedHashSet<String>(); var head: JSONObject? = null; var gone = false; val events = ArrayList<JSONObject>()
            for (e in es.associateBy { it.store + "|" + it.id }.values) {
                val r = if (e.op == "del") null else store.get(e.store, e.id)
                when (e.store) {
                    "orphans" -> if (r == null) gone = true else { head = r; fields.put("o", sv(r.toString())); mask += "o" }
                    "guardians" -> if (r != null) { fields.put("g", sv(r.toString())); mask += "g" }
                    else -> { val k = Text.kidField(e.store, e.id)
                        fields.put(k, sv((r ?: JSONObject().put("_del", 1).put("s", e.store).put("id", e.id).put("_hlc", e.hlc)).toString())); mask += k
                        if (r != null && e.store == "aid" && r.optString("_created") == r.optString("_hlc")) events += JSONObject().put("t", "aid").put("oid", oid) }
                }
            }
            if (gone) { fields.put("del", JSONObject().put("booleanValue", true)); mask += "del" }
            else if (head != null) { fields.put("del", JSONObject().put("booleanValue", false)); mask += "del" }
            if (mask.isEmpty()) { store.ack(es.map { it.seq }); continue }
            fields.put("h", sv(es.maxOf { it.hlc })).put("oid", sv(oid)).put("v", JSONObject().put("integerValue", "2")); mask += listOf("h", "oid", "v")
            out += Unit1(JSONObject().put("update", JSONObject().put("name", dname("orphans", oid)).put("fields", fields)).put("updateMask", JSONObject().put("fieldPaths", JSONArray(mask.toList()))).put("updateTransforms", tsXform), "orphans", es.map { it.seq }, events)
        }
        return out
    }
    private fun pushAudit() {
        val u = user.value ?: return; if (!Text.canPush(u.role, "audit")) return
        while (true) { val rows = store.auditOut(); if (rows.isEmpty()) return
        val w = JSONArray(); for ((_, r) in rows) { val at = r.getString("at")
            w.put(JSONObject().put("update", JSONObject().put("name", dname("audit", at.replace(Regex("[^\\w.-]"), "_"))).put("fields", JSONObject().put("d", sv(r.toString())).put("h", sv(at)).put("u", sv(u.id)))).put("updateTransforms", tsXform)) }
        w.put(pulse(mapOf("audit" to rows.size)))
        try { commit(w) } catch (e: CloudError) { if (temporary(e)) throw e; if (e.status == 403) return }
        store.auditAck(rows.map { it.first }) }
    }

    private fun step(t: String) { state.value = state.value.copy(status = "syncing", step = t) }
    // آمنة من أي خيط. الطلبات المتزامنة تندمج: ينتظر واحد فقط خلف الجارية، ومن بعده يكتفي بنتيجته
    suspend fun sync(manual: Boolean = false): Int = withContext(Dispatchers.IO) {
        if (manual) wantManual = true; val lead = waiting.incrementAndGet() <= 1
        try { mutex.withLock { if (lead) { waiting.set(0); val m = wantManual; wantManual = false; round(m) } else 0 } } catch (e: Throwable) { waiting.set(0); throw e }
    }
    private fun round(manual: Boolean): Int {
        if (!linked) return 0
        if (manual) { freeBlocked(true); step("جارٍ الاتصال") } else if (store.pending() > blocked().length()) step("رفع التعديلات")
        failed.clear()
        try {
            if (store.kv("mediaV2") == null) { store.kv("cursor", cursor().apply { getJSONObject("p").remove("mediaIdx"); getJSONObject("t").remove("mediaIdx") }.toString()); store.kv("mediaV2", "1") }
            val pd = getDoc("meta", "pulse"); appGate(pd); var p = 0
            if (!outdated) { p = push(); pushAudit() }
            val n = pull(pd)
            if (!outdated && store.outbox(1).isNotEmpty()) p += push()
            store.kv("hlc", clock.last); if (p + n > 0) bump()
            if (!outdated) p += pushPhotos(); pullPhotos()
            val b = blocked().length()
            val st = when { outdated -> "outdated"; failed.isNotEmpty() -> "partial"; else -> "ok" }
            state.value = state.value.copy(status = st, step = "", blocked = b, pending = store.pending(), last = if (st == "ok") System.currentTimeMillis() else state.value.last,
                msg = when { st == "outdated" -> "هذا الإصدار قديم؛ حدّث التطبيق إلى $minV أو أحدث"; st == "partial" -> "لم تصل بعض الأقسام؛ نعيد المحاولة"; b > 0 -> "رفض الخادم ${if (b == 1) "سجلاً واحداً" else "$b سجلات"}"; else -> "" })
            if (st == "ok") store.kv("lastSync", System.currentTimeMillis().toString()); return n + p
        } catch (e: CloudError) {
            if (e.code == "ENDED" || e.code == "DELETED" || e.code == "SUSPENDED") { logout(e.code != "ENDED"); state.value = state.value.copy(status = "ended", step = "", msg = e.message ?: ""); return 0 }
            state.value = state.value.copy(status = if (e.status == 0) "offline" else "error", step = "", msg = e.message ?: "", pending = store.pending(), blocked = blocked().length())
        } catch (e: Exception) {
            state.value = state.value.copy(status = "error", step = "", msg = e.message ?: "خطأ غير متوقع (${e.javaClass.simpleName})", pending = store.pending())
        }
        return 0
    }
    private fun bump() { state.value = state.value.copy(rev = state.value.rev + 1, pending = store.pending()) }
    // جلسة محلية بلا شبكة (اختبارات الوحدة)
    internal fun offlineSession(u: User, mk: ByteArray) { keys = Crypto.derive(mk); this.mk = mk; user.value = u }
    fun touch(hlc: String) { store.kv("hlc", hlc); bump(); dirty.tryEmit(Unit) }
    val repo by lazy { Repo(this) }
    val finance by lazy { Finance(this) }
    val ledger by lazy { Ledger(this) }
    val team by lazy { Team(this) }
    val analytics by lazy { Analytics(this) }
    val accounts by lazy { Accounts(this) }
    val media by lazy { Media(this) }
    val importer by lazy { Importer(this) }
    val letterheads by lazy { Letterheads(this) }
    val admin by lazy { Admin(this) }
    val portal by lazy { Portal(this) }
    internal val endpoint get() = ep

    // ── الكتابة المحلية (مثل Finance.addAid في الويب) ──
    companion object { fun isCash(t: JSONObject) = t.optInt("cash") == 1 || t.optBoolean("cash") }
    fun addAid(orphanId: String, typeId: String, date: String, qty: Double?, note: String, value: Double? = null, currency: String = "", donorId: String = "", source: String = ""): JSONObject {
        val u = user.value ?: throw IllegalStateException(); require(u.writer) { "لا تملك صلاحية تسجيل المساعدات" }
        val t = store.get("aidTypes", typeId) ?: throw IllegalArgumentException("نوع المساعدة غير موجود")
        require(date <= LocalDate.now().toString()) { "التاريخ في المستقبل" }
        if (qty != null) require(qty > 0 && qty <= 1e5) { "الكمية غير منطقية" }
        val cash = isCash(t); require(!cash || value != null) { "المساعدة النقدية تتطلب قيمة" }; if (value != null) require(value in 0.0..1e7) { "القيمة غير منطقية" }
        val cur = if (value == null) "" else currency.ifEmpty { finance.base }; require(cur.isEmpty() || finance.currencies().any { it.first == cur }) { "عملة غير معروفة" }
        val hlc = clock.now(); val id = Crypto.uuid(); val now = System.currentTimeMillis()
        val rec = JSONObject().put("orphanId", orphanId).put("typeId", typeId).put("typeKey", t.optString("key")).put("typeName", t.optString("name")).put("date", date)
            .put("qty", qty ?: if (cash) JSONObject.NULL else 1).put("unit", t.optString("unit")).put("value", value ?: JSONObject.NULL).put("currency", cur).put("source", source.trim().take(80)).put("donorId", donorId.take(80)).put("note", note.take(300)).put("batchId", "")
            .put("id", id).put("_hlc", hlc).put("_at", now).put("_by", u.id).put("_v", 1).put("_created", hlc).put("_createdBy", u.id)
        if (value != null) finance.convert(JSONObject().put("amount", value).put("currency", cur).put("date", date))?.takeIf { it.rated }?.let { rec.put("rate", it.rate).put("rateDate", it.rateDate).put("valueBase", it.value).put("base", finance.base) }
        store.put("aid", rec, force = true); store.enqueue("aid", id, orphanId, hlc)
        store.audit(hlc, JSONObject().put("at", hlc).put("ts", now).put("userId", u.id).put("userName", u.name).put("action", "create").put("entity", "aid").put("entityId", id).put("title", t.optString("name"))
            .put("changes", JSONArray().put(JSONObject().put("f", "typeName").put("o", JSONObject.NULL).put("n", t.optString("name"))).put(JSONObject().put("f", "date").put("o", JSONObject.NULL).put("n", date))).put("reason", "").put("dev", "android"))
        touch(hlc); return rec
    }

    // ── الإشعارات ──
    fun registerPush(token: String) {
        val u = user.value ?: return
        val types = JSONArray().apply { (if (u.role == "orphan") listOf("aid", "sp") else if (u.role in setOf("admin", "officer")) listOf("cr", "reg") else emptyList()).forEach { put(it) } }
        if (types.length() == 0) return
        runCatching { wk("/v1/push/sub", JSONObject().put("kind", "fcm").put("sub", JSONObject().put("token", token)).put("types", types)) }
    }
}
