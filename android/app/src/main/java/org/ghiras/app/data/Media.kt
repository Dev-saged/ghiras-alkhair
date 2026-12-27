package org.ghiras.app.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.ghiras.app.core.Crypto
import org.json.JSONObject
import java.io.ByteArrayOutputStream

// المرفقات كما في putMedia/getMedia بالويب: المعرّف orphanId:kind، المحتوى encRaw بـ AAD "media|<id>"
class Media(private val cloud: Cloud) {
    companion object {
        data class Spec(val max: Int, val mb: Double, val label: String, val icon: String)
        val SPEC = linkedMapOf("portrait" to Spec(900, .22, "صورة شخصية", "camera"), "birthCert" to Spec(1800, .6, "شهادة الميلاد", "doc"), "guardianId" to Spec(1800, .6, "هوية الوصي", "idcard"),
            "guardianship" to Spec(1800, .6, "حجة الوصاية", "doc"), "deathFather" to Spec(1800, .6, "شهادة وفاة الأب", "doc"), "deathMother" to Spec(1800, .6, "شهادة وفاة الأم", "doc"))
        // تصغير حتى الحد الأقصى للنوع وضغط JPEG حتى الحجم المسموح
        private val LIMITS = SPEC + ("invoice" to Spec(1600, .35, "الفاتورة", "receipt"))
        fun compress(src: Bitmap, kind: String): Triple<ByteArray, Int, Int> {
            val sp = LIMITS.getValue(kind); var max = sp.max; var out: ByteArray; var bm: Bitmap
            while (true) {
                val sc = minOf(1f, max.toFloat() / maxOf(src.width, src.height)); bm = if (sc < 1f) Bitmap.createScaledBitmap(src, (src.width * sc).toInt().coerceAtLeast(1), (src.height * sc).toInt().coerceAtLeast(1), true) else src
                var q = 82; do { out = ByteArrayOutputStream().also { bm.compress(Bitmap.CompressFormat.JPEG, q, it) }.toByteArray(); q -= 10 } while (out.size > sp.mb * 1048576 * 1.25 && q >= 42)
                if (out.size <= sp.mb * 1048576 * 1.25 || max < 500) break; max = (max * .72).toInt()
            }
            return Triple(out, bm.width, bm.height)
        }
        // الصورة المصغّرة المحفوظة داخل ملف اليتيم (thumb) كما في thumbOf
        fun thumb(src: Bitmap): String { val s = minOf(src.width, src.height); val c = Bitmap.createBitmap(src, (src.width - s) / 2, (src.height - s) / 2, s, s); val t = Bitmap.createScaledBitmap(c, 96, 96, true)
            return "data:image/jpeg;base64," + java.util.Base64.getEncoder().encodeToString(ByteArrayOutputStream().also { t.compress(Bitmap.CompressFormat.JPEG, 72, it) }.toByteArray()) }
    }
    private val st get() = cloud.store
    private fun keys() = cloud.keys ?: throw IllegalStateException("الجلسة مقفلة")

    fun of(orphanId: String) = st.list("media").filter { it.optString("orphanId") == orphanId && it.optInt("_del") != 1 }.associateBy { it.optString("kind") }
    fun read(id: String): ByteArray? { val f = cloud.mediaFile(id); if (!f.exists()) return null; return runCatching { Crypto.decRaw(keys().aes, f.readBytes(), "media|$id") }.getOrNull() }
    fun bitmap(id: String): Bitmap? = read(id)?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }

    fun put(orphanId: String, kind: String, bytes: ByteArray, w: Int, h: Int, mime: String = "image/jpeg", origSize: Int = bytes.size): JSONObject {
        val u = cloud.user.value ?: throw IllegalStateException("الجلسة مقفلة")
        require(kind in SPEC) { "نوع مرفق غير معروف" }
        val self = u.role == "orphan"; if (self) require(orphanId == u.orphanId) { "لا صلاحية" } else require(u.role in setOf("admin", "officer")) { "لا صلاحية لإضافة المرفقات" }
        val o = st.get("orphans", orphanId) ?: throw IllegalArgumentException("اليتيم غير موجود")
        val id = "$orphanId:$kind"; val old = st.get("media", id); val hlc = cloud.clock.now()
        cloud.mediaFile(id).writeBytes(Crypto.encRaw(keys().aes, bytes, "media|$id"))
        val rec = JSONObject().put("id", id).put("ownerType", "orphan").put("ownerId", orphanId).put("orphanId", orphanId).put("kind", kind).put("mime", mime).put("size", bytes.size).put("origSize", origSize)
            .put("w", w).put("h", h).put("enc", 1).put("_hlc", hlc).put("_created", old?.optString("_created")?.ifEmpty { null } ?: hlc).put("_by", u.id)
        st.put("media", rec, force = true); st.enqueue("media", id, orphanId, hlc)
        st.audit(hlc, JSONObject().put("at", hlc).put("ts", System.currentTimeMillis()).put("userId", u.id).put("userName", u.name).put("action", if (old == null) "create" else "update").put("entity", "media").put("entityId", id).put("title", "${SPEC.getValue(kind).label} · ${o.optString("nameAr")}"))
        cloud.touch(hlc); return rec
    }
    // صورة فاتورة المصروف كما في putInvoice: المعرّف inv:<uuid> بلا يتيم
    fun putInvoice(bytes: ByteArray, w: Int, h: Int): String {
        val u = cloud.user.value ?: throw IllegalStateException("الجلسة مقفلة"); require(u.role in setOf("admin", "accountant")) { "لا صلاحية لإضافة الفواتير" }
        val id = "inv:" + Crypto.uuid(); val hlc = cloud.clock.now(); cloud.mediaFile(id).writeBytes(Crypto.encRaw(keys().aes, bytes, "media|$id"))
        st.put("media", JSONObject().put("id", id).put("ownerType", "expense").put("ownerId", "").put("orphanId", "").put("kind", "invoice").put("mime", "image/jpeg").put("size", bytes.size).put("origSize", bytes.size).put("w", w).put("h", h).put("enc", 1).put("_hlc", hlc).put("_created", hlc).put("_by", u.id), force = true)
        st.enqueue("media", id, "", hlc); cloud.touch(hlc); return id
    }
    fun remove(id: String) { val m = st.get("media", id) ?: return; val hlc = cloud.clock.now(); cloud.mediaFile(id).delete(); st.tomb("media", id, m.optString("orphanId"), hlc); cloud.touch(hlc) }
}
