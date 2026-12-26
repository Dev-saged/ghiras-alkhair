package org.ghiras.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

// الأوراق السفلية تُرسم في جذر التطبيق فوق الشريط السفلي ولوحة المفاتيح، وتُغلق بالرجوع أو السحب أو اللمس خارجها
class SheetItem {
    var title by mutableStateOf<String?>(null); var dismiss by mutableStateOf({}); var body by mutableStateOf<@Composable ColumnScope.() -> Unit>({})
    val vis = MutableTransitionState(false)
}
class SheetHost { val items = mutableStateListOf<SheetItem>() }
val LocalSheets = staticCompositionLocalOf<SheetHost> { error("SheetHost") }

@Composable
fun Sheet(open: Boolean, onDismiss: () -> Unit, title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    val host = LocalSheets.current; val item = remember { SheetItem() }
    if (open) SideEffect { item.title = title; item.dismiss = onDismiss; item.body = content }
    DisposableEffect(open) {
        if (open) { if (item !in host.items) host.items += item; item.vis.targetState = true }
        onDispose { item.vis.targetState = false }
    }
}

@Composable
fun SheetLayer(host: SheetHost) {
    val focus = LocalFocusManager.current; val top = host.items.lastOrNull { it.vis.targetState }
    fun close(i: SheetItem) { focus.clearFocus(); i.dismiss() }
    BackHandler(top != null) { top?.let(::close) }
    for (i in host.items.toList()) key(i) {
        LaunchedEffect(i.vis.isIdle, i.vis.currentState, i.vis.targetState) { if (i.vis.isIdle && !i.vis.currentState && !i.vis.targetState) host.items.remove(i) }
        AnimatedVisibility(i.vis, enter = fadeIn(tween(250)), exit = fadeOut(tween(220))) {
            Box(Modifier.fillMaxSize().background(Raw.scrim).clickable(remember { MutableInteractionSource() }, null) { close(i) }.semanticsLabel("إغلاق"))
        }
        Box(Modifier.fillMaxSize().statusBarsPadding().padding(top = 16.dp).imePadding(), Alignment.BottomCenter) {
            AnimatedVisibility(i.vis, enter = slideInVertically(tween(380, easing = EaseExpo)) { it }, exit = slideOutVertically(tween(240, easing = EaseSilk)) { it }) { SheetFrame(i) { close(i) } }
        }
    }
}

@Composable
private fun SheetFrame(i: SheetItem, close: () -> Unit) {
    val p = P; val shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
    var drag by remember { mutableFloatStateOf(0f) }; var h by remember { mutableIntStateOf(1) }
    val y by animateFloatAsState(drag, if (drag == 0f) spring(.8f, Spring.StiffnessMediumLow) else spring(1f, Spring.StiffnessHigh), label = "drag")
    val pull = rememberDraggableState { d -> drag = (drag + if (drag <= 0f && d < 0) d * .15f else d).coerceAtLeast(-24f) }
    Column(Modifier.graphicsLayer { translationY = y }.widthIn(max = 600.dp).fillMaxWidth().clip(shape).background(p.card).clickable(remember { MutableInteractionSource() }, null) {}
        .onSizeChanged { h = it.height.coerceAtLeast(1) }) {
        Column(Modifier.fillMaxWidth().draggable(pull, Orientation.Vertical, onDragStopped = { v -> if (drag > h * .28f || (v > 1400f && drag > 0)) close(); drag = 0f }).padding(horizontal = 20.dp)) {
            Box(Modifier.fillMaxWidth().height(28.dp), Alignment.Center) { Box(Modifier.size(44.dp, 5.dp).clip(CircleShape).background(p.ink.copy(.22f))) }
            i.title?.let { T(it, Modifier.padding(bottom = 14.dp), size = F.f500, weight = FontWeight.SemiBold, lineHeight = F.f500 * 1.3f) }
        }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).navigationBarsPadding().padding(bottom = 20.dp), content = { i.body(this) })
    }
}
