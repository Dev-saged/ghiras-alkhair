package org.ghiras.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import org.ghiras.app.Config
import org.ghiras.app.R

val Readex = FontFamily(Font(R.font.readex_regular, FontWeight.Normal), Font(R.font.readex_medium, FontWeight.Medium), Font(R.font.readex_bold, FontWeight.Bold))

class Pal(val primary: Color, val onPrimary: Color, val brand: Color, val bg: Color, val card: Color, val card2: Color, val line: Color, val ink: Color, val ink2: Color, val ink3: Color, val accent: Color, val ok: Color, val warn: Color, val danger: Color, val info: Color, val dark: Boolean)
val LocalPal = staticCompositionLocalOf { pal(false) }
private fun c(a: LongArray, i: Int) = Color(a[i])
fun pal(dark: Boolean): Pal { val i = if (dark) 1 else 0
    return Pal(c(Config.PRIMARY, i), c(Config.ON_PRIMARY, i), c(Config.BRAND, i), c(Config.BG, i), c(Config.CARD, i), c(Config.CARD2, i), c(Config.LINE, i), c(Config.INK, i), c(Config.INK2, i), c(Config.INK3, i), c(Config.ACCENT, i), c(Config.OK, i), c(Config.WARN, i), c(Config.DANGER, i), c(Config.INFO, i), dark) }

@Composable
fun GhirasTheme(content: @Composable () -> Unit) {
    val p = pal(isSystemInDarkTheme())
    val scheme = (if (p.dark) darkColorScheme() else lightColorScheme()).copy(primary = p.primary, onPrimary = p.onPrimary, secondary = p.brand, background = p.bg, surface = p.card, surfaceVariant = p.card2, onBackground = p.ink, onSurface = p.ink, onSurfaceVariant = p.ink2, outline = p.line, outlineVariant = p.line, error = p.danger, tertiary = p.accent, surfaceContainer = p.card, surfaceContainerLow = p.card, surfaceContainerHigh = p.card2)
    val t = Typography()
    fun f(s: TextStyle) = s.copy(fontFamily = Readex)
    val type = Typography(f(t.displayLarge), f(t.displayMedium), f(t.displaySmall), f(t.headlineLarge), f(t.headlineMedium), f(t.headlineSmall).copy(fontWeight = FontWeight.Bold), f(t.titleLarge).copy(fontWeight = FontWeight.Bold), f(t.titleMedium).copy(fontWeight = FontWeight.Medium), f(t.titleSmall), f(t.bodyLarge).copy(fontSize = 16.sp), f(t.bodyMedium), f(t.bodySmall), f(t.labelLarge).copy(fontWeight = FontWeight.Medium), f(t.labelMedium), f(t.labelSmall))
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl, LocalPal provides p) { MaterialTheme(colorScheme = scheme, typography = type, content = content) }
}
