package org.ghiras.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.ghiras.app.Config
import org.ghiras.app.R
import org.ghiras.app.data.User
import java.time.LocalDate

// بيانات الرئيسية محسوبة في الخلفية من قاعدة الجهاز
data class Board(val stats: Stats, val queue: List<QItem>, val activity: List<Activity>, val fin: Fin?, val byStatus: List<Pair<String, Int>>, val byLoss: List<Pair<String, Int>>, val aidMonth: Int)
data class Fin(val month: String, val value: Double, val prev: Double, val count: Int, val spon: Int, val miss: Int, val series: List<Pair<String, Double>>, val sym: String)

private val ST_LABEL = mapOf("active" to "نشط", "review" to "قيد المراجعة", "suspended" to "موقوف", "graduated" to "متخرج")
private val LOSS_LABEL = mapOf("father" to "يتيم الأب", "mother" to "يتيم الأم", "both" to "يتيم الأبوين")
private val SHORT = listOf("ينا", "فبر", "مار", "أبر", "ماي", "يون", "يول", "أغس", "سبت", "أكت", "نوف", "ديس")

fun loadBoard(app: AppState, caps: Caps): Board {
    val st = app.cloud.store; val d = Dash(st, caps); val now = LocalDate.now()
    val os = st.list("orphans").filter { it.optInt("_del") != 1 }
    val fin = if (!caps.can("finance.read")) null else {
        val recs = st.list("sponsorships").filter { it.optInt("_del") != 1 && spStatus(it.optString("status")) == "received" }
        fun sum(m: String) = recs.filter { it.optString("month") == m }.sumOf { r -> r.optDouble("netBase", r.optDouble("amountILSNet", 0.0)).takeIf { !it.isNaN() } ?: 0.0 }
        val months = (11 downTo 0).map { monthKey(now.minusMonths(it.toLong())) }
        val cur = months.last(); val spon = st.list("orphanDonor").filter { it.optInt("_del") != 1 && it.optString("status", "active") == "active" }.map { it.optString("orphanId") }.toSet()
        val got = recs.filter { it.optString("month") == cur }.map { it.optString("orphanId") }.toSet()
        val base = st.list("settings").firstOrNull { it.optString("id") == "finance.base" }?.optString("value")?.ifBlank { null } ?: "ILS"
        val sym = st.get("currencies", base)?.optString("symbol")?.ifBlank { null } ?: if (base == "ILS") "₪" else base
        Fin(cur, sum(cur), sum(months[10]), got.size, spon.size, (spon - got).size, months.map { it to sum(it) }, sym)
    }
    val m = monthKey(now)
    return Board(d.stats(), d.queue(), d.activity(), fin,
        os.groupingBy { it.optString("status", "active") }.eachCount().map { (k, v) -> (ST_LABEL[k] ?: k) to v }.sortedByDescending { it.second },
        os.groupingBy { it.optString("lossType") }.eachCount().filterKeys { it.isNotBlank() }.map { (k, v) -> (LOSS_LABEL[k] ?: k) to v }.sortedByDescending { it.second },
        if (caps.can("aid.read")) st.list("aid").count { it.optString("date").startsWith(m) && it.optInt("_del") != 1 } else 0)
}

// رموز العملات المدمجة في الويب (CUR_DEFAULTS)؛ الرمز يُقبل كما هو
val CUR_SYM = mapOf("USD" to "$", "ILS" to "₪", "EUR" to "€", "JOD" to "د.أ", "GBP" to "£")
fun money(v: Double, c: String): String { val sym = CUR_SYM[c] ?: c; val s = java.text.DecimalFormat("#,##0.##", java.text.DecimalFormatSymbols(java.util.Locale.US)).format(v); return if (sym in setOf("$", "€", "£")) "$sym$s" else "$s $sym" }

@Composable
fun Dashboard(app: AppState, u: User, caps: Caps) {
    val sync by app.cloud.state.collectAsState()
    var board by remember { mutableStateOf<Board?>(null) }
    LaunchedEffect(sync.rev) { board = withContext(Dispatchers.Default) { runCatching { loadBoard(app, caps) }.getOrNull() } }
    var tab by remember { mutableStateOf(app.cloud.store.kv("cc.tab") ?: "ov") }
    val acts = remember(caps) { ACTS.filter { caps.can(it.cap) && ROUTES.firstOrNull { r -> r.id == it.route }?.let(caps::allowed) != false }.take(4) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 66.dp + 40.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(32.dp)) {
        BoardHero(u, sync.status, sync.pending, Modifier.rise(0))
        Column(Modifier.rise(1), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            QueueCard(board?.queue, app)
            if (acts.isNotEmpty()) CcCard("إجراءات سريعة", "spark") {
                acts.chunked(2).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { row.forEach { a -> ActBtn(a, Modifier.weight(1f)) { app.go(a.route, if (a.icon == "plus") "new" else null) } }; if (row.size < 2) Spacer(Modifier.weight(1f)) } }
            }
        }
        Tabs(listOf("ov" to "نظرة عامة", "an" to "التحليلات", "ac" to "النشاط"), tab, { tab = it; app.cloud.store.kv("cc.tab", it) }, Modifier.rise(2))
        val b = board
        when (tab) {
            "ov" -> Column(verticalArrangement = Arrangement.spacedBy(32.dp)) {
                b?.fin?.let { HeroMoney(it, caps.can("reports.read")) { app.go("reports") } }
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    SecHeader("لمحة اليوم", "تُحدَّث لحظياً")
                    KpiGrid(listOf(
                        K("orphans", "الأيتام المسجلون", b?.stats?.orphans?.let(::nf), "إجمالي الملفات", P.brand, "orphans"),
                        K("sponsor", "كفالات نشطة", b?.stats?.sponsorships?.let(::nf), "قيد الصرف الشهري", P.accent, "sponsorships"),
                        K("aid", "صرف هذا الشهر", b?.stats?.monthILS?.let(::nf), "₪ · بالشيكل بعد العمولة", P.info, "sponsorships"),
                        K("followups", "متابعات مستحقة", b?.stats?.followups?.let(::nf), "خلال 7 أيام", P.danger, "followups"),
                    ), caps, app, loading = b == null)
                }
            }
            "an" -> Analytics(b, caps, app)
            else -> Column(verticalArrangement = Arrangement.spacedBy(32.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    SecHeader("آخر النشاطات")
                    val ac = b?.activity
                    if (ac.isNullOrEmpty()) EmptyCard("activity", "لا نشاط بعد", "كل إضافة أو صرف أو متابعة تظهر هنا بتوقيتها واسم من قام بها.")
                    else ListBox { ac.forEachIndexed { i, a -> RowItem(if (a.title.isNotBlank()) "${a.what} — ${a.title}" else a.what, sub = listOf(a.who, relTime(a.at)).filter { it.isNotBlank() }.joinToString(" · "), divider = i > 0, lead = { Box(Modifier.size(12.dp).clip(RoundedCornerShape(3.dp, 12.dp, 3.dp, 12.dp)).background(P.brand)) }) } }
                }
                QuickAccess(caps, app)
            }
        }
    }
}

// ── البطاقة الخضراء (.board.cc-compact) ──
@Composable
private fun BoardHero(u: User, status: String, pending: Int, modifier: Modifier) {
    val shape = webShape(32.dp, 10.dp)
    val draw = remember { Animatable(0f) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(500); draw.animateTo(1f, tween(1400, easing = EaseExpo)) }
    Box(modifier.fillMaxWidth().webShadow(shape, Sh(Raw.pine950.copy(.55f), 30.dp, 60.dp, (-30).dp)).clip(shape).drawBehind {
        drawRect(Brush.linearGradient(listOf(Raw.pine800, Raw.pine950, Raw.pine950), Offset(size.width * .35f, 0f), Offset(size.width * .65f, size.height * 1.1f)))
        drawCircle(Brush.radialGradient(listOf(Raw.boardA, Color.Transparent), Offset(size.width * .12f, -size.height * .06f), size.width * .64f), size.width * .64f, Offset(size.width * .12f, -size.height * .06f))
        drawCircle(Brush.radialGradient(listOf(Raw.boardB, Color.Transparent), Offset(size.width * 1.04f, size.height * 1.04f), size.width * .5f), size.width * .5f, Offset(size.width * 1.04f, size.height * 1.04f))
        veins(Color.White.copy(.07f))
    }) {
        Box(Modifier.align(Alignment.BottomEnd).offset(x = 18.dp, y = 14.dp).size(150.dp).graphicsLayer { alpha = .55f }) {
            Box(Modifier.matchParentSize().drawBehind { drawCircle(Brush.radialGradient(listOf(Raw.markGlow, Color.Transparent))) })
            androidx.compose.foundation.Image(painterResource(R.drawable.logo_art), null, Modifier.matchParentSize())
        }
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Ic("leaf", 16.dp, Raw.leaf300); T("${greeting()} · ${longDate()}", size = F.f200, weight = FontWeight.Medium, color = Raw.leaf300)
            }
            Column {
                Row { T("نزرع ", size = F.f600, weight = FontWeight.SemiBold, color = Raw.onDark, lineHeight = F.f600 * 1.25f); T("الخير", size = F.f600, weight = FontWeight.SemiBold, lineHeight = F.f600 * 1.25f, brush = Brush.horizontalGradient(listOf(Raw.leaf300, Raw.honey300))) }
                T("في كل مكان", size = F.f600, weight = FontWeight.SemiBold, color = Raw.onDark, lineHeight = F.f600 * 1.25f)
            }
            T("${ROLE_TITLE[u.role] ?: ""} · ${u.name}", size = F.f200, color = Raw.onDark.copy(.75f))
            val (ic, txt, tint) = syncLine(status, pending)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                Chip(if (status == "offline") "يعمل دون اتصال" else "متصل بالشبكة", if (status == "offline") "offline" else "check", bg = Color.White.copy(.1f), fg = Raw.onDark3, iconTint = Raw.leaf300, minH = 34.dp)
                Chip(txt, ic, bg = Color.White.copy(.1f), fg = Raw.onDark3, iconTint = tint, minH = 34.dp)
            }
        }
    }
}

@Composable
private fun syncLine(status: String, n: Int): Triple<String, String, Color> = when (status) {
    "offline" -> Triple("offline", "دون اتصال · ${if (n > 0) "${nf(n)} تعديل ينتظر الإرسال" else "كل شيء محفوظ على جهازك"}", Raw.honey300)
    "syncing" -> Triple("refresh", "جارٍ الإرسال والاستقبال…", Raw.honey300)
    "ok" -> if (n > 0) Triple("refresh", "${nf(n)} تعديل في الطريق إلى الفريق", Raw.honey300) else Triple("check", "كل شيء محفوظ ووصل للجميع", Raw.leaf300)
    "error", "outdated" -> Triple("alert", "تعذّرت المزامنة", Raw.rose400)
    else -> Triple("globe", if (n > 0) "${nf(n)} تعديل محفوظ على هذا الجهاز" else "محفوظ على هذا الجهاز", Raw.honey300)
}

// ── ينتظر انتباهك ──
@Composable
private fun QueueCard(q: List<QItem>?, app: AppState) {
    val hot = q?.filter { it.n > 0 }.orEmpty()
    CcCard("ينتظر انتباهك", "alert", trailing = if (hot.isNotEmpty()) "${nf(hot.sumOf { it.n })} عنصر" else null) {
        when {
            q == null -> repeat(3) { Skel(Modifier.fillMaxWidth().height(48.dp)) }
            hot.isEmpty() -> Calm()
            else -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                hot.take(6).forEach { it ->
                    val c = toneColor(it.tone)
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(16.dp)).pressable(it.route?.let { r -> { app.go(r) } }, .985f).padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TypeIc(it.icon, c, c, 36.dp)
                        T(it.label, Modifier.weight(1f), weight = FontWeight.Medium, maxLines = 2)
                        Box(Modifier.widthIn(min = 36.dp)) { Chip(nf(it.n), tone = it.tone, num = true, weight = FontWeight.Bold) }
                        if (it.route != null) Ic("chev", 18.dp, P.ink2)
                    }
                }
            }
        }
    }
}

@Composable
private fun Calm() {
    val p = P; val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(200); a.animateTo(1f, tween(1000, easing = EaseSilk)) }
    Column(Modifier.fillMaxWidth().padding(vertical = 16.dp, horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(Modifier.size(54.dp)) {
            val s = size.width / 48f; val path = Path().apply { moveTo(8 * s, 25 * s); lineTo(18 * s, 35 * s); lineTo(40 * s, 13 * s) }
            val m = android.graphics.PathMeasure(path.asAndroidPath(), false); val seg = android.graphics.Path(); m.getSegment(0f, m.length * a.value, seg, true)
            drawPath(seg.asComposePath(), p.ok, style = Stroke(3 * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        T("لا شيء ينتظرك الآن", weight = FontWeight.Bold, color = p.ink2)
        T("كل الملفات والمتابعات والكفالات في وضعها الصحيح.", size = F.f100, color = p.ink2, align = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

// ── إجراءات سريعة (.cc-acts) ──
data class Act(val cap: String, val icon: String, val label: String, val route: String)
private val ACTS = listOf(Act("orphans.write", "plus", "يتيم جديد", "orphans"), Act("aid.write", "aid", "تسجيل مساعدة", "aid"), Act("finance.write", "sponsor", "استلام كفالة", "sponsorships"), Act("followups.write", "followups", "متابعة", "followups"), Act("finance.read", "doc", "فواتير الكفلاء", "donors"), Act("expenses.write", "expense", "مصروف", "expenses"), Act("users.manage", "accounts", "الحسابات", "accounts"), Act("reports.read", "reports", "التقارير", "reports"), Act("orphans.read", "search", "بحث عن يتيم", "orphans"))

@Composable
private fun ActBtn(a: Act, modifier: Modifier, onClick: () -> Unit) {
    val p = P; val shape = RoundedCornerShape(18.dp)
    Row(modifier.heightIn(min = 60.dp).pressable(onClick, .97f, shape = shape).clip(shape).background(p.card2).border(1.dp, p.line, shape).padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        TypeIc(a.icon, size = 36.dp); T(a.label, weight = FontWeight.Medium, maxLines = 2)
    }
}

// ── شبكة KPI ──
data class K(val icon: String, val label: String, val value: String?, val sub: String, val tone: Color, val route: String)

@Composable
private fun KpiGrid(items: List<K>, caps: Caps, app: AppState, loading: Boolean) {
    items.chunked(2).forEachIndexed { ri, row ->
        Row(Modifier.padding(top = if (ri > 0) 12.dp else 0.dp).height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            row.forEachIndexed { i, k ->
                val r = ROUTES.firstOrNull { it.id == k.route }; val ok = r != null && caps.allowed(r)
                if (loading) Column(Modifier.weight(1f).webSurface(webShape(22.dp, 6.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Skel(Modifier.size(40.dp)); Skel(Modifier.fillMaxWidth(.6f).height(26.dp)) }
                else Kpi(k.icon, k.label, k.value ?: "—", k.sub, k.tone, Modifier.weight(1f).fillMaxHeight().rise(ri * 2 + i + 2), if (ok) ({ app.go(k.route) }) else null)
            }
        }
    }
}

// ── بطاقة المال (.hero-m) ──
@Composable
private fun HeroMoney(f: Fin, canRep: Boolean, onMissing: () -> Unit) {
    val shape = webShape(30.dp, 9.dp)
    val d = if (f.prev > 0) (f.value - f.prev) / f.prev * 100 else null
    val dir = if (d == null || kotlin.math.abs(d) < .5) "flat" else if (d > 0) "up" else "down"
    Column(Modifier.fillMaxWidth().webShadow(shape, Sh(Color(0xBF0C2A14), 34.dp, 70.dp, (-36).dp)).clip(shape).drawBehind {
        drawRect(Brush.linearGradient(listOf(Raw.pine800, Raw.pine950), Offset(size.width * .4f, 0f), Offset(size.width * .6f, size.height)))
        drawCircle(Brush.radialGradient(listOf(Raw.heroA, Color.Transparent), Offset(0f, 0f), size.width * .72f), size.width * .72f, Offset.Zero)
        drawCircle(Brush.radialGradient(listOf(Raw.heroB, Color.Transparent), Offset(size.width, size.height * 1.1f), size.width * .54f), size.width * .54f, Offset(size.width, size.height * 1.1f))
        veins(Color(0xFFD9EFB0).copy(.1f), mirror = false)
    }.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) { Ic("calendar", 18.dp, Raw.onDark.copy(.88f)); T(monthName(f.month), size = F.f200, color = Raw.onDark.copy(.88f)) }
            val (bg, fg) = when (dir) { "up" -> Color(0x3D5CBF7A) to Color(0xFFB5F0C3); "down" -> Color(0x42E0705A) to Color(0xFFF4CDBF); else -> Color.White.copy(.12f) to Raw.onDark }
            Row(Modifier.heightIn(min = 32.dp).clip(CircleShape).background(bg).padding(start = 10.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (dir == "flat") T(if (d == null) "لا مقارنة" else "مستقر", size = F.f200, weight = FontWeight.SemiBold, color = fg)
                else { Ic("chev", 16.dp, fg, Modifier.graphicsLayer { rotationZ = if (dir == "up") 90f else -90f }); T("${if (dir == "up") "+" else "−"}${"%.1f".format(kotlin.math.abs(d!!))}%", size = F.f200, weight = FontWeight.SemiBold, color = fg, num = true) }
                T("عن ${monthName(monthKey(LocalDate.now().minusMonths(1)))}", size = F.f100, color = fg.copy(.8f))
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                T("المستلم هذا الشهر", color = Raw.onDark.copy(.85f))
                T(money(f.value, f.sym), size = 44.sp, weight = FontWeight.SemiBold, color = Raw.onDark, num = true, lineHeight = 46.sp, maxLines = 1)
                T("مقابل ${money(f.prev, f.sym)} في ${monthName(monthKey(LocalDate.now().minusMonths(1)))}", size = F.f200, color = Raw.onDark.copy(.82f))
            }
        }
        Spark(f.series.takeLast(6).map { it.second }, Modifier.fillMaxWidth().height(48.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(.12f)))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            T("مستلمة ${nf(f.count)} من ${nf(f.spon)} مكفولاً", size = F.f200, color = Raw.onDark)
            if (canRep) Row(Modifier.heightIn(min = 44.dp).clip(webShape(15.dp, 6.dp)).background(Color.White.copy(.1f)).border(1.dp, Color.White.copy(.2f), webShape(15.dp, 6.dp)).pressable(onMissing).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Ic("alert", 18.dp, Raw.onDark); T("لم يستلم ${nf(f.miss)}", size = F.f200, weight = FontWeight.SemiBold, color = Raw.onDark)
            }
        }
    }
}

@Composable
private fun Spark(v: List<Double>, modifier: Modifier) {
    val a = remember { Animatable(0f) }
    LaunchedEffect(v) { a.snapTo(0f); a.animateTo(1f, tween(1100, easing = EaseExpo)) }
    Canvas(modifier) {
        if (v.size < 2) return@Canvas
        val mx = (v.maxOrNull() ?: 0.0).coerceAtLeast(1.0); val w = size.width; val h = size.height
        val pts = v.mapIndexed { i, x -> Offset(i * w / (v.size - 1), h - (x / mx * h * .9f).toFloat() - 2) }
        val line = Path().apply { pts.forEachIndexed { i, o -> if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
        val area = Path().apply { addPath(line); lineTo(pts.last().x, h); lineTo(pts.first().x, h); close() }
        clipRect(right = w * a.value + 1) {
            drawPath(area, Color(0x1FD3EBA6)); drawPath(line, Color(0xFFD3EBA6), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        drawCircle(Raw.pine900, 6.dp.toPx(), pts.last()); drawCircle(Raw.honey400, 4.dp.toPx(), pts.last())
    }
}

// ── التحليلات ──
@Composable
private fun Analytics(b: Board?, caps: Caps, app: AppState) {
    if (b == null) { repeat(3) { Skel(Modifier.fillMaxWidth().height(140.dp).padding(bottom = 16.dp)) }; return }
    Column(verticalArrangement = Arrangement.spacedBy(32.dp)) {
        val f = b.fin
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            SecHeader(if (f != null) "هذا الشهر" else "نظرة سريعة", monthName(monthKey()))
            val ks = buildList {
                if (f != null) { add(K("sponsor", "مستلمة هذا الشهر", nf(f.count), "من ${nf(f.spon)} مكفول", P.brand, "")); add(K("alert", "لم تُستلم بعد", nf(f.miss), "لم يستلم هذا الشهر", P.danger, "reports")); add(K("coins", "متوسط الكفالة", money(if (f.count > 0) f.value / f.count else 0.0, f.sym), "لكل يتيم بـ${f.sym}", P.accent, "")) }
                if (caps.can("aid.read")) add(K("aid", "مساعدات الشهر", nf(b.aidMonth), "تسليمات ${monthName(monthKey())}", P.info, ""))
            }
            KpiGrid(ks, caps, app, false)
        }
        if (f != null) SecCard("sponsor", "الاستلام الشهري", "آخر 12 شهراً · ${f.sym}") { Bars(f.series) }
        SecCard("orphans", "الأيتام حسب الحالة", "${nf(b.stats.orphans)} ملف") {
            HBars(b.byStatus)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) { Ic("leaf", 24.dp, P.brandInk); T("حسب نوع الفقد", size = F.f400, weight = FontWeight.Medium) }
            HBars(b.byLoss)
        }
        val alerts = b.queue.filter { it.key in setOf("miss", "incomplete", "noWallet") }
        SecCard("shield", "التنبيهات", "${nf(alerts.sumOf { it.n })} تنبيه") {
            ListBox { alerts.forEachIndexed { i, q -> RowItem(q.label, divider = i > 0, onClick = q.route?.let { r -> { app.go(r) } }, lead = { TypeIc(q.icon, toneColor(q.tone), toneColor(q.tone), 40.dp) }, trailing = { Chip(nf(q.n), tone = if (q.n > 0) q.tone else Tone.Ok, num = true) }) } }
        }
    }
}

@Composable
private fun SecCard(icon: String, title: String, small: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().webSurface(webShape(24.dp, 6.dp)).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { Ic(icon, 24.dp, P.brandInk); T(title, size = F.f400, weight = FontWeight.Medium) }
            T(small, size = F.f100, color = P.ink3, num = small.firstOrNull()?.isDigit() == true)
        }
        content()
    }
}

@Composable
private fun Bars(series: List<Pair<String, Double>>) {
    val p = P; val a = remember { Animatable(0f) }
    LaunchedEffect(series) { a.snapTo(0f); a.animateTo(1f, tween(900, easing = EaseExpo)) }
    val mx = (series.maxOfOrNull { it.second } ?: 0.0).coerceAtLeast(1.0)
    Column {
        Canvas(Modifier.fillMaxWidth().height(150.dp)) {
            val n = series.size; val gap = 6.dp.toPx(); val bw = (size.width - gap * (n - 1)) / n
            for (g in 1..3) drawLine(p.line, Offset(0f, size.height * g / 4), Offset(size.width, size.height * g / 4), 1f)
            series.forEachIndexed { i, (_, v) ->
                val h = (v / mx * size.height * .92).toFloat() * a.value; val x = i * (bw + gap)
                drawRoundRect(if (i == n - 1) p.brand else androidx.compose.ui.graphics.lerp(p.card, p.brand, .72f), Offset(x, size.height - h), androidx.compose.ui.geometry.Size(bw, h), androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
                Row(Modifier.fillMaxWidth()) { series.forEach { (m, _) -> T(SHORT[m.substring(5).toInt() - 1], Modifier.weight(1f), size = 10.sp, weight = FontWeight.Medium, color = p.ink2, align = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1) } }
            }
        }
    }
}

@Composable
private fun HBars(rows: List<Pair<String, Int>>) {
    val p = P; val mx = (rows.maxOfOrNull { it.second } ?: 0).coerceAtLeast(1)
    if (rows.isEmpty()) { T("لا بيانات بعد", color = p.ink2); return }
    rows.forEachIndexed { i, (l, v) ->
        val a = remember(l) { Animatable(0f) }
        LaunchedEffect(l, v) { kotlinx.coroutines.delay(i * 50L); a.animateTo(1f, tween(900, easing = EaseExpo)) }
        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            T(l, Modifier.width(96.dp), size = F.f200, maxLines = 1)
            Box(Modifier.weight(1f).height(12.dp)) { Box(Modifier.fillMaxHeight().fillMaxWidth(v.toFloat() / mx * a.value).clip(RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)).background(p.brand)) }
            T(nf(v), size = F.f200, weight = FontWeight.SemiBold, num = true)
        }
    }
}

// ── وصول سريع (.snap/.tile) ──
@Composable
private fun QuickAccess(caps: Caps, app: AppState) {
    val p = P
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SecHeader("وصول سريع", "اسحب لاستعراض الأقسام")
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 6.dp).padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ROUTES.filter { it.lead.isNotEmpty() && caps.allowed(it) }.take(6).forEach { r ->
                val shape = webShape(26.dp, 8.dp)
                Box(Modifier.width(280.dp).heightIn(min = 156.dp).pressable({ app.go(r.id) }, shape = shape).webSurface(shape, hi = .4f).drawBehind {
                    val s = 120.dp.toPx(); val o = Offset(-30.dp.toPx(), size.height - s + 30.dp.toPx())
                    translate(o.x, o.y) { val k = s / 24f; drawPath(Path().apply { moveTo(4 * k, 20 * k); cubicTo(4 * k, 10.5f * k, 10.5f * k, 4 * k, 20 * k, 4 * k); cubicTo(20 * k, 13.5f * k, 13.5f * k, 20 * k, 4 * k, 20 * k); close() }, p.brand.copy(.06f)) }
                }.padding(24.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.size(48.dp).clip(webShape(16.dp, 5.dp)).background(Brush.linearGradient(listOf(p.brand.copy(.2f), p.brand.copy(.06f)), Offset.Zero, Offset.Infinite)), Alignment.Center) { Ic(r.icon, 28.dp, p.brandInk) }
                        T(r.title, size = F.f400, weight = FontWeight.SemiBold)
                        T(r.lead, size = F.f200, color = p.ink2, lineHeight = F.f200 * 1.6f)
                    }
                    Box(Modifier.align(Alignment.TopEnd)) { Ic("chev", 24.dp, p.ink3) }
                }
            }
        }
    }
}

@Composable
fun EmptyCard(icon: String, title: String, body: String) {
    Column(Modifier.fillMaxWidth().webSurface(webShape(24.dp, 6.dp)).padding(vertical = 24.dp, horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(96.dp).clip(CircleShape).background(P.brand.copy(.14f)), Alignment.Center) { Ic(icon, 40.dp, P.brandInk) }
        T(title, size = F.f500, weight = FontWeight.Medium)
        T(body, color = P.ink2, align = androidx.compose.ui.text.style.TextAlign.Center)
    }
}
