package org.ghiras.app.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.ghiras.app.core.Text
import org.ghiras.app.data.Finance
import org.ghiras.app.data.OrphanSchema
import org.ghiras.app.data.Team
import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth

fun openUrl(ctx: android.content.Context, url: String) { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }

@Composable
fun SubHead(sub: String, actions: @Composable RowScope.() -> Unit = {}) {
    // مع الخط الكبير ينزل الزر تحت السطر بدل أن يُقصّ
    val big = androidx.compose.ui.platform.LocalConfiguration.current.let { it.screenWidthDp / it.fontScale } < 260f
    if (big) Column(Modifier.fillMaxWidth().rise(0), verticalArrangement = Arrangement.spacedBy(8.dp)) { T(sub, size = F.f300, color = P.ink2); Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { actions() } }
    else Row(Modifier.fillMaxWidth().rise(0), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        T(sub, Modifier.weight(1f), size = F.f300, color = P.ink2); actions()
    }
}

private fun <T> run(scope: kotlinx.coroutines.CoroutineScope, app: AppState, toast: Toaster, msg: String, block: () -> T, done: (T) -> Unit = {}) {
    scope.launch { runCatching { withContext(Dispatchers.Default) { block() } }.onSuccess { toast.show(msg); done(it); launch(Dispatchers.IO) { runCatching { app.cloud.sync() } } }.onFailure { toast.show(it.message ?: "تعذّر الحفظ", "error") } }
}

// ═════ المتابعات ═════
@Composable
fun FuRow(app: AppState, f: JSONObject, first: Boolean, last: Boolean, showName: Boolean = true) {
    val p = P; val ctx = LocalContext.current; val toast = LocalToast.current; val scope = rememberCoroutineScope()
    val o = remember(f) { app.cloud.store.get("orphans", f.optString("orphanId")) }
    val done = f.optString("status") == "done"; val late = !done && f.optString("due") < LocalDate.now().toString()
    val wa = OrphanSchema.normPhone(o?.optString("whatsapp")?.ifEmpty { null } ?: o?.optString("contactPhone"))
    ListRow(first, last, if (showName && o != null) ({ app.go("orphans", "o:" + o.optString("id")) }) else null) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(14.dp)).background((if (done) p.ok else if (late) p.danger else p.brand).copy(.12f)), Alignment.Center) { Ic(if (done) "check" else "followups", 20.dp, if (done) p.ok else if (late) p.danger else p.brandInk) }
        Column(Modifier.weight(1f)) {
            T(Team.label(Team.FU_TYPE, f.optString("type")).ifEmpty { "متابعة" } + if (showName && o != null) " — ${o.optString("nameAr")}" else "", weight = FontWeight.Medium, maxLines = 1)
            T(listOf(ltr(f.optString("due")), if (late) "متأخرة" else "", f.optString("note")).filter { it.isNotEmpty() }.joinToString(" · "), size = F.f100, color = if (late) p.danger else p.ink2, maxLines = 2)
        }
        if (!done && Regex("^\\d{9,15}$").matches(wa)) SquareBtn("wa", { openUrl(ctx, "https://wa.me/$wa?text=" + Uri.encode(Team.waMsg(f, o?.optString("nameAr").orEmpty(), o?.optString("gender").orEmpty()))) }, "مراسلة عبر واتساب")
        if (!done && app.cloud.user.value?.let { Caps(it.role).can("followups.write") } == true) SquareBtn("check", { run(scope, app, toast, "أُنجزت المتابعة", { app.cloud.team.doneFollowup(f.optString("id")) }) }, "تم")
    }
}

@Composable
fun FollowupsScreen(app: AppState, caps: Caps) {
    val sync by app.cloud.state.collectAsState(); var tab by remember { mutableStateOf(if (app.cloud.team.followups("late").isNotEmpty()) "late" else "next") }; var add by remember { mutableStateOf(false) }
    val counts = remember(sync.rev) { listOf("late", "next", "done").associateWith { app.cloud.team.followups(it).size } }
    val rows = remember(sync.rev, tab) { app.cloud.team.followups(tab) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SubHead("زيارات واتصالات دورية لأحوال الأيتام وأسرهم.") { if (caps.can("followups.write")) Btn("متابعة", { add = true }, icon = "plus", small = true) }
                Tabs(listOf("late" to "متأخرة ${nf(counts["late"] ?: 0)}", "next" to "قادمة ${nf(counts["next"] ?: 0)}", "done" to "منجزة ${nf(counts["done"] ?: 0)}"), tab, { tab = it })
                Spacer(Modifier.height(4.dp))
            }
        }
        if (rows.isEmpty()) item { EmptyCard("followups", when (tab) { "late" -> "لا متابعات متأخرة"; "done" -> "لا متابعات منجزة بعد"; else -> "لا متابعات قادمة" }, "تُضاف المتابعات من ملف كل يتيم أو من زر «متابعة».") }
        else items(rows, key = { it.optString("id") }) { f -> FuRow(app, f, rows.first() === f, rows.last() === f) }
    }
    if (add) FollowupSheet(app, null) { add = false }
}

@Composable
fun OrphanPicker(app: AppState, oid: String, on: (String) -> Unit) {
    var q by remember { mutableStateOf("") }; val st = app.cloud.store
    if (oid.isNotEmpty()) { val o = st.get("orphans", oid); RowItem(o?.optString("nameAr") ?: "—", sub = "OR${o?.optString("code")} · تغيير", onClick = { on("") }, icon = "orphans"); return }
    val hits = remember(q) { val n = Text.normalizeAr(q.trim()); if (n.isEmpty()) emptyList() else st.list("orphans").filter { it.optInt("_del") != 1 && (it.optString("nameN").contains(n) || it.optString("code") == q.trim().removePrefix("OR").removePrefix("or")) }.take(5) }
    SearchBox(q, { q = it }, "اسم اليتيم أو رمزه")
    hits.forEach { o -> RowItem(o.optString("nameAr"), sub = "OR${o.optString("code")}", onClick = { on(o.optString("id")) }, lead = { PortraitRing(o, 36.dp, false) }) }
}

@Composable
fun FollowupSheet(app: AppState, orphanId: String?, close: () -> Unit) {
    val toast = LocalToast.current; val scope = rememberCoroutineScope(); val ctx = LocalContext.current
    var oid by remember { mutableStateOf(orphanId.orEmpty()) }; var type by remember { mutableStateOf("visit") }
    var due by remember { mutableStateOf(LocalDate.now().plusDays(7).toString()) }; var note by remember { mutableStateOf("") }
    Sheet(true, close, "متابعة جديدة") {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (orphanId == null) OrphanPicker(app, oid) { oid = it }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) { Team.FU_TYPE.forEach { (k, l) -> ChipBtn(l, type == k) { type = k } } }
            SelectLike("الموعد", due, "calendar") { val d = runCatching { LocalDate.parse(due) }.getOrDefault(LocalDate.now()); android.app.DatePickerDialog(ctx, { _, y, m, dd -> due = LocalDate.of(y, m + 1, dd).toString() }, d.year, d.monthValue - 1, d.dayOfMonth).show() }
            Field("ملاحظة", note, { note = it.take(500) })
            Btn("إضافة المتابعة", { run(scope, app, toast, "أُضيفت المتابعة", { app.cloud.team.addFollowup(oid, type, due, note) }) { close() } }, Modifier.fillMaxWidth(), icon = "check", enabled = oid.isNotEmpty())
        }
    }
}

// ═════ الموظفون ═════
@Composable
fun StaffScreen(app: AppState, caps: Caps) {
    val sub = app.sub
    BackHandler(sub != null) { app.sub = if (sub!!.startsWith("e:")) "o:" + sub.removePrefix("e:") else null }
    when {
        sub == null -> StaffList(app, caps)
        sub == "new" -> StaffForm(app, null)
        sub.startsWith("e:") -> StaffForm(app, sub.removePrefix("e:"))
        else -> StaffProfile(app, caps, sub.removePrefix("o:"))
    }
}

@Composable
private fun StaffList(app: AppState, caps: Caps) {
    val p = P; val sync by app.cloud.state.collectAsState(); val tm = app.cloud.team; val fin = app.cloud.finance; val m = YearMonth.now().toString()
    val ss = remember(sync.rev) { tm.staff() }; val pays = remember(sync.rev) { tm.pays(month = m) }; var batch by remember { mutableStateOf(false) }
    val act = ss.filter { it.optInt("active", 1) != 0 }; val paid = pays.filter { it.optString("type") == "reward" }.map { it.optString("staffId") }.toSet()
    val t = fin.totals(pays.map { JSONObject().put("amount", it.optDouble("amount")).put("currency", it.optString("currency", "ILS")).put("date", it.optString("paidDate")) })
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SubHead("فريق العمل ومكافآتهم الشهرية.") { if (caps.can("staff.write")) { Btn("صرف الشهر", { batch = true }, kind = BtnKind.Line, icon = "coins", small = true); Btn("موظف", { app.sub = "new" }, icon = "plus", small = true) } }
                Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MiniStat("على رأس العمل", nf(act.size), "من ${nf(ss.size)}", Modifier.weight(1f))
                    MiniStat("المكافآت الشهرية", money(act.sumOf { it.optDouble("reward", 0.0) }, "ILS"), "", Modifier.weight(1f))
                    MiniStat("صُرف هذا الشهر", money(t.base, fin.base), "${nf(paid.size)} من ${nf(act.size)}", Modifier.weight(1f), p.warn)
                }
                Spacer(Modifier.height(4.dp))
            }
        }
        if (ss.isEmpty()) item { EmptyCard("staff", "لا موظفين بعد", "أضف أعضاء الفريق ومكافآتهم الشهرية لمتابعة ما استلمه كل منهم.") }
        else items(ss, key = { it.optString("id") }) { s ->
            ListRow(ss.first() === s, ss.last() === s, { app.sub = "o:" + s.optString("id") }) {
                Avatar(s.optString("name"), "officer", 44.dp)
                Column(Modifier.weight(1f)) { T(s.optString("name"), weight = FontWeight.SemiBold, maxLines = 1); T(listOf(ltr(OrphanSchema.fmtPhone(s.optString("phone"))), Team.label(Team.MARITAL, s.optString("marital")), s.optInt("family").takeIf { it > 0 }?.let { "$it أفراد" }.orEmpty()).filter { it.isNotEmpty() }.joinToString(" · "), size = F.f100, color = p.ink2, maxLines = 1) }
                when { s.optInt("active", 1) == 0 -> Chip("موقوف", minH = 24.dp); s.optString("id") in paid -> Chip("صُرف", tone = Tone.Ok, minH = 24.dp); else -> Chip("لم يُصرف", tone = Tone.Warn, minH = 24.dp) }
            }
        }
    }
    if (batch) StaffBatch(app, act.filter { it.optString("id") !in paid }) { batch = false }
}

@Composable
fun MiniStat(label: String, value: String, sub: String, modifier: Modifier, tone: androidx.compose.ui.graphics.Color = P.brand) {
    val p = P
    Column(modifier.fillMaxHeight().webSurface(webShape(18.dp, 6.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Box(Modifier.size(18.dp, 3.dp).clip(RoundedCornerShape(2.dp)).background(tone))
        T(label, size = F.f100, color = p.ink2, maxLines = 1); T(value, size = F.f400, weight = FontWeight.SemiBold, num = true, maxLines = 1)
        T(sub.ifEmpty { " " }, size = F.f100, color = p.ink3, maxLines = 1)
    }
}

@Composable
private fun StaffBatch(app: AppState, list: List<JSONObject>, close: () -> Unit) {
    val toast = LocalToast.current; val scope = rememberCoroutineScope(); val m = YearMonth.now().toString()
    val amt = remember { mutableStateMapOf<String, String>().apply { list.forEach { put(it.optString("id"), plain(it.optDouble("reward", 0.0))) } } }
    Sheet(true, close, "صرف مكافآت ${monthName(m)}") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (list.isEmpty()) T("صُرفت مكافآت هذا الشهر للجميع.", color = P.ink2)
            list.forEach { s -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                T(s.optString("name"), Modifier.weight(1f), maxLines = 1); Field("₪", amt[s.optString("id")]!!, { amt[s.optString("id")] = it.filter { c -> c.isDigit() || c == '.' }.take(8) }, Modifier.width(120.dp), ltr = true, keyboard = KeyboardType.Decimal) } }
            if (list.isNotEmpty()) Btn("صرف ${nf(list.size)}", { run(scope, app, toast, "سُجّل الصرف", { app.cloud.team.batchRewards(m, amt.mapValues { it.value.toDoubleOrNull() ?: 0.0 }, LocalDate.now().toString()) }) { close() } }, Modifier.fillMaxWidth(), icon = "check")
        }
    }
}

@Composable
private fun StaffProfile(app: AppState, caps: Caps, id: String) {
    val p = P; val ctx = LocalContext.current; val sync by app.cloud.state.collectAsState(); val toast = LocalToast.current; val tm = app.cloud.team; val fin = app.cloud.finance
    val s = remember(sync.rev, id) { app.cloud.store.get("staff", id) } ?: run { EmptyCard("staff", "الموظف غير موجود", "ربما حُذف."); return }
    var n by remember { mutableStateOf(6) }; var pay by remember { mutableStateOf(false) }; var del by remember { mutableStateOf(false) }
    val rows = remember(sync.rev, id) { tm.pays(id) }; val (from, to) = tm.range(n); val inR = rows.filter { it.optString("month") in from..to }
    val conv = { r: JSONObject -> JSONObject().put("amount", r.optDouble("amount")).put("currency", r.optString("currency", "ILS")).put("date", r.optString("paidDate")) }
    val T_ = fin.totals(inR.map(conv)); val all = fin.totals(rows.map(conv))
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.fillMaxWidth().rise(0).webSurface(webShape(28.dp, 8.dp)).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Avatar(s.optString("name"), "officer", 72.dp); T(s.optString("name"), size = F.f500, weight = FontWeight.SemiBold)
            if (s.optString("job").isNotEmpty()) T(s.optString("job"), size = F.f200, color = p.ink2)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Chip(Team.label(Team.MARITAL, s.optString("marital")), minH = 26.dp); Chip(if (s.optInt("active", 1) == 0) "موقوف" else "على رأس العمل", tone = if (s.optInt("active", 1) == 0) Tone.Neutral else Tone.Ok, minH = 26.dp) }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (caps.can("staff.write")) { Btn("صرف", { pay = true }, icon = "coins", small = true); Btn("تعديل", { app.sub = "e:$id" }, kind = BtnKind.Line, icon = "edit", small = true) }
                val wa = s.optString("whatsapp").ifEmpty { s.optString("phone") }
                if (wa.isNotEmpty()) Btn("واتساب", { openUrl(ctx, "https://wa.me/$wa") }, kind = BtnKind.Line, icon = "wa", small = true)
                if (s.optString("phone").isNotEmpty()) Btn("اتصال", { openUrl(ctx, "tel:+" + s.optString("phone")) }, kind = BtnKind.Line, icon = "phone", small = true)
                if (caps.can("staff.delete")) SquareBtn("trash", { del = true }, "حذف")
            }
        }
        Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MiniStat("المكافأة الشهرية", money(s.optDouble("reward", 0.0), "ILS"), "", Modifier.weight(1f))
            MiniStat("استلم في الفترة", money(T_.base, fin.base), "${nf(inR.size)} دفعة", Modifier.weight(1f), p.ok)
            MiniStat("كل ما استلمه", money(all.base, fin.base), "${nf(rows.size)} دفعة", Modifier.weight(1f), p.info)
        }
        SecCardO("calendar", "ما استلمه", "${monthName(from)} — ${monthName(to)}") {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf(3, 6, 12, 24).forEach { k -> ChipBtn("$k أشهر", n == k) { n = k } } }
            Spacer(Modifier.height(8.dp))
            if (inR.isEmpty()) T("لا دفعات في هذه الفترة.", size = F.f200, color = p.ink2)
            inR.forEach { r -> Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Ic(if (r.optString("type") == "reward") "coins" else "aid", 20.dp, p.ink2)
                Column(Modifier.weight(1f)) { T("${monthName(r.optString("month"))} · ${Team.label(Team.PAY_TYPE, r.optString("type"))}", weight = FontWeight.Medium); T(listOf(r.optString("paidDate"), methodLabel(r.optString("method")), r.optString("note")).filter { it.isNotEmpty() }.joinToString(" · "), size = F.f100, color = p.ink2) }
                T(money(r.optDouble("amount"), r.optString("currency", "ILS")), weight = FontWeight.SemiBold, num = true)
            } }
        }
        KvCard("user", "البيانات", listOf("رقم الجوال" to OrphanSchema.fmtPhone(s.optString("phone")).ifEmpty { "—" }, "واتساب" to OrphanSchema.fmtPhone(s.optString("whatsapp")).ifEmpty { "—" }, "عدد الأفراد" to (s.optInt("family").takeIf { it > 0 }?.toString() ?: "—"), "ملاحظات" to s.optString("note").ifEmpty { "—" }), wide = setOf("ملاحظات"))
    }
    if (pay) PaySheet(app, s) { pay = false }
    Sheet(del, { del = false }, "حذف الموظف؟") {
        T("ينتقل الملف إلى سلة المحذوفات، وتبقى دفعاته في السجل.", color = p.ink2); Spacer(Modifier.height(16.dp))
        Btn("حذف", { runCatching { app.cloud.repo.remove("staff", id) }.onSuccess { toast.show("حُذف الموظف"); del = false; app.sub = null }.onFailure { toast.show(it.message ?: "تعذّر الحذف", "error") } }, Modifier.fillMaxWidth(), icon = "trash")
    }
}

@Composable
private fun PaySheet(app: AppState, s: JSONObject, close: () -> Unit) {
    val toast = LocalToast.current; val scope = rememberCoroutineScope()
    var month by remember { mutableStateOf(YearMonth.now().toString()) }; var type by remember { mutableStateOf("reward") }
    var amount by remember { mutableStateOf(plain(s.optDouble("reward", Double.NaN))) }; var cur by remember { mutableStateOf("ILS") }; var method by remember { mutableStateOf("cash") }; var note by remember { mutableStateOf("") }
    Sheet(true, close, "صرف لـ ${s.optString("name")}") {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            MonthSwitch(month) { month = it }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) { Team.PAY_TYPE.forEach { (k, l) -> ChipBtn(l, type == k) { type = k } } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field("المبلغ", amount, { amount = it.filter { c -> c.isDigit() || c == '.' }.take(10) }, Modifier.weight(1.4f), ltr = true, keyboard = KeyboardType.Decimal)
                Box(Modifier.weight(1f)) { SelectField("العملة", cur, app.cloud.finance.currencies().map { it.first to it.first }) { if (it.isNotEmpty()) cur = it } }
            }
            SelectField("طريقة الصرف", method, Finance.METHODS) { method = it }
            Field("ملاحظة", note, { note = it.take(300) })
            Btn("تسجيل الصرف", {
                val dup = type == "reward" && app.cloud.team.paidReward(s.optString("id"), month)
                if (dup) toast.show("صُرفت مكافأة ${monthName(month)} لهذا الموظف من قبل", "warn")
                else run(scope, app, toast, "سُجّل الصرف", { app.cloud.team.pay(s.optString("id"), month, type, amount.toDoubleOrNull(), cur, LocalDate.now().toString(), method, note) }) { close() }
            }, Modifier.fillMaxWidth(), icon = "check")
        }
    }
}

@Composable
private fun StaffForm(app: AppState, id: String?) {
    val toast = LocalToast.current; val scope = rememberCoroutineScope(); val old = remember(id) { id?.let { app.cloud.store.get("staff", it) } }
    val v = remember(id) { mutableStateMapOf<String, String>().apply {
        for (k in listOf("name", "job", "note")) put(k, old?.optString(k).orEmpty())
        put("phone", OrphanSchema.fmtPhone(old?.optString("phone"))); put("whatsapp", old?.optString("whatsapp")?.takeIf { it != old.optString("phone") }?.let(OrphanSchema::fmtPhone).orEmpty())
        put("marital", old?.optString("marital")?.ifEmpty { null } ?: "single"); put("family", old?.optInt("family")?.takeIf { it > 0 }?.toString().orEmpty())
        put("reward", old?.optDouble("reward")?.let(::plain).orEmpty()); put("active", if (old?.optInt("active", 1) == 0) "0" else "1") } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SubHead(if (id == null) "موظف جديد" else "تعديل «${old?.optString("name")}»")
        Column(Modifier.fillMaxWidth().webSurface(webShape(24.dp, 6.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Field("الاسم *", v["name"]!!, { v["name"] = it.take(80) })
            Field("رقم الجوال *", v["phone"]!!, { v["phone"] = it.take(20) }, ltr = true, keyboard = KeyboardType.Phone)
            Field("رقم الواتساب (إن اختلف)", v["whatsapp"]!!, { v["whatsapp"] = it.take(20) }, ltr = true, keyboard = KeyboardType.Phone)
            SelectField("الحالة الاجتماعية", v["marital"]!!, Team.MARITAL) { v["marital"] = it }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field("عدد الأفراد", v["family"]!!, { v["family"] = it.filter(Char::isDigit).take(2) }, Modifier.weight(1f), ltr = true, keyboard = KeyboardType.Number)
                Field("المكافأة الشهرية (₪) *", v["reward"]!!, { v["reward"] = it.filter { c -> c.isDigit() || c == '.' }.take(10) }, Modifier.weight(1f), ltr = true, keyboard = KeyboardType.Decimal)
            }
            Field("المسمى أو المهمة", v["job"]!!, { v["job"] = it.take(60) })
            Field("ملاحظات", v["note"]!!, { v["note"] = it.take(300) })
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).pressable({ v["active"] = if (v["active"] == "1") "0" else "1" }), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) { T("على رأس العمل"); Toggle(v["active"] == "1") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Btn("إلغاء", { app.sub = id?.let { "o:$it" } }, Modifier.weight(1f), kind = BtnKind.Line)
            Btn("حفظ", { run(scope, app, toast, "حُفظت بيانات الموظف", { app.cloud.team.saveStaff(v.toMap(), id) }) { app.sub = "o:" + it.getString("id") } }, Modifier.weight(1f), icon = "check")
        }
    }
}

// ═════ المشاريع ═════
@Composable
fun ProjectsScreen(app: AppState, caps: Caps) {
    val sub = app.sub
    BackHandler(sub != null) { app.sub = if (sub!!.startsWith("e:")) "o:" + sub.removePrefix("e:") else null }
    when {
        sub == null -> ProjectList(app, caps)
        sub == "new" -> ProjectForm(app, null)
        sub.startsWith("e:") -> ProjectForm(app, sub.removePrefix("e:"))
        else -> ProjectProfile(app, caps, sub.removePrefix("o:"))
    }
}

private fun projConv(p: JSONObject, k: String) = JSONObject().put("amount", p.optDouble(k, 0.0)).put("currency", p.optString("currency", "USD")).put("date", p.optString("date"))

@Composable
private fun ProjectList(app: AppState, caps: Caps) {
    val p = P; val sync by app.cloud.state.collectAsState(); val fin = app.cloud.finance; val ps = remember(sync.rev) { app.cloud.team.projects() }
    val A = fin.totals(ps.map { projConv(it, "approved") }); val X = fin.totals(ps.map { projConv(it, "exec") })
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SubHead("المشاريع المنفذة وجهاتها الممولة ومستفيدوها.") { if (caps.can("projects.write")) Btn("مشروع", { app.sub = "new" }, icon = "plus", small = true) }
                Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MiniStat("المشاريع", nf(ps.size), "${nf(ps.sumOf { it.optInt("benCount") })} مستفيد", Modifier.weight(1f))
                    MiniStat("قيمة الاعتماد", money(A.base, fin.base), "", Modifier.weight(1f), p.info)
                    MiniStat("مبلغ التنفيذ", money(X.base, fin.base), "", Modifier.weight(1f), p.warn)
                }
                Spacer(Modifier.height(4.dp))
            }
        }
        if (ps.isEmpty()) item { EmptyCard("project", "لا مشاريع بعد", "سجّل كل مشروع بجهته الممولة وقيمته ومستفيديه.") }
        else items(ps, key = { it.optString("id") }) { pr -> val d = Finance.r2(pr.optDouble("approved", 0.0) - pr.optDouble("exec", 0.0)); val c = pr.optString("currency", "USD")
            ListRow(ps.first() === pr, ps.last() === pr, { app.sub = "o:" + pr.optString("id") }) {
                TypeIc("project")
                Column(Modifier.weight(1f)) { T(pr.optString("name"), weight = FontWeight.SemiBold, maxLines = 1); T("${pr.optString("funder")} · ${ltr(pr.optString("date"))} · ${nf(pr.optInt("benCount"))} مستفيد", size = F.f100, color = p.ink2, maxLines = 1) }
                Column(horizontalAlignment = Alignment.End) { T(money(pr.optDouble("approved", 0.0), c), weight = FontWeight.SemiBold, num = true); T(if (d < 0) "تجاوز ${money(-d, c)}" else "متبقٍ ${money(d, c)}", size = F.f100, color = if (d < 0) p.danger else p.ink2, num = true) }
            }
        }
    }
}

@Composable
private fun ProjectProfile(app: AppState, caps: Caps, id: String) {
    val p = P; val sync by app.cloud.state.collectAsState(); val toast = LocalToast.current
    val pr = remember(sync.rev, id) { app.cloud.store.get("projects", id) } ?: run { EmptyCard("project", "المشروع غير موجود", "ربما حُذف."); return }
    val c = pr.optString("currency", "USD"); val ap = pr.optDouble("approved", 0.0); val ex = pr.optDouble("exec", 0.0); val d = Finance.r2(ap - ex); val pct = if (ap > 0) Math.round(ex / ap * 100).toInt() else 0
    var del by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.fillMaxWidth().rise(0).webSurface(webShape(28.dp, 8.dp)).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(72.dp).clip(RoundedCornerShape(24.dp)).background(p.brand.copy(.14f)), Alignment.Center) { Ic("project", 34.dp, p.brandInk) }
            T(pr.optString("name"), size = F.f500, weight = FontWeight.SemiBold); T(pr.optString("funder"), size = F.f200, color = p.ink2)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Chip(pr.optString("date"), minH = 26.dp); Chip("${nf(pr.optInt("benCount"))} مستفيد", minH = 26.dp); Chip("تنفيذ $pct%", tone = if (pct > 100) Tone.Bad else if (pct >= 90) Tone.Ok else Tone.Warn, minH = 26.dp) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (caps.can("projects.write")) Btn("تعديل", { app.sub = "e:$id" }, icon = "edit", small = true)
                if (caps.can("projects.delete")) SquareBtn("trash", { del = true }, "حذف")
            }
        }
        Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) { MiniStat("قيمة الاعتماد", money(ap, c), "", Modifier.weight(1f), p.info); MiniStat("مبلغ التنفيذ", money(ex, c), "", Modifier.weight(1f)) }
        Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) { MiniStat(if (d < 0) "تجاوز الاعتماد" else "المتبقي من الاعتماد", money(kotlin.math.abs(d), c), "", Modifier.weight(1f), if (d < 0) p.danger else p.warn); MiniStat("المستفيدون", nf(pr.optInt("benCount")), "", Modifier.weight(1f)) }
        if (pr.optString("note").isNotEmpty()) KvCard("doc", "ملاحظات", listOf("" to pr.optString("note")), wide = setOf(""))
        pr.optJSONObject("bens")?.let { bn -> val head = bn.optJSONArray("head"); val rows = bn.optJSONArray("rows")
            SecCardO("sheet", "كشف المستفيدين", "${bn.optString("file")} · ${nf(bn.optInt("count"))}") {
                if (rows == null || head == null) T("الكشف محفوظ دون صفوف.", color = p.ink2)
                else for (i in 0 until minOf(50, rows.length())) { val r = rows.getJSONArray(i)
                    T("${i + 1}. " + (0 until r.length()).map { r.opt(it).toString() }.filter { it.isNotBlank() }.joinToString(" · "), size = F.f200, maxLines = 1) }
                if ((rows?.length() ?: 0) > 50) T("يظهر أول 50 مستفيداً؛ الكشف كاملاً في تقرير المشروع.", size = F.f100, color = p.ink3)
            } }
    }
    Sheet(del, { del = false }, "حذف المشروع؟") {
        T("ينتقل إلى سلة المحذوفات ويمكن استعادته خلال 30 يوماً.", color = p.ink2); Spacer(Modifier.height(16.dp))
        Btn("حذف", { runCatching { app.cloud.repo.remove("projects", id) }.onSuccess { toast.show("حُذف المشروع"); del = false; app.sub = null }.onFailure { toast.show(it.message ?: "تعذّر الحذف", "error") } }, Modifier.fillMaxWidth(), icon = "trash")
    }
}

@Composable
private fun ProjectForm(app: AppState, id: String?) {
    val toast = LocalToast.current; val scope = rememberCoroutineScope(); val ctx = LocalContext.current; val old = remember(id) { id?.let { app.cloud.store.get("projects", it) } }
    var bens by remember(id) { mutableStateOf<JSONObject?>(null) }
    val v = remember(id) { mutableStateMapOf<String, String>().apply {
        for (k in listOf("name", "funder", "note")) put(k, old?.optString(k).orEmpty()); put("date", old?.optString("date")?.ifEmpty { null } ?: LocalDate.now().toString()); put("currency", old?.optString("currency")?.ifEmpty { null } ?: "USD")
        put("approved", old?.optDouble("approved")?.let(::plain).orEmpty()); put("exec", old?.optDouble("exec")?.let(::plain).orEmpty()); put("benCount", old?.optInt("benCount")?.takeIf { it > 0 }?.toString().orEmpty()) } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SubHead(if (id == null) "مشروع جديد" else "تعديل «${old?.optString("name")}»")
        Column(Modifier.fillMaxWidth().webSurface(webShape(24.dp, 6.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Field("اسم المشروع *", v["name"]!!, { v["name"] = it.take(100) }); Field("الجهة الممولة *", v["funder"]!!, { v["funder"] = it.take(80) })
            SelectLike("تاريخ التنفيذ", v["date"]!!, "calendar") { val d = runCatching { LocalDate.parse(v["date"]) }.getOrDefault(LocalDate.now()); android.app.DatePickerDialog(ctx, { _, y, m, dd -> v["date"] = LocalDate.of(y, m + 1, dd).toString() }, d.year, d.monthValue - 1, d.dayOfMonth).show() }
            SelectField("العملة", v["currency"]!!, app.cloud.finance.currencies().map { it.first to "${it.first} · ${it.second}" }) { if (it.isNotEmpty()) v["currency"] = it }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field("قيمة الاعتماد *", v["approved"]!!, { v["approved"] = it.filter { c -> c.isDigit() || c == '.' }.take(12) }, Modifier.weight(1f), ltr = true, keyboard = KeyboardType.Decimal)
                Field("مبلغ التنفيذ", v["exec"]!!, { v["exec"] = it.filter { c -> c.isDigit() || c == '.' }.take(12) }, Modifier.weight(1f), ltr = true, keyboard = KeyboardType.Decimal)
            }
            BensSlot(app, bens ?: old?.optJSONObject("bens")) { bens = it; v["benCount"] = it.optInt("count").toString() }
            Field("عدد المستفيدين", v["benCount"]!!, { v["benCount"] = it.filter(Char::isDigit).take(7) }, ltr = true, keyboard = KeyboardType.Number)
            Field("ملاحظات", v["note"]!!, { v["note"] = it.take(400) })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Btn("إلغاء", { app.sub = id?.let { "o:$it" } }, Modifier.weight(1f), kind = BtnKind.Line)
            Btn("حفظ المشروع", { run(scope, app, toast, "حُفظ المشروع", { app.cloud.team.saveProject(v.toMap(), id, bens) }) { app.sub = "o:" + it.getString("id") } }, Modifier.weight(1f), icon = "check")
        }
    }
}
