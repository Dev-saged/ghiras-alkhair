package org.ghiras.app.data

import org.ghiras.app.core.Crypto
import org.json.JSONArray
import org.json.JSONObject

// الحسابات بنفس صيغة الموقع (createUser/updateUser/setPassword) ونقاط الـWorker: creds/put · creds/get · creds/delete · creds/self
class Accounts(private val cloud: Cloud) {
    companion object {
        const val TEMP_ITER = 100_000; const val ITER = 600_000; const val ORPHAN_PW = "Ghiras@2026"
        val ROLES = listOf("admin" to "مدير النظام", "officer" to "مسؤول حالات", "accountant" to "محاسب", "viewer" to "مطّلع", "orphan" to "يتيم / وصي")
        fun normUser(v: String): String { val u = v.trim().lowercase().take(64); require(Regex("^[a-z0-9._-]{2,32}(@[a-z0-9-]+(\\.[a-z0-9-]+)+)?$").matches(u)) { "اسم المستخدم: أحرف لاتينية أو أرقام أو . _ - مع نطاق اختياري" }; return u }
        fun pwScore(pw: String): Int { if (pw.isEmpty()) return 0; var s = 0; if (pw.length >= 8) s++; if (pw.length >= 12) s++; if (Regex("\\d").containsMatchIn(pw) && Regex("[^\\d\\s]").containsMatchIn(pw)) s++
            if (Regex("[^A-Za-z0-9\\u0600-\\u06FF\\s]").containsMatchIn(pw) || (Regex("[A-Z]").containsMatchIn(pw) && Regex("[a-z]").containsMatchIn(pw))) s++; return s.coerceIn(1, 4) }
        fun pwPolicy(pw: String) { require(pw.length >= 8) { "كلمة المرور يجب ألا تقل عن 8 أحرف" }; require(pw.length <= 128) { "كلمة المرور طويلة جداً" }; require(pwScore(pw) >= 2) { "كلمة المرور ضعيفة؛ امزج الحروف بالأرقام" } }
        fun tempPassword(): String { val U = "ABCDEFGHJKMNPQRSTUVWXYZ"; val L = "abcdefghjkmnpqrstuvwxyz"; val D = "23456789"; val r = Crypto.rand(8).map { it.toInt() and 0xff }
            return "Gh${U[r[0] % U.length]}${U[r[1] % U.length]}${L[r[2] % L.length]}${L[r[3] % L.length]}-" + (4..7).joinToString("") { D[r[it] % D.length].toString() } }
    }
    private val st get() = cloud.store
    private fun need() { require(cloud.user.value?.role == "admin" && cloud.user.value?.must == false) { "إدارة الحسابات لمدير النظام فقط" } }
    private fun keys() = cloud.keys ?: throw IllegalStateException("الجلسة مقفلة")
    private fun mk() = cloud.mk ?: throw IllegalStateException("الجلسة مقفلة")

    fun users() = st.list("users").filter { it.optInt("_del") != 1 && it.optString("username").isNotEmpty() }
        .sortedWith(compareBy<JSONObject> { it.optString("role") == "orphan" }.thenByDescending { it.optInt("active", 1) }.thenBy { it.optString("displayName") })

    private var lastAuth = ""
    private fun creds(id: String, pw: String, iter: Int): JSONObject { val salt = Crypto.rand(16); val pk = Crypto.passKeys(pw, salt, iter); lastAuth = pk.auth
        return JSONObject().put("salt", Crypto.b64u(salt)).put("iter", iter).put("verifier", pk.verifier).put("wrap", Crypto.encBytes(pk.kek, mk(), "mk|$id")) }
    private fun pub(c: JSONObject) = JSONObject().apply { for (k in listOf("id", "username", "displayName", "role", "orphanId", "orphanCode", "active", "mustChange", "ep", "_hlc")) put(k, c.opt(k)) }
    private fun put(c: JSONObject) { cloud.wk("/v1/creds/put", JSONObject().put("users", JSONArray().put(c))); st.put("users", pub(c), force = true); cloud.touch(c.optString("_hlc")) }
    private fun resolveOrphan(code: String): Pair<String?, String> { val c = code.trim().removePrefix("OR").removePrefix("or"); if (c.isEmpty()) return null to ""
        val o = st.list("orphans").firstOrNull { it.optString("code") == c && it.optInt("_del") != 1 } ?: throw IllegalArgumentException("لا يوجد يتيم بهذا الرمز"); return o.optString("id") to o.optString("code") }

    fun create(username: String, displayName: String, role: String, password: String, orphanCode: String): JSONObject {
        need(); val u = normUser(username); require(ROLES.any { it.first == role }) { "دور غير معروف" }; pwPolicy(password)
        require(users().none { it.optString("username") == u }) { "اسم المستخدم مستخدم مسبقاً" }
        val (oid, oc) = if (role == "orphan") resolveOrphan(orphanCode) else null to ""
        val id = Crypto.uuid()
        val c = creds(id, password, TEMP_ITER).put("id", id).put("username", u).put("displayName", displayName.trim().take(60).ifEmpty { u }).put("role", role).put("orphanId", oid ?: JSONObject.NULL).put("orphanCode", oc)
            .put("active", 1).put("mustChange", 1).put("ep", 0).put("tempEnc", Crypto.enc(keys().aes, password, "temp|$id")).put("pwEnc", "").put("_hlc", cloud.clock.now())
        put(c); return pub(c)
    }
    fun update(id: String, displayName: String?, role: String?, active: Boolean?, orphanCode: String?): JSONObject {
        need(); val old = st.get("users", id) ?: throw IllegalArgumentException("المستخدم غير موجود"); val next = JSONObject(old.toString())
        displayName?.let { next.put("displayName", it.trim().take(60).ifEmpty { old.optString("displayName") }) }
        role?.let { require(ROLES.any { r -> r.first == it }) { "دور غير معروف" }; next.put("role", it) }; active?.let { next.put("active", if (it) 1 else 0) }
        if (next.optString("role") == "orphan") { if (orphanCode != null) resolveOrphan(orphanCode).let { (o, c) -> next.put("orphanId", o ?: JSONObject.NULL).put("orphanCode", c) } } else next.put("orphanId", JSONObject.NULL).put("orphanCode", "")
        if (old.optString("role") == "admin" && (next.optString("role") != "admin" || next.optInt("active", 1) == 0))
            require(users().count { it.optString("role") == "admin" && it.optInt("active", 1) == 1 } > 1) { "لا يمكن إيقاف أو تغيير دور آخر مدير للنظام" }
        if (old.optString("role") != next.optString("role") || old.optInt("active", 1) != next.optInt("active", 1)) next.put("ep", old.optInt("ep") + 1)
        require(id != cloud.user.value?.id || (next.optInt("active", 1) == 1 && next.optString("role") == old.optString("role"))) { "لا يمكنك إيقاف حسابك أو تغيير دورك" }
        next.put("_hlc", cloud.clock.now()); put(next); return next
    }
    fun resetTemp(id: String): String {
        need(); val u = st.get("users", id) ?: throw IllegalArgumentException("المستخدم غير موجود"); require(id != cloud.user.value?.id) { "غيّر كلمة مرورك من «حسابي»" }
        val pw = if (u.optString("role") == "orphan") ORPHAN_PW else tempPassword()
        val c = creds(id, pw, TEMP_ITER); for (k in u.keys()) if (!c.has(k)) c.put(k, u.get(k))
        c.put("mustChange", 1).put("tempEnc", Crypto.enc(keys().aes, pw, "temp|$id")).put("pwEnc", "").put("ep", u.optInt("ep") + 1).put("_hlc", cloud.clock.now()); put(c); return pw
    }
    // كلمة المرور الحالية مشفّرة بمفتاح الجمعية؛ يطّلع عليها مدير النظام فقط
    fun reveal(id: String): Pair<String, Boolean> { need(); val r = cloud.wk("/v1/creds/get", JSONObject().put("id", id)); val must = r.optInt("mustChange") == 1
        val t = if (must) r.optString("tempEnc") else r.optString("pwEnc"); if (t.isEmpty()) return "" to must
        return runCatching { Crypto.dec(keys().aes, t, if (must) "temp|$id" else "pw|$id") }.getOrDefault("") to must }
    fun delete(id: String) { need(); require(id != cloud.user.value?.id) { "لا يمكنك حذف حسابك" }; cloud.wk("/v1/creds/delete", JSONObject().put("id", id)); st.delete("users", id, cloud.clock.now()) }

    // كلمة مرور المستخدم نفسه: التغيير الإلزامي الأول أو من «حسابي»
    fun setOwn(newPw: String, oldPw: String? = null) {
        val me = cloud.user.value ?: throw IllegalStateException("الجلسة مقفلة"); pwPolicy(newPw)
        if (oldPw != null) require(cloud.checkPassword(oldPw)) { "كلمة المرور الحالية غير صحيحة" }
        require(oldPw == null || oldPw != newPw) { "اختر كلمة مرور مختلفة عن الحالية" }
        val c = creds(me.id, newPw, ITER).put("mustChange", 0).put("_hlc", cloud.clock.now()).put("pwEnc", if (me.role != "admin") Crypto.enc(keys().aes, newPw, "pw|${me.id}") else "")
        cloud.selfCreds(c, lastAuth)
    }
}
