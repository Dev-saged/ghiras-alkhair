package org.ghiras.app

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.ghiras.app.ui.AppRoot
import org.ghiras.app.ui.GhirasTheme
import org.ghiras.app.ui.Ic
import org.ghiras.app.ui.LocalPal

class MainActivity : FragmentActivity() {
    private val app get() = application as App
    private var locked by mutableStateOf(false)
    private val notifPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) fcmToken() }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s); enableEdgeToEdge()
        val restored = app.cloud.linked || app.cloud.restore()
        locked = restored && canLock()
        setContent { GhirasTheme {
            if (locked) LockScreen { unlock() } else AppRoot(app.cloud) { enablePush() }
        } }
        if (locked) unlock()
        // مزامنة تكيّفية أثناء فتح التطبيق: سريعة بعد أي تغيير ثم تتباطأ حتى 15 ثانية
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val steps = longArrayOf(2000, 3000, 5000, 8000, 10000, 15000); var idle = 0
            while (true) { val n = if (!locked) withContext(Dispatchers.IO) { app.cloud.sync() } else 0; idle = if (n > 0) 0 else minOf(idle + 1, steps.size - 1); delay(steps[idle]) }
        } }
    }
    private fun canLock() = BiometricManager.from(this).canAuthenticate(BIOMETRIC_WEAK or DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS
    private fun unlock() {
        BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult) { locked = false }
        }).authenticate(BiometricPrompt.PromptInfo.Builder().setTitle(Config.NAME).setSubtitle("افتح بالبصمة أو قفل الجهاز").setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL).build())
    }
    private fun enablePush() {
        if (!app.pushReady) return
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS) else fcmToken()
    }
    private fun fcmToken() = runCatching { FirebaseMessaging.getInstance().token.addOnSuccessListener { t -> lifecycleScope.launch(Dispatchers.IO) { app.cloud.registerPush(t) } } }
}

@Composable
private fun LockScreen(onUnlock: () -> Unit) {
    val p = LocalPal.current
    Column(Modifier.fillMaxSize().background(p.bg).padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Ic.lock, null, tint = p.brand, modifier = Modifier.size(56.dp)); Spacer(Modifier.height(16.dp))
        Text(Config.NAME, style = MaterialTheme.typography.headlineSmall); Text("البيانات محمية على هذا الجهاز", color = p.ink2); Spacer(Modifier.height(24.dp))
        Button(onUnlock, Modifier.fillMaxWidth().height(52.dp)) { Text("فتح") }
    }
}
