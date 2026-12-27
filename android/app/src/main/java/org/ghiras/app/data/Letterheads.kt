package org.ghiras.app.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import org.ghiras.app.core.Docs
import org.ghiras.app.core.Text
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.Base64

// قوالب الترويسات المشتركة مع الموقع (letterheads) والختم والتوقيع من الإعدادات
class Letterheads(private val cloud: Cloud) {
    companion object {
        val COLORS = linkedMapOf("primary" to "أساسي", "accent" to "مميّز", "gold" to "ذهبي", "soft" to "خلفية")
        val BASE = mapOf("primary" to "#12301f", "accent" to "#6bb144", "gold" to "#e9b45a", "soft" to "#f4f9ee")
        private val IMG = Regex("^data:image/(png|jpeg|webp);base64,[A-Za-z0-9+/=]+$"); private val HEX = Regex("^#[0-9a-fA-F]{6}$")
        fun hexOk(s: String) = HEX.matches(s)
        fun image(d: String?): Bitmap? = d?.takeIf { it.length <= 400_000 && IMG.matches(it) }?.let { runCatching { val b = Base64.getDecoder().decode(it.substringAfter("base64,")); BitmapFactory.decodeByteArray(b, 0, b.size) }.getOrNull() }
        fun color(l: JSONObject?, k: String): String = l?.optJSONObject("colors")?.optString(k)?.takeIf(::hexOk) ?: BASE.getValue(k)
        fun lines(v: String) = v.split(Regex("[\n,،]+")).map { it.trim().take(60) }.filter { it.isNotEmpty() }.take(6)
        fun list(l: JSONObject?, k: String) = l?.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
        // شعار بحدود الموقع: 360 نقطة وأقل من 280 ألف حرف
        fun logo(src: Bitmap): String { var m = 360f
            while (true) { val k = minOf(1f, m / maxOf(src.width, src.height)); val b = Bitmap.createScaledBitmap(src, (src.width * k).toInt().coerceAtLeast(1), (src.height * k).toInt().coerceAtLeast(1), true)
                val s = "data:image/png;base64," + Base64.getEncoder().encodeToString(ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()); if (s.length < 280_000 || m < 120) return s; m *= .75f } }
    }
    private val st get() = cloud.store
    fun all() = st.list("letterheads").filter { it.optInt("_del") != 1 }.sortedWith(compareByDescending<JSONObject> { isDefault(it) }.thenBy { it.optString("name") })
    fun isDefault(l: JSONObject) = l.optInt("isDefault") == 1 || l.optBoolean("isDefault")
    fun head(l: JSONObject? = all().firstOrNull()): Docs.Head? {
        fun seal(k: String) = image(st.get("settings", k)?.optString("value"))
        if (l == null) { val s = seal("org.stamp"); val g = seal("org.signature"); return if (s == null && g == null) null else Docs.Head(stamp = s, sign = g) }
        fun c(k: String) = Color.parseColor(color(l, k))
        return Docs.Head(l.optString("org").ifEmpty { l.optString("name") }, l.optString("tagline").ifEmpty { l.optString("orgEn") }, (list(l, "phones") + listOf(l.optString("email"), l.optString("website"), l.optString("address"))).filter { it.isNotEmpty() }.joinToString("  ·  "),
            c("primary"), c("accent"), c("gold"), image(l.optString("logo")), seal("org.stamp"), seal("org.signature"))
    }
    fun save(id: String?, v: Map<String, String>, colors: Map<String, String>, logo: String): JSONObject {
        val name = v["name"].orEmpty().trim().take(40); require(name.isNotEmpty()) { "أدخل اسم القالب" }; val org = v["org"].orEmpty().trim().take(60); require(org.isNotEmpty()) { "أدخل اسم الجهة" }
        val mail = v["email"].orEmpty().trim(); require(mail.isEmpty() || Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$").matches(mail)) { "البريد غير صالح" }
        val web = v["website"].orEmpty().trim(); require(web.isEmpty() || web.startsWith("https://")) { "الموقع يجب أن يبدأ بـ https://" }; val rest = all()
        require(rest.none { it.optString("id") != id && Text.normalizeAr(it.optString("name")) == Text.normalizeAr(name) }) { "يوجد قالب بهذا الاسم" }
        return cloud.repo.save("letterheads", mapOf("name" to name, "org" to org, "orgEn" to v["orgEn"].orEmpty().take(60), "tagline" to v["tagline"].orEmpty().take(80), "phones" to lines(v["phones"].orEmpty()), "email" to mail.take(80), "website" to web.take(100),
            "address" to v["address"].orEmpty().take(100), "socials" to lines(v["socials"].orEmpty()), "colors" to BASE.mapValues { (k, d) -> colors[k]?.takeIf(::hexOk)?.lowercase() ?: d }) + mapOf("logo" to logo) + (if (id == null) mapOf("isDefault" to (if (rest.isEmpty()) 1 else 0), "builtIn" to 0) else emptyMap()), id)
    }
    fun setDefault(id: String) { for (x in all()) if (isDefault(x) != (x.optString("id") == id)) cloud.repo.save("letterheads", mapOf("isDefault" to if (x.optString("id") == id) 1 else 0), x.getString("id")) }
}
