package org.ghiras.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONObject

// تخزين محلي عام: كل سجل JSON كما في الويب (الحقول الحساسة تبقى مشفّرة)، والأحدث بالساعة المنطقية يفوز
class Store(ctx: Context) : SQLiteOpenHelper(ctx, "ghiras.db", null, 2) {
    init { setWriteAheadLoggingEnabled(true) }
    // دفعة سحب واحدة = معاملة واحدة: أسرع بكثير، ولا يبقى نصفها إن أُغلق التطبيق
    fun <T> batch(fn: () -> T): T { val db = writableDatabase; db.beginTransaction(); try { val r = fn(); db.setTransactionSuccessful(); return r } finally { db.endTransaction() } }
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE records(store TEXT NOT NULL,id TEXT NOT NULL,oid TEXT,hlc TEXT,json TEXT NOT NULL,PRIMARY KEY(store,id))")
        db.execSQL("CREATE INDEX rec_oid ON records(store,oid)")
        db.execSQL("CREATE TABLE outbox(seq INTEGER PRIMARY KEY AUTOINCREMENT,store TEXT,id TEXT,oid TEXT,hlc TEXT,op TEXT NOT NULL DEFAULT 'put')")
        db.execSQL("CREATE TABLE auditq(seq INTEGER PRIMARY KEY AUTOINCREMENT,at TEXT,json TEXT)")
        db.execSQL("CREATE TABLE kv(k TEXT PRIMARY KEY,v TEXT)")
    }
    // الترحيلات تُضاف هنا بالترتيب ولا تُعدَّل القديمة
    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {
        if (old < 2) db.execSQL("ALTER TABLE outbox ADD COLUMN op TEXT NOT NULL DEFAULT 'put'")
    }

    fun put(store: String, rec: JSONObject, force: Boolean = false): Boolean {
        val id = rec.optString(Repo.kp(store)); if (id.isEmpty()) return false
        val hlc = rec.optString("_hlc"); val cur = hlcOf(store, id)
        if (!force && cur != null && cur > hlc) return false
        writableDatabase.insertWithOnConflict("records", null, ContentValues().apply {
            put("store", store); put("id", id); put("oid", rec.optString("orphanId").ifEmpty { if (store == "orphans") id else null }); put("hlc", hlc); put("json", rec.toString())
        }, SQLiteDatabase.CONFLICT_REPLACE); return true
    }
    fun delete(store: String, id: String, hlc: String = ""): Boolean {
        val cur = hlcOf(store, id) ?: return false; if (hlc.isNotEmpty() && cur > hlc) return false
        writableDatabase.delete("records", "store=? AND id=?", arrayOf(store, id)); return true
    }
    private fun hlcOf(store: String, id: String): String? = readableDatabase.rawQuery("SELECT hlc FROM records WHERE store=? AND id=?", arrayOf(store, id)).use { if (it.moveToFirst()) it.getString(0) ?: "" else null }
    fun get(store: String, id: String): JSONObject? = readableDatabase.rawQuery("SELECT json FROM records WHERE store=? AND id=?", arrayOf(store, id)).use { if (it.moveToFirst()) JSONObject(it.getString(0)) else null }
    fun list(store: String): List<JSONObject> = readableDatabase.rawQuery("SELECT json FROM records WHERE store=?", arrayOf(store)).use { c -> buildList { while (c.moveToNext()) add(JSONObject(c.getString(0))) } }
    fun byOrphan(store: String, oid: String): List<JSONObject> = readableDatabase.rawQuery("SELECT json FROM records WHERE store=? AND oid=?", arrayOf(store, oid)).use { c -> buildList { while (c.moveToNext()) add(JSONObject(c.getString(0))) } }
    fun count(store: String): Int = readableDatabase.rawQuery("SELECT COUNT(*) FROM records WHERE store=?", arrayOf(store)).use { it.moveToFirst(); it.getInt(0) }

    fun enqueue(store: String, id: String, oid: String, hlc: String, op: String = "put") { writableDatabase.insert("outbox", null, ContentValues().apply { put("store", store); put("id", id); put("oid", oid); put("hlc", hlc); put("op", op) }) }
    // حذف محلي مع شاهد في طابور الرفع
    fun tomb(store: String, id: String, oid: String, hlc: String) { writableDatabase.delete("records", "store=? AND id=?", arrayOf(store, id)); enqueue(store, id, oid, hlc, "del") }
    data class Out(val seq: Long, val store: String, val id: String, val oid: String, val hlc: String, val op: String = "put")
    fun stores(): List<String> = readableDatabase.rawQuery("SELECT DISTINCT store FROM records", null).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
    fun outbox(n: Int = 200): List<Out> = readableDatabase.rawQuery("SELECT seq,store,id,oid,hlc,op FROM outbox ORDER BY seq LIMIT $n", null).use { c -> buildList { while (c.moveToNext()) add(Out(c.getLong(0), c.getString(1), c.getString(2), c.getString(3) ?: "", c.getString(4) ?: "", c.getString(5) ?: "put")) } }
    fun ack(seqs: List<Long>) { if (seqs.isNotEmpty()) writableDatabase.execSQL("DELETE FROM outbox WHERE seq IN (${seqs.joinToString(",")})") }
    // تعديلات المستخدم فقط؛ سجل النشاط يُرسل معها ولا يُعدّ (كان التعديل الواحد يظهر اثنين)
    fun pending(): Int = readableDatabase.rawQuery("SELECT COUNT(*) FROM outbox", null).use { it.moveToFirst(); it.getInt(0) }

    fun audit(at: String, row: JSONObject) { writableDatabase.insert("auditq", null, ContentValues().apply { put("at", at); put("json", row.toString()) }) }
    fun auditOut(n: Int = 100): List<Pair<Long, JSONObject>> = readableDatabase.rawQuery("SELECT seq,json FROM auditq ORDER BY seq LIMIT $n", null).use { c -> buildList { while (c.moveToNext()) add(c.getLong(0) to JSONObject(c.getString(1))) } }
    fun auditAck(seqs: List<Long>) { if (seqs.isNotEmpty()) writableDatabase.execSQL("DELETE FROM auditq WHERE seq IN (${seqs.joinToString(",")})") }

    fun kv(k: String): String? = readableDatabase.rawQuery("SELECT v FROM kv WHERE k=?", arrayOf(k)).use { if (it.moveToFirst()) it.getString(0) else null }
    fun kv(k: String, v: String?) { if (v == null) writableDatabase.delete("kv", "k=?", arrayOf(k)) else writableDatabase.insertWithOnConflict("kv", null, ContentValues().apply { put("k", k); put("v", v) }, SQLiteDatabase.CONFLICT_REPLACE) }
    fun wipe() { writableDatabase.apply { delete("records", null, null); delete("outbox", null, null); delete("auditq", null, null); delete("kv", null, null) } }
}
