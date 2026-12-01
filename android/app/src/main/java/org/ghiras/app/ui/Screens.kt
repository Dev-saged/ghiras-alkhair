package org.ghiras.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.ghiras.app.BuildConfig
import org.ghiras.app.Config
import org.ghiras.app.core.Text
import org.ghiras.app.data.Cloud
import org.ghiras.app.data.SyncState
import org.ghiras.app.data.User
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime

private val GENDER = mapOf("m" to "ذكر", "f" to "أنثى", "male" to "ذكر", "female" to "أنثى")
private val STATUS = mapOf("active" to "نشط", "review" to "قيد المراجعة", "suspended" to "موقوف", "graduated" to "متخرج")
private val LOSS = mapOf("father" to "يتيم الأب", "mother" to "يتيم الأم", "both" to "يتيم الأبوين")
private val SP = mapOf("received" to "مستلمة", "paid" to "مستلمة", "pending" to "قيد الانتظار", "due" to "قيد الانتظار", "notArrived" to "لم تصل", "held" to "لم تصل", "cancelled" to "لم تصل", "review" to "قيد المراجعة")
private fun greeting() = when (LocalTime.now().hour) { in 4..11 -> "صباح الخير"; in 12..16 -> "نهارك سعيد"; else -> "مساء الخير" }

sealed interface Scr { data object Home : Scr; data object Orphans : Scr; data object Settings : Scr; data class Orphan(val id: String) : Scr }

@Composable
fun AppRoot(cloud: Cloud, onPushEnable: () -> Unit) {
    val user by cloud.user.collectAsState()
    val u = user
    if (u == null) { LoginScreen(cloud); return }
    val st by cloud.state.collectAsState()
    var stack by remember { mutableStateOf(listOf<Scr>(Scr.Home)) }
    var aidFor by remember { mutableStateOf<String?>(null) }
    val top = stack.last()
    BackHandler(stack.size > 1) { stack = stack.dropLast(1) }
    val p = LocalPal.current
    Scaffold(containerColor = p.bg, bottomBar = {
        if (top !is Scr.Orphan) NavigationBar(containerColor = p.card) {
            val tabs = buildList { add(Triple(Scr.Home, Ic.home, "الرئيسية")); if (u.staff) add(Triple(Scr.Orphans, Ic.orphans, "الأيتام")); add(Triple(Scr.Settings, Ic.settings, "الإعدادات")) }
            for ((s, ic, l) in tabs) NavigationBarItem(selected = top == s, onClick = { stack = listOf(s) }, icon = { Icon(ic, null) }, label = { Text(l) },
                colors = NavigationBarItemDefaults.colors(selectedIconColor = p.primary, indicatorColor = p.brand.copy(alpha = .18f), unselectedIconColor = p.ink2, unselectedTextColor = p.ink2, selectedTextColor = p.ink))
        }
    }) { pad ->
        AnimatedContent(top, Modifier.padding(pad), transitionSpec = { (slideInHorizontally { -it / 6 } + fadeIn()) togetherWith fadeOut() }, label = "nav") { s ->
            when (s) {
                Scr.Home -> HomeScreen(cloud, u, st, open = { stack = stack + Scr.Orphan(it) }, goOrphans = { stack = listOf(Scr.Orphans) }, addAid = { aidFor = "" })
                Scr.Orphans -> OrphansScreen(cloud, st) { stack = stack + Scr.Orphan(it) }
                Scr.Settings -> SettingsScreen(cloud, u, st, onPushEnable)
                is Scr.Orphan -> OrphanScreen(cloud, u, st, s.id, back = { stack = stack.dropLast(1) }, addAid = { aidFor = s.id })
            }
        }
    }
    aidFor?.let { AidSheet(cloud, it.ifEmpty { null }) { aidFor = null } }
}

@Composable
fun LoginScreen(cloud: Cloud) {
    val p = LocalPal.current; val scope = rememberCoroutineScope()
    var u by remember { mutableStateOf("") }; var pw by remember { mutableStateOf("") }; var err by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }
    fun go() { if (busy) return; err = ""; busy = true; scope.launch { try { withContext(Dispatchers.IO) { cloud.login(u, pw) }; withContext(Dispatchers.IO) { cloud.sync() } } catch (e: Exception) { err = e.message ?: "تعذّر الدخول" } finally { busy = false } } }
    Column(Modifier.fillMaxSize().background(p.bg).verticalScroll(rememberScrollState()).padding(20.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Spacer(Modifier.height(24.dp))
        Hero(Config.NAME, Config.PROMISE, Modifier.heightIn(min = 180.dp))
        Card {
            Text("تسجيل الدخول", style = MaterialTheme.typography.titleLarge)
            Text("بحساب الجمعية نفسه المستخدم على الموقع", color = p.ink2, style = MaterialTheme.typography.bodyMedium)
            OutlinedTextField(u, { u = it }, Modifier.fillMaxWidth(), label = { Text("اسم المستخدم") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next))
            OutlinedTextField(pw, { pw = it }, Modifier.fillMaxWidth(), label = { Text("كلمة المرور") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done), keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { go() }))
            if (err.isNotEmpty()) Text(err, color = p.danger, style = MaterialTheme.typography.bodyMedium)
            Button({ go() }, Modifier.fillMaxWidth().height(52.dp), enabled = !busy && u.isNotBlank() && pw.isNotEmpty(), shape = RoundedCornerShape(16.dp)) { if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = p.onPrimary) else Text("دخول") }
        }
        Text("v${BuildConfig.VERSION_NAME}", color = p.ink3, style = MaterialTheme.typography.labelSmall, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
    }
}

@Composable
fun SyncPill(st: SyncState) {
    val (tone, ic, t) = when {
        st.status == "offline" -> Triple(Color(0xFFF1CF7C), Ic.offline, if (st.pending > 0) "دون اتصال · ${st.pending} تعديل ينتظر" else "دون اتصال · محفوظ على جهازك")
        st.status == "syncing" -> Triple(Color(0xFFF1CF7C), Ic.refresh, "جارٍ الإرسال والاستقبال…")
        st.status == "ok" && st.pending > 0 -> Triple(Color(0xFFF1CF7C), Ic.refresh, "${st.pending} تعديل في الطريق للفريق")
        st.status == "ok" -> Triple(Color(0xFFBFE58F), Ic.check, "كل شيء محفوظ ووصل للجميع")
        st.status == "outdated" -> Triple(Color(0xFFF4867E), Ic.alert, "حدّث التطبيق لتستمر المزامنة")
        st.status == "error" -> Triple(Color(0xFFF4867E), Ic.alert, st.msg.ifEmpty { "تعذّرت المزامنة" })
        else -> Triple(Color(0xFFF1CF7C), Ic.globe, "جارٍ الاتصال…")
    }
    Row(Modifier.clip(CircleShape).background(Color.White.copy(alpha = .1f)).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(ic, null, tint = tone, modifier = Modifier.size(16.dp)); Text(t, color = Color(0xFFE9F2DE), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private data class Q(val icon: androidx.compose.ui.graphics.vector.ImageVector, val tone: Color, val label: String, val n: Int, val go: (() -> Unit)?)

@Composable
fun HomeScreen(cloud: Cloud, u: User, st: SyncState, open: (String) -> Unit, goOrphans: () -> Unit, addAid: () -> Unit) {
    val p = LocalPal.current
    if (!u.staff) { PortalScreen(cloud, u, st); return }
    val data by produceState<List<Q>?>(null, st.rev) { value = withContext(Dispatchers.IO) {
        val today = LocalDate.now().toString(); val week = LocalDate.now().plusDays(7).toString(); val month = today.take(7)
        val fu = cloud.store.list("followups").filter { it.optString("status") != "done" && it.optString("due").isNotEmpty() }
        val orphans = cloud.store.list("orphans"); val sp = cloud.store.list("sponsorships")
        val received = sp.filter { it.optString("month") == month && SP[it.optString("status")] == "مستلمة" }.map { it.optString("orphanId") }.toSet()
        val active = orphans.filter { it.optString("status", "active") == "active" }
        val linked = cloud.store.list("orphanDonor").map { it.optString("orphanId") }.toSet()
        listOf(
            Q(Ic.alert, p.danger, "لم يستلم كفالة ${Text.monthName(month)}", active.count { it.optString("id") in linked && it.optString("id") !in received }, goOrphans),
            Q(Ic.followups, p.danger, "متابعات متأخرة", fu.count { it.optString("due") < today }, null),
            Q(Ic.calendar, p.warn, "متابعات خلال أسبوع", fu.count { it.optString("due") in today..week }, null),
            Q(Ic.sponsor, p.info, "طلبات تعديل من الأيتام", if (u.role in setOf("admin", "officer")) cloud.store.list("changeRequests").count { it.optString("status", "pending") == "pending" } else 0, null),
        ).filter { it.n > 0 }.sortedByDescending { it.n } + listOf(Q(Ic.orphans, p.brand, "إجمالي الأيتام", orphans.size, goOrphans), Q(Ic.aid, p.ok, "مساعدات ${Text.monthName(month)}", cloud.store.list("aid").count { it.optString("date").startsWith(month) }, null))
    } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Hero("${greeting()}، ${u.name}", "${Config.NAME} · ${u.roleTitle}") { Spacer(Modifier.height(6.dp)); SyncPill(st) } }
        item {
            Card {
                SecTitle(Ic.alert, "ينتظر انتباهك")
                val d = data
                if (d == null) repeat(3) { Skeleton() }
                else if (d.size <= 2) Empty(Ic.check, "لا شيء ينتظرك الآن", "كل الملفات والمتابعات والكفالات في وضعها الصحيح.")
                d?.forEach { q -> Row56(q.go) { TypeIc(q.icon, q.tone); Text(q.label, Modifier.weight(1f), color = p.ink); Pill("${q.n}", q.tone); if (q.go != null) Icon(Ic.chev, null, tint = p.ink3, modifier = Modifier.size(18.dp)) } }
            }
        }
        item {
            Card {
                SecTitle(Ic.leaf, "إجراءات سريعة")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (u.writer) Action(Ic.aid, "تسجيل مساعدة", Modifier.weight(1f), addAid)
                    Action(Ic.search, "بحث عن يتيم", Modifier.weight(1f), goOrphans)
                }
            }
        }
    }
}

@Composable
fun Action(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalPal.current
    Surface(onClick, modifier.heightIn(min = 64.dp), shape = RoundedCornerShape(18.dp), color = p.card2, border = androidx.compose.foundation.BorderStroke(1.dp, p.line)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { TypeIc(icon, p.brand); Text(label, color = p.ink, fontWeight = FontWeight.Medium) }
    }
}

@Composable
fun PortalScreen(cloud: Cloud, u: User, st: SyncState) {
    val p = LocalPal.current
    val o by produceState<JSONObject?>(null, st.rev) { value = withContext(Dispatchers.IO) { cloud.store.get("orphans", u.orphanId) } }
    val aid by produceState(emptyList<JSONObject>(), st.rev) { value = withContext(Dispatchers.IO) { cloud.store.byOrphan("aid", u.orphanId).sortedByDescending { it.optString("date") } } }
    val sp by produceState(emptyList<JSONObject>(), st.rev) { value = withContext(Dispatchers.IO) { cloud.store.byOrphan("sponsorships", u.orphanId).sortedByDescending { it.optString("month") } } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Hero("${greeting()}، ${u.name}", Config.PROMISE) { Spacer(Modifier.height(6.dp)); SyncPill(st) } }
        item { Card { SecTitle(Ic.orphans, "ملفي"); o?.let { KV("الاسم", it.optString("nameAr")); KV("الرمز", "OR${it.optString("code")}"); KV("الحالة", STATUS[it.optString("status", "active")]) } ?: Skeleton() } }
        item { Card { SecTitle(Ic.sponsor, "كفالاتي", "${sp.size}"); if (sp.isEmpty()) Text("لا كفالات مسجلة بعد", color = p.ink2) else sp.take(12).forEach { s -> Row56(null) { Text(Text.monthName(s.optString("month")), Modifier.weight(1f)); Pill(SP[s.optString("status")] ?: "", if (SP[s.optString("status")] == "مستلمة") p.ok else p.warn) } } } }
        item { Card { SecTitle(Ic.aid, "المساعدات", "${aid.size}"); if (aid.isEmpty()) Text("لا مساعدات بعد", color = p.ink2) else aid.take(12).forEach { a -> Row56(null) { Text(a.optString("typeName"), Modifier.weight(1f)); Text(a.optString("date"), color = p.ink3) } } } }
    }
}

@Composable
fun OrphansScreen(cloud: Cloud, st: SyncState, open: (String) -> Unit) {
    val p = LocalPal.current; var q by rememberSaveable { mutableStateOf("") }
    val all by produceState(emptyList<JSONObject>(), st.rev) { value = withContext(Dispatchers.IO) { cloud.store.list("orphans").sortedBy { it.optString("code").toIntOrNull() ?: Int.MAX_VALUE } } }
    val nq = Text.normalizeAr(q).removePrefix("or")
    val rows = remember(all, nq) { if (nq.isBlank()) all else all.filter { Text.normalizeAr(it.optString("nameAr")).contains(nq) || it.optString("code").startsWith(nq.trim()) } }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), placeholder = { Text("ابحث بالاسم أو الرمز") }, leadingIcon = { Icon(Ic.search, null) }, singleLine = true, shape = RoundedCornerShape(18.dp))
        Text("${rows.size} يتيم", color = p.ink3, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(vertical = 8.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
            items(rows, key = { it.optString("id") }) { o ->
                Row56({ open(o.optString("id")) }) {
                    Box(Modifier.size(44.dp).clip(CircleShape).background(p.brand.copy(alpha = .15f)), contentAlignment = Alignment.Center) { Text(o.optString("nameAr").take(1), color = p.brand, fontWeight = FontWeight.Bold) }
                    Column(Modifier.weight(1f)) { Text(o.optString("nameAr"), color = p.ink, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis); Text("OR${o.optString("code")} · ${o.optString("region").ifEmpty { "—" }}", color = p.ink3, style = MaterialTheme.typography.labelMedium) }
                    Icon(Ic.chev, null, tint = p.ink3, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
fun OrphanScreen(cloud: Cloud, u: User, st: SyncState, id: String, back: () -> Unit, addAid: () -> Unit) {
    val p = LocalPal.current
    val o by produceState<JSONObject?>(null, st.rev, id) { value = withContext(Dispatchers.IO) { cloud.store.get("orphans", id) } }
    val g by produceState<JSONObject?>(null, o) { value = withContext(Dispatchers.IO) { o?.optString("guardianId")?.takeIf { it.isNotEmpty() }?.let { cloud.store.get("guardians", it) } } }
    val sp by produceState(emptyList<JSONObject>(), st.rev, id) { value = withContext(Dispatchers.IO) { cloud.store.byOrphan("sponsorships", id).sortedByDescending { it.optString("month") } } }
    val aid by produceState(emptyList<JSONObject>(), st.rev, id) { value = withContext(Dispatchers.IO) { cloud.store.byOrphan("aid", id).sortedByDescending { it.optString("date") } } }
    val fu by produceState(emptyList<JSONObject>(), st.rev, id) { value = withContext(Dispatchers.IO) { cloud.store.byOrphan("followups", id).sortedBy { it.optString("due") } } }
    Scaffold(containerColor = p.bg, floatingActionButton = { if (u.writer) ExtendedFloatingActionButton(onClick = addAid, icon = { Icon(Ic.aid, null) }, text = { Text("تسجيل مساعدة") }, containerColor = p.primary, contentColor = p.onPrimary) }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item { Row(verticalAlignment = Alignment.CenterVertically) { IconButton(back, Modifier.size(48.dp)) { Icon(Ic.back, "رجوع") }; Text("ملف اليتيم", style = MaterialTheme.typography.titleLarge) } }
            val x = o
            if (x == null) item { Skeleton(160.dp) } else {
                item { Hero(x.optString("nameAr"), "OR${x.optString("code")} · ${STATUS[x.optString("status", "active")] ?: ""}") }
                item { Card { SecTitle(Ic.orphans, "البيانات"); KV("تاريخ الميلاد", x.optString("dob")); KV("الجنس", GENDER[x.optString("gender")]); KV("نوع الفقد", LOSS[x.optString("lossType")]); KV("المنطقة", x.optString("region")); KV("السكن", x.optString("residence")); KV("الوصي", g?.optString("name") ?: x.optString("guardianName")); KV("رقم التواصل", x.optString("contactPhone")) } }
                item { Card { SecTitle(Ic.sponsor, "الكفالات", "${sp.size}"); if (sp.isEmpty()) Text("لا كفالات مسجلة", color = p.ink2); sp.take(24).forEach { s -> Row56(null) { Text(Text.monthName(s.optString("month")), Modifier.weight(1f)); Text("${s.optString("amount")} ${s.optString("currency")}", color = p.ink2); Pill(SP[s.optString("status")] ?: "", if (SP[s.optString("status")] == "مستلمة") p.ok else p.warn) } } } }
                item { Card { SecTitle(Ic.aid, "المساعدات", "${aid.size}"); if (aid.isEmpty()) Text("لا مساعدات بعد", color = p.ink2); aid.take(24).forEach { a -> Row56(null) { Column(Modifier.weight(1f)) { Text(a.optString("typeName")); if (a.optString("note").isNotEmpty()) Text(a.optString("note"), color = p.ink3, style = MaterialTheme.typography.labelMedium) }; Text(a.optString("date"), color = p.ink3) } } } }
                if (fu.isNotEmpty()) item { Card { SecTitle(Ic.followups, "المتابعات", "${fu.size}"); fu.take(12).forEach { f -> Row56(null) { Text(f.optString("note").ifEmpty { f.optString("type") }, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis); Pill(f.optString("due"), if (f.optString("status") == "done") p.ok else if (f.optString("due") < LocalDate.now().toString()) p.danger else p.warn) } } } }
                item { Spacer(Modifier.height(72.dp)) }
            }
        }
    }
}

@Composable
fun SettingsScreen(cloud: Cloud, u: User, st: SyncState, onPushEnable: () -> Unit) {
    val p = LocalPal.current; val scope = rememberCoroutineScope(); val ctx = LocalContext.current
    var confirm by remember { mutableStateOf(false) }
    var update by remember { mutableStateOf<Pair<String, String>?>(null) }
    LaunchedEffect(Unit) { update = withContext(Dispatchers.IO) { org.ghiras.app.data.Updates.check() } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Text("الإعدادات", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(vertical = 8.dp)) }
        item { Card { SecTitle(Ic.orphans, "الحساب"); KV("الاسم", u.name); KV("المستخدم", "@${u.username}"); KV("الدور", u.roleTitle) } }
        item { Card {
            SecTitle(Ic.refresh, "المزامنة")
            KV("الحالة", when (st.status) { "ok" -> "متزامن"; "offline" -> "دون اتصال"; "syncing" -> "جارٍ المزامنة"; "outdated" -> "نسخة قديمة"; "error" -> st.msg; else -> "—" })
            KV("ينتظر الإرسال", "${st.pending}")
            OutlinedButton({ scope.launch { withContext(Dispatchers.IO) { cloud.sync() } } }, Modifier.fillMaxWidth().height(48.dp)) { Icon(Ic.refresh, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("مزامنة الآن") }
        } }
        if (Config.FCM_APP_ID.isNotEmpty() && (u.role == "orphan" || u.role in setOf("admin", "officer"))) item { Card {
            SecTitle(Ic.bell, "الإشعارات"); Text(if (u.role == "orphan") "مساعدة جديدة لملفك، وتسجيل استلام كفالتك" else "طلبات التعديل والتسجيل الجديدة", color = p.ink2)
            Button(onPushEnable, Modifier.fillMaxWidth().height(48.dp)) { Text("تفعيل الإشعارات") }
        } }
        item { Card {
            SecTitle(Ic.leaf, "الإصدار", "v${BuildConfig.VERSION_NAME}")
            update?.let { (v, url) -> Text("تحديث جديد متاح: v$v", color = p.brand, fontWeight = FontWeight.Medium); Button({ ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))) }, Modifier.fillMaxWidth()) { Text("تنزيل التحديث") } } ?: Text("أنت على آخر نسخة", color = p.ink2)
        } }
        item { OutlinedButton({ confirm = true }, Modifier.fillMaxWidth().height(52.dp), colors = ButtonDefaults.outlinedButtonColors(contentColor = p.danger)) { Icon(Ic.logout, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("تسجيل الخروج من هذا الجهاز") } }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("الخروج من هذا الجهاز؟") },
        text = { Text(if (st.pending > 0) "لديك ${st.pending} تعديل لم يصل للفريق بعد. اتصل بالإنترنت وزامن أولاً، أو اختر «قفل» لإبقائها." else "تُحذف بيانات الجمعية من هذا الجهاز، وتعود عند الدخول مجدداً.") },
        confirmButton = { TextButton({ confirm = false; cloud.logout(wipe = st.pending == 0) }) { Text(if (st.pending > 0) "قفل فقط" else "خروج", color = p.danger) } },
        dismissButton = { TextButton({ confirm = false }) { Text("إلغاء") } })
}
