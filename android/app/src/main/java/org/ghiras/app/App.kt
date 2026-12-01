package org.ghiras.app

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import org.ghiras.app.push.Messaging

class App : Application() {
    val lock = LockPolicy()
    val pushReady get() = Config.FCM_APP_ID.isNotEmpty()
    private val prefs by lazy { getSharedPreferences("ghiras.shell", MODE_PRIVATE) }

    override fun onCreate() {
        super.onCreate()
        Messaging.channel(this)
        if (pushReady) runCatching { FirebaseApp.initializeApp(this, FirebaseOptions.Builder().setApplicationId(Config.FCM_APP_ID).setApiKey(Config.API_KEY).setProjectId(Config.PROJECT).setGcmSenderId(Config.FCM_SENDER_ID).build()) }
        lock.load(prefs.getBoolean("lock", false))
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = lock.onStart()
            override fun onStop(owner: LifecycleOwner) = lock.onStop()
        })
    }
    fun setLock(on: Boolean) { lock.setEnabled(on); prefs.edit().putBoolean("lock", on).apply() }
}
