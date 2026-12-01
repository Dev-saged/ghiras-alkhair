package org.ghiras.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

// أيقونات خطية منقولة من رموز SVG في الويب (نفس الهوية)
object Ic {
    private fun circle(cx: Float, cy: Float, r: Float) = "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0"
    private fun rect(x: Float, y: Float, w: Float, h: Float, r: Float) = "M${x + r} ${y}h${w - 2 * r}a$r $r 0 0 1 $r ${r}v${h - 2 * r}a$r $r 0 0 1 -$r ${r}h${-(w - 2 * r)}a$r $r 0 0 1 -$r -${r}v${-(h - 2 * r)}a$r $r 0 0 1 $r -${r}z"
    private fun v(vararg d: String): ImageVector = ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f, autoMirror = false).apply {
        for (p in d) addPath(PathParser().parsePathString(p).toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    }.build()
    val home = v("M3.5 10.2 12 3.8l8.5 6.4", "M5.5 8.8V19A1.5 1.5 0 0 0 7 20.5h10a1.5 1.5 0 0 0 1.5-1.5V8.8", "M12 20.5v-4.6", "M12 15.9c0-2.1 1.4-3.5 3.5-3.5 0 2.1-1.4 3.5-3.5 3.5Z", "M12 17.4c0-1.7-1.1-2.8-2.8-2.8 0 1.7 1.1 2.8 2.8 2.8Z")
    val orphans = v(circle(9f, 7.2f, 3.2f), "M3.5 20.3v-1.2A5.6 5.6 0 0 1 9 13.5a5.5 5.5 0 0 1 3.4 1.1", "M17.2 20.6s-4.2-2.5-4.2-5.3a2.2 2.2 0 0 1 4.2-1 2.2 2.2 0 0 1 4.2 1c0 2.8-4.2 5.3-4.2 5.3Z")
    val aid = v("M4.5 9.5h15V20a1 1 0 0 1-1 1h-13a1 1 0 0 1-1-1Z", "M3.5 6.8h17v2.7h-17Z", "M12 6.8V21", "M12 6.8C10.3 3.6 7 3.7 7 5.5c0 1.3 1.6 1.3 5 1.3Zm0 0c1.7-3.2 5-3.1 5-1.3 0 1.3-1.6 1.3-5 1.3Z")
    val settings = v("M4 7h8.8M17.2 7H20M4 17h2.8M11.2 17H20M4 12h4.8M13.2 12H20", circle(15f, 7f, 2.2f), circle(9f, 17f, 2.2f), circle(11f, 12f, 2.2f))
    val search = v(circle(11f, 11f, 6.5f), "m20 20-4.2-4.2")
    val plus = v("M12 5v14M5 12h14")
    val check = v("m5 12.5 4.5 4.5L19 7.5")
    val alert = v("M10.3 4.3 2.9 17.5A2 2 0 0 0 4.6 20.5h14.8a2 2 0 0 0 1.7-3L13.7 4.3a2 2 0 0 0-3.4 0Z", "M12 9.5v4.5M12 17.2v.2")
    val chev = v("m14.5 6-6 6 6 6")
    val back = v("m9.5 6 6 6-6 6")
    val refresh = v("M20 11a8 8 0 0 0-14.3-4.9L4 8", "M4 4v4h4", "M4 13a8 8 0 0 0 14.3 4.9L20 16", "M20 20v-4h-4")
    val bell = v("M6.5 16.5V11a5.5 5.5 0 0 1 11 0v5.5l1.5 2H5l1.5-2Z", "M10 20.5a2.2 2.2 0 0 0 4 0", "M12 3v1.5")
    val logout = v("M14 4.5h4a1.5 1.5 0 0 1 1.5 1.5v12a1.5 1.5 0 0 1-1.5 1.5h-4", "M10 16.5 5.5 12 10 7.5M5.5 12H15")
    val calendar = v(rect(3.5f, 5f, 17f, 15.5f, 2.5f), "M3.5 9.5h17M8 3v4M16 3v4")
    val sponsor = v("M6 3.5h8l4 4v12.3a.7.7 0 0 1-.7.7H6.7a.7.7 0 0 1-.7-.7Z", "M14 3.5v4h4", "M9 11h6M9 14h3.5", "M12.5 19.3c0-2.5 1.6-4 4-4 0 2.5-1.6 4-4 4Z")
    val followups = v(rect(3.5f, 5f, 17f, 15.5f, 2.5f), "M3.5 9.5h17M8 3v4M16 3v4", "m9 14.8 2.1 2.1 4-4.2")
    val globe = v(circle(12f, 12f, 8.5f), "M3.5 12h17M12 3.5c2.4 2.4 3.6 5.2 3.6 8.5s-1.2 6.1-3.6 8.5c-2.4-2.4-3.6-5.2-3.6-8.5S9.6 5.9 12 3.5Z")
    val offline = v("M3 3l18 18", "M8.3 8.6A6 6 0 0 0 7 18.5h10", "M11 6.6A6 6 0 0 1 18 9.5a4 4 0 0 1 2.4 7.1")
    val close = v("M6 6l12 12M18 6 6 18")
    val lock = v(rect(5f, 10.5f, 14f, 10f, 2.5f), "M8 10.5V8a4 4 0 0 1 8 0v2.5", "M12 14.5v2")
    val leaf = v("M5 19c0-8 5-13 14-14-1 9-6 14-14 14Z", "M5 19 13 11")
}
