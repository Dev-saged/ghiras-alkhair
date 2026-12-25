package org.ghiras.app.ui

import android.app.DatePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.ghiras.app.data.OrphanSchema
import org.ghiras.app.data.OrphansLogic
import org.json.JSONObject
import java.time.LocalDate

// شاشات الأيتام: القائمة ← الملف ← التعديل، بنفس ترتيب الموقع ومحتواه
@Composable
fun OrphansScreen(app: AppState, caps: Caps) {
    val sub = app.sub
    BackHandler(sub != null) { app.sub = when { sub!!.startsWith("e:") -> "o:" + sub.removePrefix("e:"); else -> null } }
    when {
        sub == null -> OrphansList(app, caps)
        sub == "new" -> OrphanForm(app, caps, null)
        sub.startsWith("e:") -> OrphanForm(app, caps, sub.removePrefix("e:"))
        else -> OrphanProfile(app, caps, sub.removePrefix("o:"))
    }
}

// ── حلقة الصورة الرمزية مع نسبة الاكتمال (portraitRing) ──
@Composable
fun PortraitRing(o: JSONObject, size: Dp, showPct: Boolean = true) {
    val p = P; val pct = o.optInt("pct").coerceIn(0, 100)
    val a = remember(pct) { Animatable(0f) }
    LaunchedEffect(pct) { a.animateTo(pct / 100f, tween(900, easing = EaseExpo)) }
    Box(Modifier.size(size), Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.toPx() * .07f
            drawArc(p.ink.copy(.08f), 0f, 360f, false, Offset(w / 2, w / 2), Size(this.size.width - w, this.size.height - w), style = Stroke(w))
            drawArc(if (pct >= 100) p.ok else Raw.honey400, -90f, 360f * a.value, false, Offset(w / 2, w / 2), Size(this.size.width - w, this.size.height - w), style = Stroke(w, cap = StrokeCap.Round))
        }
        val th = remember(o.optString("thumb")) { thumbBitmap(o.optString("thumb")) }
        Box(Modifier.size(size * .8f).clip(CircleShape).background(Brush.linearGradient(listOf(Raw.leaf300, Raw.leaf500), Offset.Zero, Offset.Infinite)), Alignment.Center) {
            if (th != null) androidx.compose.foundation.Image(th, null, Modifier.matchParentSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
            else T(o.optString("nameAr").trim().firstOrNull()?.toString() ?: "؟", size = (size.value * .34f).sp, weight = FontWeight.Bold, color = Raw.pine950)
        }
        if (showPct) Box(Modifier.align(Alignment.BottomCenter).offset(y = 4.dp).clip(CircleShape).background(P.card).border(1.dp, P.line, CircleShape).padding(horizontal = 6.dp)) {
            T("$pct%", size = 10.sp, weight = FontWeight.SemiBold, color = P.ink2, num = true)
        }
    }
}

// ── القائمة ──
private val SORTS = listOf("code" to "الرمز", "name" to "الاسم", "new" to "الأحدث", "pct" to "الأقل اكتمالاً")

@Composable
private fun OrphansList(app: AppState, caps: Caps) {
    val p = P; val sync by app.cloud.state.collectAsState(); val logic = remember { OrphansLogic(app.cloud) }
    var q by remember { mutableStateOf("") }; var stF by remember { mutableStateOf("") }; var sort by remember { mutableStateOf("code") }; var sortOpen by remember { mutableStateOf(false) }
    var all by remember { mutableStateOf<List<JSONObject>?>(null) }
    LaunchedEffect(sync.rev) { all = withContext(Dispatchers.Default) { app.cloud.store.list("orphans").filter { it.optInt("_del") != 1 } } }
    val rows = remember(all, q, stF, sort) {
        all?.let { a -> logic.search(q, a).filter { stF.isEmpty() || it.optString("status", "active") == stF }.let { r ->
            when (sort) { "name" -> r.sortedBy { it.optString("nameN") }; "new" -> r.sortedByDescending { it.optString("_created") }; "pct" -> r.sortedBy { it.optInt("pct") }; else -> r.sortedBy { it.optString("code").toIntOrNull() ?: Int.MAX_VALUE } } } }
    }
    val incomplete = all?.count { it.optInt("pct") < 100 } ?: 0
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
        item {
            Column(Modifier.rise(0), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    T("${nf(all?.size ?: 0)} ملف · ${nf(incomplete)} غير مكتمل", size = F.f300, color = p.ink2)
                    if (caps.can("orphans.write")) Btn("يتيم جديد", { app.sub = "new" }, icon = "plus", small = true)
                }
                Column(Modifier.fillMaxWidth().webSurface(webShape(22.dp, 6.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SearchBox(q, { q = it }, "الاسم، الرمز، رقم الهوية أو الهاتف")
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        ChipBtn("الكل", stF.isEmpty()) { stF = "" }
                        OrphanSchema.OPTS.getValue("status").forEach { (k, l) -> val n = all?.count { it.optString("status", "active") == k } ?: 0; if (n > 0 || k == "active") ChipBtn("$l ${nf(n)}", stF == k) { stF = if (stF == k) "" else k } }
                        ChipBtn("ترتيب: ${SORTS.first { it.first == sort }.second}", false, icon = "swap") { sortOpen = true }
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
        }
        val r = rows
        when {
            r == null -> items(5) { Skel(Modifier.fillMaxWidth().height(68.dp).padding(vertical = 4.dp)) }
            r.isEmpty() -> item { EmptyCard("orphans", if (q.isNotEmpty() || stF.isNotEmpty()) "لا نتائج" else "لا أيتام بعد", if (q.isNotEmpty()) "جرّب الاسم أو الرمز أو رقم الهوية كاملاً." else "أضف أول ملف يتيم ليظهر هنا.") }
            else -> items(r, key = { it.optString("id") }) { o -> OrphanRow(o, r.first() === o, r.last() === o) { app.sub = "o:" + o.optString("id") } }
        }
    }
    Sheet(sortOpen, { sortOpen = false }, "ترتيب القائمة") {
        ListBox { SORTS.forEachIndexed { i, (k, l) -> RowItem(l, if (sort == k) "check" else "swap", divider = i > 0, onClick = { sort = k; sortOpen = false }) } }
    }
}

@Composable
private fun OrphanRow(o: JSONObject, first: Boolean, last: Boolean, onClick: () -> Unit) {
    val p = P; val r = 24.dp
    val shape = RoundedCornerShape(topStart = if (first) r else 0.dp, topEnd = if (first) 6.dp else 0.dp, bottomStart = if (last) r else 0.dp, bottomEnd = if (last) r else 0.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(p.card).border(1.dp, p.line, shape)) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PortraitRing(o, 48.dp)
            Column(Modifier.weight(1f)) {
                T(o.optString("nameAr").ifEmpty { "—" }, weight = FontWeight.SemiBold, maxLines = 1)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    T("OR${o.optString("code")}", size = F.f100, color = p.ink2, num = true)
                    val meta = listOf(OrphanSchema.ageShort(OrphanSchema.age(o.optString("dob"))), o.optString("region")).filter { it.isNotEmpty() }
                    if (meta.isNotEmpty()) T("· " + meta.joinToString(" · "), size = F.f100, color = p.ink2, maxLines = 1)
                }
            }
            if (o.optString("status", "active") != "active") Chip(OrphanSchema.optLabel("status", o.optString("status")), tone = Tone.Warn, minH = 26.dp)
            Ic("chev", 18.dp, p.ink3)
        }
    }
}

@Composable
fun SearchBox(v: String, on: (String) -> Unit, hint: String) {
    val p = P; val shape = RoundedCornerShape(16.dp)
    Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).clip(shape).background(p.card2).border(1.dp, p.line, shape).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Ic("search", 20.dp, p.ink2)
        Box(Modifier.weight(1f)) {
            if (v.isEmpty()) T(hint, color = p.ink3, maxLines = 1)
            BasicTextField(v, on, Modifier.fillMaxWidth(), singleLine = true, textStyle = TextStyle(fontFamily = Readex, fontSize = 16.sp, color = p.ink), cursorBrush = androidx.compose.ui.graphics.SolidColor(p.brand))
        }
        if (v.isNotEmpty()) Box(Modifier.size(32.dp).clip(CircleShape).clickable { on("") }, Alignment.Center) { Ic("x", 18.dp, p.ink2) }
    }
}

@Composable
fun ChipBtn(text: String, on: Boolean, icon: String? = null, onClick: () -> Unit) {
    val p = P; val shape = CircleShape
    Row(Modifier.heightIn(min = 40.dp).clip(shape).background(if (on) p.primary else p.ink.copy(.06f)).pressable(onClick, .95f, shape = shape).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        icon?.let { Ic(it, 16.dp, if (on) p.onPrimary else p.ink2) }
        T(text, size = F.f200, weight = FontWeight.Medium, color = if (on) p.onPrimary else p.ink2, maxLines = 1)
    }
}

// ── الملف ──
@Composable
private fun OrphanProfile(app: AppState, caps: Caps, id: String) {
    val p = P; val sync by app.cloud.state.collectAsState(); val st = app.cloud.store; val logic = remember { OrphansLogic(app.cloud) }; val toast = LocalToast.current; val scope = rememberCoroutineScope()
    val o = remember(sync.rev, id) { st.get("orphans", id) }
    if (o == null) { EmptyCard("orphans", "الملف غير موجود", "ربما حُذف أو لم يصل بعد من المزامنة."); return }
    val g = remember(o) { logic.guardian(o) }; val w = remember(sync.rev) { logic.currentWallet(id) }
    val aid = remember(sync.rev) { st.byOrphan("aid", id).sortedByDescending { it.optString("date") } }
    val fu = remember(sync.rev) { st.byOrphan("followups", id).sortedBy { it.optString("due") } }
    var addFu by remember { mutableStateOf(false) }
    val months = remember(sync.rev) { st.byOrphan("sponsorships", id).groupBy { it.optString("month") }.mapValues { (_, v) -> v.maxBy { it.optLong("rev") } } }
    val donor = o.optString("donorId").takeIf { it.isNotEmpty() }?.let { st.get("donors", it) }
    val miss = OrphanSchema.missing(o); var confirmDel by remember { mutableStateOf(false) }; var aidOpen by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // البطل
        Column(Modifier.fillMaxWidth().rise(0).webSurface(webShape(28.dp, 8.dp)).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PortraitRing(o, 96.dp)
            T(o.optString("nameAr"), size = F.f600, weight = FontWeight.SemiBold, align = TextAlign.Center, lineHeight = F.f600 * 1.25f)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip("OR${o.optString("code")}", num = true); val a = OrphanSchema.age(o.optString("dob")); if (a != null) Chip(OrphanSchema.ageLabel(a))
                if (o.optString("region").isNotEmpty()) Chip(o.optString("region")); if (o.optString("lossType").isNotEmpty()) Chip(OrphanSchema.optLabel("lossType", o.optString("lossType")))
            }
            if (caps.can("orphans.write") || caps.can("orphans.delete")) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (caps.can("orphans.write")) Btn("تعديل", { app.sub = "e:$id" }, icon = "edit", small = true)
                if (caps.can("orphans.delete")) SquareBtn("trash", { confirmDel = true }, "حذف الملف", tint = p.danger)
            }
            if (miss.isNotEmpty()) Row(Modifier.clip(RoundedCornerShape(14.dp)).background(p.warn.copy(.1f)).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { Ic("alert", 16.dp, p.warn); T("${nf(miss.size)} ${if (miss.size in 3..10) "حقول ناقصة" else "حقلاً ناقصاً"} · أولها ${OrphanSchema.OF[miss.first()]?.l ?: miss.first()}", size = F.f200, color = p.ink) }
        }
        // الأشهر (آخر 6)
        if (caps.can("finance.read")) SecCardO("calendar", "الأشهر", "الأحدث أولاً") {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (0..5).map { monthKey(LocalDate.now().minusMonths(it.toLong())) }.forEach { m ->
                    val r = months[m]; val s = r?.let { spStatus(it.optString("status")) }
                    val (lab, tone) = when (s) { "received" -> "مستلمة" to Tone.Ok; "notArrived" -> "لم تصل" to Tone.Warn; null -> "بلا سجل" to Tone.Neutral; else -> s to Tone.Info }
                    Column(Modifier.width(118.dp).clip(webShape(18.dp, 5.dp)).background(p.card2).border(1.dp, p.line, webShape(18.dp, 5.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        T(monthName(m), size = F.f200, weight = FontWeight.SemiBold, maxLines = 1); Chip(lab, tone = tone, minH = 26.dp)
                        r?.let { T(money(it.optDouble("amount", 0.0), it.optString("currency")), size = F.f100, color = p.ink2, num = true) }
                    }
                }
            }
        }
        KvCard("orphans", "بيانات الطفل", listOf("رقم الهوية" to app.cloud.repo.open("orphans", "nid", o).ifEmpty { "—" }, "تاريخ الميلاد" to o.optString("dob").ifEmpty { "—" }, "العمر" to OrphanSchema.ageLabel(OrphanSchema.age(o.optString("dob"))),
            "الجنس" to OrphanSchema.optLabel("gender", o.optString("gender")).ifEmpty { "—" }, "الحالة" to OrphanSchema.optLabel("status", o.optString("status", "active")), "الاسم بالإنجليزية" to o.optString("nameEn").ifEmpty { "—" }))
        KvCard("leaf", "الشهيد والفقد", listOf("اسم الشهيد" to o.optString("martyrName").ifEmpty { "—" }, "تاريخ الاستشهاد" to o.optString("martyrDate").ifEmpty { "—" }, "نوع الفقد" to OrphanSchema.optLabel("lossType", o.optString("lossType")).ifEmpty { "—" }))
        KvCard("user", "الوصي والتواصل", listOf("اسم الوصي" to o.optString("guardianName").ifEmpty { "—" }, "صلة القرابة" to OrphanSchema.optLabel("guardianRelation", o.optString("guardianRelation")).ifEmpty { "—" },
            "هوية الوصي" to (g?.let { app.cloud.repo.open("guardians", "nid", it) } ?: "").ifEmpty { "—" }, "رقم التواصل" to OrphanSchema.fmtPhone(o.optString("contactPhone")).ifEmpty { "—" }, "واتساب" to OrphanSchema.fmtPhone(o.optString("whatsapp")).ifEmpty { "—" }))
        if (caps.can("finance.read")) KvCard("sponsor", "الحساب والكفالة", listOf("نوع الحساب" to OrphanSchema.optLabel("walletType", o.optString("walletType")).ifEmpty { "—" }, "البنك / المحفظة" to o.optString("provider").ifEmpty { "—" },
            "رقم الحساب" to (w?.let { app.cloud.repo.open("wallets", "number", it) } ?: "").ifEmpty { "—" }, "صاحب الحساب" to o.optString("holderName").ifEmpty { "—" }, "المتبرع المرسل" to (donor?.optString("name") ?: "—"),
            "مبلغ الكفالة" to (o.optDouble("sponsorUSD", 0.0).takeIf { it > 0 }?.let { money(it, "$") } ?: "—")))
        KvCard("home", "السكن والمنطقة", listOf("المنطقة" to o.optString("region").ifEmpty { "—" }, "السكن" to OrphanSchema.optLabel("housing", o.optString("housing")).ifEmpty { "—" }, "المدينة" to o.optString("city").ifEmpty { "—" }, "مكان الإقامة الحالي" to o.optString("residence").ifEmpty { "—" }))
        if (caps.can("aid.read")) SecCardO("aid", "المساعدات", "${nf(aid.size)} تسليم", action = if (caps.can("aid.write")) ("تسليم" to { aidOpen = true }) else null) {
            if (aid.isEmpty()) T("لا مساعدات مسجلة.", color = p.ink2)
            else ListBox { aid.take(8).forEachIndexed { i, x -> RowItem(x.optString("typeName").ifEmpty { "—" }, "aid", listOf(x.optString("date"), x.optDouble("qty", 0.0).takeIf { it > 0 }?.let { "${it.toInt()} ${x.optString("unit")}" }.orEmpty()).filter { it.isNotEmpty() }.joinToString(" · "), divider = i > 0) } }
        }
        if (caps.can("followups.read")) SecCardO("followups", "المتابعات", "${nf(fu.size)}", if (caps.can("followups.write")) "متابعة" to { addFu = true } else null) {
            if (fu.isEmpty()) T("لا متابعات مسجلة.", color = p.ink2)
            else fu.take(6).forEach { f -> FuRow(app, f, fu.first() === f, fu.take(6).last() === f, showName = false) }
        }
        if (addFu) FollowupSheet(app, id) { addFu = false }
        ExportBar { val f = OrphanSchema.FIELDS.filter { !it.sens && !it.fin && o.optString(it.k).isNotEmpty() }
            org.ghiras.app.core.Doc("بطاقة يتيم — ${o.optString("nameAr")}", "OR${o.optString("code")} · ${OrphanSchema.ageLabel(OrphanSchema.age(o.optString("dob")))}", "",
                listOf("الحالة" to (OrphanSchema.OPTS["status"]?.firstOrNull { it.first == o.optString("status", "active") }?.second ?: "—"), "الاكتمال" to "${OrphanSchema.pct(o)}%", "المنطقة" to o.optString("region").ifEmpty { "—" }),
                OrphanSchema.SECTIONS.mapNotNull { (k, t, _) -> f.filter { it.sec == k }.takeIf { it.isNotEmpty() }?.let { fs -> org.ghiras.app.core.Sec(t, listOf(org.ghiras.app.core.Col("البيان", .35f), org.ghiras.app.core.Col("القيمة", .65f)),
                    fs.map { x -> listOf(x.l, OrphanSchema.OPTS[x.k]?.firstOrNull { it.first == o.optString(x.k) }?.second ?: o.optString(x.k)) }) } }, "orphan-OR${o.optString("code")}") }
        MediaSection(app, caps, o)
        KvCard("doc", "بيانات إضافية", listOf("مكان الولادة" to o.optString("birthPlace").ifEmpty { "—" }, "اسم الأم" to o.optString("motherName").ifEmpty { "—" }, "هوية الأم" to app.cloud.repo.open("orphans", "motherNid", o).ifEmpty { "—" },
            "رقم القائمة" to o.optString("listNo").ifEmpty { "—" }, "نبذة عن المعاناة" to o.optString("story").ifEmpty { "—" }, "الاحتياجات" to o.optString("needs").ifEmpty { "—" }), wide = setOf("نبذة عن المعاناة", "الاحتياجات"))
        if (caps.can("audit.read")) {
            val logs = remember(sync.rev) { st.list("audit").filter { it.optString("entity") == "orphans" && it.optString("entityId") == id }.sortedByDescending { it.optString("at") }.take(6) }
            if (logs.isNotEmpty()) SecCardO("history", "سجل التعديلات", "") { ListBox { logs.forEachIndexed { i, a -> RowItem("${ACTION_LABEL[a.optString("action")] ?: a.optString("action")} — ${a.optString("title")}", sub = "${a.optString("userName")} · ${relTime(a.optLong("ts"))}", divider = i > 0, lead = { Box(Modifier.size(12.dp).clip(RoundedCornerShape(3.dp, 12.dp, 3.dp, 12.dp)).background(p.brand)) }) } } }
        }
    }
    Sheet(confirmDel, { confirmDel = false }, "حذف ملف ${o.optString("nameAr")}؟") {
        T("يُنقل الملف إلى سلة المحذوفات ويُرفع الحذف لبقية الفريق.", color = p.ink2)
        Spacer(Modifier.height(16.dp))
        Btn("حذف الملف", { runCatching { app.cloud.repo.remove("orphans", id) }.onSuccess { confirmDel = false; app.sub = null; toast.show("نُقل الملف إلى سلة المحذوفات"); scope.launch(Dispatchers.IO) { runCatching { app.cloud.sync() } } }.onFailure { toast.show(it.message ?: "تعذّر الحذف", "error") } }, Modifier.fillMaxWidth(), icon = "trash")
    }
    AidSheet(aidOpen, { aidOpen = false }, app, id)
}

@Composable
private fun AidSheet(open: Boolean, close: () -> Unit, app: AppState, oid: String) {
    val p = P; val toast = LocalToast.current; val scope = rememberCoroutineScope()
    val types = remember(open) { app.cloud.store.list("aidTypes").filter { it.optInt("active", 1) != 0 && it.optInt("_del") != 1 } }
    var type by remember(open) { mutableStateOf(types.firstOrNull()?.optString("id").orEmpty()) }
    var qty by remember(open) { mutableStateOf("1") }; var note by remember(open) { mutableStateOf("") }
    Sheet(open, close, "تسليم مساعدة") {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) { types.forEach { t -> ChipBtn(t.optString("name"), t.optString("id") == type) { type = t.optString("id") } } }
        Spacer(Modifier.height(12.dp)); Field("الكمية", qty, { qty = it.filter(Char::isDigit).take(5) }, keyboard = KeyboardType.Number, ltr = true)
        Spacer(Modifier.height(12.dp)); Field("ملاحظة", note, { note = it.take(300) })
        Spacer(Modifier.height(16.dp))
        Btn("حفظ التسليم", {
            runCatching { app.cloud.addAid(oid, type, LocalDate.now().toString(), qty.toDoubleOrNull(), note) }
                .onSuccess { close(); toast.show("سُجّل التسليم"); scope.launch(Dispatchers.IO) { runCatching { app.cloud.sync() } } }.onFailure { toast.show(it.message ?: "تعذّر الحفظ", "error") }
        }, Modifier.fillMaxWidth(), icon = "check", enabled = type.isNotEmpty())
    }
}

@Composable
fun SecCardO(icon: String, title: String, small: String, action: Pair<String, () -> Unit>? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().webSurface(webShape(24.dp, 6.dp)).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { Ic(icon, 24.dp, P.brandInk); T(title, size = F.f400, weight = FontWeight.Medium) }
            if (action != null) Btn(action.first, action.second, kind = BtnKind.Line, icon = "plus", small = true) else T(small, size = F.f100, color = P.ink3)
        }
        content()
    }
}

@Composable
fun KvCard(icon: String, title: String, rows: List<Pair<String, String>>, wide: Set<String> = emptySet()) {
    val p = P
    SecCardO(icon, title, "") {
        val (wd, nr) = rows.partition { it.first in wide }
        nr.chunked(2).forEach { pair -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { pair.forEach { KvCell(it, Modifier.weight(1f)) }; if (pair.size == 1) Spacer(Modifier.weight(1f)) } }
        wd.forEach { KvCell(it, Modifier.fillMaxWidth()) }
    }
}

@Composable
private fun KvCell(kv: Pair<String, String>, modifier: Modifier) {
    val p = P
    Column(modifier.clip(webShape(14.dp, 4.dp)).background(p.card2).padding(horizontal = 12.dp, vertical = 10.dp)) {
        T(kv.first, size = F.f100, color = p.ink2, maxLines = 1)
        T(kv.second, weight = FontWeight.Medium, num = kv.second.firstOrNull()?.let { it.isDigit() || it == '•' } == true)
    }
}

// ── النموذج ──
@Composable
private fun OrphanForm(app: AppState, caps: Caps, id: String?) {
    val p = P; val st = app.cloud.store; val logic = remember { OrphansLogic(app.cloud) }; val toast = LocalToast.current; val scope = rememberCoroutineScope()
    val old = remember(id) { id?.let { st.get("orphans", it) } }
    val vals = remember(id) { mutableStateMapOf<String, String>().apply {
        for (f in OrphanSchema.FIELDS) if (!f.sens) put(f.k, old?.opt(f.k)?.takeIf { it != JSONObject.NULL }?.toString().orEmpty())
        if (old == null) { put("code", logic.nextCode().toString()); put("status", "active") }
        put("whatsappSame", if (old?.optBoolean("whatsappSame", true) != false) "1" else "0")
    } }
    val dirty = remember(id) { mutableStateListOf<String>() }
    var busy by remember { mutableStateOf(false) }
    val preview = JSONObject(old?.toString() ?: "{}").apply { vals.forEach { (k, v) -> put(k, v) }; if ("nid" in dirty) put("nid", vals["nid"]); if ("guardianNid" in dirty && vals["guardianNid"].orEmpty().isNotEmpty()) put("gnid", 1); if ("accountNumber" in dirty && vals["accountNumber"].orEmpty().isNotEmpty()) put("acct", 1) }
    val pct = OrphanSchema.pct(preview); val miss = OrphanSchema.missing(preview)
    val set: (String, String) -> Unit = { k, v -> vals[k] = v; if (k !in dirty) dirty.add(k) }
    val canFin = caps.can("finance.write")
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 200.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.fillMaxWidth().rise(0).webSurface(webShape(28.dp, 8.dp)).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PortraitRing(preview.put("pct", pct), 88.dp)
                T(vals["nameAr"].orEmpty().ifEmpty { if (id == null) "يتيم جديد" else "—" }, size = F.f500, weight = FontWeight.SemiBold)
                Chip("OR${vals["code"]}", num = true)
            }
            var opened by remember { mutableStateOf<String?>(OrphanSchema.SECTIONS.firstOrNull { s -> miss.any { OrphanSchema.OF[it]?.sec == s.first } }?.first ?: "child") }
            for ((sec, title, icon) in OrphanSchema.SECTIONS) {
                if (sec == "finance" && !caps.can("finance.read")) continue
                val fs = OrphanSchema.FIELDS.filter { it.sec == sec && (it.k != "code" || id == null) && !(it.k == "donorId" && !canFin) && !(it.fin && !canFin) }
                val m = miss.count { OrphanSchema.OF[it]?.sec == sec }
                GroupCard(title, icon, m, opened == sec, { opened = if (opened == sec) null else sec }) {
                    for (f in fs) FormField(f, vals, dirty, set, old, app)
                    if (sec == "guardian") Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { set("whatsappSame", if (vals["whatsappSame"] == "1") "0" else "1"); if (vals["whatsappSame"] == "1") set("whatsapp", vals["contactPhone"].orEmpty()) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        T("واتساب نفس رقم التواصل", color = p.ink2); Toggle(vals["whatsappSame"] == "1")
                    }
                }
            }
        }
        // شريط الحفظ الثابت (.save-bar)
        val shape = webShape(22.dp, 8.dp)
        Row(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 12.dp, end = 12.dp, bottom = 86.dp).fillMaxWidth().webShadow(shape, *shadow2()).clip(shape).background(p.glassStrong).border(1.dp, p.line, shape).padding(10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                T("اكتمال الملف ${ltr("$pct%")}", weight = FontWeight.SemiBold)
                T(if (miss.isEmpty()) "كل البيانات المطلوبة مكتملة" else "ناقص: " + miss.take(3).joinToString("، ") { OrphanSchema.OF[it]?.l ?: it } + if (miss.size > 3) "…" else "", size = F.f100, color = p.ink2, maxLines = 1)
            }
            Btn("إلغاء", { app.sub = id?.let { "o:$it" } }, kind = BtnKind.Line, small = true)
            Btn("حفظ", {
                busy = true
                scope.launch {
                    runCatching { withContext(Dispatchers.Default) { logic.save(vals.toMap().filterKeys { k -> k in dirty || id == null || k == "whatsappSame" }, id, dirty.toSet()) } }
                        .onSuccess { r -> toast.show("حُفظ الملف"); app.sub = "o:" + r.getString("id"); launch(Dispatchers.IO) { runCatching { app.cloud.sync() } } }
                        .onFailure { toast.show(it.message ?: "تعذّر الحفظ", "error") }
                    busy = false
                }
            }, icon = "check", small = true, busy = busy)
        }
    }
}

@Composable
private fun GroupCard(title: String, icon: String, miss: Int, open: Boolean, toggle: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val p = P
    Column(Modifier.fillMaxWidth().webSurface(webShape(24.dp, 6.dp))) {
        Row(Modifier.fillMaxWidth().clickable(onClick = toggle).heightIn(min = 60.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Ic(icon, 24.dp, p.brandInk); T(title, Modifier.weight(1f), size = F.f400, weight = FontWeight.Medium)
            if (miss > 0) Chip("ناقص ${nf(miss)}", tone = Tone.Warn, minH = 26.dp, num = true) else Chip("مكتمل", "check", Tone.Ok, minH = 26.dp)
            Ic("chev", 18.dp, p.ink3, Modifier.graphicsLayer { rotationZ = if (open) 90f else -90f })
        }
        AnimatedVisibility(open, enter = expandVertically(tween(350, easing = EaseExpo)), exit = shrinkVertically(tween(250))) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
        }
    }
}

@Composable
fun Toggle(on: Boolean) {
    val p = P; val x by androidx.compose.animation.core.animateDpAsState(if (on) 20.dp else 0.dp, tween(300, easing = EaseSpring), label = "t")
    Box(Modifier.size(48.dp, 28.dp).clip(CircleShape).background(if (on) p.brand else p.ink.copy(.15f)).padding(3.dp)) {
        Box(Modifier.offset(x = -x).align(Alignment.CenterStart).size(22.dp).clip(CircleShape).background(Color.White))
    }
}

@Composable
private fun FormField(f: OrphanSchema.F, vals: MutableMap<String, String>, dirty: List<String>, set: (String, String) -> Unit, old: JSONObject?, app: AppState) {
    val req = if (f.req) " *" else ""; val label = f.l + req
    val ctx = LocalContext.current
    when {
        f.type == "enum" || f.type == "region" || f.type == "donor" -> {
            val opts = when (f.type) { "region" -> OrphanSchema.REGIONS.map { it to it }; "donor" -> app.cloud.store.list("donors").filter { it.optInt("_del") != 1 }.sortedBy { it.optString("name") }.map { it.optString("id") to it.optString("name") }; else -> OrphanSchema.OPTS[f.k].orEmpty() }
            SelectField(label, vals[f.k].orEmpty(), opts) { set(f.k, it) }
        }
        f.type == "date" -> {
            val v = vals[f.k].orEmpty()
            SelectLike(label, v.ifEmpty { "" }, "calendar") {
                val d = runCatching { LocalDate.parse(v) }.getOrDefault(LocalDate.now().minusYears(if (f.k == "dob") 8 else 1))
                DatePickerDialog(ctx, { _, y, m, dd -> set(f.k, LocalDate.of(y, m + 1, dd).toString()) }, d.year, d.monthValue - 1, d.dayOfMonth).apply { datePicker.maxDate = System.currentTimeMillis() }.show()
            }
        }
        f.sens -> {
            val saved = when (f.k) { "nid", "motherNid" -> old?.has(f.k + "Enc") == true; "guardianNid" -> old?.optInt("gnid") == 1; "accountNumber" -> old?.optInt("acct") == 1; else -> false }
            Field(if (saved && f.k !in dirty) "$label · محفوظ — اكتب قيمة جديدة لتغييره" else label, vals[f.k].orEmpty(), { set(f.k, it.take(if (f.type == "nid") 9 else 40)) }, ltr = true, keyboard = if (f.type == "nid") KeyboardType.Number else KeyboardType.Text, error = f.k in dirty && OrphanSchema.check(mapOf(f.k to vals[f.k].orEmpty())).isNotEmpty())
        }
        else -> Field(label, vals[f.k].orEmpty(), { set(f.k, it.take(if (f.type == "long") 2000 else f.max)) }, ltr = f.ltr || f.type == "phone" || f.type == "number" || f.type == "code",
            keyboard = when (f.type) { "phone" -> KeyboardType.Phone; "number" -> KeyboardType.Decimal; else -> KeyboardType.Text }, error = f.k in dirty && OrphanSchema.check(mapOf(f.k to vals[f.k].orEmpty())).isNotEmpty())
    }
}

@Composable
fun SelectField(label: String, value: String, opts: List<Pair<String, String>>, on: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    SelectLike(label, opts.firstOrNull { it.first == value }?.second ?: value, "chev") { open = true }
    Sheet(open, { open = false }, label.removeSuffix(" *")) {
        ListBox { (listOf("" to "—") + opts).forEachIndexed { i, (k, l) -> RowItem(l, divider = i > 0, onClick = { on(k); open = false }, trailing = { if (k == value) Ic("check", 20.dp, P.brandInk) }) } }
    }
}

@Composable
fun SelectLike(label: String, shown: String, icon: String, onClick: () -> Unit) {
    val p = P; val shape = webShape(15.dp, 5.dp)
    Row(Modifier.fillMaxWidth().heightIn(min = 58.dp).clip(shape).background(p.card2).border(1.dp, p.line, shape).clickable(onClick = onClick).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            T(label, size = if (shown.isEmpty()) F.f300 else F.f100, color = if (shown.isEmpty()) p.ink2 else p.brandInk)
            if (shown.isNotEmpty()) T(shown, color = p.ink, num = shown.firstOrNull()?.isDigit() == true)
        }
        Ic(icon, 18.dp, p.ink2, if (icon == "chev") Modifier.graphicsLayer { rotationZ = -90f } else Modifier)
    }
}
