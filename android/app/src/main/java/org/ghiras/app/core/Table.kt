package org.ghiras.app.core

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.time.LocalDate
import java.util.zip.ZipInputStream

// قراءة Excel (xlsx) وCSV بلا مكتبات: كل ورقة صفوف من نص أو رقم، والفارغ نص فارغ
data class Sheet0(val name: String, val rows: List<List<Any>>)
object Table {
    private const val MAX_FILE = 20 * 1048576; private const val MAX_OPEN = 160L * 1048576; private const val MAX_ROWS = 20_000; private const val MAX_COLS = 120
    fun read(b: ByteArray): List<Sheet0> {
        require(b.size <= MAX_FILE) { "الملف أكبر من 20MB" }; require(b.isNotEmpty()) { "الملف فارغ" }
        val s = if (b.size > 3 && b[0] == 0x50.toByte() && b[1] == 0x4b.toByte()) xlsx(b) else { require(!(b.size > 3 && b[0] == 0xD0.toByte() && b[1] == 0xCF.toByte())) { "صيغة xls القديمة غير مدعومة؛ احفظ الملف بصيغة xlsx" }; listOf(Sheet0("CSV", csv(String(b).removePrefix("\uFEFF")))) }
        return s.map { it.copy(rows = it.rows.filter { r -> r.any { c -> c != "" } }) }.filter { it.rows.isNotEmpty() }.also { require(it.isNotEmpty()) { "الملف لا يحوي بيانات" } }
    }
    fun csv(t: String): List<List<Any>> {
        val head = t.lineSequence().firstOrNull().orEmpty(); val sep = listOf(',', ';', '\t').maxBy { c -> head.count { it == c } }
        val out = ArrayList<List<Any>>(); var row = ArrayList<Any>(); val sb = StringBuilder(); var q = false; var i = 0
        fun cell() { row += sb.toString().trim(); sb.clear() }
        while (i < t.length && out.size < MAX_ROWS) { val c = t[i]
            when { q && c == '"' && t.getOrNull(i + 1) == '"' -> { sb.append('"'); i++ }; c == '"' && (q || sb.isBlank()) -> q = !q; q -> sb.append(c); c == sep -> cell(); c == '\n' -> { cell(); out += row; row = ArrayList() }; c != '\r' -> sb.append(c) }
            i++ }
        if (sb.isNotEmpty() || row.isNotEmpty()) { cell(); out += row }
        return out
    }
    private fun pull(b: ByteArray) = Xml.newPullParser().apply { setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true); setInput(ByteArrayInputStream(b), null) }
    private fun xlsx(b: ByteArray): List<Sheet0> {
        val parts = HashMap<String, ByteArray>(); var total = 0L
        ZipInputStream(ByteArrayInputStream(b)).use { z -> while (true) { val e = z.nextEntry ?: break; val n = e.name.removePrefix("/")
            if (!n.endsWith(".xml") && !n.endsWith(".rels")) continue
            val x = limited(z, MAX_OPEN - total); total += x.size; parts[n] = x } }
        val wb = parts["xl/workbook.xml"] ?: throw IllegalArgumentException("ملف Excel غير صالح")
        val shared = parts["xl/sharedStrings.xml"]?.let(::strings) ?: emptyList()
        val rel = HashMap<String, String>(); parts["xl/_rels/workbook.xml.rels"]?.let { r -> pull(r).each("Relationship") { rel[it.getAttributeValue(null, "Id")] = it.getAttributeValue(null, "Target") } }
        val out = ArrayList<Sheet0>()
        pull(wb).each("sheet") { p -> val id = (0 until p.attributeCount).firstOrNull { p.getAttributeName(it) == "id" }?.let(p::getAttributeValue); val name = p.getAttributeValue(null, "name").orEmpty()
            val t = rel[id]?.removePrefix("/")?.let { if (it.startsWith("xl/")) it else "xl/$it" }; parts[t]?.let { out += Sheet0(name, sheet(it, shared)) } }
        return out
    }
    private fun limited(i: InputStream, max: Long): ByteArray { val o = java.io.ByteArrayOutputStream(); val buf = ByteArray(65536); while (true) { val n = i.read(buf); if (n < 0) break; o.write(buf, 0, n); require(o.size() <= max) { "الملف كبير جداً بعد فكّه" } }; return o.toByteArray() }
    private inline fun XmlPullParser.each(tag: String, f: (XmlPullParser) -> Unit) { while (next() != XmlPullParser.END_DOCUMENT) if (eventType == XmlPullParser.START_TAG && name == tag) f(this) }
    private fun strings(b: ByteArray): List<String> { val p = pull(b); val out = ArrayList<String>(); val sb = StringBuilder(); var inT = false; var ph = false
        while (p.next() != XmlPullParser.END_DOCUMENT) when (p.eventType) {
            XmlPullParser.START_TAG -> when (p.name) { "si" -> sb.clear(); "t" -> inT = !ph; "rPh" -> ph = true }
            XmlPullParser.TEXT -> if (inT) sb.append(p.text)
            XmlPullParser.END_TAG -> when (p.name) { "t" -> inT = false; "rPh" -> ph = false; "si" -> out += sb.toString() } }
        return out }
    private fun sheet(b: ByteArray, shared: List<String>): List<List<Any>> {
        val p = pull(b); val out = ArrayList<List<Any>>(); var row = ArrayList<Any>(); var col = 0; var type = ""; val sb = StringBuilder(); var inV = false
        while (p.next() != XmlPullParser.END_DOCUMENT && out.size < MAX_ROWS) when (p.eventType) {
            XmlPullParser.START_TAG -> when (p.name) {
                "row" -> { row = ArrayList(); col = 0 }
                "c" -> { type = p.getAttributeValue(null, "t").orEmpty(); sb.clear(); p.getAttributeValue(null, "r")?.takeWhile { it.isLetter() }?.takeIf { it.isNotEmpty() }?.let { r -> col = r.uppercase().fold(0) { a, c -> a * 26 + (c - 'A' + 1) } - 1 } }
                "v", "t" -> inV = true }
            XmlPullParser.TEXT -> if (inV) sb.append(p.text)
            XmlPullParser.END_TAG -> when (p.name) {
                "v", "t" -> inV = false
                "c" -> { val s = sb.toString(); val v: Any = when (type) { "s" -> s.trim().toIntOrNull()?.let { shared.getOrNull(it) }.orEmpty().trim(); "str", "inlineStr" -> s.trim(); "b" -> if (s == "1") "نعم" else "لا"; "e" -> ""; else -> s.trim().toDoubleOrNull() ?: s.trim() }
                    if (col in 0 until MAX_COLS && v != "") { while (row.size <= col) row.add(""); row[col] = v }; col++ }
                "row" -> out += row } }
        return out
    }

    fun text(v: Any?): String = when (v) { null -> ""; is Double -> if (v % 1.0 == 0.0 && kotlin.math.abs(v) < 1e15) v.toLong().toString() else java.math.BigDecimal(v.toString()).stripTrailingZeros().toPlainString(); else -> v.toString().trim() }
    // parseDateAny في الويب: (التاريخ، ملتبس بين اليوم والشهر)؛ null = غير صالح، "" = فارغ
    fun date(v: Any?): Pair<String, Boolean>? {
        fun mk(y: Int, m: Int, d: Int, amb: Boolean) = if (y !in 1900..2100) null else runCatching { LocalDate.of(y, m, d).toString() to amb }.getOrNull()
        if (v == null || v == "") return "" to false
        if (v is Double) return if (v > 20000 && v < 80000) LocalDate.of(1899, 12, 30).plusDays(Math.round(v)).toString() to false else null
        val s = Text.normalizeAr(v.toString()).replace(Regex("[^0-9/\\-.]"), " ").trim()
        Regex("^(\\d{4})[/\\-.](\\d{1,2})[/\\-.](\\d{1,2})$").find(s)?.destructured?.let { (a, b, c) -> return mk(a.toInt(), b.toInt(), c.toInt(), false) }
        Regex("^(\\d{1,2})[/\\-.](\\d{1,2})[/\\-.](\\d{4})$").find(s)?.destructured?.let { (x, y, z) -> val a = x.toInt(); val b = y.toInt(); return if (a > 12) mk(z.toInt(), b, a, false) else if (b > 12) mk(z.toInt(), a, b, false) else mk(z.toInt(), b, a, a != b) }
        Regex("^(\\d{4})(\\d{2})(\\d{2})$").find(s)?.destructured?.let { (a, b, c) -> return mk(a.toInt(), b.toInt(), c.toInt(), false) }
        return null
    }
}
