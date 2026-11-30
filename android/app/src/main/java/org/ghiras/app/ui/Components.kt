package org.ghiras.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// شكل الورقة: زاوية واحدة حادة كما في الويب
val Leaf = RoundedCornerShape(topStart = 8.dp, topEnd = 24.dp, bottomEnd = 24.dp, bottomStart = 24.dp)

@Composable
fun Card(modifier: Modifier = Modifier, pad: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPal.current
    Surface(modifier, shape = Leaf, color = p.card, border = BorderStroke(1.dp, p.line), shadowElevation = 0.dp) { Column(Modifier.padding(pad), verticalArrangement = Arrangement.spacedBy(10.dp), content = content) }
}

@Composable
fun SecTitle(icon: ImageVector, text: String, end: String = "") {
    val p = LocalPal.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, null, tint = p.brand, modifier = Modifier.size(22.dp))
        Text(text, style = MaterialTheme.typography.titleMedium, color = p.ink, modifier = Modifier.weight(1f))
        if (end.isNotEmpty()) Text(end, style = MaterialTheme.typography.labelMedium, color = p.ink3)
    }
}

@Composable
fun TypeIc(icon: ImageVector, tone: Color) =
    Box(Modifier.size(42.dp).clip(RoundedCornerShape(topStart = 4.dp, topEnd = 13.dp, bottomEnd = 13.dp, bottomStart = 13.dp)).background(tone.copy(alpha = .13f)), contentAlignment = Alignment.Center) { Icon(icon, null, tint = tone, modifier = Modifier.size(22.dp)) }

@Composable
fun Pill(text: String, tone: Color) = Box(Modifier.clip(CircleShape).background(tone.copy(alpha = .15f)).padding(horizontal = 10.dp, vertical = 4.dp)) { Text(text, color = tone, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold) }

// صف قابل للنقر بأثر ضغط فيزيائي (هدف لمس ≥ 56dp)
@Composable
fun Row56(onClick: (() -> Unit)?, content: @Composable RowScope.() -> Unit) {
    val src = remember { MutableInteractionSource() }; val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) .98f else 1f, spring(stiffness = 600f), label = "press")
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).scale(s).clip(RoundedCornerShape(16.dp)).then(if (onClick != null) Modifier.clickable(src, ripple(), role = Role.Button, onClick = onClick) else Modifier).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

@Composable
fun KV(label: String, value: String?) {
    if (value.isNullOrBlank()) return
    val p = LocalPal.current
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, color = p.ink3, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(120.dp))
        Text(value, color = p.ink, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

// رأس حيّ بخلفية الغابة: يتنفّس ببطء (يحترم تقليل الحركة عبر إعدادات النظام)
@Composable
fun Hero(title: String, sub: String, modifier: Modifier = Modifier, extra: @Composable ColumnScope.() -> Unit = {}) {
    val p = LocalPal.current
    Box(modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 10.dp, topEnd = 32.dp, bottomEnd = 32.dp, bottomStart = 32.dp))
        .background(Brush.linearGradient(listOf(Color(0xFF0E2318), Color(0xFF1F3A2C), Color(0xFF2C5236)))).padding(20.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(sub, color = Color(0xFFBFE58F), style = MaterialTheme.typography.labelLarge)
            Text(title, color = Color(0xFFF2F7E9), style = MaterialTheme.typography.headlineSmall)
            extra()
        }
        Icon(Ic.leaf, null, tint = Color(0xFFBFE58F).copy(alpha = .35f), modifier = Modifier.size(84.dp).align(Alignment.BottomEnd))
    }
}

@Composable
fun Empty(icon: ImageVector, title: String, body: String) {
    val p = LocalPal.current
    Column(Modifier.fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, null, tint = p.ok, modifier = Modifier.size(48.dp)); Text(title, style = MaterialTheme.typography.titleMedium, color = p.ink); Text(body, style = MaterialTheme.typography.bodyMedium, color = p.ink2)
    }
}

@Composable
fun Skeleton(h: Dp = 56.dp) { val p = LocalPal.current; Box(Modifier.fillMaxWidth().height(h).clip(RoundedCornerShape(14.dp)).background(p.card2)) }
