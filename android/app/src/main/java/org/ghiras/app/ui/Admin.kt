package org.ghiras.app.ui

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.ghiras.app.Files
import org.ghiras.app.data.Accounts
import org.ghiras.app.data.Admin
import org.ghiras.app.data.Finance
import org.json.JSONObject

private fun <T> act(scope: kotlinx.coroutines.CoroutineScope, app: AppState, toast: Toaster, msg: String?, block: () -> T, done: (T) -> Unit = {}) {
    scope.launch { runCatching { withContext(Dispatchers.IO) { block() } }.onSuccess { if (msg != null) toast.show(msg); done(it); launch(Dispatchers.IO) { runCatching { app.cloud.sync() } } }.onFailure { toast.show(it.message ?: "تعذّر التنفيذ", "error") } }
}

// ═════ الحسابات ═════
@Composable
fun AccountsScreen(app: AppState, caps: Caps) {
    val p = P; val sync by app.cloud.state.collectAsState(); val acc = app.cloud.accounts; val toast = LocalToast.current; val scope = rememberCoroutineScope(); val ctx = LocalContext.current
    var tab by remember { mutableStateOf("team") }; var add by remember { mutableStateOf(false) }; var open by remember { mutableStateOf<JSONObject?>(null) }; var q by remember { mutableStateOf("") }
    val all = remember(sync.rev) { acc.users() }
    val rows = all.filter { (if (tab == "team") it.optString("role") != "orphan" else it.optString("role") == "orphan") && (q.isBlank() || "${it.optString("displayName")} ${it.optString("username")} ${it.optString("orphanCode")}".contains(q.trim(), true)) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp)) {
        item { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SubHead("${nf(all.count { it.optString("role") != "orphan" })} في الفريق · ${nf(all.count { it.optString("role") == "orphan" })} حساب يتيم") { Btn("حساب", { add = true }, icon = "plus", small = true) }
            Tabs(listOf("team" to "الفريق", "orphans" to "حسابات الأيتام"), tab, { tab = it })
            SearchBox(q, { q = it }, "الاسم أو اسم المستخدم"); Spacer(Modifier.height(4.dp)) } }
        if (rows.isEmpty()) item { EmptyCard("accounts", "لا حسابات", if (tab == "team") "أضف أعضاء الفريق بأدوارهم." else "تُنشأ حسابات الأيتام عند اعتماد التسجيل أو من هنا.") }
        else items(rows, key = { it.optString("id") }) { u -> ListRow(rows.first() === u, rows.last() === u, { open = u }) {
            Avatar(u.optString("displayName"), u.optString("role"), 44.dp)
            Column(Modifier.weight(1f)) { T(u.optString("displayName"), weight = FontWeight.SemiBold, maxLines = 1); T("@${u.optString("username")} · ${Accounts.ROLES.firstOrNull { it.first == u.optString("role") }?.second.orEmpty()}${u.optString("orphanCode").takeIf { it.isNotEmpty() }?.let { " · OR$it" }.orEmpty()}", size = F.f100, color = p.ink2, maxLines = 1) }
            when { u.optInt("active", 1) == 0 -> Chip("موقوف", tone = Tone.Bad, minH = 24.dp); u.optInt("mustChange") == 1 -> Chip("مؤقتة", tone = Tone.Warn, minH = 24.dp) }
        } }
    }
    if (add) { val v = remember { mutableStateMapOf("username" to "", "displayName" to "", "role" to if (tab == "orphans") "orphan" else "officer", "password" to Accounts.tempPassword(), "orphanCode" to "") }
        Sheet(true, { add = false }, "حساب جديد") { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Field("الاسم الظاهر", v["displayName"]!!, { v["displayName"] = it.take(60) }); Field("اسم المستخدم", v["username"]!!, { v["username"] = it.take(64) }, ltr = true)
            SelectField("الدور", v["role"]!!, Accounts.ROLES) { v["role"] = it }
            if (v["role"] == "orphan") Field("رمز اليتيم", v["orphanCode"]!!, { v["orphanCode"] = it.take(12) }, ltr = true)
            Field("كلمة المرور المؤقتة", v["password"]!!, { v["password"] = it.take(128) }, ltr = true)
            T("يغيّرها صاحب الحساب عند أول دخول.", size = F.f100, color = p.ink2)
            Btn("إنشاء الحساب", { act(scope, app, toast, "تم إنشاء الحساب", { acc.create(v["username"]!!, v["displayName"]!!, v["role"]!!, v["password"]!!, v["orphanCode"]!!) }) {
                add = false; Files.shareText(ctx, "${org.ghiras.app.Config.NAME}\nاسم المستخدم: ${it.optString("username")}\nكلمة المرور المؤقتة: ${v["password"]}", "بيانات الدخول") } }, Modifier.fillMaxWidth(), icon = "check")
        } } }
    open?.let { u0 -> val u = remember(sync.rev) { app.cloud.store.get("users", u0.optString("id")) ?: u0 }; var pw by remember { mutableStateOf<String?>(null) }; var del by remember { mutableStateOf(false) }
        var role by remember { mutableStateOf(u.optString("role")) }; var name by remember { mutableStateOf(u.optString("displayName")) }
        Sheet(true, { open = null }, u.optString("displayName")) { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            T("@${u.optString("username")}", color = p.ink2, num = true)
            Field("الاسم الظاهر", name, { name = it.take(60) }); SelectField("الدور", role, Accounts.ROLES) { role = it }
            if (name != u.optString("displayName") || role != u.optString("role")) Btn("حفظ التعديل", { act(scope, app, toast, "حُفظ الحساب", { acc.update(u.optString("id"), name, role, null, null) }) }, Modifier.fillMaxWidth(), icon = "check")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn(if (pw == null) "إظهار كلمة المرور" else pw!!.ifEmpty { "غير متاحة" }, { act(scope, app, toast, null, { acc.reveal(u.optString("id")) }) { pw = it.first } }, Modifier.weight(1f), kind = BtnKind.Line, icon = "eye")
                Btn("كلمة مؤقتة", { act(scope, app, toast, null, { acc.resetTemp(u.optString("id")) }) { pw = it; toast.show("كلمة المرور المؤقتة: $it") } }, Modifier.weight(1f), kind = BtnKind.Line, icon = "key")
            }
            if (pw?.isNotEmpty() == true) Btn("مشاركة بيانات الدخول", { Files.shareText(ctx, "${org.ghiras.app.Config.NAME}\nاسم المستخدم: ${u.optString("username")}\nكلمة المرور: $pw", "بيانات الدخول") }, Modifier.fillMaxWidth(), kind = BtnKind.Ghost, icon = "share")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val on = u.optInt("active", 1) == 1
                Btn(if (on) "إيقاف" else "تفعيل", { act(scope, app, toast, if (on) "أُوقف الحساب" else "فُعّل الحساب", { acc.update(u.optString("id"), null, null, !on, null) }) }, Modifier.weight(1f), kind = BtnKind.Line, icon = if (on) "lock" else "check")
                Btn("حذف", { del = true }, Modifier.weight(1f), kind = BtnKind.Ghost, icon = "trash")
            }
            if (del) Btn("تأكيد الحذف النهائي", { act(scope, app, toast, "حُذف الحساب", { acc.delete(u.optString("id")) }) { open = null } }, Modifier.fillMaxWidth(), icon = "trash")
        } } }
}

// ═════ طلبات الأيتام ═════
@Composable
fun RequestsScreen(app: AppState, caps: Caps) {
    val p = P; val sync by app.cloud.state.collectAsState(); val ad = app.cloud.admin; val toast = LocalToast.current; val scope = rememberCoroutineScope()
    val rs = remember(sync.rev) { ad.requests() }; var rj by remember { mutableStateOf<JSONObject?>(null) }; var ul by remember { mutableStateOf<JSONObject?>(null) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { SubHead("${nf(rs.count { it.optString("status", "pending") == "pending" })} قيد المراجعة · طلبات الأيتام لتحديث بياناتهم أو فتح ملفاتهم.") }
        if (rs.isEmpty()) item { EmptyCard("doc", "لا طلبات", "تصل هنا طلبات الأيتام من بوابتهم.") }
        items(rs, key = { it.optString("id") }) { r -> val o = app.cloud.store.get("orphans", r.optString("orphanId")); val s = r.optString("status", "pending"); val f = r.optString("field")
            Column(Modifier.fillMaxWidth().webSurface(webShape(22.dp, 6.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (o != null) PortraitRing(o, 40.dp, false)
                    Column(Modifier.weight(1f)) { T(o?.optString("nameAr") ?: "—", weight = FontWeight.SemiBold); T("OR${o?.optString("code").orEmpty()} · ${r.optString("requestedBy")}", size = F.f100, color = p.ink2) }
                    Chip(Admin.CR_ST[s] ?: s, tone = when (s) { "applied" -> Tone.Ok; "rejected" -> Tone.Bad; else -> Tone.Warn }, minH = 24.dp)
                }
                KvCard("doc", Admin.CR_LABEL[f] ?: f, listOfNotNull(if (s == "pending" && f !in setOf("unlock", "other")) "الحالي" to (o?.optString(f)?.ifEmpty { null } ?: "—") else null,
                    if (f != "unlock") "المطلوب" to ad.crValue(r).ifEmpty { "—" } else null, r.optString("note").takeIf { it.isNotEmpty() }?.let { "الملاحظة" to it }, r.optString("reviewNote").takeIf { it.isNotEmpty() }?.let { "رد الإدارة" to it }), wide = setOf("المطلوب", "الملاحظة", "رد الإدارة"))
                if (s == "pending" && caps.can("orphans.write")) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (f) { "unlock" -> Btn("فتح التعديل", { ul = r }, icon = "edit", small = true); "other" -> Btn("تم التنفيذ", { act(scope, app, toast, "وُسم «تم التنفيذ»", { ad.markDone(r.optString("id")) }) }, icon = "check", small = true)
                        else -> Btn("تطبيق", { act(scope, app, toast, "طُبّق التعديل · تم التنفيذ", { ad.applyChange(r) }) }, icon = "check", small = true) }
                    Btn("رفض", { rj = r }, kind = BtnKind.Ghost, icon = "x", small = true)
                }
            } }
    }
    rj?.let { r -> var note by remember { mutableStateOf("") }; Sheet(true, { rj = null }, "رفض الطلب") {
        Field("سبب الرفض (يظهر لليتيم)", note, { note = it.take(300) }); Spacer(Modifier.height(12.dp))
        Btn("رفض الطلب", { act(scope, app, toast, "رُفض الطلب", { ad.reject(r.optString("id"), note) }) { rj = null } }, Modifier.fillMaxWidth()) } }
    ul?.let { r -> var h by remember { mutableStateOf(48) }; Sheet(true, { ul = null }, "فتح التعديل لليتيم") {
        T("يعدّل اليتيم بياناته ومرفقاته خلال المدة المحددة، ثم يُقفل الملف تلقائياً.", color = p.ink2); Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Admin.UNLOCK_H.forEach { x -> ChipBtn("$x ساعة", h == x) { h = x } } }; Spacer(Modifier.height(12.dp))
        Btn("فتح التعديل", { act(scope, app, toast, "فُتح التعديل $h ساعة", { ad.unlock(r.optString("orphanId"), h, r.optString("id")) }) { ul = null } }, Modifier.fillMaxWidth(), icon = "edit") } }
}

// ═════ التسجيل ═════
@Composable
fun RegistrationScreen(app: AppState, caps: Caps) {
    val p = P; val sync by app.cloud.state.collectAsState(); val ad = app.cloud.admin; val toast = LocalToast.current; val scope = rememberCoroutineScope(); val ctx = LocalContext.current
    var tab by remember { mutableStateOf("req") }; var gen by remember { mutableStateOf(false) }; var open by remember { mutableStateOf<JSONObject?>(null) }
    val reqs = remember(sync.rev) { ad.regRequests() }; val codes = remember(sync.rev, tab) { if (tab == "codes") ad.codes() else emptyList() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp)) {
        item { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SubHead("رموز لمرة واحدة تُرسل للأسر، وطلبات مشفّرة لا يفتحها إلا الفريق.") { if (caps.can("reg.write") || caps.can("users.manage")) Btn("رموز", { gen = true }, icon = "key", small = true) }
            Tabs(listOf("req" to "الطلبات ${nf(reqs.count { it.optString("status", "pending") == "pending" })}", "codes" to "الرموز"), tab, { tab = it }); Spacer(Modifier.height(4.dp)) } }
        if (tab == "req") { if (reqs.isEmpty()) item { EmptyCard("idcard", "لا طلبات تسجيل", "أنشئ رمزاً وأرسله للأسرة لتسجّل من التطبيق.") }
            else items(reqs, key = { it.optString("id") }) { r -> val s = r.optString("status", "pending")
                ListRow(reqs.first() === r, reqs.last() === r, { open = r }) { TypeIc("idcard")
                    Column(Modifier.weight(1f)) { T(r.optString("name").ifEmpty { "طلب " + r.optString("id").take(8).uppercase() }, weight = FontWeight.SemiBold, maxLines = 1); T(relTime(r.optLong("submittedAt")) + (r.optString("orphanCode").takeIf { it.isNotEmpty() }?.let { " · OR$it" } ?: ""), size = F.f100, color = p.ink2) }
                    Chip(Admin.REG_ST[s] ?: s, tone = when (s) { "approved" -> Tone.Ok; "rejected" -> Tone.Bad; else -> Tone.Warn }, minH = 24.dp) } } }
        else { if (codes.isEmpty()) item { EmptyCard("key", "لا رموز بعد", "أنشئ رمزاً لكل أسرة؛ يُستخدم مرة واحدة.") }
            else items(codes, key = { it.h }) { c -> val used = reqs.any { it.optString("code") == c.h }; val expired = c.exp < System.currentTimeMillis()
                ListRow(codes.first() === c, codes.last() === c, null) { TypeIc(if (used) "check" else "key")
                    Column(Modifier.weight(1f)) { T(if (c.plain.isNotEmpty()) Admin.fmtCode(c.plain) else "••••-••••", weight = FontWeight.SemiBold, num = true); T(listOf(c.label, if (used) "مستخدم" else if (c.revoked) "ملغى" else if (expired) "منتهي" else "متاح").filter { it.isNotEmpty() }.joinToString(" · "), size = F.f100, color = p.ink2) }
                    if (!used && !c.revoked && !expired) { SquareBtn("wa", { openUrl(ctx, "https://wa.me/?text=" + android.net.Uri.encode(ad.shareText(c.plain, c.exp))) }, "واتساب")
                        SquareBtn("x", { act(scope, app, toast, "أُلغي الرمز", { ad.revokeCode(c.h) }) }, "إلغاء") } } } }
    }
    if (gen) { var n by remember { mutableStateOf(1) }; var days by remember { mutableStateOf(30) }; var label by remember { mutableStateOf("") }
        Sheet(true, { gen = false }, "رموز تسجيل جديدة") { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!ad.regReady) T("يُفعّل مدير النظام التسجيل أولاً من تبويب التسجيل في الموقع (يُنشئ مفتاح الجمعية).", color = p.warn)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf(1, 5, 10, 20).forEach { x -> ChipBtn(if (x == 1) "رمز واحد" else "$x رموز", n == x) { n = x } } }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf(7 to "أسبوع", 30 to "شهر", 90 to "3 أشهر").forEach { (d, l) -> ChipBtn(l, days == d) { days = d } } }
            Field("ملاحظة (اسم الأسرة أو الحملة)", label, { label = it.take(60) })
            Btn("إنشاء وتفعيل", { act(scope, app, toast, null, { ad.makeCodes(n, days, label) }) { made -> gen = false; tab = "codes"
                Files.shareText(ctx, made.joinToString("\n\n— — —\n\n") { ad.shareText(it.first, it.second) }, "رموز التسجيل") } }, Modifier.fillMaxWidth(), icon = "key", enabled = ad.regReady)
        } } }
    open?.let { r -> val pl by produceState<Result<JSONObject>?>(null, r) { value = withContext(Dispatchers.Default) { runCatching { ad.payload(r) } } }; var note by remember { mutableStateOf("") }
        Sheet(true, { open = null }, "طلب تسجيل") { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when { pl == null -> T("جارٍ فك التشفير…", color = p.ink2); pl!!.isFailure -> T(pl!!.exceptionOrNull()?.message ?: "تعذّر فتح الطلب", color = p.danger)
                else -> { val x = pl!!.getOrThrow(); val labels = org.ghiras.app.data.OrphanSchema.FIELDS.associate { it.k to it.l }
                    KvCard("orphans", "البيانات", Admin.REG_FIELDS.map { (labels[it] ?: it) to x.optString(it).ifEmpty { "—" } })
                    T("الصور: " + Admin.REG_KINDS.filter { x.optJSONObject("photos")?.has(it) == true }.joinToString("، ") { org.ghiras.app.data.Media.SPEC[it]?.label ?: it }, size = F.f200, color = p.ink2) } }
            if (r.optString("status", "pending") == "pending" && pl?.isSuccess == true) {
                if (caps.can("users.manage")) Btn("اعتماد وإنشاء الملف", { act(scope, app, toast, null, { ad.approve(r) }) { (o, pw) -> open = null; toast.show("اعتُمد: OR${o.optString("code")}" + (pw?.let { " · حساب اليتيم جاهز" } ?: "")); app.go("orphans", "o:" + o.optString("id")) } }, Modifier.fillMaxWidth(), icon = "check")
                Field("سبب الرفض", note, { note = it.take(300) })
                Btn("رفض الطلب", { act(scope, app, toast, "رُفض الطلب", { ad.rejectReg(r.optString("id"), note) }) { open = null } }, Modifier.fillMaxWidth(), kind = BtnKind.Ghost, icon = "x")
            }
        } } }
}

// ═════ النسخ والسلة ═════
@Composable
fun BackupScreen(app: AppState, caps: Caps) {
    val p = P; val sync by app.cloud.state.collectAsState(); val ad = app.cloud.admin; val toast = LocalToast.current; val scope = rememberCoroutineScope()
    val rows = remember(sync.rev) { ad.trash() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp)) {
        item { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth().webSurface(webShape(22.dp, 6.dp)).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                TypeIc("refresh"); Column(Modifier.weight(1f)) { T("النسخة السحابية", weight = FontWeight.SemiBold); T(syncLineText(sync), size = F.f100, color = p.ink2) }
                Btn("مزامنة", { scope.launch { app.cloud.sync(true) } }, kind = BtnKind.Line, icon = "refresh", small = true, busy = sync.status == "syncing") }
            if (app.cloud.user.value?.staff == true) { SecHeader("نسخة على الهاتف"); BackupActions(app) }
            SubHead("سلة المحذوفات (${nf(rows.size)}) · يمكن الاستعادة خلال 30 يوماً."); Spacer(Modifier.height(4.dp)) } }
        if (rows.isEmpty()) item { EmptyCard("trash", "السلة فارغة", "ما يُحذف من ملفات وسجلات يظهر هنا ويمكن استعادته.") }
        else items(rows, key = { it.optString("key").ifEmpty { it.optString("id") } }) { t -> val rec = t.optJSONObject("rec") ?: JSONObject()
            ListRow(rows.first() === t, rows.last() === t, null) { TypeIc("trash")
                Column(Modifier.weight(1f)) { T(rec.optString("nameAr").ifEmpty { rec.optString("name").ifEmpty { rec.optString("desc").ifEmpty { rec.optString("month").ifEmpty { "—" } } } }, weight = FontWeight.Medium, maxLines = 1); T("${STORE_AR[t.optString("store")] ?: t.optString("store")} · ${relTime(t.optLong("at"))}", size = F.f100, color = p.ink2) }
                if (caps.can("trash.restore")) Btn("استعادة", { act(scope, app, toast, "استُعيد", { ad.restore(t.optString("key").ifEmpty { t.optString("id") }) }) }, kind = BtnKind.Line, icon = "history", small = true) } }
    }
}
private val STORE_AR = mapOf("orphans" to "الأيتام", "sponsorships" to "الكفالات", "aid" to "المساعدات", "followups" to "المتابعات", "donors" to "المتبرعون", "staff" to "الموظفون", "staffPay" to "صرف الموظفين", "projects" to "المشاريع", "expenses" to "المصروفات", "orphanDonor" to "روابط الكفالة", "aidTypes" to "أنواع المساعدات")

// ═════ الإعدادات ═════
@Composable
fun SettingsScreen(app: AppState, caps: Caps) {
    val p = P; val sync by app.cloud.state.collectAsState(); val fin = app.cloud.finance; val ad = app.cloud.admin; val toast = LocalToast.current; val scope = rememberCoroutineScope(); val st = app.cloud.store
    var lockMin by remember { mutableStateOf(st.kv("lockMin")?.toIntOrNull() ?: 0) }; var pw by remember { mutableStateOf(false) }
    var cur by remember { mutableStateOf(false) }; var type by remember { mutableStateOf<JSONObject?>(null) }
    val B = remember(sync.rev) { fin.base }; var fee by remember(sync.rev) { mutableStateOf(plain(fin.fee)) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SecHeader("الحساب والأمان")
        ListBox {
            RowItem("تغيير كلمة المرور", "key", onClick = { pw = true })
            RowItem("منع تصوير الشاشة", "shield", "يخفي بيانات الأيتام من لقطات الشاشة والتسجيل", divider = true, onClick = { app.setSecure(!app.secure) }, trailing = { Toggle(app.secure) })
            RowItem("قفل التطبيق", "lock", if (lockMin == 0) "معطّل" else if (lockMin == 1) "بعد 30 ثانية من الخروج · بقفل الهاتف" else "بعد $lockMin دقائق من الخروج · بقفل الهاتف", divider = true)
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf(0 to "معطّل", 1 to "30 ث", 5 to "5 د", 10 to "10 د", 30 to "30 د").forEach { (m, l) -> ChipBtn(l, lockMin == m) { lockMin = m; st.kv("lockMin", m.toString()) } } }
        SecHeader("المزامنة والملفات")
        ListBox { RowItem(syncTitle(sync), "refresh", syncLineText(sync), onClick = { app.sync = true })
            RowItem("مجلد التطبيق على الهاتف", "folder", "المستندات والصور والنسخ الاحتياطية", divider = true, onClick = { app.folder = true }) }
        if (caps.can("finance.write")) {
            SecHeader("المال")
            Column(Modifier.fillMaxWidth().webSurface(webShape(22.dp, 6.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SelectField("العملة الأساسية", B, fin.currencies().map { it.first to "${it.first} · ${it.second}" }) { if (it.isNotEmpty() && it != B) act(scope, app, toast, "تغيّرت العملة الأساسية", { ad.setSetting("finance.baseCurrency", it) }) }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field("عمولة التحويل الافتراضية ($B)", fee, { fee = it.filter { c -> c.isDigit() || c == '.' }.take(6) }, Modifier.weight(1f), ltr = true, keyboard = KeyboardType.Decimal)
                    Btn("حفظ", { act(scope, app, toast, "حُفظت العمولة", { ad.setSetting("finance.transferFeeILS", fee.toDoubleOrNull() ?: 0.0) }) }, kind = BtnKind.Line, small = true) }
                Btn("إضافة عملة", { cur = true }, kind = BtnKind.Line, icon = "plus", small = true)
            }
        }
        if (caps.can("aid.write")) {
            SecHeader("أنواع المساعدات")
            val types = remember(sync.rev) { st.list("aidTypes").filter { it.optInt("_del") != 1 }.sortedBy { it.optInt("order", 99) } }
            ListBox { types.forEachIndexed { i, t -> RowItem(t.optString("name"), "aid", listOf(t.optString("unit"), if (t.optInt("active", 1) == 0) "معطّل" else "").filter { it.isNotEmpty() }.joinToString(" · "), divider = i > 0, onClick = { type = t }) }
                RowItem("نوع جديد", "plus", divider = types.isNotEmpty(), onClick = { type = JSONObject() }) }
        }
        if (caps.can("settings.write")) LetterheadSection(app)
        SecHeader("عن التطبيق")
        ListBox { RowItem("تحديث التطبيق", "download", "الإصدار ${org.ghiras.app.BuildConfig.VERSION_NAME} · الفحص والتنزيل والتثبيت من هنا", onClick = { app.update = true }) }
    }
    if (pw) PasswordSheet(app) { pw = false }
    if (cur) { var c by remember { mutableStateOf("") }; var n by remember { mutableStateOf("") }; var s by remember { mutableStateOf("") }
        Sheet(true, { cur = false }, "عملة جديدة") { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Field("الرمز (مثل JOD)", c, { c = it.uppercase().take(3) }, ltr = true); Field("الاسم", n, { n = it.take(30) }); Field("الرمز المختصر (مثل د.أ)", s, { s = it.take(4) })
            Btn("إضافة", { act(scope, app, toast, "أُضيفت العملة", { ad.addCurrency(c, n, s) }) { cur = false } }, Modifier.fillMaxWidth(), icon = "check") } } }
    type?.let { t -> var n by remember { mutableStateOf(t.optString("name")) }; var u by remember { mutableStateOf(t.optString("unit")) }; var on by remember { mutableStateOf(t.optInt("active", 1) != 0) }
        Sheet(true, { type = null }, if (t.has("id")) "تعديل النوع" else "نوع مساعدة جديد") { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Field("الاسم", n, { n = it.take(40) }); Field("الوحدة (طرد، كيس…)", u, { u = it.take(20) })
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).pressable({ on = !on }), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) { T("مفعّل"); Toggle(on) }
            Btn("حفظ", { act(scope, app, toast, "حُفظ النوع", { ad.saveAidType(t.optString("id").ifEmpty { null }, n, u, on) }) { type = null } }, Modifier.fillMaxWidth(), icon = "check") } } }
}

@Composable
fun PasswordSheet(app: AppState, close: () -> Unit) {
    val toast = LocalToast.current; val scope = rememberCoroutineScope(); var old by remember { mutableStateOf("") }; var n1 by remember { mutableStateOf("") }; var n2 by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }
    Sheet(true, close, "تغيير كلمة المرور") { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Field("كلمة المرور الحالية", old, { old = it }, ltr = true, password = true); Field("الجديدة (8 أحرف على الأقل، حروف وأرقام)", n1, { n1 = it }, ltr = true, password = true); Field("تأكيد الجديدة", n2, { n2 = it }, ltr = true, password = true)
        Btn("تغيير", { if (n1 != n2) toast.show("التأكيد لا يطابق", "error") else { busy = true; scope.launch { runCatching { withContext(Dispatchers.IO) { app.cloud.accounts.setOwn(n1, old) } }.onSuccess { toast.show("تغيّرت كلمة المرور"); close() }.onFailure { toast.show(it.message ?: "تعذّر التغيير", "error") }; busy = false } } }, Modifier.fillMaxWidth(), icon = "check", busy = busy)
    } }
}

// كلمة مرور جديدة إلزامية عند الدخول بكلمة مؤقتة
@Composable
fun ForcePassword(app: AppState) {
    val p = P; val toast = LocalToast.current; val scope = rememberCoroutineScope(); var n1 by remember { mutableStateOf("") }; var n2 by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) {
        TypeIc("key", size = 56.dp); T("اختر كلمة مرور جديدة", size = F.f600, weight = FontWeight.SemiBold)
        T("دخلت بكلمة مؤقتة؛ اختر كلمتك الخاصة لتكمل. 8 أحرف على الأقل تمزج الحروف بالأرقام.", color = p.ink2)
        Field("كلمة المرور الجديدة", n1, { n1 = it }, ltr = true, password = true); Field("تأكيدها", n2, { n2 = it }, ltr = true, password = true)
        Btn("حفظ والمتابعة", { if (n1 != n2) toast.show("التأكيد لا يطابق", "error") else { busy = true; scope.launch { runCatching { withContext(Dispatchers.IO) { app.cloud.accounts.setOwn(n1) } }.onFailure { toast.show(it.message ?: "تعذّر الحفظ", "error") }; busy = false } } }, Modifier.fillMaxWidth(), icon = "check", busy = busy)
        Btn("الدخول بحساب آخر", { app.cloud.logout(false) }, Modifier.fillMaxWidth(), kind = BtnKind.Ghost)
    }
}

// قفل التطبيق بقفل الهاتف (بصمة أو رمز الجهاز)
@Composable
fun LockScreen(app: AppState) {
    val p = P; val ctx = LocalContext.current; val u = app.cloud.user.value
    fun unlock() { val a = ctx as? FragmentActivity ?: run { app.locked = false; return }
        val auth = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if (BiometricManager.from(a).canAuthenticate(auth) != BiometricManager.BIOMETRIC_SUCCESS) { app.locked = false; return }
        BiometricPrompt(a, ContextCompat.getMainExecutor(a), object : BiometricPrompt.AuthenticationCallback() { override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult) { app.locked = false } })
            .authenticate(BiometricPrompt.PromptInfo.Builder().setTitle(org.ghiras.app.Config.NAME).setSubtitle("افتح التطبيق").setAllowedAuthenticators(auth).build()) }
    LaunchedEffect(Unit) { unlock() }
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) {
        TypeIc("lock", size = 64.dp); T("مرحباً مجدداً${u?.let { "، ${it.name}" } ?: ""}", size = F.f600, weight = FontWeight.SemiBold, align = TextAlign.Center)
        T("التطبيق مقفل لحماية بيانات الأيتام.", color = p.ink2, align = TextAlign.Center)
        Btn("فتح", ::unlock, Modifier.fillMaxWidth(), icon = "lock"); Btn("الدخول بحساب آخر", { app.locked = false; app.cloud.logout(false) }, Modifier.fillMaxWidth(), kind = BtnKind.Ghost)
    }
}
