package org.ghiras.app.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.ghiras.app.R

// رموز الموقع (:root في index.html) محوّلة من OKLCH إلى sRGB بالمتصفح نفسه؛ لا لون خارج هذا الملف
@Immutable
data class Palette(
    val dark: Boolean,
    val bg: Color, val bg2: Color, val card: Color, val card2: Color, val line: Color, val lineHi: Color,
    val ink: Color, val ink2: Color, val ink3: Color, val primary: Color, val onPrimary: Color,
    val brand: Color, val brandInk: Color, val accent: Color, val ok: Color, val warn: Color, val danger: Color, val info: Color,
    val glass: Color, val glassStrong: Color, val ring: Color, val amb1: Color, val amb2: Color, val amb3: Color, val shade: Color,
)

val LightPalette = Palette(false, bg = Color(0xFFF4F9EE), bg2 = Color(0xFFEBF4E0), card = Color(0xFFFCFEFA), card2 = Color(0xFFEBF4E0), line = Color(0xFFD3DFCB), lineHi = Color(0xFFA6CC88), ink = Color(0xFF142017), ink2 = Color(0xFF3D4A3F), ink3 = Color(0xFF7E8A7F), primary = Color(0xFF10291B), onPrimary = Color(0xFFF1F8EA), brand = Color(0xFF499537), brandInk = Color(0xFF206C24), accent = Color(0xFFA25F12), ok = Color(0xFF026430), warn = Color(0xFF8C4F00), danger = Color(0xFFC22826), info = Color(0xFF076C92), glass = Color(0xF7F8FCF3), glassStrong = Color(0xFAFAFDF6), ring = Color(0xFF499537), amb1 = Color(0x8CCAEBA2), amb2 = Color(0x80FDE5B3), amb3 = Color(0x66B6EBD7), shade = Color(0x141A3326))
val DarkPalette = Palette(true, bg = Color(0xFF06170E), bg2 = Color(0xFF091E14), card = Color(0xFF091E14), card2 = Color(0xFF10291B), line = Color(0xFF243C2D), lineHi = Color(0xFF508046), ink = Color(0xFFEFF4EA), ink2 = Color(0xFFC5CEC0), ink3 = Color(0xFF717E71), primary = Color(0xFF98D263), onPrimary = Color(0xFF031009), brand = Color(0xFF98D263), brandInk = Color(0xFF98D263), accent = Color(0xFFF4BD62), ok = Color(0xFF77DE96), warn = Color(0xFFF8C970), danger = Color(0xFFFF8785), info = Color(0xFF6ECCEC), glass = Color(0xF7091A11), glassStrong = Color(0xFA091E14), ring = Color(0xFFBAE48F), amb1 = Color(0x73235B28), amb2 = Color(0x66024837), amb3 = Color(0x523E4810), shade = Color(0x80000000))

// درجات ثابتة لا تتبع الوضع (leaf/pine/honey في الموقع)
object Raw {
    val leaf200 = Color(0xFFD5EFB6); val leaf300 = Color(0xFFBAE48F); val leaf400 = Color(0xFF98D263); val leaf500 = Color(0xFF6BB144); val leaf600 = Color(0xFF499537)
    val pine950 = Color(0xFF031009); val pine900 = Color(0xFF06170E); val pine850 = Color(0xFF091E14); val pine800 = Color(0xFF10291B); val pine700 = Color(0xFF1E3A29)
    val honey300 = Color(0xFFF8D78C); val honey400 = Color(0xFFF4BD62); val rose400 = Color(0xFFFF8785); val sky400 = Color(0xFF6ECCEC)
    val boardA = Color(0xF2215B29); val boardB = Color(0xE6284700); val gateA = Color(0xE6235B28); val gateB = Color(0xD9244104); val heroA = Color(0xE627682F); val heroB = Color(0x665F4B00)
    val onDark = Color(0xFFF1F8EA); val onDark2 = Color(0xFFD1DCC7); val onDark3 = Color(0xFFE0E7DA); val toastInk = Color(0xFFEEF5E7); val markGlow = Color(0x7383C352)
    val scrim = Color(0x80000804); val gateShadow = Color(0xBF000100); val muted82 = Color(0xFFBEC8B4)
    val avatarAccA = Color(0xFFCFE4F2); val avatarViewA = Color(0xFFDFE6DC); val avatarViewB = Color(0xFFB3BEB0); val avatarOrphA = Color(0xFFF8CFC9)
}

val Readex = FontFamily(
    Font(R.font.readex_regular, FontWeight.Normal), Font(R.font.readex_medium, FontWeight.Medium),
    Font(R.font.readex_semibold, FontWeight.SemiBold), Font(R.font.readex_bold, FontWeight.Bold),
)

// سلّم الأحجام المرن نفسه (clamp(min, rem + vw, max)) محسوباً على عرض الشاشة
@Immutable
class Fs(private val w: Float) {
    private fun c(min: Float, rem: Float, vw: Float, max: Float) = (rem * 16 + vw * w / 100).coerceIn(min * 16, max * 16).sp
    val f100 = c(.75f, .73f, .12f, .8125f); val f200 = c(.8125f, .79f, .18f, .875f); val f300 = c(.9375f, .91f, .18f, 1f)
    val f400 = c(1.0625f, 1f, .32f, 1.1875f); val f500 = c(1.25f, 1.12f, .6f, 1.5f); val f600 = c(1.5f, 1.26f, 1.15f, 2f)
    val f700 = c(1.95f, 1.5f, 2.4f, 3f); val f800 = c(2.35f, 1.6f, 4.2f, 4.1f)
}

// زوايا الموقع: كل الزوايا r عدا زاوية البداية-النهاية (أعلى اليسار في RTL) أصغر
fun webShape(r: Dp, small: Dp = r) = RoundedCornerShape(topStart = r, topEnd = small, bottomEnd = r, bottomStart = r)
object S { val s1 = 4.dp; val s2 = 8.dp; val s3 = 12.dp; val s4 = 16.dp; val s5 = 24.dp; val s6 = 32.dp; val s7 = 48.dp }

val LocalP = staticCompositionLocalOf { LightPalette }
val LocalFs = staticCompositionLocalOf { Fs(412f) }
val P: Palette @Composable get() = LocalP.current
val F: Fs @Composable get() = LocalFs.current
val TextUnit.lh get() = this * 1.65f

@Composable
fun GhirasTheme(dark: Boolean, content: @Composable () -> Unit) {
    val w = LocalConfiguration.current.screenWidthDp.toFloat()
    CompositionLocalProvider(LocalP provides if (dark) DarkPalette else LightPalette, LocalFs provides Fs(w), LocalLayoutDirection provides LayoutDirection.Rtl, content = content)
}
