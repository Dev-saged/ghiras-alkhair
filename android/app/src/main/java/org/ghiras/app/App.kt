package org.ghiras.app

import android.app.Application
import android.content.res.Configuration
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import org.ghiras.app.data.Cloud
import org.ghiras.app.data.SyncWorker
import org.ghiras.app.push.Messaging
import org.ghiras.app.ui.AppState

class App : Application() {
    val cloud by lazy { Cloud(this) }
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
        lock.load(prefs.getBoolean("lock", false))
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = lock.onStart()
            override fun onStop(owner: LifecycleOwner) = lock.onStop()
        })
    }
    fun setLock(on: Boolean) { lock.setEnabled(on); prefs.edit().putBoolean("lock", on).apply() }
}
