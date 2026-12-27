package org.ghiras.app.ui

import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.ghiras.app.Files
import org.ghiras.app.core.Col
import org.ghiras.app.core.Doc
import org.ghiras.app.core.Docs
import org.ghiras.app.core.Sec
import org.ghiras.app.core.Table
import org.ghiras.app.data.Cloud
import org.ghiras.app.data.Importer
import org.ghiras.app.data.Letterheads
import org.ghiras.app.data.Media
import org.ghiras.app.data.OrphanSchema
import org.json.JSONObject
import java.io.File

private const val XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
private fun readUri(ctx: android.content.Context, u: Uri): Pair<ByteArray, String> {
    val name = runCatching { ctx.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull() ?: "ملف"
    val b = ctx.contentResolver.openInputStream(u)?.use { i -> val o = java.io.ByteArrayOutputStream(); val buf = ByteArray(65536); while (true) { val n = i.read(buf); if (n < 0) break; o.write(buf, 0, n); require(o.size() <= 20 * 1048576) { "الملف أكبر من 20MB" } }; o.toByteArray() }
    return requireNotNull(b) { "تعذّرت قراءة الملف" } to name
}

// ═════ الاستيراد من Excel: الملف ← المطابقة ← المعاينة ← الحفظ ═════
@Composable
fun ImportSheet(app: AppState, kind: Importer.Kind, start: Pair<ByteArray, String>? = null, close: () -> Unit) {
    val p = P; val ctx = LocalContext.current; val toast = LocalToast.current; val scope = rememberCoroutineScope(); val im = app.cloud.importer
    var file by remember { mutableStateOf("") }; var rows by remember { mutableStateOf<List<List<Any>>>(emptyList()) }; var head by remember { mutableIntStateOf(0) }; var map by remember { mutableStateOf<List<String>>(emptyList()) }
    var plan by remember { mutableStateOf<List<Importer.Item>?>(null) }; var update by remember { mutableStateOf(true) }; var accounts by remember { mutableStateOf(false) }; var busy by remember { mutableStateOf(false) }; var err by remember { mutableStateOf("") }
    var prog by remember { mutableStateOf<Triple<Int, Int, String>?>(null) }; val stop = remember { java.util.concurrent.atomic.AtomicBoolean() }; var res by remember { mutableStateOf<Importer.Result?>(null) }; var filter by remember { mutableStateOf("") }; var editMap by remember { mutableStateOf(false) }
    fun job(f: suspend () -> Unit) { busy = true; err = ""; scope.launch { runCatching { f() }.onFailure { err = it.message ?: "تعذّر إكمال العملية" }; busy = false } }
    suspend fun preview() { val pl = withContext(Dispatchers.Default) { im.plan(kind, rows, head, map, update) }; require(pl.isNotEmpty()) { "لا صفوف بيانات تحت العناوين" }; plan = pl; filter = if (pl.any { it.status == "error" }) "error" else "" }
    fun take(get: suspend () -> Pair<ByteArray, String>) = job { val (b, n) = withContext(Dispatchers.IO) { get() }; val r = withContext(Dispatchers.Default) { Table.read(b).first().rows }; file = n; rows = r; head = im.headerRow(kind, r); map = im.autoMap(kind, r[head]); plan = null
        editMap = if (kind == Importer.Kind.Orphans) "nameAr" !in map else im.columns(kind).any { it.req && it.k !in map }; if (!editMap) preview() }
    LaunchedEffect(Unit) { if (start != null) take { start } }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) take { readUri(ctx, u) } }
    fun saveDoc(d: Doc) = scope.launch { runCatching { withContext(Dispatchers.IO) { Docs.xlsx(ctx, d) } }.onSuccess { Files.save(ctx, it, XLSX) }.onFailure { toast.show(it.message ?: "تعذّر إنشاء الملف", "error") } }
    Sheet(true, { if (prog == null || res != null) close() else toast.show("انتظر انتهاء الحفظ أو أوقفه", "warn") }, kind.title) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val r = res; val pl = plan; val g = prog
            when {
                r != null -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { CountBox("حُفظ", r.done, p.ok, Modifier.weight(1f)); CountBox("تعذّر", r.errors.count { it.first > 0 }, p.danger, Modifier.weight(1f)); if (kind == Importer.Kind.Orphans) CountBox("حسابات", r.accounts, p.info, Modifier.weight(1f)) }
                    T("تُرسل السجلات إلى السحابة وحدها في الخلفية.", size = F.f200, color = p.ink2)
                    r.errors.take(10).forEach { T("${if (it.first > 0) "صف ${it.first} · " else ""}${it.second}: ${it.third}", size = F.f200, color = p.danger) }
                    if (r.errors.isNotEmpty() || pl.orEmpty().any { it.status == "error" }) Btn("تنزيل تقرير الأخطاء", { saveDoc(im.errorsDoc(pl.orEmpty(), r)) }, Modifier.fillMaxWidth(), kind = BtnKind.Line, icon = "sheet")
                    Btn("تمام", close, Modifier.fillMaxWidth(), icon = "check")
                }
                g != null -> {
                    T("جارٍ حفظ ${g.third}", weight = FontWeight.Medium); Box(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(p.ink.copy(.07f))) { Box(Modifier.fillMaxHeight().fillMaxWidth(if (g.second > 0) g.first / g.second.toFloat() else 0f).clip(CircleShape).background(p.brand)) }
                    T("${nf(g.first)} من ${nf(g.second)}", color = p.ink2, num = true); Btn("إيقاف", { stop.set(true) }, Modifier.fillMaxWidth(), kind = BtnKind.Line, icon = "x")
                }
                pl != null -> {
                    fun c(s: String) = pl.count { it.status == s }
                    val ready = c("new") + c("update"); val warn = pl.count { it.status != "error" && it.notes.isNotEmpty() }
                    T(file, size = F.f200, color = p.ink2, maxLines = 1)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { CountBox(if (kind == Importer.Kind.Orphans) "جديد" else "جاهز", c("new"), p.ok, Modifier.weight(1f)); if (kind == Importer.Kind.Orphans) CountBox("تحديث", c("update"), p.info, Modifier.weight(1f)); CountBox("أخطاء", c("error"), p.danger, Modifier.weight(1f)) }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) { ChipBtn("الكل ${nf(pl.size)}", filter == "") { filter = "" }; listOf("error" to "أخطاء ${nf(c("error"))}", "warn" to "تنبيهات ${nf(warn)}", "skip" to "تخطٍّ ${nf(c("skip"))}").forEach { (k, l) -> if (!l.endsWith(" 0")) ChipBtn(l, filter == k) { filter = k } } }
                    val miss = im.columns(kind).filter { it.req && it.k !in map }; if (miss.isNotEmpty()) T("أعمدة لم تُوجد في الملف: ${miss.joinToString("، ") { it.l }}. تبقى ناقصة حتى تُكمل.", size = F.f200, color = p.warn)
                    val shown = pl.filter { filter == "" || (if (filter == "warn") it.status != "error" && it.notes.isNotEmpty() else it.status == filter) }
                    ListBox { shown.take(60).forEachIndexed { i, x -> RowItem(x.name.ifEmpty { "صف ${x.row}" }, null, (listOf("صف ${x.row}", if (x.code.isEmpty()) "" else ltr("OR" + x.code)).filter { it.isNotEmpty() } + x.notes).joinToString(" · "), divider = i > 0,
                        trailing = { val (l, t) = when (x.status) { "new" -> (if (kind == Importer.Kind.Orphans) "جديد" else "جاهز") to Tone.Ok; "update" -> "تحديث" to Tone.Info; "skip" -> "تخطٍّ" to Tone.Neutral; else -> "خطأ" to Tone.Bad }; Chip(l, tone = t, minH = 26.dp) }) } }
                    if (shown.size > 60) T("تُعرض أول 60 من ${nf(shown.size)}.", size = F.f100, color = p.ink2)
                    if (kind == Importer.Kind.Orphans) {
                        ListBox { RowItem("تحديث الملفات الموجودة", "refresh", "عند تطابق الرمز أو رقم الهوية", onClick = { update = !update; job { preview() } }, trailing = { Toggle(update) })
                            if (app.cloud.user.value?.role == "admin" && c("new") > 0) RowItem("إنشاء حسابات للجدد", "key", "تحتاج إنترنت وتطيل الحفظ", divider = true, onClick = { accounts = !accounts }, trailing = { Toggle(accounts) }) } }
                    Btn("حفظ ${nf(ready)} ${kind.noun}", { stop.set(false); prog = Triple(0, ready, "السجلات"); scope.launch { val x = withContext(Dispatchers.IO) { im.commit(pl, accounts, stop::get) { d, t, l -> prog = Triple(d, t, l) } }; res = x; org.ghiras.app.data.SyncWorker.now(ctx) } }, Modifier.fillMaxWidth(), icon = "check", enabled = ready > 0 && !busy)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Btn("الأعمدة", { plan = null; editMap = true }, Modifier.weight(1f), kind = BtnKind.Line, icon = "swap"); Btn("ملف آخر", { plan = null; editMap = false; rows = emptyList() }, Modifier.weight(1f), kind = BtnKind.Line, icon = "upload") }
                }
                editMap && rows.isNotEmpty() -> {
                    val cols = im.columns(kind); val miss = cols.filter { it.req && it.k !in map }
                    T("طوبق ${nf(map.count { it.isNotEmpty() })} من ${nf(map.size)} عمود. راجع ما لم يُعرف:", size = F.f200, color = p.ink2)
                    if (miss.isNotEmpty()) T("أعمدة إلزامية ناقصة: ${miss.joinToString("، ") { it.l }}" + if (kind == Importer.Kind.Orphans) " — ستبقى الملفات غير مكتملة." else "", size = F.f200, color = p.warn)
                    map.forEachIndexed { i, k -> val h = Table.text(rows[head].getOrNull(i)).ifEmpty { "عمود ${i + 1}" }; val ex = rows.drop(head + 1).take(3).map { Table.text(it.getOrNull(i)) }.filter { it.isNotEmpty() }.joinToString(" · ").take(40)
                        SelectField(if (ex.isEmpty()) h else "$h ($ex)", k, listOf("" to "تجاهل") + cols.map { it.k to it.l + if (it.req) " *" else "" }) { v -> map = map.mapIndexed { j, o -> if (j == i) v else if (v.isNotEmpty() && o == v) "" else o } } }
                    Btn("معاينة", { job { preview() } }, Modifier.fillMaxWidth(), icon = "search", busy = busy, enabled = map.any { it.isNotEmpty() })
                }
                else -> {
                    T("اختر ملف Excel أو CSV. تراجع النتيجة قبل الحفظ، والصف الخاطئ لا يوقف الباقي.", color = p.ink2)
                    Btn(if (busy) "يقرأ الملف" else "اختيار الملف", { runCatching { pick.launch(arrayOf(XLSX, "text/*", "application/vnd.ms-excel", "application/octet-stream")) }.onFailure { toast.show("لا يوجد تطبيق ملفات", "error") } }, Modifier.fillMaxWidth(), icon = "upload", busy = busy)
                    Btn("تنزيل القالب الجاهز", { saveDoc(im.template(kind)) }, Modifier.fillMaxWidth(), kind = BtnKind.Line, icon = "sheet")
                }
            }
            if (err.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Ic("alert", 18.dp, p.danger, Modifier.padding(top = 2.dp)); T(err, size = F.f200, color = p.danger) }
        }
    }
}
@Composable
private fun CountBox(l: String, n: Int, c: Color, m: Modifier) = Column(m.clip(webShape(16.dp, 5.dp)).background(c.copy(.1f)).padding(horizontal = 12.dp, vertical = 10.dp)) { T(nf(n), size = F.f600, weight = FontWeight.SemiBold, color = c, num = true, lineHeight = F.f600 * 1.2f); T(l, size = F.f100, color = P.ink2, maxLines = 1) }

// ═════ أدوات قائمة الأيتام ═════
fun orphanCard(app: AppState, o: JSONObject): Doc {
    val f = OrphanSchema.FIELDS.filter { !it.sens && !it.fin && it.k != "donorId" && o.optString(it.k).isNotEmpty() }
    return Doc("بطاقة يتيم — ${o.optString("nameAr")}", "${ltr("OR" + o.optString("code"))} · ${OrphanSchema.ageLabel(OrphanSchema.age(o.optString("dob")))}", "",
        listOf("الحالة" to OrphanSchema.optLabel("status", o.optString("status").ifEmpty { "active" }), "الاكتمال" to "${OrphanSchema.pct(o)}%", "المنطقة" to o.optString("region").ifEmpty { "—" }),
        OrphanSchema.SECTIONS.mapNotNull { (k, t, _) -> f.filter { it.sec == k }.takeIf { it.isNotEmpty() }?.let { fs -> Sec(t, listOf(Col("البيان", .35f), Col("القيمة", .65f)), fs.map { x -> listOf(x.l, OrphanSchema.optLabel(x.k, o.optString(x.k))) }) } }, "orphan-OR${o.optString("code")}",
        photo = app.cloud.media.bitmap("${o.optString("id")}:portrait"))
}
private const val PER_FILE = 50
@Composable
fun OrphanTools(app: AppState, open: Boolean, close: () -> Unit, rows: List<JSONObject>, caps: Caps, import: () -> Unit) {
    val ctx = LocalContext.current; val toast = LocalToast.current; val scope = rememberCoroutineScope(); var prog by remember { mutableStateOf("") }
    fun run(f: suspend () -> Unit) { if (prog.isNotEmpty()) return; prog = "…"; scope.launch { runCatching { f() }.onFailure { toast.show(it.message ?: "تعذّر إنشاء الملف", "error") }; prog = "" } }
    Sheet(open, { if (prog.isEmpty()) close() }, "أدوات القائمة") { ListBox {
        if (caps.can("orphans.write")) RowItem("استيراد من Excel", "upload", "إضافة ملفات جديدة أو تحديث الموجودة", onClick = { if (prog.isEmpty()) import() })
        RowItem("بطاقات PDF للجميع", "doc", if (prog.isEmpty() || prog == "…") "${nf(rows.size)} بطاقة للمعروضين الآن، كل $PER_FILE في ملف" else prog, divider = true, onClick = { if (rows.isEmpty()) toast.show("لا أيتام في القائمة", "warn") else run {
            val parts = rows.chunked(PER_FILE); parts.forEachIndexed { i, l -> prog = "ملف ${i + 1} من ${parts.size}"; val f = withContext(Dispatchers.IO) { Docs.pdf(ctx, l.map { orphanCard(app, it) }, "بطاقات الأيتام ${java.time.LocalDate.now()}" + if (parts.size > 1) " - ${i + 1}" else "") }; Files.save(ctx, f, "application/pdf") } } }, trailing = { if (prog.isNotEmpty()) Spinner(P.brandInk, 20.dp) })
        RowItem("القائمة Excel", "sheet", "الأسماء والرموز والتواصل للمعروضين الآن", divider = true, onClick = { run { val d = Doc("قائمة الأيتام", sections = listOf(Sec("الأيتام", listOf(Col("الرمز", .1f), Col("الاسم", .3f), Col("العمر", .12f), Col("الحالة", .12f), Col("المنطقة", .12f), Col("الوصي", .24f), Col("التواصل", .16f), Col("الاكتمال %", .1f, true)),
            rows.map { o -> listOf("OR" + o.optString("code"), o.optString("nameAr"), OrphanSchema.ageShort(OrphanSchema.age(o.optString("dob"))), OrphanSchema.optLabel("status", o.optString("status").ifEmpty { "active" }), o.optString("region"), o.optString("guardianName"), OrphanSchema.fmtPhone(o.optString("contactPhone")), o.optInt("pct")) })), name = "قائمة الأيتام ${java.time.LocalDate.now()}")
            Files.save(ctx, withContext(Dispatchers.IO) { Docs.xlsx(ctx, d) }, XLSX) } })
    } }
}

// ═════ قيمة المساعدة النقدية ═════
class AidMoney(base: String) {
    var amount by mutableStateOf(""); var cur by mutableStateOf(base)
    fun value(t: JSONObject) = amount.toDoubleOrNull().takeIf { Cloud.isCash(t) }
    fun qty(t: JSONObject, q: String) = if (Cloud.isCash(t)) null else q.toDoubleOrNull()
    fun check(t: JSONObject) = require(!Cloud.isCash(t) || value(t) != null) { "أدخل قيمة المساعدة النقدية" }
}
@Composable
fun AidMoneyFields(app: AppState, t: JSONObject?, m: AidMoney) { if (t != null && Cloud.isCash(t)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Field("القيمة *", m.amount, { m.amount = it.filter { c -> c.isDigit() || c == '.' }.take(10) }, Modifier.weight(1.4f), ltr = true, keyboard = KeyboardType.Decimal)
    Box(Modifier.weight(1f)) { SelectField("العملة", m.cur, app.cloud.finance.currencies().map { it.first to it.first }) { if (it.isNotEmpty()) m.cur = it } } } }

// ═════ اختيار صورة بالكاميرا أو المعرض ═════
@Composable
private fun rememberPhoto(onPhoto: (Bitmap) -> Unit): Pair<() -> Unit, () -> Unit> {
    val ctx = LocalContext.current; val toast = LocalToast.current; val scope = rememberCoroutineScope(); var shot by rememberSaveable { mutableStateOf("") }; val cb by rememberUpdatedState(onPhoto)
    fun load(u: Uri, after: () -> Unit = {}) = scope.launch { val b = withContext(Dispatchers.IO) { runCatching { decodeUri(ctx, u) }.getOrNull() }; after(); if (b == null) toast.show("تعذّرت قراءة الصورة", "error") else cb(b) }
    val gal = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { if (it != null) load(it) }
    val cam = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> val f = File(shot); if (ok && f.length() > 0) load(Uri.fromFile(f)) { f.delete() } else f.delete() }
    return Pair({ val f = File(File(ctx.cacheDir, "in").apply { mkdirs() }, "shot-${System.currentTimeMillis()}.jpg"); shot = f.path; runCatching { cam.launch(Files.uriFor(ctx, f)) }.onFailure { toast.show("لا توجد كاميرا متاحة", "error") } },
        { gal.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
}
@Composable
fun InvoiceSlot(app: AppState, saved: String, cur: String?, on: (String) -> Unit) {
    val p = P; val toast = LocalToast.current; val scope = rememberCoroutineScope(); var busy by remember { mutableStateOf(false) }; var fresh by remember { mutableStateOf<ImageBitmap?>(null) }; var view by remember { mutableStateOf(false) }; val id = cur ?: saved
    val (cam, gal) = rememberPhoto { b -> busy = true; scope.launch { runCatching { withContext(Dispatchers.IO) { val (x, w, h) = Media.compress(b, "invoice"); app.cloud.media.putInvoice(x, w, h) } }.onSuccess { fresh = b.asImageBitmap(); on(it) }.onFailure { toast.show(it.message ?: "تعذّر حفظ الفاتورة", "error") }; busy = false } }
    Row(Modifier.fillMaxWidth().clip(webShape(18.dp, 6.dp)).background(p.card2).padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val f = fresh; if (f != null) Image(f, null, Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop) else TypeIc("receipt")
        Column(Modifier.weight(1f)) { T("صورة الفاتورة", weight = FontWeight.Medium); T(if (busy) "تُضغط وتُشفّر" else if (id.isNotEmpty()) "مرفقة" else "اختياري", size = F.f100, color = p.ink2) }
        if (busy) Spinner(p.brandInk, 22.dp) else { if (id.isNotEmpty()) SquareBtn("eye", { view = true }, "عرض الفاتورة"); SquareBtn("camera", cam, "تصوير الفاتورة"); SquareBtn("image", gal, "من المعرض") }
    }
    Sheet(view, { view = false }, "الفاتورة") { val bm by produceState<ImageBitmap?>(null, id) { value = withContext(Dispatchers.IO) { runCatching { app.cloud.fetchMedia(id) }; app.cloud.media.bitmap(id)?.asImageBitmap() } }
        Box(Modifier.fillMaxWidth().heightIn(min = 200.dp).clip(RoundedCornerShape(18.dp)).background(p.card2), Alignment.Center) { val b = bm; if (b != null) Image(b, "صورة الفاتورة", Modifier.fillMaxWidth(), contentScale = ContentScale.Fit) else T("تظهر الصورة عند توفر الاتصال", Modifier.padding(20.dp), color = p.ink2) } }
}
@Composable
fun BensSlot(app: AppState, cur: JSONObject?, on: (JSONObject) -> Unit) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope(); val toast = LocalToast.current; var busy by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) { busy = true; scope.launch { runCatching { withContext(Dispatchers.IO) { val (b, n) = readUri(ctx, u); app.cloud.importer.beneficiaries(b, n) } }.onSuccess(on).onFailure { toast.show(it.message ?: "تعذّرت قراءة الكشف", "error") }; busy = false } } }
    ListBox { RowItem("كشف المستفيدين", "sheet", cur?.let { "${it.optString("file")} · ${nf(it.optInt("count"))} مستفيد" } ?: "ملف Excel أو CSV، اختياري. يُحسب العدد منه", onClick = { runCatching { pick.launch(arrayOf(XLSX, "text/*", "application/vnd.ms-excel", "application/octet-stream")) } }, trailing = { if (busy) Spinner(P.brandInk, 20.dp) else Ic("upload", 20.dp, P.ink2) }) }
}

// ═════ الترويسات ═════
private fun hex(s: String) = Color(android.graphics.Color.parseColor(s))
@Composable
private fun LhPreview(org: String, tag: String, contact: String, c: (String) -> Color, logo: ImageBitmap?) {
    Column(Modifier.fillMaxWidth().clip(webShape(18.dp, 6.dp)).background(c("soft")).border(1.dp, P.line, webShape(18.dp, 6.dp))) {
        Box(Modifier.fillMaxWidth().height(5.dp).background(Brush.horizontalGradient(listOf(c("primary"), c("accent"), c("gold")))))
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(Color.White), Alignment.Center) { if (logo != null) Image(logo, null, Modifier.size(40.dp), contentScale = ContentScale.Fit) else T(org.trim().take(1).ifEmpty { "؟" }, size = F.f500, weight = FontWeight.Bold, color = c("primary")) }
            Column(Modifier.weight(1f)) { T(org.ifEmpty { "اسم الجهة" }, size = F.f400, weight = FontWeight.SemiBold, color = c("primary"), maxLines = 1); if (tag.isNotEmpty()) T(tag, size = F.f100, color = Color(0xFF4F5C53), maxLines = 1); if (contact.isNotEmpty()) T(contact, size = F.f100, color = Color(0xFF4F5C53), maxLines = 1) }
        }
    }
}
@Composable
fun LetterheadSection(app: AppState) {
    val sync by app.cloud.state.collectAsState(); val lh = app.cloud.letterheads; val all = remember(sync.rev) { lh.all() }; var edit by remember { mutableStateOf<JSONObject?>(null) }
    SecHeader("ترويسات المستندات")
    T("تظهر أعلى كل PDF، مع الختم والتوقيع في الإيصالات.", size = F.f200, color = P.ink2)
    all.forEach { l -> val logo = remember(l.optString("_hlc")) { Letterheads.image(l.optString("logo"))?.asImageBitmap() }
        Column(Modifier.fillMaxWidth().pressable({ edit = l }, .985f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LhPreview(l.optString("org").ifEmpty { l.optString("name") }, l.optString("tagline").ifEmpty { l.optString("orgEn") }, Letterheads.list(l, "phones").joinToString(" · ") { ltr(it) }, { hex(Letterheads.color(l, it)) }, logo)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { T(l.optString("name"), Modifier.weight(1f), size = F.f200, weight = FontWeight.Medium, maxLines = 1); if (lh.isDefault(l)) Chip("المستخدمة الآن", tone = Tone.Ok, minH = 26.dp) } } }
    Btn("ترويسة جديدة", { edit = JSONObject() }, kind = BtnKind.Line, icon = "plus", small = true)
    edit?.let { LetterheadSheet(app, it, all.size) { edit = null } }
}
private val SWATCH = listOf("#12301f", "#0f5132", "#0e4a5c", "#1f3a68", "#5a2a3c", "#3b3a36", "#6bb144", "#1f9a55", "#2a8c9c", "#e9b45a", "#c8102e", "#f4f9ee")
@Composable
private fun LetterheadSheet(app: AppState, l: JSONObject, count: Int, close: () -> Unit) {
    val p = P; val toast = LocalToast.current; val scope = rememberCoroutineScope(); val lh = app.cloud.letterheads; val id = l.optString("id").ifEmpty { null }; var busy by remember { mutableStateOf(false) }; var which by remember { mutableStateOf("primary") }
    val v = remember { mutableStateMapOf<String, String>().apply { for (k in listOf("name", "org", "orgEn", "tagline", "email", "website", "address")) put(k, l.optString(k)); put("phones", Letterheads.list(l, "phones").joinToString("، ")); put("socials", Letterheads.list(l, "socials").joinToString("\n")) } }
    val col = remember { mutableStateMapOf<String, String>().apply { Letterheads.COLORS.keys.forEach { put(it, Letterheads.color(l, it)) } } }; var logo by remember { mutableStateOf(l.optString("logo")) }; val lb = remember(logo) { Letterheads.image(logo)?.asImageBitmap() }
    val (_, gal) = rememberPhoto { b -> scope.launch { logo = withContext(Dispatchers.Default) { Letterheads.logo(b) } } }
    fun act(msg: String, f: () -> Unit) { busy = true; scope.launch { runCatching { withContext(Dispatchers.IO) { f() } }.onSuccess { toast.show(msg); close() }.onFailure { toast.show(it.message ?: "تعذّر الحفظ", "error") }; busy = false } }
    Sheet(true, close, if (id == null) "ترويسة جديدة" else "تعديل الترويسة") { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        LhPreview(v["org"]!!, v["tagline"]!!.ifEmpty { v["orgEn"]!! }, Letterheads.lines(v["phones"]!!).joinToString(" · ") { ltr(it) }, { hex(col.getValue(it)) }, lb)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Btn(if (logo.isEmpty()) "رفع الشعار" else "استبدال الشعار", gal, Modifier.weight(1f), kind = BtnKind.Line, icon = "image", small = true); if (logo.isNotEmpty()) SquareBtn("x", { logo = "" }, "إزالة الشعار") }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) { Letterheads.COLORS.forEach { (k, n) -> ChipBtn("لون $n", which == k) { which = k } } }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) { SWATCH.forEach { h -> val on = col[which].equals(h, true); Box(Modifier.size(48.dp).pressable({ col[which] = h }, .9f, shape = CircleShape).semanticsLabel("لون $h"), Alignment.Center) { Box(Modifier.size(36.dp).clip(CircleShape).background(hex(h)).border(if (on) 3.dp else 1.dp, if (on) p.brand else p.line, CircleShape)) } } }
        Field("اسم القالب *", v["name"]!!, { v["name"] = it.take(40) }); Field("اسم الجهة *", v["org"]!!, { v["org"] = it.take(60) }); Field("الشعار النصي", v["tagline"]!!, { v["tagline"] = it.take(80) }); Field("الاسم بالإنجليزية", v["orgEn"]!!, { v["orgEn"] = it.take(60) }, ltr = true)
        Field("الهواتف (بينها فاصلة)", v["phones"]!!, { v["phones"] = it.take(80) }, ltr = true); Field("البريد", v["email"]!!, { v["email"] = it.take(80) }, ltr = true, keyboard = KeyboardType.Email); Field("الموقع (https://…)", v["website"]!!, { v["website"] = it.take(100) }, ltr = true, keyboard = KeyboardType.Uri); Field("العنوان", v["address"]!!, { v["address"] = it.take(100) })
        Btn("حفظ الترويسة", { val m = v.toMap(); val c = col.toMap(); act("حُفظت الترويسة") { lh.save(id, m, c, logo) } }, Modifier.fillMaxWidth(), icon = "check", busy = busy)
        if (id != null && !lh.isDefault(l)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Btn("استعملها في المستندات", { act("تُستعمل الآن في المستندات") { lh.setDefault(id) } }, Modifier.weight(1f), kind = BtnKind.Line)
            if (l.optInt("builtIn") != 1 && !l.optBoolean("builtIn") && count > 1) SquareBtn("trash", { act("نُقلت إلى سلة المحذوفات") { app.cloud.repo.remove("letterheads", id) } }, "حذف الترويسة") }
    } }
}
