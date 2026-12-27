package org.ghiras.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsEndWidth
import androidx.compose.foundation.layout.windowInsetsStartWidth
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color

// حزام شريط الحالة أغمق من رأس التطبيق في الوضعين، فأيقونات النظام فوقه فاتحة دائماً
fun statusBand(dark: Boolean): Color = if (dark) Raw.pine950 else Raw.pine800
// حزام التنقل بلون سطح التطبيق
fun navBand(dark: Boolean): Color = (if (dark) DarkPalette else LightPalette).bg

// غلاف واحد حول التطبيق كله: لا شيء يُرسم تحت أشرطة النظام، والأوراق والحوارات داخله
@Composable
fun SystemBarsFrame(dark: Boolean, content: @Composable () -> Unit) {
    val nav = navBand(dark); val side = WindowInsets.navigationBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal)
    Column(Modifier.fillMaxSize().background(nav)) {
        Spacer(Modifier.fillMaxWidth().background(statusBand(dark)).windowInsetsTopHeight(WindowInsets.statusBars))
        Row(Modifier.weight(1f).fillMaxWidth()) {
            Spacer(Modifier.fillMaxHeight().windowInsetsStartWidth(side))
            Box(Modifier.weight(1f).fillMaxHeight().clipToBounds().consumeWindowInsets(WindowInsets.systemBars.union(WindowInsets.displayCutout))) { content() }
            Spacer(Modifier.fillMaxHeight().windowInsetsEndWidth(side))
        }
        Spacer(Modifier.fillMaxWidth().windowInsetsBottomHeight(WindowInsets.navigationBars))
    }
}
