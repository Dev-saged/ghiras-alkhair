package org.ghiras.app.core

import java.text.Normalizer
import java.util.Locale

// منقولة حرفياً من الويب؛ تتحقق منها متجهات contract/vectors.json
object Text {
    private val DIAC = Regex("[ً-ٰٟـ]")
    // مسافات يونيكود صراحةً: علم U في جافا غير مدعوم في أندرويد ويُسقط الكائن كله
    private val SPACE = Regex("[\\s\\u00a0\\u1680\\u2000-\\u200a\\u2028\\u2029\\u202f\\u205f\\u3000\\ufeff]+")
    val MONTHS = listOf("يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو", "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر")

    fun normalizeAr(s: String?): String {
        var t = Normalizer.normalize(s ?: "", Normalizer.Form.NFKC)
        val sb = StringBuilder(t.length)
        for (ch in t) sb.append(when (ch) { in '٠'..'٩' -> '0' + (ch - '٠'); in '۰'..'۹' -> '0' + (ch - '۰'); else -> ch })
        t = DIAC.replace(sb.toString(), "")
        t = t.replace(Regex("[إأآٱ]"), "ا").replace('ى', 'ي').replace('ة', 'ه').replace('ؤ', 'و').replace('ئ', 'ي')
        return SPACE.replace(t, " ").trim().lowercase(Locale.ROOT)
    }

    fun normDigits(v: String?) = normalizeAr(v).replace(Regex("[^0-9]"), "")

    fun normBI(kind: String, v: String?): String {
        val d = normDigits(v); if (d.isEmpty()) return ""
        return if (kind == "wallet") d.replaceFirst(Regex("^(00)?(970|972)"), "").replaceFirst(Regex("^0+"), "") else d.replaceFirst(Regex("^0+"), "")
    }

    fun nidValid(v: String?): Boolean {
        val d = normDigits(v); if (!Regex("^\\d{9}$").matches(d)) return false
        var t = 0
        for (i in 0 until 9) { val x = (d[i] - '0') * (if (i % 2 == 1) 2 else 1); t += if (x > 9) x - 9 else x }
        return t % 10 == 0
    }

    private val KID_AB = mapOf("wallets" to "w", "sponsorships" to "s", "aid" to "a", "followups" to "f", "orphanDonor" to "l")
    val KID_OF = KID_AB.entries.associate { it.value to it.key }
    fun kidField(store: String, id: String) = "r_${KID_AB[store]}_${id.replace(Regex("[^A-Za-z0-9]"), "_")}"

    fun monthName(k: String): String {
        val p = k.split("-"); val y = p.getOrNull(0)?.toIntOrNull(); val m = p.getOrNull(1)?.toIntOrNull()
        return if (y != null && m != null && m in 1..12) "${MONTHS[m - 1]} $y" else k
    }

    fun verCmp(a: String?, b: String?): Int {
        val x = (a?.ifEmpty { "0" } ?: "0").split(".").map { it.toIntOrNull() ?: 0 }
        val y = (b?.ifEmpty { "0" } ?: "0").split(".").map { it.toIntOrNull() ?: 0 }
        for (i in 0 until 3) { val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }; if (d != 0) return if (d > 0) 1 else -1 }
        return 0
    }

    fun sniffImage(u: ByteArray): String {
        fun t(a: Int, b: Int) = if (u.size >= b) String(u.copyOfRange(a, b), Charsets.ISO_8859_1) else ""
        fun b(i: Int) = if (i < u.size) u[i].toInt() and 255 else -1
        if (b(0) == 0xFF && b(1) == 0xD8) return "jpeg"
        if (b(0) == 0x89 && t(1, 4) == "PNG") return "png"
        if (t(0, 3) == "GIF") return "gif"
        if (t(0, 4) == "RIFF" && t(8, 12) == "WEBP") return "webp"
        if (b(0) == 0x42 && b(1) == 0x4D) return "bmp"
        if (t(4, 8) == "ftyp") { val k = t(8, 12); return if (Regex("^(heic|heix|hevc|hevx|heim|heis|mif1|msf1)$").matches(k)) "heic" else if (Regex("^avi[fs]$").matches(k)) "avif" else "" }
        return ""
    }

    private val WR = setOf("admin", "officer", "accountant"); private val FIN = setOf("admin", "accountant")
    // مرآة canPush في الويب: لا يُرفع ما سترفضه القواعد
    fun canPush(role: String, s: String, id: String = ""): Boolean = role == "admin" || when (s) {
        "settings" -> (role in FIN && id.startsWith("finance.")) || (role in WR && Regex("^rcpt[.:]").containsMatchIn(id))
        "donors", "currencies", "fxRates", "staff", "staffPay", "expenses" -> role in FIN
        "projects", "aidTypes", "audit" -> role in WR
        "changeRequests" -> role in WR || role == "orphan"
        "regCodes", "regRequests" -> role == "officer"
        "media", "selfSubs" -> role in WR || role == "orphan"
        "orphans", "guardians", "wallets", "sponsorships", "aid", "followups", "orphanDonor" -> role in WR
        else -> false
    }
}
