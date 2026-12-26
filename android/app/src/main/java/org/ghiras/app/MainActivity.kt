package org.ghiras.app

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import org.ghiras.app.ui.AppState
import org.ghiras.app.ui.DarkPalette
import org.ghiras.app.ui.GhirasRoot
import org.ghiras.app.ui.LightPalette
import androidx.compose.ui.graphics.toArgb

class MainActivity : FragmentActivity() {
    private val app get() = application as App
    lateinit var state: AppState; private set

    override fun onCreate(s: Bundle?) {
        installSplashScreen()
        super.onCreate(s)
        state = app.state
        bars(state.dark)
        setContent { GhirasRoot(state.also { bars(it.dark); if (it.secure) window.addFlags(FLAG_SECURE) else window.clearFlags(FLAG_SECURE) }) }
        // لا تظهر بيانات الأيتام في قائمة التطبيقات الأخيرة
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)
        if (s == null) route(intent)
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED && state.cloud.store.kv("askNote") == null && state.cloud.user.value != null) {
            state.cloud.store.kv("askNote", "1"); requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1) }
    }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); route(i) }
    private fun route(i: Intent?) { if (i?.getStringExtra("open") == "update") state.update = true }
    // قفل اختياري بعد مدة خروج يحددها المستخدم (معطّل افتراضياً كما في الموقع)
    private var stoppedAt = 0L
    override fun onStop() { super.onStop(); stoppedAt = System.currentTimeMillis() }
    override fun onStart() { super.onStart(); val m = state.cloud.store.kv("lockMin")?.toIntOrNull() ?: 0
        if (m > 0 && stoppedAt > 0 && state.cloud.user.value != null && System.currentTimeMillis() - stoppedAt >= (if (m == 1) 30_000L else m * 60_000L)) state.locked = true }
    private fun bars(dark: Boolean) {
        val c = (if (dark) DarkPalette else LightPalette).bg.toArgb()
        enableEdgeToEdge(if (dark) SystemBarStyle.dark(0) else SystemBarStyle.light(0, c), if (dark) SystemBarStyle.dark(c) else SystemBarStyle.light(c, c))
    }
}
