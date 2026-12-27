package org.ghiras.app.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.ghiras.app.data.Finance
import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth

// الكفالات: سجل شهري لا يُستبدل (مراجعات)، بنفس حالات الموقع وعملاته وأسعار صرفه
private val SP_TONE = mapOf("received" to Tone.Ok, "pending" to Tone.Warn, "review" to Tone.Info, "notArrived" to Tone.Bad)
fun spLabel(k: String) = Finance.SP_LABEL[k] ?: "بلا سجل"
fun methodLabel(k: String) = Finance.METHODS.firstOrNull { it.first == k }?.second ?: ""

@Composable
fun SponsorshipsScreen(app: AppState, caps: Caps) {
    val canW = caps.can("finance.write")
    var tab by remember { mutableStateOf("month") }
    var month by remember { mutableStateOf(YearMonth.now().toString()) }; var imp by remember { mutableStateOf(false) }
    if (imp) ImportSheet(app, org.ghiras.app.data.Importer.Kind.Sponsor) { imp = false }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp).padding(top = 8.dp).rise(0), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Tabs(listOf("month" to "الشهر", "fx" to "العملات"), tab, { tab = it })
            if (tab == "month") Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { Box(Modifier.weight(1f)) { MonthSwitch(month) { month = it } }; if (canW) SquareBtn("sheet", { imp = true }, "استيراد كفالات من Excel") }
        }
        when (tab) {
            "month" -> SpMonth(app, caps, month, canW)
            else -> FxPanel(app, canW)
        }
    }
}

@Composable
fun MonthSwitch(m: String, on: (String) -> Unit) {
    val p = P; val ym = YearMonth.parse(m); val now = YearMonth.now()
    Row(Modifier.fillMaxWidth().webSurface(webShape(20.dp, 6.dp)).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
        SquareBtn("chev", { on(ym.minusMonths(1).toString()) }, "الشهر السابق")
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            T(monthName(m), size = F.f400, weight = FontWeight.SemiBold, num = true)
            if (ym != now) T("العودة للشهر الحالي", Modifier.clickable { on(now.toString()) }, size = F.f100, color = p.brandInk) else T("الشهر الحالي", size = F.f100, color = p.ink3)
        }
        Box(Modifier.graphicsLayer { rotationZ = 180f }) { SquareBtn("chev", { if (ym < now) on(ym.plusMonths(1).toString()) }, "الشهر التالي", tint = if (ym < now) p.ink2 else p.ink3) }
    }
}

@Composable
private fun SpMonth(app: AppState, caps: Caps, month: String, canW: Boolean) {
    val p = P; val fin = app.cloud.finance; val sync by app.cloud.state.collectAsState(); val toast = LocalToast.current; val scope = rememberCoroutineScope()
    var q by remember { mutableStateOf("") }; var f by remember { mutableStateOf("all") }
    var data by remember { mutableStateOf<Pair<List<Pair<JSONObject, JSONObject?>>, Map<String, String>>?>(null) }
    var open by remember { mutableStateOf<String?>(null) }
    var pick by remember(month) { mutableStateOf(false) }; val sel = remember(month) { mutableStateListOf<String>() }
    LaunchedEffect(sync.rev, month) {
        data = withContext(Dispatchers.Default) {
            val recs = fin.monthRecords(month); val st = app.cloud.store
            val os = st.list("orphans").filter { it.optInt("_del") != 1 }.sortedBy { it.optString("code").toIntOrNull() ?: Int.MAX_VALUE }
            os.map { it to recs[it.optString("id")] } to st.list("donors").associate { it.optString("id") to it.optString("name") }
        }
    }
    val all = data?.first
    val by = remember(all) { Finance.SP_KEYS.associateWith { k -> all.orEmpty().mapNotNull { it.second }.filter { Finance.status(it.optString("status")) == k } } }
    val rows = remember(all, q, f) {
        all?.filter { (o, s) ->
            val k = s?.let { Finance.status(it.optString("status")) }
            (f == "all" || (f == "none" && s == null) || k == f) && (q.isBlank() || listOf(o.optString("nameAr"), o.optString("code"), "or" + o.optString("code"), data!!.second[s?.optString("donorId")].orEmpty()).any { it.contains(q.trim(), true) })
        }
    }
    val B = fin.base
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 120.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // بطاقات الحالات (.fin-kpis)
                Row(Modifier.fillMaxWidth().rise(1), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (k in listOf("received", "pending")) { val t = fin.totals(by[k].orEmpty())
                        FinStat(spLabel(k), nf(by[k]?.size ?: 0), if (t.base > 0) money(t.base, B) + if (k == "received" && t.net != t.base) " · صافي ${money(t.net, B)}" else "" else unrated(t.unrated), toneColor(SP_TONE.getValue(k)), f == k, Modifier.weight(1f)) { f = if (f == k) "all" else k }
                    }
                }
                Column(Modifier.fillMaxWidth().webSurface(webShape(22.dp, 6.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SearchBox(q, { q = it }, "الاسم أو الرمز أو المتبرع")
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ChipBtn("الكل ${nf(all?.size ?: 0)}", f == "all") { f = "all" }
                        Finance.SP_KEYS.forEach { k -> val n = by[k]?.size ?: 0; if (n > 0) ChipBtn("${spLabel(k)} ${nf(n)}", f == k) { f = k } }
                        ChipBtn("بلا سجل ${nf(all?.count { it.second == null } ?: 0)}", f == "none") { f = "none" }
                    }
                    if (canW) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        T(if (pick) "${nf(sel.size)} محدد" else "تسجيل جماعي للمستلمة", Modifier.weight(1f), size = F.f200, color = p.ink2)
                        if (pick) { Btn("إلغاء", { pick = false; sel.clear() }, kind = BtnKind.Line, small = true)
                            Btn("تسجيل كمستلمة", {
                                scope.launch {
                                    val (ok, bad) = withContext(Dispatchers.Default) { batchReceive(app, month, sel.toList()) }
                                    toast.show("سُجّل ${nf(ok)}" + if (bad.isNotEmpty()) " · تعذّر ${nf(bad.size)}: ${bad.first()}" else "", if (bad.isEmpty()) "ok" else "warn"); pick = false; sel.clear()
                                    launch(Dispatchers.IO) { runCatching { app.cloud.sync() } }
                                }
                            }, icon = "check", small = true, enabled = sel.isNotEmpty())
                        } else Btn("تحديد", { pick = true; sel.addAll(fin.rows(month).filter { it.rec == null && it.amount != null }.map { it.o.optString("id") }) }, kind = BtnKind.Line, icon = "sheet", small = true)
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
        }
        val r = rows
        when {
            r == null -> items(5) { Skel(Modifier.fillMaxWidth().height(68.dp).padding(vertical = 4.dp)) }
            r.isEmpty() -> item { EmptyCard("sponsor", if (all.isNullOrEmpty()) "لا أيتام بعد" else "لا نتائج", if (all.isNullOrEmpty()) "أضف الأيتام أولاً ثم سجّل كفالاتهم الشهرية." else "غيّر المرشح أو كلمة البحث.") }
            else -> items(r, key = { it.first.optString("id") }) { (o, s) ->
                val id = o.optString("id")
                SpRow(o, s, data!!.second[s?.optString("donorId")].orEmpty(), r.first().first === o, r.last().first === o, if (pick) sel.contains(id) else null) {
                    if (pick) { if (sel.contains(id)) sel.remove(id) else sel.add(id) } else open = id
                }
            }
        }
    }
    open?.let { oid -> SpSheet(app, oid, month, canW) { open = null } }
}

// خلية حالة مدمجة (.fk): شريط لوني جانبي، العدد والمبلغ في سطرين
@Composable
private fun FinStat(label: String, n: String, sub: String, tone: androidx.compose.ui.graphics.Color, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val p = P; val shape = webShape(20.dp, 6.dp)
    Row(modifier.webSurface(shape).border(1.dp, if (on) tone.copy(.6f) else p.line, shape).pressable(onClick, shape = shape).padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(4.dp, 40.dp).clip(CircleShape).background(tone))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) { T(n, size = F.f600, weight = FontWeight.SemiBold, num = true, lineHeight = F.f600 * 1.1f); T(label, size = F.f200, color = p.ink2) }
            T(sub, size = F.f100, color = p.ink2, num = true, maxLines = 1)
        }
    }
}

private fun unrated(u: Map<String, Double>) = if (u.isEmpty()) "—" else u.entries.joinToString(" + ") { money(it.value, it.key) } + " بلا سعر"

// تسجيل جماعي: صفوف الشهر التي بلا سجل تأخذ قيمها الافتراضية من رابط الكفالة أو ملف اليتيم
fun batchReceive(app: AppState, month: String, ids: List<String>): Pair<Int, List<String>> {
    val fin = app.cloud.finance; val rows = fin.rows(month).associateBy { it.o.optString("id") }
    val d = minOf(YearMonth.parse(month).atEndOfMonth(), LocalDate.now()).toString(); var ok = 0; val bad = ArrayList<String>()
    for (id in ids) { val r = rows[id]
        runCatching { fin.record(id, month, "received", r?.amount ?: throw IllegalArgumentException("لا مبلغ افتراضي"), r.currency, d, fin.fee.takeIf { r.currency != fin.base } ?: 0.0, r.donorId, r.method, "", "") }
            .onSuccess { ok++ }.onFailure { bad += "OR${r?.o?.optString("code")} ${it.message}" }
    }
    return ok to bad
}

@Composable
private fun SpRow(o: JSONObject, s: JSONObject?, donor: String, first: Boolean, last: Boolean, picked: Boolean?, onClick: () -> Unit) {
    val p = P; val r = 24.dp; val k = s?.let { Finance.status(it.optString("status")) }
    val shape = RoundedCornerShape(topStart = if (first) r else 0.dp, topEnd = if (first) 6.dp else 0.dp, bottomStart = if (last) r else 0.dp, bottomEnd = if (last) r else 0.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(if (picked == true) p.brand.copy(.08f) else p.card).border(1.dp, p.line, shape).clickable(onClick = onClick).heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (picked != null) Box(Modifier.size(24.dp).clip(RoundedCornerShape(7.dp)).background(if (picked) p.primary else p.ink.copy(.08f)), Alignment.Center) { if (picked) Ic("check", 16.dp, p.onPrimary) }
        PortraitRing(o, 44.dp, showPct = false)
        Column(Modifier.weight(1f)) {
            T(o.optString("nameAr").ifEmpty { "—" }, weight = FontWeight.SemiBold, maxLines = 1)
            T(listOfNotNull("OR${o.optString("code")}", donor.ifEmpty { null }, s?.optString("method")?.let(::methodLabel)?.ifEmpty { null }, s?.optInt("rev")?.takeIf { it > 1 }?.let { "مراجعة $it" }).joinToString(" · "), size = F.f100, color = p.ink2, maxLines = 1)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (s != null) T(money(s.optDouble("amount"), s.optString("currency")), weight = FontWeight.SemiBold, num = true)
            Chip(spLabel(k ?: ""), tone = k?.let { SP_TONE[it] } ?: Tone.Neutral, minH = 24.dp)
        }
    }
}

// ورقة سجل الشهر: النموذج + تاريخ المراجعات
@Composable
private fun SpSheet(app: AppState, oid: String, month: String, canW: Boolean, close: () -> Unit) {
    val p = P; val fin = app.cloud.finance; val st = app.cloud.store; val toast = LocalToast.current; val scope = rememberCoroutineScope(); val ctx = LocalContext.current
    val o = remember(oid) { st.get("orphans", oid) } ?: return
    val hist = remember(oid, month) { st.list("sponsorships").filter { it.optString("orphanId") == oid && it.optString("month") == month }.sortedByDescending { it.optInt("rev") } }
    val cur = hist.firstOrNull(); val def = remember(oid, month) { fin.rows(month).firstOrNull { it.o.optString("id") == oid } }
    var status by remember { mutableStateOf(cur?.let { Finance.status(it.optString("status")) } ?: "received") }
    var amount by remember { mutableStateOf(cur?.optDouble("amount")?.let(::plain) ?: def?.amount?.let(::plain).orEmpty()) }
    var currency by remember { mutableStateOf(cur?.optString("currency")?.ifEmpty { null } ?: def?.currency ?: "USD") }
    var date by remember { mutableStateOf(cur?.optString("receivedDate").orEmpty().ifEmpty { if (cur == null) minOf(YearMonth.parse(month).atEndOfMonth(), LocalDate.now()).toString() else "" }) }
    var fee by remember { mutableStateOf(cur?.optDouble("fee")?.let(::plain) ?: plain(fin.fee)) }
    var donor by remember { mutableStateOf(cur?.optString("donorId") ?: def?.donorId.orEmpty()) }
    var method by remember { mutableStateOf(cur?.optString("method") ?: def?.method.orEmpty()) }
    var txn by remember { mutableStateOf(cur?.optString("txnNo").orEmpty()) }; var note by remember { mutableStateOf(cur?.optString("note").orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    val conv = fin.convert(JSONObject().put("amount", amount.toDoubleOrNull() ?: Double.NaN).put("currency", currency).put("receivedDate", date).put("month", month).put("fee", fee.toDoubleOrNull() ?: 0.0))
    Sheet(true, close, "${o.optString("nameAr")} · ${monthName(month)}") {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!canW) {
                if (cur == null) EmptyCard("sponsor", "لا سجل لهذا الشهر", "لم تُسجّل كفالة هذا الشهر بعد.")
                else KvCard("sponsor", "سجل الشهر", listOf("الحالة" to spLabel(Finance.status(cur.optString("status"))), "المبلغ" to money(cur.optDouble("amount"), cur.optString("currency")), "تاريخ الاستلام" to cur.optString("receivedDate").ifEmpty { "—" }, "الطريقة" to methodLabel(cur.optString("method")).ifEmpty { "—" }))
            } else {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) { Finance.SP_KEYS.forEach { k -> ChipBtn(spLabel(k), status == k) { status = k } } }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field("المبلغ", amount, { amount = it.filter { c -> c.isDigit() || c == '.' }.take(12) }, Modifier.weight(1.4f), ltr = true, keyboard = KeyboardType.Decimal)
                    Box(Modifier.weight(1f)) { SelectField("العملة", currency, fin.currencies().map { it.first to it.first }) { if (it.isNotEmpty()) currency = it } }
                }
                SelectLike("تاريخ الاستلام" + if (status == "received") " *" else "", date, "calendar") {
                    val d = runCatching { LocalDate.parse(date) }.getOrDefault(LocalDate.now())
                    DatePickerDialog(ctx, { _, y, m, dd -> date = LocalDate.of(y, m + 1, dd).toString() }, d.year, d.monthValue - 1, d.dayOfMonth).apply { datePicker.maxDate = System.currentTimeMillis() }.show()
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) { SelectField("الطريقة", method, Finance.METHODS) { method = it } }
                    Field("العمولة (${fin.base})", fee, { fee = it.filter { c -> c.isDigit() || c == '.' }.take(8) }, Modifier.weight(1f), ltr = true, keyboard = KeyboardType.Decimal)
                }
                SelectField("المتبرع", donor, st.list("donors").filter { it.optInt("_del") != 1 }.sortedBy { it.optString("name") }.map { it.optString("id") to it.optString("name") }) { donor = it }
                Field("رقم العملية", txn, { txn = it.take(60) }, ltr = true)
                Field("ملاحظة", note, { note = it.take(300) })
                if (conv != null) Row(Modifier.fillMaxWidth().clip(webShape(14.dp, 4.dp)).background(p.card2).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Ic("swap", 18.dp, p.ink2)
                    T(if (conv.rated) "المعادل ${money(conv.value, fin.base)} · الصافي ${money(conv.net, fin.base)} · سعر ${conv.rate} (${conv.rateDate})" else "لا سعر صرف لـ $currency حتى هذا التاريخ؛ يظهر بعملته", size = F.f100, color = p.ink2, num = true)
                }
                Btn(if (cur == null) "حفظ سجل الشهر" else "حفظ مراجعة ${nf(cur.optInt("rev") + 1)}", {
                    busy = true
                    scope.launch {
                        runCatching { withContext(Dispatchers.Default) { fin.record(oid, month, status, amount.toDoubleOrNull(), currency, date, fee.toDoubleOrNull(), donor, method, txn, note) } }
                            .onSuccess { toast.show("حُفظ سجل الكفالة"); close(); launch(Dispatchers.IO) { runCatching { app.cloud.sync() } } }
                            .onFailure { toast.show(it.message ?: "تعذّر الحفظ", "error") }
                        busy = false
                    }
                }, Modifier.fillMaxWidth(), icon = "check", busy = busy)
            }
            if (cur != null && Finance.status(cur.optString("status")) == "received") {
                T("إيصال الاستلام", size = F.f300, weight = FontWeight.Medium)
                ExportBar(seal = true) { org.ghiras.app.core.Doc("إيصال استلام كفالة", "${o.optString("nameAr")} · OR${o.optString("code")} · ${monthName(month)}", "",
                    listOf("المبلغ" to money(cur.optDouble("amount"), cur.optString("currency")), "تاريخ الاستلام" to cur.optString("receivedDate"), "الطريقة" to methodLabel(cur.optString("method")).ifEmpty { "—" }, "رقم العملية" to cur.optString("txnNo").ifEmpty { "—" }),
                    listOf(org.ghiras.app.core.Sec("التفاصيل", listOf(org.ghiras.app.core.Col("البند", .4f), org.ghiras.app.core.Col("القيمة", .6f)), listOfNotNull(
                        listOf("اليتيم", o.optString("nameAr")), listOf("الرمز", "OR" + o.optString("code")), listOf("الشهر", monthName(month)),
                        st.get("donors", cur.optString("donorId"))?.let { listOf("المتبرع", it.optString("name")) }, cur.optDouble("amountBase").takeIf { !it.isNaN() }?.let { listOf("المعادل", money(it, fin.base)) },
                        cur.optDouble("netBase").takeIf { !it.isNaN() }?.let { listOf("الصافي بعد العمولة", money(it, fin.base)) }, listOf("سجّله", cur.optJSONObject("recordedBy")?.optString("name").orEmpty())))),
                    "receipt-OR${o.optString("code")}-$month") }
            }
            if (hist.isNotEmpty()) {
                T("المراجعات", size = F.f300, weight = FontWeight.Medium)
                ListBox { hist.forEachIndexed { i, h -> RowItem("مراجعة ${nf(h.optInt("rev"))} · ${spLabel(Finance.status(h.optString("status")))}", "history", "${money(h.optDouble("amount"), h.optString("currency"))} · ${h.optJSONObject("recordedBy")?.optString("name").orEmpty()}", divider = i > 0) } }
            }
        }
    }
}

fun plain(v: Double) = if (v.isNaN()) "" else if (v % 1.0 == 0.0) v.toLong().toString() else v.toString()

// ── العملات وأسعار الصرف ──
@Composable
private fun FxPanel(app: AppState, canW: Boolean) {
    val p = P; val fin = app.cloud.finance; val sync by app.cloud.state.collectAsState(); val toast = LocalToast.current
    val curs = remember(sync.rev) { fin.currencies() }; val B = fin.base
    var add by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().verticalScrollable().padding(horizontal = 16.dp).padding(top = 12.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth().webSurface(webShape(24.dp, 6.dp)).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            TypeIc("swap")
            Column(Modifier.weight(1f)) {
                T("العملة الأساسية: ${curs.firstOrNull { it.first == B }?.second ?: B} ${CUR_SYM[B] ?: ""}", weight = FontWeight.SemiBold)
                T("تُوحَّد الإجماليات بها للمبالغ التي لها سعر صرف مؤرّخ حتى تاريخ استلامها؛ الباقي يظهر بعملته.", size = F.f100, color = p.ink2)
                T("عمولة التحويل الافتراضية: ${money(fin.fee, B)}", size = F.f100, color = p.ink2, num = true)
            }
        }
        SecHeader("العملات وأسعارها")
        for ((code, name) in curs.filter { it.first != B }) {
            val r = remember(sync.rev, code) { fin.rateFor(code) }
            Row(Modifier.fillMaxWidth().webSurface(webShape(22.dp, 6.dp)).padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(p.brand.copy(.12f)), Alignment.Center) { T(CUR_SYM[code] ?: code, weight = FontWeight.Bold, color = p.brandInk) }
                Column(Modifier.weight(1f)) {
                    T("$name $code", weight = FontWeight.Medium)
                    T(r?.let { "1 $code = ${it.rate} $B · منذ ${it.date}" } ?: "لا سعر بعد؛ مبالغها لا تدخل الإجماليات الموحّدة", size = F.f100, color = if (r == null) p.warn else p.ink2, num = r != null)
                }
                if (canW) Btn("سعر", { add = code }, kind = BtnKind.Line, icon = "plus", small = true)
            }
        }
    }
    add?.let { code ->
        var rate by remember(code) { mutableStateOf("") }; var date by remember(code) { mutableStateOf(LocalDate.now().toString()) }
        Sheet(true, { add = null }, "سعر $code مقابل $B") {
            Field("1 $code = ؟ $B", rate, { rate = it.filter { c -> c.isDigit() || c == '.' }.take(10) }, ltr = true, keyboard = KeyboardType.Decimal)
            Spacer(Modifier.height(12.dp)); Field("التاريخ (YYYY-MM-DD)", date, { date = it.take(10) }, ltr = true)
            Spacer(Modifier.height(16.dp))
            Btn("حفظ السعر", {
                runCatching { fin.addRate("$code/$B", rate.toDouble(), date) }.onSuccess { toast.show("حُفظ السعر"); add = null }.onFailure { toast.show(it.message ?: "سعر غير صالح", "error") }
            }, Modifier.fillMaxWidth(), icon = "check", enabled = rate.toDoubleOrNull() != null)
        }
    }
}

@Composable
fun Modifier.verticalScrollable() = this.then(Modifier.verticalScroll(rememberScrollState()))
