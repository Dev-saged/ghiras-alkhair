package org.ghiras.app.core

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.res.ResourcesCompat
import org.ghiras.app.Config
import org.ghiras.app.R
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

// نفس نموذج reportOut في الويب: عنوان، ملخص، أقسام جداول؛ يُخرج PDF بالخط نفسه أو Excel بلا مكتبات
data class Col(val l: String, val w: Float, val num: Boolean = false, val ltr: Boolean = false)
data class Sec(val title: String, val cols: List<Col>, val rows: List<List<Any?>>, val foot: List<Any?>? = null)
data class Doc(val title: String, val sub: String = "", val filters: String = "", val stats: List<Pair<String, String>> = emptyList(), val sections: List<Sec> = emptyList(), val name: String = "report")

object Docs {
    private const val W = 595f; private const val H = 842f; private const val M = 36f
    private val PINE = Color.rgb(15, 61, 36); private val INK = Color.rgb(28, 36, 30); private val MUTE = Color.rgb(96, 110, 100); private val LINE = Color.rgb(222, 228, 220); private val ZEBRA = Color.rgb(246, 249, 244)
    private fun safe(n: String) = n.replace(Regex("[\\\\/:*?\"<>|\\s]+"), "-").trim('-').take(80).ifEmpty { "report" }
    private fun cell(v: Any?): String = when (v) { null -> ""; is Double -> if (v % 1.0 == 0.0) "%,d".format(v.toLong()) else "%,.2f".format(v); is Float -> cell(v.toDouble()); is Int, is Long -> "%,d".format((v as Number).toLong()); else -> v.toString() }

    fun pdf(ctx: Context, d: Doc): File {
        val doc = PdfDocument(); var page: PdfDocument.Page? = null
        draw(ctx, d, { n -> page = doc.startPage(PdfDocument.PageInfo.Builder(W.toInt(), H.toInt(), n).create()); page!!.canvas }, { doc.finishPage(page) })
        val f = File(File(ctx.cacheDir, "out").apply { mkdirs() }, safe(d.name) + ".pdf"); FileOutputStream(f).use { doc.writeTo(it) }; doc.close(); return f
    }
    // معاينة الصفحات صوراً بالرسم نفسه (للاختبار وللعرض قبل المشاركة)
    fun pages(ctx: Context, d: Doc, scale: Float = 2f): List<android.graphics.Bitmap> {
        val out = ArrayList<android.graphics.Bitmap>()
        draw(ctx, d, { _ -> val b = android.graphics.Bitmap.createBitmap((W * scale).toInt(), (H * scale).toInt(), android.graphics.Bitmap.Config.ARGB_8888); out += b; Canvas(b).apply { drawColor(Color.WHITE); scale(scale, scale) } }, {})
        return out
    }
    private fun draw(ctx: Context, d: Doc, start: (Int) -> Canvas, finish: () -> Unit) {
        val reg = ResourcesCompat.getFont(ctx, R.font.readex_regular); val bold = ResourcesCompat.getFont(ctx, R.font.readex_semibold)
        fun tp(size: Float, c: Int, b: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; color = c; typeface = if (b) bold else reg }
        var pageNo = 0; lateinit var cv: Canvas; var y = 0f
        fun text(s: String, p: TextPaint, x: Float, top: Float, w: Float, align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL, ltr: Boolean = false, max: Int = 3): Float {
            val l = StaticLayout.Builder.obtain(s, 0, s.length, p, w.toInt().coerceAtLeast(1)).setAlignment(align).setTextDirection(if (ltr) TextDirectionHeuristics.LTR else TextDirectionHeuristics.FIRSTSTRONG_RTL).setMaxLines(max).setEllipsize(TextUtils.TruncateAt.END).setIncludePad(false).build()
            cv.save(); cv.translate(x, top); l.draw(cv); cv.restore(); return l.height.toFloat()
        }
        fun newPage() {
            if (pageNo > 0) { text("${Config.NAME} · صفحة $pageNo", tp(8f, MUTE), M, H - 26f, W - 2 * M, Layout.Alignment.ALIGN_CENTER); finish() }
            pageNo++; cv = start(pageNo); y = M
        }
        fun need(h: Float) { if (y + h > H - 44f) newPage() }
        newPage()
        // الترويسة: شريط أخضر باسم الجمعية
        val band = Paint().apply { color = PINE }; cv.drawRoundRect(RectF(M, y, W - M, y + 58f), 14f, 14f, band)
        text(Config.NAME, tp(15f, Color.WHITE, true), M + 16f, y + 10f, W - 2 * M - 32f)
        text(Config.TAGLINE, tp(9f, Color.rgb(190, 225, 180)), M + 16f, y + 33f, W - 2 * M - 32f)
        text(java.time.LocalDate.now().toString(), tp(9f, Color.rgb(190, 225, 180)), M + 16f, y + 33f, W - 2 * M - 32f, Layout.Alignment.ALIGN_OPPOSITE)
        y += 74f
        y += text(d.title, tp(17f, INK, true), M, y, W - 2 * M) + 4f
        if (d.sub.isNotEmpty()) y += text(d.sub, tp(10f, MUTE), M, y, W - 2 * M) + 2f
        if (d.filters.isNotEmpty()) y += text(d.filters, tp(9f, MUTE), M, y, W - 2 * M) + 2f
        y += 10f
        if (d.stats.isNotEmpty()) {
            val per = minOf(4, d.stats.size); val bw = (W - 2 * M - (per - 1) * 8f) / per
            d.stats.chunked(per).forEach { row -> need(54f)
                row.forEachIndexed { i, (k, v) -> val x = W - M - (i + 1) * bw - i * 8f
                    cv.drawRoundRect(RectF(x, y, x + bw, y + 46f), 10f, 10f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ZEBRA })
                    text(k, tp(8.5f, MUTE), x + 8f, y + 6f, bw - 16f, max = 1); text(v, tp(12f, INK, true), x + 8f, y + 21f, bw - 16f, max = 1) }
                y += 54f }
            y += 6f
        }
        val tw = W - 2 * M
        for (s in d.sections) {
            need(48f); y += text(s.title, tp(12f, PINE, true), M, y, tw) + 6f
            val ws = s.cols.map { it.w / s.cols.sumOf { c -> c.w.toDouble() }.toFloat() * tw }
            fun row(cells: List<String>, p: TextPaint, bg: Int?) {
                val hs = cells.mapIndexed { i, c -> StaticLayout.Builder.obtain(c, 0, c.length, p, (ws[i] - 8f).toInt().coerceAtLeast(1)).setMaxLines(3).build().height.toFloat() }
                val h = (hs.maxOrNull() ?: 12f) + 10f; need(h)
                if (bg != null) cv.drawRect(M, y, W - M, y + h, Paint().apply { color = bg })
                var x = W - M
                cells.forEachIndexed { i, c -> x -= ws[i]; val col = s.cols[i]
                    text(c, p, x + 4f, y + 5f, ws[i] - 8f, if (col.num) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL, col.ltr || col.num) }
                cv.drawLine(M, y + h, W - M, y + h, Paint().apply { color = LINE; strokeWidth = .6f }); y += h
            }
            row(s.cols.map { it.l }, tp(8.5f, Color.WHITE, true), PINE)
            s.rows.forEachIndexed { i, r -> row(r.map(::cell), tp(8.5f, INK), if (i % 2 == 1) ZEBRA else null) }
            if (s.rows.isEmpty()) { need(24f); y += text("لا بيانات", tp(9f, MUTE), M, y + 6f, tw, Layout.Alignment.ALIGN_CENTER) + 12f }
            s.foot?.let { row(it.map(::cell), tp(8.5f, INK, true), Color.rgb(232, 240, 228)) }
            y += 16f
        }
        text("${Config.NAME} · صفحة $pageNo", tp(8f, MUTE), M, H - 26f, W - 2 * M, Layout.Alignment.ALIGN_CENTER); finish()
    }

    private fun x(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace(Regex("[\\u0000-\\u0008\\u000b\\u000c\\u000e-\\u001f]"), "")
    private fun colName(i: Int): String { var n = i + 1; val sb = StringBuilder(); while (n > 0) { val r = (n - 1) % 26; sb.insert(0, ('A' + r)); n = (n - 1) / 26 }; return sb.toString() }

    fun xlsx(ctx: Context, d: Doc): File {
        val f = File(File(ctx.cacheDir, "out").apply { mkdirs() }, safe(d.name) + ".xlsx")
        val sheets = d.sections.ifEmpty { listOf(Sec("ملخص", listOf(Col("البند", 1f), Col("القيمة", 1f)), d.stats.map { listOf(it.first, it.second) })) }
        ZipOutputStream(FileOutputStream(f)).use { z ->
            fun put(n: String, s: String) { z.putNextEntry(ZipEntry(n)); z.write(s.toByteArray()); z.closeEntry() }
            put("[Content_Types].xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""" +
                sheets.indices.joinToString("") { """<Override PartName="/xl/worksheets/sheet${it + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""" } + "</Types>")
            put("_rels/.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""")
            val names = sheets.mapIndexed { i, s -> x(s.title.replace(Regex("[\\[\\]:*?/\\\\]"), " ").take(28).ifBlank { "ورقة ${i + 1}" }) }.let { l -> l.mapIndexed { i, n -> if (l.take(i).contains(n)) "$n ${i + 1}" else n } }
            put("xl/workbook.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>""" +
                names.mapIndexed { i, n -> """<sheet name="$n" sheetId="${i + 1}" r:id="rId${i + 1}"/>""" }.joinToString("") + "</sheets></workbook>")
            put("xl/_rels/workbook.xml.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
                sheets.indices.joinToString("") { """<Relationship Id="rId${it + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet${it + 1}.xml"/>""" } +
                """<Relationship Id="rId${sheets.size + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/></Relationships>""")
            put("xl/styles.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><numFmts count="1"><numFmt numFmtId="164" formatCode="#,##0.##"/></numFmts><fonts count="2"><font><sz val="11"/><name val="Arial"/></font><font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Arial"/></font></fonts><fills count="3"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill><fill><patternFill patternType="solid"><fgColor rgb="FF0F3D24"/></patternFill></fill></fills><borders count="1"><border/></borders><cellStyleXfs count="1"><xf/></cellStyleXfs><cellXfs count="3"><xf/><xf fontId="1" fillId="2" applyFont="1" applyFill="1"/><xf numFmtId="164" applyNumberFormat="1"/></cellXfs></styleSheet>""")
            sheets.forEachIndexed { si, s ->
                val sb = StringBuilder("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetViews><sheetView rightToLeft="1" workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews><cols>""")
                s.cols.forEachIndexed { i, c -> sb.append("""<col min="${i + 1}" max="${i + 1}" width="${(c.w * 90).coerceIn(8f, 60f)}" customWidth="1"/>""") }
                sb.append("</cols><sheetData>")
                val all = listOf(s.cols.map { it.l }) + s.rows + listOfNotNull(s.foot)
                all.forEachIndexed { ri, r -> sb.append("<row r=\"${ri + 1}\">")
                    r.forEachIndexed { ci, v -> val ref = colName(ci) + (ri + 1)
                        when { v == null -> {}; ri > 0 && v is Number -> sb.append("<c r=\"$ref\" s=\"2\"><v>$v</v></c>"); else -> sb.append("<c r=\"$ref\" t=\"inlineStr\"${if (ri == 0) " s=\"1\"" else ""}><is><t xml:space=\"preserve\">${x(v.toString())}</t></is></c>") } }
                    sb.append("</row>") }
                sb.append("</sheetData></worksheet>"); put("xl/worksheets/sheet${si + 1}.xml", sb.toString())
            }
        }
        return f
    }
}
