package org.ghiras.app.ui

import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.DocumentsContract
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.ghiras.app.App
import org.ghiras.app.data.Folder
import org.ghiras.app.data.SyncState
import org.ghiras.app.data.SyncWorker

private val STORE_NAME = mapOf("orphans" to "ملف يتيم", "sponsorships" to "كفالة", "aid" to "مساعدة", "followups" to "متابعة", "donors" to "متبرع", "media" to "صورة", "staff" to "موظف", "projects" to "مشروع", "expenses" to "مصروف", "settings" to "إعداد")

fun syncTitle(s: SyncState): String = when (s.status) {
    "syncing" -> s.step.ifEmpty { "تجري المزامنة" }; "offline" -> "دون اتصال"; "error" -> "تعذّرت المزامنة"; "partial" -> "اكتمل معظمها"; "outdated" -> "التطبيق يحتاج تحديثاً"; "ended" -> "انتهت الجلسة"
    "ok" -> if (s.pending == 0 && s.photosLeft == 0) "كل شيء وصل" else "بقي القليل"; else -> "بانتظار أول مزامنة"
}
fun syncLineText(s: SyncState): String = when {
    s.status in setOf("error", "partial", "outdated", "ended") && s.msg.isNotEmpty() -> s.msg
    s.pending > 0 -> "${nf(s.pending)} تعديل محفوظ على هاتفك ويُرسل وحده عند توفر الاتصال"
    s.photosLeft > 0 -> "${nf(s.photosLeft)} صورة تُنزَّل في الخلفية"
    s.last > 0 -> "آخر مزامنة ${relTime(s.last)}"; else -> "تبدأ وحدها عند توفر الإنترنت"
}
@Composable fun syncColor(s: SyncState) = when (s.status) { "error", "outdated", "ended" -> P.danger; "offline", "partial" -> P.warn; "syncing" -> P.info; else -> if (s.pending > 0) P.warn else P.ok }

// ── حالة المزامنة في الشريط العلوي: زر واحد بدل شارتين ──
@Composable
fun SyncPill(s: SyncState, onClick: () -> Unit) {
    val p = P; val c = syncColor(s)
    Row(Modifier.heightIn(min = 48.dp).widthIn(min = 44.dp).pressable(onClick, .92f, shape = CircleShape).semanticsLabel(syncTitle(s) + if (s.pending > 0) "، ${s.pending} بانتظار الإرسال" else "").padding(vertical = 2.dp).clip(CircleShape).background(if (s.pending > 0) c.copy(.15f) else p.ink.copy(.05f)).padding(horizontal = if (s.pending > 0) 12.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
        when { s.status == "syncing" -> Spinner(c, 18.dp); s.pending > 0 -> Ic("cloud-up", 18.dp, c); s.status == "ok" -> Box(Modifier.size(14.dp).clip(CircleShape).background(c.copy(.22f)), Alignment.Center) { Box(Modifier.size(8.dp).clip(CircleShape).background(c)) }; else -> Ic(if (s.status == "offline") "offline" else if (s.status == "idle") "refresh" else "alert", 18.dp, c) }
        if (s.pending > 0) T(nf(s.pending), size = F.f100, weight = FontWeight.SemiBold, color = c, num = true)
    }
}

@Composable
fun SyncSheet(app: AppState) {
    val p = P; val s by app.cloud.state.collectAsState(); val scope = rememberCoroutineScope(); val ctx = LocalContext.current; val c = syncColor(s)
    val blocked by produceState(emptyList<Pair<org.ghiras.app.data.Store.Out, String>>(), s.rev, s.blocked) { value = withContext(Dispatchers.IO) { if (s.blocked > 0) app.cloud.blockedItems() else emptyList() } }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(56.dp).clip(webShape(18.dp, 6.dp)).background(c.copy(.14f)), Alignment.Center) { if (s.status == "syncing") Spinner(c, 24.dp) else Ic(when { s.status == "offline" -> "offline"; s.status in setOf("error", "outdated", "ended") -> "alert"; s.pending > 0 -> "cloud-up"; else -> "check" }, 26.dp, c) }
            Column(Modifier.weight(1f)) { T(syncTitle(s), size = F.f500, weight = FontWeight.SemiBold, lineHeight = F.f500 * 1.3f); T(syncLineText(s), size = F.f200, color = p.ink2) }
        }
        Btn(if (s.status == "syncing") "تجري المزامنة" else "زامن الآن", { scope.launch { app.cloud.sync(true) } }, Modifier.fillMaxWidth(), icon = "refresh", busy = s.status == "syncing")
        if (blocked.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            T("لم تُقبل (${nf(blocked.size)})", size = F.f400, weight = FontWeight.Medium); T("بقيت على هاتفك ولم توقف الباقي. صحّح السجل أو أعد المزامنة لتُرسل من جديد.", size = F.f200, color = p.ink2)
            ListBox { blocked.take(20).forEachIndexed { i, (e, m) -> val r = remember(e.seq) { app.cloud.store.get(e.store, e.id) }
                RowItem((STORE_NAME[e.store] ?: "سجل") + (r?.optString("nameAr")?.ifEmpty { r.optString("name") }?.takeIf { it.isNotEmpty() }?.let { " · $it" } ?: ""), "alert", m, divider = i > 0, onClick = if (e.store == "orphans") ({ app.sync = false; app.go("orphans", "o:" + e.id) }) else null) } }
        }
        val pm = remember { ctx.getSystemService(PowerManager::class.java) }; var free by remember { mutableStateOf(pm.isIgnoringBatteryOptimizations(ctx.packageName)) }
        val batt = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { free = pm.isIgnoringBatteryOptimizations(ctx.packageName) }
        ListBox { RowItem("العمل في الخلفية", "battery", if (free) "مسموح دائماً" else "بعض الهواتف توقف المزامنة لتوفير البطارية. اختر «${org.ghiras.app.Config.NAME}» ثم «غير مقيّد»", onClick = { runCatching { batt.launch(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } }, trailing = { Chip(if (free) "مسموح" else "افتح", tone = if (free) Tone.Ok else Tone.Neutral) }) }
    }
}

// ── السحب للمزامنة: ورقة تنزل مع الإصبع وتدور حتى تصل البيانات ──
@Composable
fun PullSync(app: AppState, content: @Composable () -> Unit) {
    val s by app.cloud.state.collectAsState(); val scope = rememberCoroutineScope(); val y = remember { Animatable(0f) }; val haptic = LocalHapticFeedback.current; val dens = LocalDensity.current
    val trigger = with(dens) { 72.dp.toPx() }; var armed by remember { mutableStateOf(false) }; var mine by remember { mutableStateOf(false) }
    val con = remember { object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset { if (y.value <= 0f || available.y >= 0 || mine) return Offset.Zero; val u = maxOf(available.y, -y.value); scope.launch { y.snapTo((y.value + u).coerceAtLeast(0f)) }; return Offset(0f, u) }
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset { if (source != NestedScrollSource.UserInput || available.y <= 0 || mine) return Offset.Zero
            val n = (y.value + available.y * .45f).coerceAtMost(trigger * 1.35f); if (n >= trigger != armed) { armed = n >= trigger; if (armed) haptic.performHapticFeedback(HapticFeedbackType.LongPress) }; scope.launch { y.snapTo(n) }; return Offset(0f, available.y) }
        override suspend fun onPreFling(available: Velocity): Velocity { if (y.value <= 0f || mine) return Velocity.Zero
            if (armed) { mine = true; armed = false; scope.launch { y.animateTo(trigger * .8f); app.cloud.sync(true); y.animateTo(0f); mine = false; val r = app.cloud.state.value; app.toast.show(if (r.status == "ok") "كل شيء محدّث" else syncTitle(r), if (r.status == "ok") "ok" else "warn") } } else scope.launch { y.animateTo(0f) }
            return available }
    } }
    Box(Modifier.nestedScroll(con)) {
        content()
        if (y.value > 1f) { val p = P; val f = (y.value / trigger).coerceIn(0f, 1f)
            Box(Modifier.align(Alignment.TopCenter).graphicsLayer { translationY = y.value - 48.dp.toPx(); alpha = f; scaleX = .6f + .4f * f; scaleY = scaleX }.size(44.dp).webShadow(CircleShape, *shadow2()).clip(CircleShape).background(p.card).border(1.dp, p.line, CircleShape), Alignment.Center) {
                if (mine && s.status == "syncing") Spinner(p.brandInk, 20.dp) else Box(Modifier.graphicsLayer { rotationZ = f * 180f }) { Ic("refresh", 20.dp, if (f >= 1f) p.brandInk else p.ink2) } } }
    }
}

// ── مجلد التطبيق على الهاتف ──
@Composable
fun FolderSheet(app: AppState) {
    val p = P; val ctx = LocalContext.current; val toast = LocalToast.current; val scope = rememberCoroutineScope(); val s by app.cloud.state.collectAsState(); var tick by remember { mutableIntStateOf(0) }
    val stats by produceState<List<Folder.Stat>?>(null, tick, s.rev) { value = withContext(Dispatchers.IO) { runCatching { Folder.stats(ctx) }.getOrNull() } }
    val where = remember { runCatching { Folder.shown(ctx) }.getOrDefault("") }; val ic = mapOf(Folder.Kind.Docs to "doc", Folder.Kind.Photos to "image", Folder.Kind.Pending to "cloud-up", Folder.Kind.Backup to "backup", Folder.Kind.Updates to "download")
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        T("كل ملفات التطبيق في مكان واحد، تجده من تطبيق الملفات:", size = F.f200, color = p.ink2)
        Row(Modifier.fillMaxWidth().clip(webShape(18.dp, 6.dp)).background(p.card2).padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { Ic("folder", 22.dp, p.brandInk); T(where, Modifier.weight(1f), weight = FontWeight.Medium) }
        ListBox { Folder.Kind.entries.forEachIndexed { i, k -> val st = stats?.firstOrNull { it.kind == k }
            RowItem(k.dir, ic[k], k.note, divider = i > 0, trailing = { Column(horizontalAlignment = Alignment.End) { T(if (st == null) "…" else if (st.count == 0) "فارغ" else "${st.count} ملف", size = F.f200, weight = FontWeight.Medium); if (st != null && st.count > 0) T(Folder.size(st.bytes), size = F.f100, color = p.ink2) } }) } }
        Btn("افتح المجلد", { if (!openFolder(ctx)) toast.show("افتح تطبيق «الملفات» واتبع المسار أعلاه", "warn") }, Modifier.fillMaxWidth(), icon = "folder")
        if (app.cloud.user.value?.staff == true) BackupActions(app) { tick++ }
    }
}
private fun openFolder(ctx: android.content.Context): Boolean {
    val path = Folder.root(ctx).path.substringAfter("/storage/emulated/0/", ""); if (path.isEmpty()) return false
    val u = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:$path")
    return runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, DocumentsContract.Document.MIME_TYPE_DIR).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }.isSuccess
}

// نسخة على الهاتف واستعادتها (لفريق الجمعية)
@Composable
fun BackupActions(app: AppState, done: () -> Unit = {}) {
    val ctx = LocalContext.current; val vault = remember { (ctx.applicationContext as? App)?.vault }; val scope = rememberCoroutineScope(); val toast = LocalToast.current; var busy by remember { mutableStateOf("") }; var ask by remember { mutableStateOf<Uri?>(null) }; var last by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(busy) { last = withContext(Dispatchers.IO) { runCatching { vault?.lastBackup() }.getOrNull() } }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { ask = it }
    fun job(k: String, f: suspend () -> String) { if (busy.isNotEmpty() || vault == null) return; busy = k; scope.launch { runCatching { withContext(Dispatchers.IO) { f() } }.onSuccess { toast.show(it) }.onFailure { toast.show(it.message ?: "تعذّر إكمال العملية", "error") }; busy = ""; done() } }
    ListBox {
        RowItem("نسخة احتياطية الآن", "backup", last?.let { "آخر نسخة $it · تُؤخذ وحدها كل يوم" } ?: "تُؤخذ وحدها كل يوم وتبقى آخر 3 نسخ", onClick = { job("b") { vault!!.backup(); "حُفظت النسخة في مجلد التطبيق" } }, trailing = { if (busy == "b") Spinner(P.brandInk, 20.dp) })
        if (app.cloud.user.value?.writer == true) RowItem("استعادة من ملف", "history", "نسخة احتياطية أو ملف «بانتظار المزامنة»", divider = true, onClick = { runCatching { pick.launch(arrayOf("*/*")) } }, trailing = { if (busy == "r") Spinner(P.brandInk, 20.dp) })
    }
    val u = ask; Sheet(u != null, { ask = null }, "استعادة النسخة") { Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        T("تُدمج النسخة مع ما على هاتفك: الأحدث يبقى دائماً ولا يُحذف شيء، ثم تُرسل التعديلات التي لم تصل السحابة.", color = P.ink2)
        Btn("ادمج النسخة", { val x = ask; ask = null; if (x != null) job("r") { app.cloud.sync(true); check(app.cloud.state.value.status == "ok") { "اتصل بالإنترنت أولاً حتى لا تُستبدل بيانات أحدث" }; val b = ctx.contentResolver.openInputStream(x)?.use { it.readBytes() } ?: error("تعذّرت قراءة الملف"); val r = vault!!.restore(b); SyncWorker.now(ctx); "استُعيد ${r.added} سجل" + if (r.queued > 0) "، و${r.queued} بانتظار الإرسال" else "" } }, Modifier.fillMaxWidth(), icon = "history") } }
}
