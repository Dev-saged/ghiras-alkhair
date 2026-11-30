package org.ghiras.app

import android.app.Application
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import org.ghiras.app.data.Cloud
import org.ghiras.app.data.SyncWorker
import org.ghiras.app.push.Messaging

class App : Application() {
    val cloud by lazy { Cloud(this) }
    val pushReady get() = Config.FCM_APP_ID.isNotEmpty()
    override fun onCreate() {
        super.onCreate()
        Messaging.channel(this)
        if (pushReady) runCatching { FirebaseApp.initializeApp(this, FirebaseOptions.Builder().setApplicationId(Config.FCM_APP_ID).setApiKey(Config.API_KEY).setProjectId(Config.PROJECT).setGcmSenderId(Config.FCM_SENDER_ID).build()) }
        SyncWorker.schedule(this)
    }
}
