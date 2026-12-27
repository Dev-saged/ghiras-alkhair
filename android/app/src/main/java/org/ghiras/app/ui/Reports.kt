package org.ghiras.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.ghiras.app.Files
import org.ghiras.app.core.Col
import org.ghiras.app.core.Doc
import org.ghiras.app.core.Docs
import org.ghiras.app.core.Sec
import org.ghiras.app.data.Analytics
import org.ghiras.app.data.Finance
import org.ghiras.app.data.OrphanSchema
import org.ghiras.app.data.QueryParser
import org.json.JSONObject
import java.time.YearMonth

// التقارير (٣٧): نفس القائمة، والاستعلام الذكي، والتصدير PDF/Excel
private val REPORTS = listOf(Triple("stats", "الإحصاءات", "reports"), Triple("missing", "لم يستلم", "alert"), Triple("overdue", "المتأخرون", "history"), Triple("top", "الأعلى", "spark"), Triple("statement", "كشف حساب", "receipt"), Triple("alerts", "التنبيهات", "shield"), Triple("activity", "النشاط", "history"))
private val SAMPLES = listOf("من لم يستلم هذا الشهر في خانيونس", "المتأخرون أكثر من شهرين", "أعلى 10 أيتام كفالة آخر 6 أشهر", "أعلى 5 متبرعين آخر 12 شهراً", "يتيمات الأبوين أقل من 10 سنوات", "بدون صورة", "تعارض في البيانات")

@Composable
fun ExportBar(seal: Boolean = false, doc: () -> Doc) {
    val ctx = LocalContext.current; val toast = LocalToast.current; val scope = rememberCoroutineScope()
    fun go(pdf: Boolean, share: Boolean) = scope.launch {
        runCatching { withContext(Dispatchers.IO) { val d = doc().copy(seal = seal); if (pdf) Docs.pdf(ctx, d) else Docs.xlsx(ctx, d) } }.onSuccess { f ->
            val mime = if (pdf) "application/pdf" else "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            if (share) Files.share(ctx, f, mime) else Files.save(ctx, f, mime)
        }.onFailure { toast.show(it.message ?: "تعذّر إنشاء الملف", "error") }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Btn("PDF", { go(true, false) }, kind = BtnKind.Line, icon = "doc", small = true)
        Btn("Excel", { go(false, false) }, kind = BtnKind.Line, icon = "sheet", small = true)
        Btn("مشاركة", { go(true, true) }, kind = BtnKind.Ghost, icon = "share", small = true)
    }
}

@Composable
fun ReportsScreen(app: AppState, caps: Caps) {
    val p = P; val sync by app.cloud.state.collectAsState(); val an = app.cloud.analytics; val fin = app.cloud.finance
    var type by remember { mutableStateOf("stats") }; var preset by remember { mutableStateOf(6) }; var region by remember { mutableStateOf("") }
    var fx by remember { mutableStateOf(Analytics.Filter()) }; var range by remember { mutableStateOf<Analytics.Range?>(null) }
    var over by remember { mutableStateOf(2) }; var topN by remember { mutableStateOf(10) }; var metric by remember { mutableStateOf("sponsorship") }; var target by remember { mutableStateOf("orphans") }
    var alertK by remember { mutableStateOf("") }; var subject by remember { mutableStateOf("") }; var q by remember { mutableStateOf("") }
    var S by remember { mutableStateOf<Analytics.Snap?>(null) }
    LaunchedEffect(sync.rev) { S = withContext(Dispatchers.Default) { an.load(caps::can) } }
    val R = range ?: Analytics.preset(preset); val flt = fx.copy(region = region); val B = fin.base
    fun ask(text: String) {
        val r = QueryParser.parse(text, S?.donors?.values?.toList().orEmpty(), S?.orphans.orEmpty())
        type = r.type ?: if (r.q.isNotEmpty() || r.region.isNotEmpty() || r.gender.isNotEmpty() || r.loss.isNotEmpty()) "stats" else type
        if (r.preset != null && r.preset!! > 0) { preset = r.preset!!; range = null } else if (r.from.isNotEmpty()) range = Analytics.Range(r.from, r.to)
        region = r.region; fx = Analytics.Filter(status = r.status, loss = r.loss, gender = r.gender, ageMin = r.ageMin, ageMax = r.ageMax, code = r.code, donorId = r.donorId, q = r.q)
        r.over?.let { over = it }; r.n?.let { topN = it }; r.metric?.let { metric = if (it == "total") "total" else it }; target = r.target; alertK = r.alert; if (r.subject.isNotEmpty()) subject = r.subject
    }
    val visible = REPORTS.filter { (k) -> when (k) { "missing", "overdue" -> caps.can("finance.read"); "activity" -> caps.can("audit.read"); else -> true } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column(Modifier.fillMaxWidth().rise(0).webSurface(webShape(24.dp, 6.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { Ic("spark", 18.dp, p.brandInk); T("اسأل بالعربية", weight = FontWeight.SemiBold) }
                SearchBox(q, { q = it }, "مثلاً: من لم يستلم هذا الشهر في رفح")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (q.isNotBlank()) Btn("اعرض", { ask(q) }, icon = "search", small = true)
                    SAMPLES.forEach { s -> ChipBtn(s, false) { q = s; ask(s) } }
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) { visible.forEach { (k, l, ic) -> ChipBtn(l, type == k, ic) { type = k } } }
                if (type !in setOf("alerts", "activity", "missing")) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1 to "هذا الشهر", 3 to "3 أشهر", 6 to "6 أشهر", 12 to "12 شهراً").forEach { (n, l) -> ChipBtn(l, range == null && preset == n) { preset = n; range = null } }
                    range?.let { ChipBtn("${it.from} — ${it.to}", true) {} }
                }
                if (type != "activity") Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChipBtn("كل المناطق", region.isEmpty()) { region = "" }; OrphanSchema.REGIONS.forEach { r -> ChipBtn(r, region == r) { region = r } }
                    if (fx != Analytics.Filter()) ChipBtn("مسح المرشحات", false, "x") { fx = Analytics.Filter() }
                }
            }
        }
        val s = S
        if (s == null) { items(3) { Skel(Modifier.fillMaxWidth().height(90.dp)) }; return@LazyColumn }
        val per = if (range == null) "آخر ${nf(preset)} ${if (preset == 1) "شهر" else "أشهر"}" else "${monthName(R.from)} — ${monthName(R.to)}"
        when (type) {
            "stats" -> { val st = an.stats(s, R, flt)
                item { ExportBar { Doc("الإحصاءات", per, filterText(flt), listOf("الأيتام" to nf(st.orphans), "المكفولون" to nf(st.spon), "المستلم" to money(st.recv.base, B), "المساعدات" to nf(st.aidCount)),
                    listOf(Sec("الاستلام الشهري", listOf(Col("الشهر", .4f), Col("المستلم", .35f, true), Col("العدد", .25f, true)), st.series.map { listOf(monthName(it.first), it.second, it.third) }),
                        Sec("حسب المنطقة", listOf(Col("المنطقة", .6f), Col("الأيتام", .4f, true)), st.byRegion.map { listOf(it.first, it.second) }),
                        Sec("حسب المتبرع", listOf(Col("المتبرع", .6f), Col("المستلم", .4f, true)), st.byDonor.map { listOf(it.first, it.second) })), "stats-${R.to}") } }
                item { Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) { MiniStat("الأيتام", nf(st.orphans), "${nf(st.spon)} مكفول", Modifier.weight(1f)); MiniStat("المستلم", money(st.recv.base, B), "${nf(st.by["received"] ?: 0)} كفالة", Modifier.weight(1f), p.ok); MiniStat("المساعدات", nf(st.aidCount), if (st.aidT.base > 0) money(st.aidT.base, B) else "", Modifier.weight(1f), p.info) } }
                if (s.fin) item { SecCardO("reports", "الاستلام الشهري", per) { Bars(st.series.map { it.first to it.second }) } }
                item { SecCardO("orphans", "الأيتام حسب الحالة", "") { HBars(st.byStatus) } }
                item { SecCardO("globe", "حسب المنطقة", "") { HBars(st.byRegion) } }
                item { SecCardO("orphans", "نوع الفقد", "") { HBars(st.byLoss) } }
                if (st.byType.isNotEmpty()) item { SecCardO("aid", "المساعدات حسب النوع", "") { HBars(st.byType) } }
            }
            "missing" -> { val m = if (range != null) R.to else YearMonth.now().toString(); val rows = an.missing(s, m, flt)
                item { ExportBar { Doc("لم يستلم كفالة ${monthName(m)}", "${nf(rows.size)} يتيم", filterText(flt), listOf("العدد" to nf(rows.size), "المتوقع" to money(rows.sumOf { it.exp?.value ?: 0.0 }, B)),
                    listOf(Sec("الأيتام", listOf(Col("الرمز", .1f), Col("الاسم", .3f), Col("المنطقة", .14f), Col("الحالة", .14f), Col("المتوقع", .16f, true), Col("آخر استلام", .16f, ltr = true)),
                        rows.map { listOf("OR" + it.o.optString("code"), it.o.optString("nameAr"), it.o.optString("region"), spLabel(it.st), it.exp?.let { e -> money(e.amount, e.currency) } ?: "—", it.last.ifEmpty { "—" }) })), "missing-$m") } }
                item { SubHead("${nf(rows.size)} يتيم لم يستلم كفالة ${monthName(m)}") }
                if (rows.isEmpty()) item { EmptyCard("check", "استلم الجميع", "لا يوجد مكفول بلا استلام في هذا الشهر.") }
                else items(rows, key = { it.o.optString("id") }) { r -> OrphanLine(app, r.o, rows.first() === r, rows.last() === r, "${spLabel(r.st)} · آخر استلام: ${r.last.ifEmpty { "لا يوجد" }}", r.exp?.let { money(it.amount, it.currency) } ?: "") }
            }
            "overdue" -> { val rows = an.overdue(s, over, flt)
                item { Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf(1, 2, 3, 6).forEach { n -> ChipBtn("$n+ ${if (n == 1) "شهر" else "أشهر"}", over == n) { over = n } } } }
                item { ExportBar { Doc("المتأخرون ${over}+ أشهر", "${nf(rows.size)} يتيم", filterText(flt), listOf("العدد" to nf(rows.size), "المستحق" to money(rows.sumOf { it.due ?: 0.0 }, B)),
                    listOf(Sec("الأيتام", listOf(Col("الرمز", .1f), Col("الاسم", .32f), Col("الأشهر", .12f, true), Col("آخر استلام", .2f, ltr = true), Col("المستحق", .26f, true)),
                        rows.map { listOf("OR" + it.o.optString("code"), it.o.optString("nameAr"), it.n, it.last.ifEmpty { "—" }, it.due) })), "overdue-$over") } }
                if (rows.isEmpty()) item { EmptyCard("check", "لا متأخرين", "لا يوجد مكفول انقطع عنه الاستلام بهذه المدة.") }
                else items(rows, key = { it.o.optString("id") }) { r -> OrphanLine(app, r.o, rows.first() === r, rows.last() === r, "${nf(r.n)} ${if (r.n == 1) "شهر" else "أشهر"} · آخر استلام: ${r.last.ifEmpty { "لا يوجد" }}", r.due?.let { money(it, B) } ?: "") }
            }
            "top" -> { val rows = an.top(s, metric, target, topN, R, flt)
                item { Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChipBtn("أيتام", target == "orphans") { target = "orphans" }; if (caps.can("donors.read")) ChipBtn("متبرعون", target == "donors") { target = "donors" }
                    listOf("sponsorship" to "الكفالة", "aid" to "المساعدات", "total" to "الإجمالي").forEach { (k, l) -> ChipBtn(l, metric == k) { metric = k } }
                    listOf(5, 10, 20).forEach { n -> ChipBtn("أعلى $n", topN == n) { topN = n } } } }
                item { ExportBar { Doc("الأعلى ${nf(topN)}", per, filterText(flt), emptyList(), listOf(Sec("الترتيب", listOf(Col("#", .08f, true), Col(if (target == "donors") "المتبرع" else "اليتيم", .5f), Col("القيمة", .24f, true), Col("العدد", .18f, true)),
                    rows.mapIndexed { i, t -> listOf(i + 1, t.label, t.value, t.count) })), "top-${R.to}") } }
                if (rows.isEmpty()) item { EmptyCard("spark", "لا بيانات", "لا استلام في هذه الفترة.") }
                else items(rows, key = { it.k }) { t -> val i = rows.indexOf(t)
                    ListRow(i == 0, i == rows.lastIndex, t.o?.let { o -> { app.go("orphans", "o:" + o.optString("id")) } } ?: if (target == "donors") ({ app.go("donors", "o:" + t.k) }) else null) {
                        T("${i + 1}", Modifier.width(28.dp), size = F.f400, weight = FontWeight.Bold, color = if (i < 3) p.brandInk else p.ink3, num = true)
                        Column(Modifier.weight(1f)) { T(t.label, weight = FontWeight.SemiBold, maxLines = 1); T("${nf(t.count)} ${if (metric == "aid") "تسليم" else "كفالة"}", size = F.f100, color = p.ink2) }
                        T(money(t.value, B), weight = FontWeight.SemiBold, num = true)
                    } }
            }
            "statement" -> {
                item { SubjectPicker(app, s, subject) { subject = it } }
                if (subject.startsWith("o:")) an.orphanStatement(s, subject.drop(2), R)?.let { stt ->
                    item { ExportBar { Doc("كشف حساب يتيم — ${stt.o.optString("nameAr")}", "OR${stt.o.optString("code")} · $per", "", listOf("المستلم" to money(stt.recv.base, B), "أشهر بلا استلام" to nf(stt.missed), "المساعدات" to nf(stt.aid.size)),
                        listOf(Sec("الكفالات", listOf(Col("الشهر", .25f), Col("الحالة", .2f), Col("المبلغ", .2f, true), Col("العملة", .1f), Col("تاريخ الاستلام", .25f, ltr = true)),
                            stt.rows.map { (m, r, _) -> listOf(monthName(m), spLabel(r?.let { Finance.status(it.optString("status")) } ?: ""), r?.optDouble("amount"), r?.optString("currency"), r?.optString("receivedDate").orEmpty()) }),
                            Sec("المساعدات", listOf(Col("التاريخ", .25f, ltr = true), Col("النوع", .45f), Col("الكمية", .3f, true)), stt.aid.map { listOf(it.optString("date"), it.optString("typeName"), it.optDouble("qty").takeIf { q -> !q.isNaN() }) })),
                        "statement-OR${stt.o.optString("code")}") } }
                    item { Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) { MiniStat("المستلم", money(stt.recv.base, B), "", Modifier.weight(1f), p.ok); MiniStat("بلا استلام", nf(stt.missed), "شهر", Modifier.weight(1f), p.danger); MiniStat("المساعدات", nf(stt.aid.size), "", Modifier.weight(1f), p.info) } }
                    items(stt.rows.reversed(), key = { it.first }) { (m, r, e) -> val k = r?.let { Finance.status(it.optString("status")) }
                        ListRow(m == stt.rows.last().first, m == stt.rows.first().first, null) {
                            Column(Modifier.weight(1f)) { T(monthName(m), weight = FontWeight.Medium); T(r?.optString("receivedDate")?.ifEmpty { null } ?: e?.let { "المتوقع ${money(it.amount, it.currency)}" } ?: "—", size = F.f100, color = p.ink2) }
                            if (r != null) T(money(r.optDouble("amount"), r.optString("currency")), weight = FontWeight.SemiBold, num = true)
                            Chip(spLabel(k ?: ""), minH = 24.dp)
                        } }
                }
                if (subject.startsWith("d:")) an.donorStatement(s, subject.drop(2), R)?.let { ds ->
                    item { ExportBar { Doc("كشف حساب متبرع — ${ds.d.optString("name")}", per, "", listOf("الأيتام" to nf(ds.kids.size), "المستلم" to money(ds.recv.base, B), "الكفالات" to nf(ds.sp.size)),
                        listOf(Sec("الكفالات", listOf(Col("الشهر", .2f), Col("اليتيم", .32f), Col("الحالة", .16f), Col("المبلغ", .18f, true), Col("العملة", .14f)),
                            ds.sp.map { listOf(monthName(it.optString("month")), s.oById[it.optString("orphanId")]?.optString("nameAr") ?: "OR" + it.optString("orphanCode"), spLabel(Finance.status(it.optString("status"))), it.optDouble("amount"), it.optString("currency")) })),
                        "donor-${ds.d.optString("name").take(20)}") } }
                    item { Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) { MiniStat("الأيتام", nf(ds.kids.size), "", Modifier.weight(1f)); MiniStat("المستلم", money(ds.recv.base, B), "${nf(ds.sp.size)} كفالة", Modifier.weight(1f), p.ok) } }
                    items(ds.sp.reversed(), key = { it.optString("id") }) { r -> ListRow(r === ds.sp.last(), r === ds.sp.first(), null) {
                        Column(Modifier.weight(1f)) { T(s.oById[r.optString("orphanId")]?.optString("nameAr") ?: "—", weight = FontWeight.Medium); T(monthName(r.optString("month")), size = F.f100, color = p.ink2) }
                        T(money(r.optDouble("amount"), r.optString("currency")), weight = FontWeight.SemiBold, num = true); Chip(spLabel(Finance.status(r.optString("status"))), minH = 24.dp) } }
                }
            }
            "alerts" -> { val al = an.alerts(s, flt); val kinds = Analytics.ALERT_KINDS.filter { (al[it[0]]?.size ?: 0) > 0 }
                val cur = alertK.takeIf { k -> kinds.any { it[0] == k } } ?: kinds.firstOrNull()?.get(0).orEmpty()
                item { Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) { kinds.forEach { k -> ChipBtn("${k[1]} ${nf(al[k[0]]!!.size)}", cur == k[0], k[2]) { alertK = k[0] } } } }
                val rows = al[cur].orEmpty()
                if (kinds.isEmpty()) item { EmptyCard("shield", "لا تنبيهات", "كل الملفات سليمة.") }
                else { item { ExportBar { Doc("التنبيهات — ${Analytics.ALERT_KINDS.first { it[0] == cur }[1]}", "${nf(rows.size)} يتيم", filterText(flt), emptyList(), listOf(Sec("الأيتام", listOf(Col("الرمز", .12f), Col("الاسم", .3f), Col("التفاصيل", .58f)), rows.map { listOf("OR" + it.o.optString("code"), it.o.optString("nameAr"), it.note) })), "alerts-$cur") } }
                    items(rows, key = { it.o.optString("id") }) { a -> OrphanLine(app, a.o, rows.first() === a, rows.last() === a, a.note, "") } }
            }
            "activity" -> { val logs = app.cloud.store.list("audit").sortedByDescending { it.optLong("ts") }.take(60)
                if (logs.isEmpty()) item { EmptyCard("history", "لا نشاط بعد", "كل إضافة أو صرف أو متابعة تظهر هنا بتوقيتها واسم من قام بها.") }
                else items(logs, key = { it.optString("id") }) { a -> ListRow(logs.first() === a, logs.last() === a, null) {
                    TypeIc("history", size = 36.dp); Column(Modifier.weight(1f)) { T("${ACTION_LABEL[a.optString("action")] ?: a.optString("action")} — ${a.optString("title")}", weight = FontWeight.Medium, maxLines = 2); T("${a.optString("userName")} · ${relTime(a.optLong("ts"))}", size = F.f100, color = p.ink2) } } }
            }
        }
    }
}

private fun filterText(f: Analytics.Filter) = listOfNotNull(f.region.ifEmpty { null }, mapOf("f" to "إناث", "m" to "ذكور")[f.gender], mapOf("both" to "يتيم الأبوين", "mother" to "يتيم الأم", "father" to "يتيم الأب")[f.loss],
    f.ageMin?.let { "من $it سنة" }, f.ageMax?.let { "حتى $it سنة" }, f.q.ifEmpty { null }).joinToString(" · ")

@Composable
private fun OrphanLine(app: AppState, o: JSONObject, first: Boolean, last: Boolean, note: String, end: String) {
    ListRow(first, last, { app.go("orphans", "o:" + o.optString("id")) }) {
        PortraitRing(o, 40.dp, false)
        Column(Modifier.weight(1f)) { T(o.optString("nameAr"), weight = FontWeight.SemiBold, maxLines = 1); T("OR${o.optString("code")} · $note", size = F.f100, color = P.ink2, maxLines = 2) }
        if (end.isNotEmpty()) T(end, weight = FontWeight.SemiBold, num = true)
    }
}

@Composable
private fun SubjectPicker(app: AppState, S: Analytics.Snap, subject: String, on: (String) -> Unit) {
    var kind by remember { mutableStateOf(if (subject.startsWith("d:")) "d" else "o") }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { ChipBtn("يتيم", kind == "o") { kind = "o" }; if (S.donors.isNotEmpty()) ChipBtn("متبرع", kind == "d") { kind = "d" } }
        if (kind == "o") OrphanPicker(app, subject.removePrefix("o:").takeIf { subject.startsWith("o:") }.orEmpty()) { on(if (it.isEmpty()) "" else "o:$it") }
        else SelectField("المتبرع", subject.removePrefix("d:"), S.donors.values.sortedBy { it.optString("name") }.map { it.optString("id") to it.optString("name") }) { on("d:$it") }
    }
}
