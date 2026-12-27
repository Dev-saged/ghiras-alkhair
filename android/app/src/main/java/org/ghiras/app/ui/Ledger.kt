package org.ghiras.app.ui

import android.app.DatePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import org.ghiras.app.data.Ledger
import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth

// صف قائمة موحّد (.row داخل .list) بزوايا الأطراف فقط
@Composable
fun ListRow(first: Boolean, last: Boolean, onClick: (() -> Unit)?, content: @Composable RowScope.() -> Unit) {
    val p = P; val r = 24.dp
    val shape = RoundedCornerShape(topStart = if (first) r else 0.dp, topEnd = if (first) 6.dp else 0.dp, bottomStart = if (last) r else 0.dp, bottomEnd = if (last) r else 0.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(p.card).border(1.dp, p.line, shape).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).heightIn(min = 68.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

@Composable
private fun ModHead(title: String, sub: String, action: Pair<String, () -> Unit>?) {
    Row(Modifier.fillMaxWidth().rise(0), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        T(sub, Modifier.weight(1f), size = F.f300, color = P.ink2)
        action?.let { Btn(it.first, it.second, icon = "plus", small = true) }
    }
}

private fun <T> save(scope: kotlinx.coroutines.CoroutineScope, app: AppState, toast: Toaster, msg: String, block: () -> T, done: (T) -> Unit) {
    scope.launch {
        runCatching { withContext(Dispatchers.Default) { block() } }.onSuccess { toast.show(msg); done(it); launch(Dispatchers.IO) { runCatching { app.cloud.sync() } } }.onFailure { toast.show(it.message ?: "تعذّر الحفظ", "error") }
    }
}

// ═════ المتبرعون: القائمة ← الملف ← النموذج ═════
@Composable
fun DonorsScreen(app: AppState, caps: Caps) {
    val sub = app.sub
    BackHandler(sub != null) { app.sub = if (sub!!.startsWith("e:")) "o:" + sub.removePrefix("e:") else null }
    when {
        sub == null -> DonorList(app, caps)
        sub == "new" -> DonorForm(app, null)
        sub.startsWith("e:") -> DonorForm(app, sub.removePrefix("e:"))
        else -> DonorProfile(app, caps, sub.removePrefix("o:"))
    }
}

@Composable
private fun DonorList(app: AppState, caps: Caps) {
    val sync by app.cloud.state.collectAsState(); var q by remember { mutableStateOf("") }
    var all by remember { mutableStateOf<List<JSONObject>?>(null) }
    LaunchedEffect(sync.rev) { all = withContext(Dispatchers.Default) { app.cloud.ledger.donors() } }
    val kids = remember(all) { app.cloud.store.list("orphanDonor").filter { it.optInt("_del") != 1 && it.optInt("active", 1) != 0 }.groupingBy { it.optString("donorId") }.eachCount() }
    val rows = remember(all, q) { val n = Text.normalizeAr(q.trim()); all?.filter { n.isEmpty() || it.optString("nameN").contains(n) || it.optString("phone").contains(q.trim()) || it.optString("country").contains(q.trim()) } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ModHead("المتبرعون", "${nf(all?.size ?: 0)} متبرع · ${nf(all?.count { it.optInt("active", 1) != 0 } ?: 0)} نشط", if (caps.can("donors.write")) "متبرع جديد" to { app.sub = "new" } else null)
                SearchBox(q, { q = it }, "الاسم أو البلد أو الهاتف"); Spacer(Modifier.height(4.dp))
            }
        }
        val r = rows
        when {
            r == null -> items(4) { Skel(Modifier.fillMaxWidth().height(64.dp).padding(vertical = 4.dp)) }
            r.isEmpty() -> item { EmptyCard("donors", if (q.isNotEmpty()) "لا نتائج" else "لا متبرعين بعد", if (q.isNotEmpty()) "جرّب جزءاً من الاسم." else "أضف الكافلين والمتبرعين لربطهم بالأيتام والكفالات.") }
            else -> items(r, key = { it.optString("id") }) { d ->
                ListRow(r.first() === d, r.last() === d, { app.sub = "o:" + d.optString("id") }) {
                    Avatar(d.optString("name"), "accountant", 44.dp)
                    Column(Modifier.weight(1f)) {
                        T(d.optString("name"), weight = FontWeight.SemiBold, maxLines = 1)
                        T(listOfNotNull(Ledger.DONOR_KIND.firstOrNull { it.first == d.optString("kind") }?.second, d.optString("country").ifEmpty { null }, "${nf(kids[d.optString("id")] ?: 0)} يتيم").joinToString(" · "), size = F.f100, color = P.ink2, maxLines = 1)
                    }
                    if (d.optInt("active", 1) == 0) Chip("غير نشط", tone = Tone.Warn, minH = 24.dp)
                    Ic("chev", 18.dp, P.ink3)
                }
            }
        }
    }
}

@Composable
private fun DonorProfile(app: AppState, caps: Caps, id: String) {
    val p = P; val sync by app.cloud.state.collectAsState(); val toast = LocalToast.current
    val d = remember(sync.rev, id) { app.cloud.store.get("donors", id) } ?: run { EmptyCard("donors", "المتبرع غير موجود", "ربما حُذف أو لم يُزامَن بعد."); return }
    val s = remember(sync.rev, id) { app.cloud.ledger.donorSum(id) }; val B = app.cloud.finance.base
    var del by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.fillMaxWidth().rise(0).webSurface(webShape(28.dp, 8.dp)).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Avatar(d.optString("name"), "accountant", 72.dp)
            T(d.optString("name"), size = F.f500, weight = FontWeight.SemiBold)
            T(listOf(Ledger.DONOR_KIND.firstOrNull { it.first == d.optString("kind") }?.second.orEmpty(), d.optString("country")).filter { it.isNotEmpty() }.joinToString(" · "), size = F.f200, color = p.ink2)
            if (caps.can("donors.write")) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn("تعديل", { app.sub = "e:$id" }, kind = BtnKind.Line, icon = "edit", small = true)
                if (caps.can("donors.delete")) Btn("حذف", { del = true }, kind = BtnKind.Ghost, icon = "trash", small = true)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Kpi("orphans", "الأيتام", nf(s.kids.size), "مرتبطون", p.brandInk, Modifier.weight(1f))
            Kpi("sponsor", "المستلم", if (s.total.base > 0) money(s.total.base, B) else "—", "${nf(s.recs.count { Finance.status(it.optString("status")) == "received" })} كفالة", p.ok, Modifier.weight(1f))
        }
        if (caps.can("finance.read")) ExportBar { val R = org.ghiras.app.data.Analytics.preset(12)
            org.ghiras.app.core.Doc("كشف حساب متبرع — ${d.optString("name")}", "${monthName(R.from)} — ${monthName(R.to)}", "", listOf("الأيتام" to nf(s.kids.size), "المستلم" to money(s.total.base, B)),
                listOf(org.ghiras.app.core.Sec("الكفالات", listOf(org.ghiras.app.core.Col("الشهر", .2f), org.ghiras.app.core.Col("اليتيم", .34f), org.ghiras.app.core.Col("الحالة", .16f), org.ghiras.app.core.Col("المبلغ", .16f, true), org.ghiras.app.core.Col("العملة", .14f)),
                    s.recs.filter { it.optString("month") >= R.from }.map { r -> listOf(monthName(r.optString("month")), s.kids.firstOrNull { it.optString("id") == r.optString("orphanId") }?.optString("nameAr") ?: "OR" + r.optString("orphanCode"), spLabel(Finance.status(r.optString("status"))), r.optDouble("amount"), r.optString("currency")) })),
                "donor-${d.optString("name").take(24)}") }
        if (d.optString("phone").isNotEmpty() || d.optString("email").isNotEmpty() || d.optString("note").isNotEmpty())
            KvCard("info", "التواصل", listOf("الهاتف" to d.optString("phone"), "البريد" to d.optString("email"), "ملاحظات" to d.optString("note")).filter { it.second.isNotEmpty() }, wide = setOf("ملاحظات", "البريد"))
        SecCardO("orphans", "الأيتام المكفولون", nf(s.kids.size)) {
            if (s.kids.isEmpty()) T("لا أيتام مرتبطون بعد. اربطهم من ملف اليتيم.", size = F.f200, color = p.ink2)
            s.kids.forEach { o -> Row(Modifier.fillMaxWidth().clip(webShape(14.dp, 4.dp)).clickable { app.go("orphans", "o:" + o.optString("id")) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PortraitRing(o, 40.dp, false); Column(Modifier.weight(1f)) { T(o.optString("nameAr"), weight = FontWeight.Medium); T("OR${o.optString("code")}", size = F.f100, color = p.ink2, num = true) }; Ic("chev", 16.dp, p.ink3) } }
        }
        if (caps.can("finance.read")) SecCardO("history", "سجل الكفالات", "آخر ${nf(minOf(12, s.recs.size))}") {
            if (s.recs.isEmpty()) T("لا كفالات مسجّلة باسمه.", size = F.f200, color = p.ink2)
            s.recs.take(12).forEach { r -> val o = s.kids.firstOrNull { it.optString("id") == r.optString("orphanId") }
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f)) { T(monthName(r.optString("month")), weight = FontWeight.Medium, num = true); T(o?.optString("nameAr") ?: "OR${r.optString("orphanCode")}", size = F.f100, color = p.ink2) }
                    T(money(r.optDouble("amount"), r.optString("currency")), weight = FontWeight.SemiBold, num = true)
                    Chip(spLabel(Finance.status(r.optString("status"))), minH = 24.dp)
                } }
        }
    }
    Sheet(del, { del = false }, "حذف المتبرع؟") {
        T("ينتقل إلى سلة المحذوفات، وتبقى كفالاته المسجلة كما هي.", color = p.ink2); Spacer(Modifier.height(16.dp))
        Btn("حذف", { runCatching { app.cloud.repo.remove("donors", id) }.onSuccess { toast.show("حُذف المتبرع"); del = false; app.sub = null }.onFailure { toast.show(it.message ?: "تعذّر الحذف", "error") } }, Modifier.fillMaxWidth(), icon = "trash")
    }
}

@Composable
private fun DonorForm(app: AppState, id: String?) {
    val toast = LocalToast.current; val scope = rememberCoroutineScope()
    val old = remember(id) { id?.let { app.cloud.store.get("donors", it) } }
    val v = remember(id) { mutableStateMapOf<String, String>().apply { for (k in listOf("name", "kind", "country", "phone", "email", "note")) put(k, old?.optString(k).orEmpty()); if (old == null) put("kind", "person"); put("active", if (old?.optInt("active", 1) == 0) "0" else "1") } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ModHead("", if (id == null) "متبرع جديد · الاسم مطلوب والباقي اختياري" else "تعديل المتبرع", null)
        Column(Modifier.fillMaxWidth().webSurface(webShape(24.dp, 6.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Field("الاسم *", v["name"]!!, { v["name"] = it.take(80) })
            SelectField("النوع", v["kind"]!!, Ledger.DONOR_KIND) { v["kind"] = it }
            Field("البلد", v["country"]!!, { v["country"] = it.take(40) })
            Field("الهاتف / واتساب", v["phone"]!!, { v["phone"] = it.take(24) }, ltr = true, keyboard = KeyboardType.Phone)
            Field("البريد الإلكتروني", v["email"]!!, { v["email"] = it.take(80) }, ltr = true, keyboard = KeyboardType.Email)
            Field("ملاحظات", v["note"]!!, { v["note"] = it.take(400) })
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { v["active"] = if (v["active"] == "1") "0" else "1" }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) { T("نشط"); Toggle(v["active"] == "1") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Btn("إلغاء", { app.sub = id?.let { "o:$it" } }, Modifier.weight(1f), kind = BtnKind.Line)
            Btn("حفظ", { save(scope, app, toast, "حُفظ المتبرع", { app.cloud.ledger.saveDonor(v.toMap(), id) }) { app.sub = "o:" + it.getString("id") } }, Modifier.weight(1f), icon = "check", enabled = v["name"]!!.isNotBlank())
        }
    }
}

// ═════ المصروفات: الشهر، الإجمالي حسب البند، الإضافة والتعديل ═════
@Composable
fun ExpensesScreen(app: AppState, caps: Caps) {
    val p = P; val sync by app.cloud.state.collectAsState(); val lg = app.cloud.ledger; val fin = app.cloud.finance
    var month by remember { mutableStateOf(YearMonth.now().toString()) }; var edit by remember { mutableStateOf<JSONObject?>(null) }
    val rows = remember(sync.rev, month) { lg.expenses(month) }; val cats = remember(sync.rev) { lg.expCats() }
    val conv = { r: JSONObject -> JSONObject().put("amount", r.optDouble("amount")).put("currency", r.optString("currency", "ILS")).put("date", r.optString("date")) }
    val tot = fin.totals(rows.map(conv))
    val byCat = rows.groupBy { it.optString("cat") }.mapValues { (_, v) -> fin.totals(v.map(conv)).base }.entries.sortedByDescending { it.value }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ModHead("المصروفات", "${nf(rows.size)} حركة هذا الشهر", if (caps.can("expenses.write")) "مصروف" to { edit = JSONObject() } else null)
                MonthSwitch(month) { month = it }
                Column(Modifier.fillMaxWidth().webSurface(webShape(24.dp, 6.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    T("إجمالي الشهر", size = F.f200, color = p.ink2)
                    T(money(tot.base, fin.base) + if (tot.unrated.isNotEmpty()) " + " + tot.unrated.entries.joinToString(" + ") { money(it.value, it.key) } else "", size = F.f700, weight = FontWeight.SemiBold, num = true)
                    byCat.forEach { (k, v) -> val c = cats.firstOrNull { it.first == k }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Ic(c?.third ?: "coins", 18.dp, p.ink2); T(c?.second ?: k, Modifier.weight(1f), size = F.f200)
                            Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(p.ink.copy(.06f))) { Box(Modifier.fillMaxHeight().fillMaxWidth(if (tot.base > 0) (v / tot.base).toFloat().coerceIn(.02f, 1f) else 0f).clip(RoundedCornerShape(4.dp)).background(p.brand)) }
                            T(money(v, fin.base), size = F.f200, weight = FontWeight.Medium, num = true)
                        } }
                }
                Spacer(Modifier.height(4.dp))
            }
        }
        if (rows.isEmpty()) item { EmptyCard("expense", "لا مصروفات هذا الشهر", "سجّل المصاريف التشغيلية ليظهر إجماليها حسب البند.") }
        else items(rows, key = { it.optString("id") }) { r -> val c = cats.firstOrNull { it.first == r.optString("cat") }
            ListRow(rows.first() === r, rows.last() === r, if (caps.can("expenses.write")) ({ edit = r }) else null) {
                TypeIc(c?.third ?: "coins")
                Column(Modifier.weight(1f)) { T(r.optString("desc"), weight = FontWeight.Medium, maxLines = 1); T(listOf(c?.second.orEmpty(), ltr(r.optString("date")), if (r.optString("invoiceId").isNotEmpty()) "فاتورة مرفقة" else "", r.optString("payee")).filter { it.isNotEmpty() }.joinToString(" · "), size = F.f100, color = p.ink2, maxLines = 1, num = true) }
                T(money(r.optDouble("amount"), r.optString("currency", "ILS")), weight = FontWeight.SemiBold, num = true)
            }
        }
    }
    edit?.let { x -> ExpenseSheet(app, caps, x, cats) { edit = null } }
}

@Composable
private fun ExpenseSheet(app: AppState, caps: Caps, x: JSONObject, cats: List<Triple<String, String, String>>, close: () -> Unit) {
    val toast = LocalToast.current; val scope = rememberCoroutineScope(); val ctx = LocalContext.current; val id = x.optString("id").ifEmpty { null }
    val v = remember { mutableStateMapOf("date" to x.optString("date").ifEmpty { LocalDate.now().toString() }, "cat" to x.optString("cat").ifEmpty { "transport" }, "amount" to (if (x.has("amount")) plain(x.optDouble("amount")) else ""),
        "currency" to x.optString("currency").ifEmpty { "ILS" }, "desc" to x.optString("desc"), "payee" to x.optString("payee"), "method" to x.optString("method").ifEmpty { "cash" }) }
    Sheet(true, close, if (id == null) "مصروف جديد" else "تعديل المصروف") {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) { cats.forEach { c -> ChipBtn(c.second, v["cat"] == c.first, c.third) { v["cat"] = c.first } } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field("المبلغ *", v["amount"]!!, { v["amount"] = it.filter { c -> c.isDigit() || c == '.' }.take(12) }, Modifier.weight(1.4f), ltr = true, keyboard = KeyboardType.Decimal)
                Box(Modifier.weight(1f)) { SelectField("العملة", v["currency"]!!, app.cloud.finance.currencies().map { it.first to it.first }) { if (it.isNotEmpty()) v["currency"] = it } }
            }
            Field("البيان *", v["desc"]!!, { v["desc"] = it.take(120) })
            SelectLike("التاريخ", v["date"]!!, "calendar") { val d = runCatching { LocalDate.parse(v["date"]) }.getOrDefault(LocalDate.now()); DatePickerDialog(ctx, { _, y, m, dd -> v["date"] = LocalDate.of(y, m + 1, dd).toString() }, d.year, d.monthValue - 1, d.dayOfMonth).apply { datePicker.maxDate = System.currentTimeMillis() }.show() }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field("المستفيد / الجهة", v["payee"]!!, { v["payee"] = it.take(80) }, Modifier.weight(1f))
                Box(Modifier.weight(1f)) { SelectField("طريقة الدفع", v["method"]!!, Finance.METHODS) { v["method"] = it } }
            }
            InvoiceSlot(app, x.optString("invoiceId"), v["invoiceId"]) { v["invoiceId"] = it }
            Btn("حفظ", { save(scope, app, toast, "حُفظ المصروف", { app.cloud.ledger.saveExpense(v.toMap(), id) }) { close() } }, Modifier.fillMaxWidth(), icon = "check")
            if (id != null && caps.can("expenses.delete")) Btn("حذف", { runCatching { app.cloud.repo.remove("expenses", id) }.onSuccess { toast.show("حُذف المصروف"); close() }.onFailure { toast.show(it.message ?: "تعذّر الحذف", "error") } }, Modifier.fillMaxWidth(), kind = BtnKind.Ghost, icon = "trash")
        }
    }
}

// ═════ المساعدات: سجل الشهر حسب النوع، وتسليم جديد لأي يتيم ═════
@Composable
fun AidScreen(app: AppState, caps: Caps) {
    val p = P; val sync by app.cloud.state.collectAsState(); val lg = app.cloud.ledger; val st = app.cloud.store; val toast = LocalToast.current; val scope = rememberCoroutineScope()
    var month by remember { mutableStateOf(YearMonth.now().toString()) }; var type by remember { mutableStateOf("") }; var add by remember { mutableStateOf(false) }; var batch by remember { mutableStateOf(false) }; var imp by remember { mutableStateOf(false) }
    val rows = remember(sync.rev, month) { lg.aid(month) }; val types = remember(sync.rev) { lg.aidTypes() }
    val names = remember(sync.rev) { st.list("orphans").associate { it.optString("id") to (it.optString("nameAr") to it.optString("code")) } }
    val shown = rows.filter { type.isEmpty() || it.optString("typeId") == type }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ModHead("المساعدات", "${nf(rows.size)} تسليم · ${nf(rows.map { it.optString("orphanId") }.distinct().size)} يتيم", if (caps.can("aid.write") && types.isNotEmpty()) "تسليم" to { add = true } else null)
                if (caps.can("aid.write") && types.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Btn("توزيع جماعي", { batch = true }, kind = BtnKind.Line, icon = "orphans", small = true); Btn("استيراد Excel", { imp = true }, kind = BtnKind.Line, icon = "sheet", small = true) }
                MonthSwitch(month) { month = it }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChipBtn("الكل ${nf(rows.size)}", type.isEmpty()) { type = "" }
                    types.forEach { t -> val n = rows.count { it.optString("typeId") == t.optString("id") }; if (n > 0) ChipBtn("${t.optString("name")} ${nf(n)}", type == t.optString("id")) { type = t.optString("id") } }
                }
                Spacer(Modifier.height(4.dp))
            }
        }
        if (shown.isEmpty()) item { EmptyCard("aid", "لا تسليمات", if (types.isEmpty()) "أضف أنواع المساعدات من الموقع أولاً." else "سجّل أول تسليم لهذا الشهر.") }
        else items(shown, key = { it.optString("id") }) { a -> val (nm, code) = names[a.optString("orphanId")] ?: ("—" to "")
            ListRow(shown.first() === a, shown.last() === a, { app.go("orphans", "o:" + a.optString("orphanId")) }) {
                TypeIc("aid")
                Column(Modifier.weight(1f)) { T(nm, weight = FontWeight.Medium, maxLines = 1); T(listOf(a.optString("typeName"), ltr("OR$code"), ltr(a.optString("date"))).filter { it.isNotEmpty() }.joinToString(" · "), size = F.f100, color = p.ink2, num = true, maxLines = 1) }
                val q = a.optDouble("qty"); if (!q.isNaN()) T("${plain(q)} ${a.optString("unit")}".trim(), size = F.f200, weight = FontWeight.Medium, num = true)
                if (a.has("value") && !a.isNull("value")) T(money(a.optDouble("value"), a.optString("currency")), weight = FontWeight.SemiBold, num = true)
            }
        }
    }
    if (imp) ImportSheet(app, org.ghiras.app.data.Importer.Kind.Aid) { imp = false }
    if (batch) {
        var t by remember { mutableStateOf(types.first().optString("id")) }; var qty by remember { mutableStateOf("1") }; val money = remember { AidMoney(app.cloud.finance.base) }; var reg by remember { mutableStateOf("") }
        val pool = remember(reg) { st.list("orphans").filter { it.optInt("_del") != 1 && it.optString("status", "active").ifEmpty { "active" } == "active" && (reg.isEmpty() || it.optString("region") == reg) }.sortedBy { it.optString("code").toIntOrNull() ?: Int.MAX_VALUE } }
        val sel = remember(reg) { mutableStateListOf<String>().apply { addAll(pool.map { it.optString("id") }) } }
        Sheet(true, { batch = false }, "توزيع جماعي") { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) { types.forEach { x -> ChipBtn(x.optString("name"), x.optString("id") == t) { t = x.optString("id") } } }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) { ChipBtn("كل المناطق", reg.isEmpty()) { reg = "" }; org.ghiras.app.data.OrphanSchema.REGIONS.forEach { r -> ChipBtn(r, reg == r) { reg = r } } }
            Field("الكمية لكل يتيم", qty, { qty = it.filter(Char::isDigit).take(4) }, keyboard = KeyboardType.Number, ltr = true)
            AidMoneyFields(app, types.firstOrNull { it.optString("id") == t }, money)
            T("${nf(sel.size)} من ${nf(pool.size)} يتيماً نشطاً", size = F.f200, color = p.ink2)
            pool.take(60).forEach { o -> val on = o.optString("id") in sel
                Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable { if (on) sel.remove(o.optString("id")) else sel.add(o.optString("id")) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(22.dp).clip(RoundedCornerShape(7.dp)).background(if (on) p.primary else p.ink.copy(.08f)), Alignment.Center) { if (on) Ic("check", 14.dp, p.onPrimary) }
                    T(o.optString("nameAr"), Modifier.weight(1f), maxLines = 1); T("OR" + o.optString("code"), size = F.f100, color = p.ink2, num = true) } }
            if (pool.size > 60) T("يظهر أول 60؛ التوزيع يشمل كل المحددين.", size = F.f100, color = p.ink3)
            Btn("تسجيل ${nf(sel.size)} تسليم", { val ids = sel.toList(); save(scope, app, toast, "سُجّل التوزيع", { val tp = types.first { it.optString("id") == t }; money.check(tp); ids.count { id -> runCatching { app.cloud.addAid(id, t, LocalDate.now().toString(), money.qty(tp, qty), "توزيع جماعي", money.value(tp), money.cur) }.isSuccess } }) { batch = false } }, Modifier.fillMaxWidth(), icon = "check", enabled = sel.isNotEmpty())
        } }
    }
    if (add) {
        var q by remember { mutableStateOf("") }; var oid by remember { mutableStateOf("") }; var t by remember { mutableStateOf(types.firstOrNull()?.optString("id").orEmpty()) }
        var qty by remember { mutableStateOf("1") }; val money = remember { AidMoney(app.cloud.finance.base) }; var note by remember { mutableStateOf("") }
        val hits = remember(q) { val n = Text.normalizeAr(q.trim()); if (n.isEmpty()) emptyList() else st.list("orphans").filter { it.optInt("_del") != 1 && (it.optString("nameN").contains(n) || it.optString("code") == q.trim().removePrefix("OR").removePrefix("or")) }.take(5) }
        Sheet(true, { add = false }, "تسليم مساعدة") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (oid.isEmpty()) { SearchBox(q, { q = it }, "اسم اليتيم أو رمزه")
                    hits.forEach { o -> RowItem(o.optString("nameAr"), sub = "OR${o.optString("code")}", onClick = { oid = o.optString("id") }, lead = { PortraitRing(o, 36.dp, false) }) } }
                else { val (nm, code) = names[oid] ?: ("—" to ""); RowItem(nm, sub = "OR$code · تغيير", onClick = { oid = "" }, icon = "orphans") }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) { types.forEach { x -> ChipBtn(x.optString("name"), x.optString("id") == t) { t = x.optString("id") } } }
                Field("الكمية", qty, { qty = it.filter(Char::isDigit).take(5) }, keyboard = KeyboardType.Number, ltr = true)
                AidMoneyFields(app, types.firstOrNull { it.optString("id") == t }, money)
                Field("ملاحظة", note, { note = it.take(300) })
                Btn("حفظ التسليم", { save(scope, app, toast, "سُجّل التسليم", { val tp = types.first { it.optString("id") == t }; app.cloud.addAid(oid, t, LocalDate.now().toString(), money.qty(tp, qty), note, money.value(tp), money.cur) }) { add = false } }, Modifier.fillMaxWidth(), icon = "check", enabled = oid.isNotEmpty() && t.isNotEmpty())
            }
        }
    }
}
