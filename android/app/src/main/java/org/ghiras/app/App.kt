package org.ghiras.app

import android.app.Application
import android.content.res.Configuration
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import org.ghiras.app.data.Cloud
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.ghiras.app.data.AutoSync
import org.ghiras.app.data.Folder
import org.ghiras.app.data.SyncWorker
import org.ghiras.app.data.Updater
import org.ghiras.app.data.Vault
import org.ghiras.app.push.Messaging
import org.ghiras.app.ui.AppState
import java.io.File

class App : Application() {
    val cloud by lazy { Cloud(this) }
    val vault by lazy { Vault(this, cloud) }
    val updater by lazy { Updater(this) }
    val auto by lazy { AutoSync(this, cloud, vault) }
    private val bg = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val lock = LockPolicy()
    val pushReady get() = Config.FCM_APP_ID.isNotEmpty()
    private val prefs by lazy { getSharedPreferences("ghiras.ui", MODE_PRIVATE) }
    // الوضع: اختيار المستخدم المحفوظ وإلا وضع الجهاز
    val state by lazy {
        val sys = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        AppState(cloud, if (prefs.contains("dark")) prefs.getBoolean("dark", false) else sys) { prefs.edit().putBoolean("dark", it).apply() }
    }

    override fun onCreate() {
        super.onCreate()
        Messaging.channel(this)
        if (pushReady) runCatching { FirebaseApp.initializeApp(this, FirebaseOptions.Builder().setApplicationId(Config.FCM_APP_ID).setApiKey(Config.API_KEY).setProjectId(Config.PROJECT).setGcmSenderId(Config.FCM_SENDER_ID).build()) }
        runCatching { cloud.restore() }
        runCatching { SyncWorker.schedule(this) }
        runCatching { auto.start() }
        org.ghiras.app.core.Docs.head = { runCatching { cloud.letterheads.head() }.getOrNull() }
        bg.launch {
            runCatching { Folder.prepare(this@App) }; runCatching { updater.init() }
            // نسخ مؤقتة غير مشفّرة خرجت للمشاركة أو الطباعة: لا تبقى أكثر من ساعة
            for (d in listOf("in", "out")) File(cacheDir, d).listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() > 3600_000L) it.delete() }
        }
        lock.load(prefs.getBoolean("lock", false))
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) { lock.onStart(); auto.foreground(true); bg.launch { updater.check(); runCatching { vault.daily() } } }
            override fun onStop(owner: LifecycleOwner) { lock.onStop(); auto.foreground(false) }
        })
    }
    fun setLock(on: Boolean) { lock.setEnabled(on); prefs.edit().putBoolean("lock", on).apply() }
}
