package org.ghiras.app.data

import android.content.Context
import org.ghiras.app.BuildConfig
import org.ghiras.app.core.Crypto
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

// ملفات .ghiras: مضغوطة ومشفّرة بمفتاح الجمعية (AES-256-GCM)؛ لا تُفتح إلا من التطبيق بحساب من الجمعية نفسها
class Vault(private val ctx: Context, private val cloud: Cloud) {
    private companion object { val MAGIC = "GHRS1".toByteArray(); const val AAD = "pack|1"; const val EXT = ".ghiras"; const val KEEP = 3 }
    private val st get() = cloud.store

    private fun pack(kind: String, recs: Map<String, List<JSONObject>>, out: List<Store.Out>, audit: List<JSONObject>, media: List<String>): ByteArray? {
        val k = cloud.keys ?: return null; val bo = ByteArrayOutputStream()
        ZipOutputStream(bo).use { z ->
            val j = JSONObject().put("v", 1).put("kind", kind).put("at", System.currentTimeMillis()).put("org", cloud.endpoint.org).put("app", BuildConfig.VERSION_NAME).put("by", cloud.user.value?.id)
                .put("records", JSONObject().apply { recs.forEach { (s, l) -> put(s, JSONArray(l)) } })
                .put("out", JSONArray(out.map { JSONObject().put("s", it.store).put("id", it.id).put("oid", it.oid).put("h", it.hlc).put("op", it.op) })).put("audit", JSONArray(audit))
            z.putNextEntry(ZipEntry("data.json")); z.write(j.toString().toByteArray()); z.closeEntry()
            for (id in media) { val f = cloud.mediaFile(id); if (f.exists()) { z.putNextEntry(ZipEntry("media/$id")); f.inputStream().use { it.copyTo(z) }; z.closeEntry() } }
        }
        return MAGIC + Crypto.encRaw(k.aes, bo.toByteArray(), AAD)
    }
    // بعد إعادة تثبيت التطبيق لا يملك أندرويد 11+ ملفات التثبيت السابق؛ فيُكتب ملف باسم تالٍ بدل الفشل
    private fun write(f: File, b: ByteArray): File { var out = f
        for (i in 2..9) { val ok = runCatching { val t = File(out.parentFile, "." + out.name + ".tmp"); t.writeBytes(b); out.delete(); if (!t.renameTo(out)) { t.delete(); out.writeBytes(b) } }.isSuccess; if (ok) return out; out = File(f.parentFile, f.nameWithoutExtension + " ($i)." + f.extension) }
        throw java.io.IOException("تعذّرت الكتابة في مجلد التطبيق") }

    // «بانتظار المزامنة»: ملف لكل يتيم أُدخل أو عُدّل دون اتصال (باسم رمزه لا اسمه)، ويختفي بعد وصوله للسحابة
    @Synchronized fun mirror() {
        if (cloud.keys == null) return
        val dir = Folder.dir(ctx, Folder.Kind.Pending); val q = st.outbox(100_000); val want = HashMap<String, List<Store.Out>>()
        q.groupBy { it.oid }.forEach { (oid, l) -> val code = if (oid.isEmpty()) "" else st.get("orphans", oid)?.optString("code").orEmpty()
            want[(if (oid.isEmpty()) "سجلات عامة" else if (code.isEmpty()) "ملف ${oid.take(8)}" else "OR$code") + EXT] = l }
        val sig = runCatching { JSONObject(st.kv("mirror") ?: "{}") }.getOrDefault(JSONObject())
        dir.listFiles()?.forEach { f -> if (f.name !in want && (sig.has(f.name) || f.name.startsWith("."))) { f.delete(); sig.remove(f.name) } }
        for ((name, l) in want) { val s = l.joinToString(",") { it.seq.toString() }; if (sig.optString(name) == s && File(dir, name).exists()) continue
            val recs = l.filter { it.op != "del" }.distinctBy { it.store + it.id }.mapNotNull { e -> (if (e.store == "selfSubs") "orphans" else e.store).let { x -> st.get(x, e.id)?.let { x to it } } }.groupBy({ it.first }, { it.second })
            pack("pending", recs, l, emptyList(), l.filter { it.store == "media" && it.op != "del" }.map { it.id }.distinct())?.let { write(File(dir, name), it); sig.put(name, s) } }
        st.kv("mirror", sig.toString())
    }

    // نسخة يومية كاملة للبيانات (الصور محفوظة في السحابة وعلى الجهاز)، تبقى آخر 3 نسخ
    fun daily() { val d = LocalDate.now().toString(); if (cloud.user.value?.staff != true || st.kv("backupDay") == d || st.count("orphans") == 0) return; backup() }
    @Synchronized fun backup(): File {
        require(cloud.user.value?.staff == true) { "النسخ الاحتياطي لفريق الجمعية" }
        val dir = Folder.dir(ctx, Folder.Kind.Backup); val d = LocalDate.now().toString(); var f = File(dir, "نسخة $d$EXT")
        val b = pack("backup", st.stores().associateWith { st.list(it) }, st.outbox(100_000), emptyList(), emptyList()) ?: throw IllegalStateException("الجلسة مقفلة")
        f = write(f, b); st.kv("backupDay", d)
        dir.listFiles()?.filter { it.name.endsWith(EXT) }?.sortedByDescending { it.name }?.drop(KEEP)?.forEach { it.delete() }
        return f
    }
    fun lastBackup(): String? = Folder.dir(ctx, Folder.Kind.Backup).listFiles()?.filter { it.name.endsWith(EXT) }?.maxOfOrNull { it.name.removePrefix("نسخة ").removeSuffix(EXT) }

    data class Restored(val added: Int, val queued: Int, val kind: String)
    // الاستعادة تدمج: الأحدث يفوز دائماً، ثم سحب كامل من السحابة يطبّق ما حُذف بعد النسخة
    fun restore(b: ByteArray): Restored {
        val u = cloud.user.value ?: throw IllegalStateException("سجّل الدخول أولاً"); require(u.writer) { "الاستعادة لمن يملك صلاحية التعديل" }
        require(b.size > MAGIC.size + 30 && b.copyOf(MAGIC.size).contentEquals(MAGIC)) { "هذا ليس ملف نسخة من التطبيق" }
        val zip = runCatching { Crypto.decRaw(cloud.keys!!.aes, b.copyOfRange(MAGIC.size, b.size), AAD) }.getOrElse { throw IllegalArgumentException("تعذّر فتح الملف: يخص جمعية أخرى أو أنه تالف") }
        var j: JSONObject? = null; val media = HashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(zip)).use { z -> while (true) { val e = z.nextEntry ?: break; val x = z.readBytes(); if (e.name == "data.json") j = JSONObject(String(x)) else if (e.name.startsWith("media/")) media[e.name.removePrefix("media/")] = x } }
        val d = j ?: throw IllegalArgumentException("الملف ناقص"); var added = 0; var queued = 0
        st.batch {
            val recs = d.getJSONObject("records")
            for (s in recs.keys()) { val a = recs.getJSONArray(s); for (i in 0 until a.length()) { val r = a.getJSONObject(i); val id = r.optString(Repo.kp(s)); val cur = st.get(s, id)
                if (s == "media" && cur == null && !media.containsKey(id) && !cloud.mediaFile(id).exists()) r.put("_dl", 1).put("r2", 1)
                if (cur == null || cur.optString("_hlc") < r.optString("_hlc")) { if (st.put(s, r)) added++ } } }
            val have = st.outbox(100_000).map { it.store + "|" + it.id + "|" + it.hlc }.toSet(); val o = d.getJSONArray("out")
            for (i in 0 until o.length()) { val e = o.getJSONObject(i); if (e.getString("s") + "|" + e.getString("id") + "|" + e.getString("h") in have) continue
                // سجل صار له إصدار أحدث لا يُرسل قديمه
                if ((st.get(if (e.getString("s") == "selfSubs") "orphans" else e.getString("s"), e.getString("id"))?.optString("_hlc") ?: "") > e.getString("h")) continue
                st.enqueue(e.getString("s"), e.getString("id"), e.optString("oid"), e.getString("h"), e.optString("op", "put")); queued++ }
        }
        media.forEach { (id, x) -> val f = cloud.mediaFile(id); if (!f.exists()) f.writeBytes(x) }
        if (d.optString("kind") == "backup") st.kv("cursor", null)
        cloud.touch(cloud.clock.now()); return Restored(added, queued, d.optString("kind"))
    }
}
