package org.ghiras.app.ui

import android.graphics.BlurMaskFilter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay

val EaseExpo = CubicBezierEasing(.16f, 1f, .3f, 1f)
val EaseSilk = CubicBezierEasing(.22f, .8f, .24f, 1f)
val EaseSpring = CubicBezierEasing(.34f, 1.4f, .64f, 1f)

// ── النص ──
@Composable
fun T(
    text: String, modifier: Modifier = Modifier, size: TextUnit = F.f300, weight: FontWeight = FontWeight.Normal, color: Color = P.ink,
    maxLines: Int = Int.MAX_VALUE, align: TextAlign = TextAlign.Start, lineHeight: TextUnit = TextUnit.Unspecified, num: Boolean = false, brush: Brush? = null,
) = BasicText(
    text, modifier, maxLines = maxLines, overflow = TextOverflow.Ellipsis,
    style = TextStyle(
        fontFamily = Readex, fontSize = size, fontWeight = weight, color = color, textAlign = align,
        lineHeight = if (lineHeight == TextUnit.Unspecified) size * 1.5f else lineHeight,
        textDirection = if (num) TextDirection.Ltr else TextDirection.ContentOrRtl,
        fontFeatureSettings = if (num) "tnum, lnum" else null,
    ).let { if (brush != null) it.copy(brush = brush) else it },
)

// نص داخل إطار ثابت (الشريط السفلي، الحرف الرمزي): يكبر مع خط النظام حتى 1.25 فلا يُقصّ
@Composable fun fixed(sp: Float, max: Float = 1.25f): TextUnit { val f = LocalDensity.current.fontScale; return (if (f > max) sp * max / f else sp).sp }

// ── الأيقونات: نفس رموز الموقع بخط 1.8 ──
private val APP_ICONS = mapOf(
    "folder" to listOf(WebIconData.P("M3.5 18V6.6a1.6 1.6 0 0 1 1.6-1.6h4.1l2.3 2.6h7.4a1.6 1.6 0 0 1 1.6 1.6V18a1.6 1.6 0 0 1-1.6 1.6H5.1A1.6 1.6 0 0 1 3.5 18Z"), WebIconData.P("M10 16.6c0-3 1.9-4.8 4.8-4.8 0 3-1.9 4.8-4.8 4.8Z")),
    "battery" to listOf(WebIconData.P("M5 8h11.5A1.5 1.5 0 0 1 18 9.500v5a1.500 1.500 0 0 1-1.500 1.500H5a1.500 1.500 0 0 1-1.500-1.500v-5A1.500 1.500 0 0 1 5 8Z"), WebIconData.P("M20.500 10.700v2.600"), WebIconData.P("M8 14c0-2.400 1.500-3.900 3.900-3.900 0 2.400-1.500 3.900-3.900 3.900Z")),
)
private val iconCache = HashMap<String, ImageVector>()
fun webVector(name: String, stroke: Float = 1.8f): ImageVector = iconCache.getOrPut("$name|$stroke") {
    val parts = WebIconData.map[name] ?: APP_ICONS[name] ?: WebIconData.map.getValue("info")
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        for (p in parts) addPath(
            PathParser().parsePathString(p.d).toNodes(),
            fill = if (p.fill) SolidColor(Color.Black) else null,
            stroke = if (p.fill) null else SolidColor(Color.Black), strokeLineWidth = stroke,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
        )
    }.build()
}

@Composable
fun Ic(name: String, size: Dp = 24.dp, color: Color = LocalContentTint.current, modifier: Modifier = Modifier) =
    Image(rememberVectorPainter(webVector(name)), null, modifier.size(size), colorFilter = ColorFilter.tint(color))

val LocalContentTint = compositionLocalOf { Color.Unspecified }

// ── الظل: طبقات box-shadow كما في الموقع ──
data class Sh(val color: Color, val dy: Dp, val blur: Dp, val spread: Dp = 0.dp)

fun Modifier.webShadow(shape: Shape, vararg layers: Sh) = drawBehind {
    val outline = shape.createOutline(size, layoutDirection, this)
    for (l in layers) drawIntoCanvas { c ->
        val paint = Paint().apply { color = l.color }
        val fp = paint.asFrameworkPaint()
        if (l.blur.toPx() > 0) fp.maskFilter = BlurMaskFilter(l.blur.toPx() / 2f, BlurMaskFilter.Blur.NORMAL)
        val sp = l.spread.toPx()
        c.save(); c.translate(0f, l.dy.toPx())
        val r = outline.bounds.let { androidx.compose.ui.geometry.Rect(it.left - sp, it.top - sp, it.right + sp, it.bottom + sp) }
        // لكل زاوية نصف قطرها (زوايا الهوية غير متساوية)
        val rr = (outline as? Outline.Rounded)?.roundRect
        fun k(q: androidx.compose.ui.geometry.CornerRadius) = androidx.compose.ui.geometry.CornerRadius((q.x + sp).coerceAtLeast(0f))
        c.drawPath(Path().apply { if (rr == null) addRect(r) else addRoundRect(androidx.compose.ui.geometry.RoundRect(r, k(rr.topLeftCornerRadius), k(rr.topRightCornerRadius), k(rr.bottomRightCornerRadius), k(rr.bottomLeftCornerRadius))) }, paint)
        c.restore()
    }
}

@Composable fun shadow1() = arrayOf(Sh(P.shade, 1.dp, 2.dp), Sh(P.shade, 6.dp, 18.dp, (-8).dp))
@Composable fun shadow2() = arrayOf(Sh(P.shade, 2.dp, 6.dp), Sh(P.shade, 18.dp, 40.dp, (-18).dp))
@Composable fun shadow3() = arrayOf(Sh(P.shade, 10.dp, 30.dp, (-10).dp), Sh(P.shade, 30.dp, 60.dp, (-30).dp))

// حدّ متدرّج: linear-gradient(140deg, line-hi, line 38%)
@Composable
fun Modifier.webSurface(shape: Shape, bg: Color = P.card, hi: Float = .38f, layers: Array<Sh> = shadow1()): Modifier {
    val p = P
    return this.webShadow(shape, *layers).clip(shape).background(bg)
        .border(1.dp, Brush.linearGradient(0f to p.lineHi, hi to p.line, 1f to p.line, start = Offset.Zero, end = Offset.Infinite), shape)
}

// ── الحركة: دخول متدرّج (rise) مثل الموقع ──
@Composable
fun Modifier.rise(i: Int): Modifier {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(i * 70L); a.animateTo(1f, tween(700, easing = EaseExpo)) }
    val d = LocalDensity.current
    return this.graphicsLayer { alpha = a.value; translationY = with(d) { 12.dp.toPx() } * (1 - a.value) }
}

@Composable
fun Modifier.pressable(onClick: (() -> Unit)?, scaleTo: Float = .965f, enabled: Boolean = true, shape: Shape = RoundedCornerShape(16.dp)): Modifier {
    if (onClick == null) return this
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val focused by src.collectIsFocusedAsState()
    val s by animateFloatAsState(if (pressed) scaleTo else 1f, if (pressed) tween(110, easing = EaseSilk) else spring(.62f, Spring.StiffnessMedium), label = "press")
    val ring = P.ring
    return this.scale(s)
        .then(if (focused) Modifier.border(2.5.dp, ring, shape) else Modifier)
        .clickable(src, null, enabled = enabled, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
}

// ── الخلفية الحيّة: ثلاث بقع شعاعية كما في .ambient ──
@Composable
fun Modifier.ambient(): Modifier {
    val p = P
    return drawBehind {
        drawRect(p.bg)
        val vmax = maxOf(size.width, size.height)
        fun blob(cx: Float, cy: Float, rx: Float, ry: Float, c: Color, stop: Float) = withTransform({ scale(1f, ry / rx, Offset(cx, cy)) }) {
            drawCircle(Brush.radialGradient(0f to c, stop to Color.Transparent, center = Offset(cx, cy), radius = rx), rx, Offset(cx, cy))
        }
        blob(size.width * 1f, size.height * -.12f, 1.2f * vmax, .7f * vmax, p.amb1, .62f)
        blob(size.width * -.12f, size.height * 1.12f, 1.1f * vmax, .7f * vmax, p.amb3, .62f)
        blob(size.width * 1.1f, size.height * .7f, .8f * vmax, .6f * vmax, p.amb2, .6f)
    }
}

// عروق الورقة (رمز veins في الموقع)
fun DrawScope.veins(color: Color, mirror: Boolean = true) {
    val s = minOf(size.width, size.height) / 400f
    withTransform({ if (mirror) scale(-1f, 1f, Offset(size.width / 2, size.height / 2)); scale(maxOf(size.width, size.height) / 400f, maxOf(size.width, size.height) / 400f, Offset.Zero) }) {
        for (d in WebIconData.veins) drawPath(PathParser().parsePathString(d).toPath(), color, style = Stroke(2f, cap = StrokeCap.Round))
    }
}

// ── الأزرار ──
enum class BtnKind { Primary, Leaf, Ghost, Ghost2, Line }

@Composable
fun Btn(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, kind: BtnKind = BtnKind.Primary, icon: String? = null, trailing: String? = null, small: Boolean = false, enabled: Boolean = true, busy: Boolean = false) {
    val p = P; val shape = webShape(15.dp, 6.dp)
    val (bg, fg) = when (kind) {
        BtnKind.Primary -> Brush.linearGradient(listOf(p.primary, p.primary)) to p.onPrimary
        BtnKind.Leaf -> Brush.linearGradient(listOf(Raw.leaf300, Raw.leaf500), start = Offset.Zero, end = Offset.Infinite) to Raw.pine950
        BtnKind.Ghost -> Brush.linearGradient(listOf(p.ink.copy(.06f), p.ink.copy(.06f))) to p.ink
        BtnKind.Ghost2 -> Brush.linearGradient(listOf(Color.White.copy(.12f), Color.White.copy(.12f))) to Raw.onDark
        BtnKind.Line -> Brush.linearGradient(listOf(p.card, p.card)) to p.ink
    }
    val sh = when (kind) { BtnKind.Primary -> arrayOf(Sh(p.primary.copy(.8f), 10.dp, 24.dp, (-12).dp)); BtnKind.Leaf -> arrayOf(Sh(Raw.leaf500.copy(.8f), 12.dp, 28.dp, (-12).dp)); else -> arrayOf() }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current; var last by remember { mutableLongStateOf(0L) }
    // لمستان خلال نصف ثانية = لمسة واحدة: لا يُسجَّل الصرف أو الحفظ مرتين
    val tap = { val now = android.os.SystemClock.uptimeMillis(); if (now - last > 500) { last = now; if (kind == BtnKind.Primary || kind == BtnKind.Leaf) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.ContextClick); onClick() } }
    CompositionLocalProvider(LocalContentTint provides fg) {
        Row(
            modifier.alpha(if (enabled) 1f else .5f).pressable(if (enabled && !busy) tap else null, shape = shape)
                .webShadow(shape, *sh).clip(shape).background(bg)
                .then(if (kind == BtnKind.Line) Modifier.border(1.dp, p.line, shape) else Modifier)
                .heightIn(min = if (small) 44.dp else 48.dp).padding(horizontal = if (small) 14.dp else 20.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
        ) {
            if (busy) Spinner(fg, 18.dp) else icon?.let { Ic(it, 18.dp, fg) }
            T(text, Modifier.weight(1f, fill = false), size = if (small) F.f200 else F.f300, weight = FontWeight.SemiBold, color = fg, maxLines = 2, align = TextAlign.Center, lineHeight = (if (small) F.f200 else F.f300) * 1.35f)
            trailing?.let { Ic(it, 18.dp, fg) }
        }
    }
}

fun Modifier.alpha(a: Float) = this.graphicsLayer { alpha = a }

@Composable
fun Spinner(color: Color, size: Dp) {
    val t = rememberInfiniteTransition(label = "sp")
    val r by t.animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "r")
    Canvas(Modifier.size(size).graphicsLayer { rotationZ = r }) { drawArc(color, 0f, 270f, false, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round)) }
}

// زر مربع مثل .tb-theme
@Composable
fun SquareBtn(icon: String, onClick: () -> Unit, desc: String, tint: Color = P.ink2, bg: Color = P.ink.copy(.05f)) {
    val shape = RoundedCornerShape(14.dp)
    Box(Modifier.size(48.dp).pressable(onClick, .92f, shape = shape).padding(2.dp).clip(shape).background(bg).semanticsLabel(desc), Alignment.Center) { Ic(icon, 24.dp, tint) }
}

fun Modifier.semanticsLabel(s: String) = this.then(Modifier.semantics { contentDescription = s })

// ── الشرائح ──
enum class Tone { Neutral, Ok, Warn, Bad, Info }

@Composable
fun toneColor(t: Tone) = when (t) { Tone.Ok -> P.ok; Tone.Warn -> P.warn; Tone.Bad -> P.danger; Tone.Info -> P.info; Tone.Neutral -> P.ink2 }

@Composable
fun Chip(text: String, icon: String? = null, tone: Tone = Tone.Neutral, bg: Color? = null, fg: Color? = null, iconTint: Color? = null, minH: Dp = 30.dp, num: Boolean = false, weight: FontWeight = FontWeight.Medium, lines: Int = 1) {
    val c = fg ?: toneColor(tone)
    val b = bg ?: if (tone == Tone.Neutral) P.ink.copy(.06f) else c.copy(if (tone == Tone.Warn) .16f else .14f)
    Row(Modifier.heightIn(min = minH).clip(CircleShape).background(b).padding(start = if (icon != null) 10.dp else 12.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        icon?.let { Ic(it, 15.dp, iconTint ?: c) }
        T(text, size = F.f100, weight = weight, color = c, maxLines = lines, num = num)
    }
}

// ── عنوان قسم (.sec-h): ورقة صغيرة متدرّجة قبل العنوان ──
@Composable
fun SecHeader(title: String, muted: String? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(10.dp).graphicsLayer { rotationZ = -10f }.clip(RoundedCornerShape(2.dp, 10.dp, 2.dp, 10.dp)).background(Brush.linearGradient(listOf(Raw.leaf400, Raw.leaf600))))
            T(title, size = F.f500, weight = FontWeight.Medium)
        }
        muted?.let { T(it, size = F.f200, color = P.ink2) }
    }
}

// ── بطاقة KPI ──
@Composable
fun Kpi(icon: String, label: String, value: String, sub: String, tone: Color, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val p = P; val shape = webShape(22.dp, 6.dp)
    Column(
        modifier.pressable(onClick, shape = shape).webShadow(shape, *shadow1()).clip(shape).background(p.card)
            .border(1.dp, Brush.linearGradient(0f to tone.copy(.45f), .45f to p.line, 1f to p.line, start = Offset.Zero, end = Offset.Infinite), shape)
            .drawBehind {
                val r = size.width * .35f
                drawCircle(Brush.radialGradient(listOf(tone.copy(.16f), Color.Transparent), Offset(size.width * .05f + r * .0f, -size.height * .1f), r), r, Offset(size.width * .05f, -size.height * .1f))
            }
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(40.dp).clip(webShape(13.dp, 4.dp)).background(tone.copy(.13f)), Alignment.Center) { Ic(icon, 21.dp, tone) }
        T(label, Modifier.padding(top = 6.dp), size = F.f200, weight = FontWeight.Medium, color = p.ink2, maxLines = 1)
        T(value, size = F.f700, weight = FontWeight.SemiBold, lineHeight = F.f700 * 1.05f, num = true, maxLines = 1)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            T(sub, size = F.f100, color = p.ink2, maxLines = 1)
            if (onClick != null) Ic("chev", 14.dp, p.ink2)
        }
    }
}

// ── بطاقة مركز القيادة (.cc-card) ──
@Composable
fun CcCard(title: String, icon: String, modifier: Modifier = Modifier, trailing: String? = null, content: @Composable ColumnScope.() -> Unit) {
    val p = P; val shape = webShape(24.dp, 8.dp)
    Column(modifier.fillMaxWidth().webShadow(shape, Sh(p.shade, 10.dp, 30.dp, (-18).dp)).clip(shape).background(p.card).border(1.dp, p.line, shape).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { Ic(icon, 24.dp, p.ink); T(title, size = F.f400, weight = FontWeight.Medium) }
            trailing?.let { T(it, size = F.f100, color = p.ink3) }
        }
        content()
    }
}

// أيقونة نوع ملوّنة (.type-ic)
@Composable
fun TypeIc(icon: String, tone: Color = P.brandInk, bgTone: Color = P.brand, size: Dp = 40.dp) =
    Box(Modifier.size(size).clip(webShape(13.dp, 4.dp)).background(bgTone.copy(if (bgTone == P.warn) .16f else .12f)), Alignment.Center) { Ic(icon, 22.dp, tone) }

// ── التبويبات (.cc-tabs) ──
@Composable
fun Tabs(items: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    val p = P
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(p.ink.copy(.06f)).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((k, l) in items) {
            val on = k == selected; val sh = RoundedCornerShape(14.dp)
            val bg by animateColorAsState(if (on) p.card else Color.Transparent, tween(250), label = "tab")
            Box(Modifier.weight(1f).heightIn(min = 44.dp).then(if (on) Modifier.webShadow(sh, Sh(p.shade, 4.dp, 14.dp, (-8).dp)) else Modifier).clip(sh).background(bg).pressable({ onSelect(k) }, .97f, shape = sh), Alignment.Center) {
                T(l, size = F.f300, weight = FontWeight.Medium, color = if (on) p.ink else p.ink2, maxLines = 1)
            }
        }
    }
}

// ── الصور الرمزية (.avatar) حسب الدور ──
@Composable
fun Avatar(name: String, role: String, size: Dp = 44.dp, modifier: Modifier = Modifier) {
    val (a, b) = when (role) {
        "admin" -> Raw.honey300 to Raw.honey400
        "accountant" -> Raw.avatarAccA to Raw.sky400
        "viewer" -> Raw.avatarViewA to Raw.avatarViewB
        "orphan" -> Raw.avatarOrphA to Raw.rose400
        else -> Raw.leaf300 to Raw.leaf500
    }
    val r = when { size >= 64.dp -> 20.dp; size <= 38.dp -> 12.dp; else -> 14.dp }
    Box(modifier.size(size).clip(webShape(r, 5.dp)).background(Brush.linearGradient(listOf(a, b), Offset.Zero, Offset.Infinite)), Alignment.Center) {
        T(name.trim().firstOrNull()?.toString() ?: "؟", size = fixed(size.value * .4f, 1f), weight = FontWeight.Bold, color = Raw.pine950)
    }
}

// ── الحقول (.field): تسمية عائمة وخط سفلي يمتد عند التركيز ──
@Composable
fun Field(
    label: String, value: String, onValue: (String) -> Unit, modifier: Modifier = Modifier, password: Boolean = false, ltr: Boolean = false,
    keyboard: KeyboardType = KeyboardType.Text, ime: ImeAction = ImeAction.Next, onIme: () -> Unit = {}, error: Boolean = false,
) {
    val p = P; val shape = webShape(15.dp, 5.dp)
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    var shown by remember { mutableStateOf(false) }
    val up = focused || value.isNotEmpty()
    val lift by animateFloatAsState(if (up) 1f else 0f, tween(300, easing = EaseSilk), label = "lift")
    val line by animateFloatAsState(if (focused) 1f else 0f, tween(500, easing = EaseExpo), label = "line")
    val border = if (error) p.danger else if (focused) lerp(p.line, p.brand, .55f) else p.line
    val ring = p.brand.copy(.14f)
    Box(
        modifier.fillMaxWidth()
            .then(if (focused) Modifier.drawBehind { drawRoundRect(ring, Offset(-4.dp.toPx(), -4.dp.toPx()), Size(size.width + 8.dp.toPx(), size.height + 8.dp.toPx()), CornerRadius(19.dp.toPx())) } else Modifier)
            .clip(shape).background(if (focused) p.card else p.card2).border(1.dp, border, shape)
            .drawBehind { val w = (size.width - 32.dp.toPx()) * line; drawRoundRect(p.brand, Offset(size.width - 16.dp.toPx() - w, size.height - 2.dp.toPx()), Size(w, 2.dp.toPx()), CornerRadius(2.dp.toPx())) }
            .heightIn(min = 58.dp),
    ) {
        BasicTextField(
            value, onValue, Modifier.fillMaxWidth().padding(start = 16.dp, end = if (password) 56.dp else 16.dp, top = 24.dp, bottom = 8.dp),
            interactionSource = src, singleLine = true,
            textStyle = TextStyle(fontFamily = Readex, fontSize = 16.sp, color = p.ink, lineHeight = 22.sp, textDirection = if (ltr) TextDirection.Ltr else TextDirection.ContentOrRtl, textAlign = if (ltr) TextAlign.Right else TextAlign.Start),
            cursorBrush = SolidColor(p.brand),
            visualTransformation = if (password && !shown) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else keyboard, imeAction = ime, autoCorrectEnabled = false),
            keyboardActions = KeyboardActions(onAny = { onIme() }),
        )
        val ty = with(LocalDensity.current) { (-11).dp.toPx() } * lift
        T(label, Modifier.align(Alignment.TopStart).padding(start = 17.dp, top = 18.dp, end = 12.dp)
            // سطر واحد دائماً: يأخذ العرض الذي يتيحه تصغيره حين يرتفع، فلا يركب فوق القيمة
            .layout { m, c -> val pl = m.measure(c.copy(minWidth = 0, maxWidth = (c.maxWidth / (1f - .24f * lift)).toInt())); layout(minOf(pl.width, c.maxWidth), pl.height) { pl.placeRelative(0, 0) } }
            .graphicsLayer { translationY = ty; val s = 1f - .24f * lift; scaleX = s; scaleY = s; transformOrigin = TransformOrigin(1f, 0f) },
            size = F.f300, color = if (up) p.brandInk else p.ink2, maxLines = 1)
        if (password) Box(Modifier.align(Alignment.TopEnd).padding(top = 7.dp, end = 6.dp).size(44.dp).clip(RoundedCornerShape(12.dp)).pressable({ shown = !shown }, .92f), Alignment.Center) {
            Ic(if (shown) "eye-off" else "eye", 22.dp, p.ink2)
        }
    }
}

// ── قائمة وصفوف (.list / .row) ──
@Composable
fun ListBox(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val p = P; val shape = webShape(24.dp, 6.dp)
    Column(modifier.fillMaxWidth().webShadow(shape, *shadow1()).clip(shape).background(p.card).border(1.dp, p.line, shape), content = content)
}

@Composable
fun RowItem(title: String, icon: String? = null, sub: String? = null, divider: Boolean = false, onClick: (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null, lead: @Composable (() -> Unit)? = null) {
    val p = P
    if (divider) Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
    Row(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        lead?.invoke() ?: icon?.let { Box(Modifier.size(38.dp).clip(webShape(12.dp, 4.dp)).background(p.brand.copy(.12f)), Alignment.Center) { Ic(it, 20.dp, p.brandInk) } }
        Column(Modifier.weight(1f)) {
            T(title, weight = FontWeight.Medium, lineHeight = F.f300 * 1.35f)
            sub?.let { T(it, size = F.f100, color = p.ink2, lineHeight = F.f100 * 1.35f) }
        }
        trailing?.invoke()
    }
}

// ── هيكل التحميل (.skel) بلمعة متحركة ──
@Composable
fun Skel(modifier: Modifier) {
    val p = P
    val t = rememberInfiniteTransition(label = "sk")
    val x by t.animateFloat(1f, -1f, infiniteRepeatable(tween(1300, easing = EaseSilk)), label = "x")
    Box(modifier.clip(RoundedCornerShape(14.dp)).background(p.ink.copy(.07f)).drawBehind {
        val w = size.width
        drawRect(Brush.horizontalGradient(listOf(Color.Transparent, p.card.copy(.7f), Color.Transparent), startX = x * w, endX = x * w + w))
    })
}

// ── التنبيهات المنبثقة (.toast) ──
class Toaster { var msg by mutableStateOf<Pair<String, String>?>(null); private var n = 0
    fun show(text: String, kind: String = "ok") { msg = text to kind; n++ }
    val key get() = n
}
val LocalToast = staticCompositionLocalOf { Toaster() }

@Composable
fun ToastHost(t: Toaster, bottom: Dp) {
    val m = t.msg
    LaunchedEffect(t.key) { if (m != null) { delay(3200); t.msg = null } }
    Box(Modifier.fillMaxSize().padding(start = 12.dp, end = 12.dp, bottom = bottom), Alignment.BottomCenter) {
        AnimatedVisibility(m != null, enter = fadeIn(tween(350)) + slideInVertically(tween(450, easing = EaseExpo)) { it / 3 }, exit = fadeOut(tween(350)) + slideOutVertically { it / 4 }) {
            val (txt, kind) = m ?: ("" to "ok"); val shape = webShape(16.dp, 5.dp)
            Row(Modifier.widthIn(max = 440.dp).webShadow(shape, *shadow3()).clip(shape).background(Raw.pine900).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Ic(when (kind) { "error" -> "alert"; "warn" -> "info"; else -> "check" }, 20.dp, when (kind) { "error" -> Raw.rose400; "warn" -> Raw.honey300; else -> Raw.leaf300 })
                T(txt, size = F.f200, color = Raw.toastInk)
            }
        }
    }
}

// علامة الشعار (.mark)
@Composable
fun Mark(size: Dp = 36.dp) = Image(androidx.compose.ui.res.painterResource(org.ghiras.app.R.drawable.logo_mark), null, Modifier.size(size))
