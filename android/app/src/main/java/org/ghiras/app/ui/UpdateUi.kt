package org.ghiras.app.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.ghiras.app.App
import org.ghiras.app.BuildConfig
import org.ghiras.app.Config
import org.ghiras.app.data.Folder
import org.ghiras.app.data.UpPhase
import org.ghiras.app.data.UpState
import org.ghiras.app.data.Updater

// الغرسة: مقياس التنزيل نفسه. ساق تنمو مع النسبة، وتفتح ورقة عند كل ربع
private val SPROUT = floatArrayOf(.25f, .5f, .75f, 1f)
private fun DrawScope.leafAt(at: Offset, open: Float, right: Boolean, len: Float, a: Color, b: Color) {
    if (open <= 0f) return
    withTransform({ translate(at.x, at.y); rotate(if (right) -28f else 28f, Offset.Zero); scale(if (right) open else -open, open, Offset.Zero) }) {
        val p = Path().apply { moveTo(0f, 0f); cubicTo(len * .18f, -len * .52f, len * .72f, -len * .58f, len, -len * .16f); cubicTo(len * .74f, len * .2f, len * .28f, len * .22f, 0f, 0f); close() }
        drawPath(p, Brush.linearGradient(listOf(a, b), Offset(0f, -len * .4f), Offset(len, len * .1f)))
        drawPath(Path().apply { moveTo(0f, 0f); quadraticTo(len * .45f, -len * .2f, len * .82f, -len * .16f) }, Raw.pine950.copy(.28f), style = Stroke(1.2.dp.toPx(), cap = StrokeCap.Round))
    }
}
@Composable
fun Sprout(progress: Float, modifier: Modifier) {
    val g by animateFloatAsState(progress.coerceIn(0f, 1f), tween(700, easing = EaseSilk), label = "grow")
    Canvas(modifier) {
        val w = size.width; val h = size.height; val ground = h * .93f
        val stem = Path().apply { moveTo(w * .5f, ground); cubicTo(w * .36f, h * .7f, w * .62f, h * .5f, w * .5f, h * .16f) }
        val m = PathMeasure().apply { setPath(stem, false) }
        drawPath(stem, Color.White.copy(.1f), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
        drawOval(Raw.leaf300.copy(.16f), Offset(w * .22f, ground - h * .035f), Size(w * .56f, h * .07f))
        val cut = Path(); m.getSegment(0f, m.length * g, cut, true); drawPath(cut, Brush.verticalGradient(listOf(Raw.leaf300, Raw.leaf500)), style = Stroke(3.4.dp.toPx(), cap = StrokeCap.Round))
        SPROUT.forEachIndexed { i, at -> leafAt(m.getPosition(m.length * (at - if (i == 3) .005f else .03f)), ((g - at + .12f) / .12f).coerceIn(0f, 1f), i % 2 == 0, h * (.3f - i * .025f), Raw.leaf200, Raw.leaf500) }
    }
}

private fun UpState.line() = when (phase) {
    UpPhase.Loading -> "${Folder.size(got)} من ${Folder.size(total)}"; UpPhase.Waiting -> msg.ifEmpty { "يبدأ التنزيل الآن" }; UpPhase.Paused -> "متوقف مؤقتاً عند $pct%"
    UpPhase.Ready -> msg.ifEmpty { "نُزّل كاملاً وتأكدنا من سلامته" }; UpPhase.Installing -> "يُثبَّت الآن، وسيُعاد فتح التطبيق"; UpPhase.Failed -> msg; else -> rel?.let { Folder.size(it.size) } ?: ""
}

// إذن التثبيت يُطلب مرة واحدة، عند الحاجة فقط، ثم يكمل التثبيت وحده
@Composable
fun rememberInstall(up: Updater): () -> Unit {
    val ctx = LocalContext.current; val toast = LocalToast.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { if (up.canInstall()) up.install() else toast.show("لم يُسمح بعد بالتثبيت من التطبيق", "warn") }
    return { if (up.canInstall()) up.install() else { toast.show("اسمح لـ«${Config.NAME}» بتثبيت التحديثات ثم ارجع", "warn"); runCatching { ask.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))) } } }
}

val LocalUpdater = staticCompositionLocalOf<Updater?> { null }
@Composable private fun updater(): Updater? = LocalUpdater.current ?: LocalContext.current.applicationContext.let { (it as? App)?.updater }

// ── الشريط العلوي: يظهر في كل الشاشات حين يتوفر تحديث ──
@Composable
fun UpdateBar(app: AppState, up: Updater? = updater()) {
    up ?: return; val s by up.state.collectAsState(); val install = rememberInstall(up)
    val on = s.rel != null && s.phase != UpPhase.None && app.hideUpdate != s.rel?.version + s.phase.let { if (it == UpPhase.Ready) "r" else "" }
    AnimatedVisibility(on, enter = expandVertically(tween(420, easing = EaseExpo)) + fadeIn(tween(300)), exit = shrinkVertically(tween(260)) + fadeOut(tween(160))) {
        val r = s.rel ?: return@AnimatedVisibility; val shape = webShape(20.dp, 6.dp); val g by animateFloatAsState(s.pct / 100f, tween(600, easing = EaseSilk), label = "bar")
        Row(Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp).fillMaxWidth().pressable({ app.update = true }, .985f, shape = shape).clip(shape).background(Raw.pine900)
            .drawBehind { val x = size.width * (1 - g); drawRect(Raw.leaf500.copy(.26f), Offset(x, 0f), Size(size.width - x, size.height)) }.padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Sprout(if (s.phase == UpPhase.Ready) 1f else (s.pct / 100f).coerceAtLeast(.28f), Modifier.size(34.dp, 44.dp))
            Column(Modifier.weight(1f)) {
                T(if (s.phase == UpPhase.Ready) "التحديث جاهز" else "تحديث ${r.version}", size = F.f300, weight = FontWeight.SemiBold, color = Raw.onDark, maxLines = 1, lineHeight = F.f300 * 1.35f)
                T(if (s.phase == UpPhase.Loading) "يُنزَّل في الخلفية · ${s.pct}%" else if (s.phase == UpPhase.Ready) r.version else s.line(), size = F.f100, color = Raw.leaf300, maxLines = 1, lineHeight = F.f100 * 1.4f)
            }
            when (s.phase) {
                UpPhase.Ready -> Btn("ثبّت", install, kind = BtnKind.Leaf, small = true)
                UpPhase.Loading, UpPhase.Waiting -> DarkBtn("pause", "إيقاف مؤقت") { up.pause() }
                UpPhase.Paused, UpPhase.Failed, UpPhase.Found -> DarkBtn("download", if (s.phase == UpPhase.Paused) "استئناف" else "تنزيل") { up.download(true) }
                else -> {}
            }
            if (s.phase != UpPhase.Installing) DarkBtn("x", "إخفاء") { app.hideUpdate = r.version + if (s.phase == UpPhase.Ready) "r" else "" }
        }
    }
}
@Composable private fun DarkBtn(icon: String, desc: String, onClick: () -> Unit) = Box(Modifier.size(width = 44.dp, height = 48.dp).pressable(onClick, .9f, shape = CircleShape).semanticsLabel(desc), Alignment.Center) { Ic(icon, 22.dp, Raw.onDark) }

// ── صفحة التحديث ──
@Composable
fun UpdateSheet(app: AppState, up: Updater? = updater()) {
    up ?: return; val p = P; val s by up.state.collectAsState(); val scope = rememberCoroutineScope(); val install = rememberInstall(up); var mode by remember { mutableStateOf(up.mode) }; val toast = LocalToast.current
    val r = s.rel; val shape = webShape(28.dp, 10.dp)
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.fillMaxWidth().clip(shape).drawBehind {
            drawRect(Brush.linearGradient(listOf(Raw.pine800, Raw.pine950), Offset(size.width * .3f, 0f), Offset(size.width * .7f, size.height))); veins(Color.White.copy(.05f))
        }.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    T(when { r == null -> "أنت على أحدث إصدار"; s.phase == UpPhase.Ready -> "جاهز للتثبيت"; s.phase == UpPhase.Installing -> "يُثبَّت الآن"; else -> "تحديث جديد" }, size = F.f300, weight = FontWeight.Medium, color = Raw.leaf300)
                    T(r?.version ?: BuildConfig.VERSION_NAME, size = F.f800, weight = FontWeight.SemiBold, color = Raw.onDark, num = true, lineHeight = F.f800 * 1.15f, maxLines = 1)
                    T(if (r == null) (if (s.checkedAt > 0) "آخر فحص ${relTime(s.checkedAt)}" else "لم يُفحص بعد") else "على هاتفك الآن ${BuildConfig.VERSION_NAME}", size = F.f200, color = Raw.onDark3)
                }
                Sprout(when { r == null || s.phase in setOf(UpPhase.Ready, UpPhase.Installing) -> 1f; else -> (s.pct / 100f).coerceAtLeast(.27f) }, Modifier.size(104.dp, 136.dp))
            }
            if (r != null) {
                if (s.phase in setOf(UpPhase.Loading, UpPhase.Waiting, UpPhase.Paused)) {
                    val g by animateFloatAsState(s.pct / 100f, tween(600, easing = EaseSilk), label = "pct")
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.weight(1f).height(8.dp).clip(CircleShape).background(Color.White.copy(.12f)).semantics { progressBarRangeInfo = ProgressBarRangeInfo(s.pct / 100f, 0f..1f) }) { Box(Modifier.fillMaxHeight().fillMaxWidth(g).clip(CircleShape).background(Raw.leaf400)) }
                        T("${s.pct}%", size = F.f300, weight = FontWeight.SemiBold, color = Raw.onDark, num = true)
                    }
                }
                val bad = s.phase == UpPhase.Failed || (s.phase == UpPhase.Ready && s.msg.isNotEmpty())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Ic(if (bad) "alert" else if (s.phase == UpPhase.Ready) "shield" else "download", 18.dp, if (bad) Raw.honey300 else Raw.leaf300, Modifier.padding(top = 2.dp)); T(s.line(), size = F.f200, color = Raw.onDark) }
                when (s.phase) {
                    UpPhase.Ready -> Btn("ثبّت الآن", install, Modifier.fillMaxWidth(), kind = BtnKind.Leaf, icon = "check")
                    UpPhase.Installing -> Btn("يُثبَّت…", {}, Modifier.fillMaxWidth(), kind = BtnKind.Leaf, busy = true)
                    UpPhase.Loading, UpPhase.Waiting -> Btn("إيقاف مؤقت", { up.pause() }, Modifier.fillMaxWidth(), kind = BtnKind.Ghost2, icon = "pause")
                    else -> Btn(if (s.got > 0) "أكمل التنزيل" else "نزّل التحديث", { up.download(true) }, Modifier.fillMaxWidth(), kind = BtnKind.Leaf, icon = "download")
                }
            } else Btn(if (s.checking) "يفحص…" else "افحص الآن", { scope.launch { up.check(true); up.state.value.msg.takeIf { it.isNotEmpty() }?.let { toast.show(it, "warn") } } }, Modifier.fillMaxWidth(), kind = BtnKind.Ghost2, icon = "refresh", busy = s.checking)
        }
        if (r != null && r.notes.isNotEmpty()) NotesList("ما الجديد في ${r.version}", r.notes)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            T("التنزيل التلقائي", size = F.f400, weight = FontWeight.Medium)
            Tabs(listOf("always" to "دائماً", "wifi" to "واي فاي فقط", "manual" to "يدوي"), mode, { mode = it; up.mode = it })
            T("ينزل في الخلفية ويكمل من حيث توقف إن انقطع الإنترنت. يُحذف ملفه من الهاتف بعد التثبيت، وبياناتك تبقى كما هي.", size = F.f200, color = p.ink2)
        }
    }
}
@Composable
fun NotesList(title: String, notes: List<String>) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    T(title, size = F.f400, weight = FontWeight.Medium)
    notes.forEach { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Ic("leaf", 16.dp, P.brandInk, Modifier.padding(top = 4.dp)); T(it, Modifier.weight(1f), size = F.f300) } }
}

// بعد أول فتح للإصدار الجديد
@Composable
fun WhatsNew() { val up = updater() ?: return; var notes by remember { mutableStateOf<List<String>?>(null) }
    LaunchedEffect(Unit) { notes = up.justUpdated()?.takeIf { it.isNotEmpty() } }
    val n = notes; var last by remember { mutableStateOf(emptyList<String>()) }; if (n != null) last = n
    Sheet(n != null, { notes = null }) { Column(verticalArrangement = Arrangement.spacedBy(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().clip(webShape(28.dp, 10.dp)).background(Raw.pine900).padding(16.dp), Alignment.Center) { Column(horizontalAlignment = Alignment.CenterHorizontally) { Sprout(1f, Modifier.size(96.dp, 120.dp)); T("حُدّث التطبيق إلى ${BuildConfig.VERSION_NAME}", size = F.f500, weight = FontWeight.SemiBold, color = Raw.onDark, align = TextAlign.Center) } }
        NotesList("ما الجديد", last); Btn("تمام", { notes = null }, Modifier.fillMaxWidth()) } }
}
