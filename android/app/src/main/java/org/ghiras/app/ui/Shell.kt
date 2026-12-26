package org.ghiras.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import org.ghiras.app.data.Cloud
import org.ghiras.app.data.User

// حالة التطبيق التي تقرؤها الشاشات
class AppState(val cloud: Cloud, initialDark: Boolean, val saveDark: (Boolean) -> Unit) {
    var dark by mutableStateOf(initialDark)
    var route by mutableStateOf("dashboard")
    var sub by mutableStateOf<String?>(null)
    var more by mutableStateOf(false)
    var me by mutableStateOf(false)
    var update by mutableStateOf(false)
    var sync by mutableStateOf(false)
    var folder by mutableStateOf(false)
    var hideUpdate by mutableStateOf("")
    var locked by mutableStateOf(false)
    val toast = Toaster()
    // خيار لكل جهاز، معطّل افتراضياً
    var secure by mutableStateOf(cloud.store.kv("secure") == "1"); private set
    @JvmName("changeSecure") fun setSecure(on: Boolean) { secure = on; cloud.store.kv("secure", if (on) "1" else "0") }
    fun toggleDark() { dark = !dark; saveDark(dark) }
    fun go(id: String, sub: String? = null) { route = id; this.sub = sub; more = false; me = false }
}

@Composable
fun GhirasRoot(app: AppState) {
    val user by app.cloud.user.collectAsState(); val sheets = remember { SheetHost() }
    GhirasTheme(app.dark) {
        CompositionLocalProvider(LocalToast provides app.toast, LocalSheets provides sheets) {
            Box(Modifier.fillMaxSize().ambient()) {
                AnimatedContent(user, transitionSpec = { fadeIn(tween(450)) togetherWith fadeOut(tween(300)) }, contentKey = { it == null }, label = "gate") { u ->
                    when { u == null -> Gate(app); u.must -> ForcePassword(app); app.locked -> LockScreen(app); else -> Main(app, u) }
                }
                Sheet(app.update, { app.update = false }, "تحديث التطبيق") { UpdateSheet(app) }
                if (user != null && !app.locked) WhatsNew()
                SheetLayer(sheets)
                ToastHost(app.toast, if (user == null) 24.dp else 66.dp + 32.dp)
            }
        }
    }
}

@Composable
private fun Main(app: AppState, u: User) {
    val caps = remember(u.role) { Caps(u.role) }
    val allowed = remember(caps) { ROUTES.filter(caps::allowed) }
    val dock = remember(allowed) { allowed.filter { it.primary }.let { if (it.size < 2) allowed.take(4) else it } }
    val rest = allowed - dock.toSet()
    val route = ROUTES.firstOrNull { it.id == app.route && caps.allowed(it) } ?: ROUTES[0]
    BackHandler(app.more || app.me || (route.id != "dashboard" && app.sub == null)) { if (app.more) app.more = false else if (app.me) app.me = false else app.go("dashboard") }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Topbar(app, u, route.title)
            Box(Modifier.widthIn(max = 840.dp).align(Alignment.CenterHorizontally)) { UpdateBar(app) }
            Box(Modifier.weight(1f).widthIn(max = 840.dp).fillMaxWidth().align(Alignment.CenterHorizontally)) { PullSync(app) { AnimatedContent(route.id, transitionSpec = { (fadeIn(tween(350)) + slideInVertically(tween(450, easing = EaseExpo)) { it / 40 }) togetherWith fadeOut(tween(200)) }, label = "route") { id ->
                when (id) {
                    "dashboard" -> if (u.role == "orphan") OrphanPortal(app, u, caps) else Dashboard(app, u, caps)
                    "orphans" -> OrphansScreen(app, caps)
                    "sponsorships" -> SponsorshipsScreen(app, caps)
                    "donors" -> DonorsScreen(app, caps)
                    "expenses" -> ExpensesScreen(app, caps)
                    "aid" -> AidScreen(app, caps)
                    "followups" -> FollowupsScreen(app, caps)
                    "staff" -> StaffScreen(app, caps)
                    "projects" -> ProjectsScreen(app, caps)
                    "reports" -> ReportsScreen(app, caps)
                    "accounts" -> AccountsScreen(app, caps)
                    "requests" -> RequestsScreen(app, caps)
                    "registration" -> RegistrationScreen(app, caps)
                    "backup" -> BackupScreen(app, caps)
                    "settings" -> SettingsScreen(app, caps)
                    else -> Pending(ROUTES.first { it.id == id })
                }
            } } }
        }
        if (u.role != "orphan") Dock(dock, rest.isNotEmpty(), route.id, app)
        Sheet(app.more, { app.more = false }, "كل الأقسام") { MoreGrid(rest, route.id, app); ContactCard() }
        Sheet(app.me, { app.me = false }) { MeSheet(app, u, caps) }
        Sheet(app.sync, { app.sync = false }, "المزامنة") { SyncSheet(app) }
        Sheet(app.folder, { app.folder = false }, "مجلد التطبيق") { FolderSheet(app) }
    }
}

// ── الشريط العلوي (.topbar) ──
@Composable
private fun Topbar(app: AppState, u: User, title: String) {
    val p = P; val st by app.cloud.state.collectAsState()
    Box(Modifier.fillMaxWidth(), Alignment.TopCenter) { Row(Modifier.widthIn(max = 840.dp).fillMaxWidth().statusBarsPadding().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val sub = app.sub
        if (sub != null || app.route != "dashboard") Box(Modifier.graphicsLayer { rotationZ = 180f }) { SquareBtn("chev", { if (sub != null) app.sub = if (sub.startsWith("e:")) "o:" + sub.removePrefix("e:") else null else app.go("dashboard") }, "رجوع") } else Mark(36.dp)
        Column(Modifier.weight(1f)) {
            T(org.ghiras.app.Config.NAME, size = F.f100, weight = FontWeight.Medium, color = p.ink2, lineHeight = F.f100 * 1.15f)
            T(title, size = F.f500, weight = FontWeight.SemiBold, maxLines = 1, lineHeight = F.f500 * 1.15f)
        }
        // على الشاشات الضيقة أو الخط الكبير ينتقل زر الوضع الليلي إلى «حسابي» ليبقى العنوان مقروءاً
        if (LocalConfiguration.current.let { it.screenWidthDp / it.fontScale } >= 340f) SquareBtn(if (app.dark) "sun" else "moon", app::toggleDark, "تبديل الوضع الليلي/النهاري", tint = if (app.dark) p.accent else p.ink2)
        SyncPill(st) { app.sync = true }
        Box(Modifier.pressable({ app.me = true }, .92f).semanticsLabel("حسابي")) { Avatar(u.name, u.role, 44.dp) }
    } }
}

// ── الشريط السفلي (.dock): مؤشر ينزلق بنابض وخط مضيء أعلاه ──
@Composable
private fun BoxScope.Dock(items: List<Route>, more: Boolean, current: String, app: AppState) {
    val p = P; val n = items.size + if (more) 1 else 0
    val idx = items.indexOfFirst { it.id == current }.let { if (it < 0 && more) items.size else it.coerceAtLeast(0) }
    val pos by animateFloatAsState(idx.toFloat(), tween(550, easing = EaseSpring), label = "ind")
    val shape = webShape(24.dp, 10.dp)
    val brand = p.brand
    Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 12.dp, end = 12.dp, bottom = 10.dp).widthIn(max = 560.dp).fillMaxWidth().height(66.dp)
        .webShadow(shape, *shadow2()).clip(shape).background(p.card).border(1.dp, p.line, shape).padding(horizontal = 6.dp)
        .drawBehind {
            val w = size.width / n; val rtl = true
            val x = if (rtl) size.width - (pos + 1) * w else pos * w
            val inset = 4.dp.toPx(); val top = 7.dp.toPx()
            drawRoundRect(Brush.linearGradient(listOf(brand.copy(.22f), brand.copy(.09f)), Offset(x, top), Offset(x + w, size.height - top)), Offset(x + inset, top), Size(w - 2 * inset, size.height - 2 * top), CornerRadius(16.dp.toPx()))
            drawRoundRect(brand.copy(.26f), Offset(x + inset, top), Size(w - 2 * inset, size.height - 2 * top), CornerRadius(16.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
            val bw = 14.dp.toPx(); drawRoundRect(brand.copy(.35f), Offset(x + w / 2 - bw, 0f), Size(bw * 2, 8.dp.toPx()), CornerRadius(6.dp.toPx()))
            drawRoundRect(brand, Offset(x + w / 2 - bw / 2, 0f), Size(bw, 4.dp.toPx()), CornerRadius(3.dp.toPx()))
        }) {
        Row(Modifier.fillMaxSize()) {
            items.forEachIndexed { i, r -> DockItem(r.icon, r.title, i == idx) { app.go(r.id) } }
            if (more) DockItem("more", "المزيد", idx == items.size) { app.more = true }
        }
    }
}

@Composable
private fun RowScope.DockItem(icon: String, label: String, on: Boolean, onClick: () -> Unit) {
    val p = P; val c = if (on) p.brandInk else p.ink2
    val lift by animateFloatAsState(if (on) 1f else 0f, tween(500, easing = EaseSpring), label = "pop")
    Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)) {
        Box(Modifier.graphicsLayer { translationY = -2f * lift }) { Ic(icon, 23.dp, c) }
        T(label, size = androidx.compose.ui.unit.TextUnit(11f, androidx.compose.ui.unit.TextUnitType.Sp), weight = FontWeight.Medium, color = c, maxLines = 1, lineHeight = androidx.compose.ui.unit.TextUnit(13.2f, androidx.compose.ui.unit.TextUnitType.Sp))
    }
}

// ── ورقة «كل الأقسام» (.sheet-grid) ──
@Composable
private fun MoreGrid(rest: List<Route>, current: String, app: AppState) {
    val p = P
    rest.chunked(3).forEach { row ->
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { r ->
                val shape = webShape(20.dp, 6.dp)
                Column(Modifier.weight(1f).heightIn(min = 96.dp).pressable({ app.go(r.id) }, .96f, shape = shape).clip(shape).background(p.card2)
                    .then(if (r.id == current) Modifier.border(1.5.dp, p.brand, shape) else Modifier).padding(vertical = 16.dp, horizontal = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
                    Ic(r.icon, 26.dp, p.brandInk); T(r.title, size = F.f200, weight = FontWeight.Medium, align = TextAlign.Center)
                }
            }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

// بطاقة التواصل (.contact) أسفل «كل الأقسام»
@Composable
private fun ContactCard() {
    val shape = webShape(22.dp, 6.dp); val ctx = androidx.compose.ui.platform.LocalContext.current
    fun open(u: String) = runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(u))) }
    Column(Modifier.padding(top = 24.dp).fillMaxWidth().clip(shape).background(Brush.linearGradient(listOf(Raw.pine800, Raw.pine950), Offset.Zero, Offset.Infinite)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            T(org.ghiras.app.Config.CTA, size = F.f400, weight = FontWeight.SemiBold, color = Raw.onDark)
            T(org.ghiras.app.Config.PROMISE, size = F.f100, color = Raw.leaf300)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((l, _, ic, url) in org.ghiras.app.Config.SOCIALS) {
                val sh = webShape(16.dp, 5.dp)
                Column(Modifier.weight(1f).heightIn(min = 60.dp).pressable({ open(url) }, .96f, shape = sh).clip(sh).background(Color.White.copy(.08f)).padding(vertical = 8.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
                    Ic(ic, 22.dp, Raw.leaf300); T(l, size = androidx.compose.ui.unit.TextUnit(11f, androidx.compose.ui.unit.TextUnitType.Sp), weight = FontWeight.Medium, color = Raw.onDark, maxLines = 1)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (ph in org.ghiras.app.Config.PHONES) {
                val sh = RoundedCornerShape(12.dp)
                Row(Modifier.heightIn(min = 44.dp).pressable({ open("tel:" + ph.replace("-", "")) }, .96f, shape = sh).clip(sh).background(Color.White.copy(.06f)).padding(start = 10.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Ic("phone", 18.dp, Raw.leaf300); T(ph, size = F.f200, color = Raw.onDark, num = true)
                }
            }
        }
    }
}

// ── ورقة «حسابي» ──
@Composable
private fun MeSheet(app: AppState, u: User, caps: Caps) {
    val p = P; val up = (LocalContext.current.applicationContext as? org.ghiras.app.App)?.updater?.state?.collectAsState()?.value; val sync by app.cloud.state.collectAsState(); var pw by remember { mutableStateOf(false) }
    if (pw) PasswordSheet(app) { pw = false }
    Row(Modifier.padding(top = 4.dp, bottom = 18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Avatar(u.name, u.role, 64.dp)
        Column { T(u.name, size = F.f500, weight = FontWeight.SemiBold); Row { T("@${u.username}", color = p.ink2, num = true); T(" · ${ROLE_LABEL[u.role] ?: ""}", color = p.ink2) } }
    }
    ListBox {
        if (caps.can("app.settings")) RowItem("الإعدادات", "settings", "الحساب والمزامنة والقوالب", onClick = { app.go("settings") })
        RowItem("تغيير كلمة المرور", "key", divider = caps.can("app.settings"), onClick = { pw = true })
        RowItem("المزامنة", "refresh", syncTitle(sync), divider = true, onClick = { app.me = false; app.sync = true })
        RowItem("مجلد التطبيق", "project", "المستندات والنسخ وما ينتظر الإرسال", divider = true, onClick = { app.me = false; app.folder = true })
        RowItem("تحديث التطبيق", "download", up?.rel?.let { "الإصدار ${it.version} متوفر" } ?: "الإصدار ${org.ghiras.app.BuildConfig.VERSION_NAME}", divider = true, onClick = { app.me = false; app.update = true })
        RowItem("الوضع الليلي", if (app.dark) "sun" else "moon", divider = true, onClick = app::toggleDark, trailing = { Toggle(app.dark) })
        RowItem("تسجيل الخروج", "logout", divider = true, onClick = { app.me = false; app.cloud.logout(false) })
    }
}

@Composable
private fun Pending(r: Route) {
    Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        TypeIc(r.icon, size = 64.dp)
        T(r.title, Modifier.padding(top = 16.dp), size = F.f500, weight = FontWeight.Medium)
        T("يُبنى هذا القسم في المرحلة التالية", color = P.ink2)
    }
}
