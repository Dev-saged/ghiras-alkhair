package org.ghiras.app.push

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.ghiras.app.App
import org.ghiras.app.MainActivity
import org.ghiras.app.R

class Messaging : FirebaseMessagingService() {
    override fun onNewToken(token: String) { CoroutineScope(Dispatchers.IO).launch { (application as App).cloud.registerPush(token) } }
    override fun onMessageReceived(m: RemoteMessage) {
        val n = m.notification ?: run { CoroutineScope(Dispatchers.IO).launch { (application as App).cloud.sync() }; return }
        show(this, n.title ?: getString(R.string.app_name), n.body ?: "", m.data["tag"], m.data["url"])
        CoroutineScope(Dispatchers.IO).launch { (application as App).cloud.sync() }
    }
    companion object {
        const val CHANNEL = "ghiras_main"
        const val UPDATES = "ghiras_updates"; const val QUIET = "ghiras_quiet"
        fun channel(ctx: Context) = ctx.getSystemService(NotificationManager::class.java).createNotificationChannels(listOf(NotificationChannel(CHANNEL, "إشعارات الجمعية", NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(UPDATES, "تحديثات التطبيق", NotificationManager.IMPORTANCE_HIGH), NotificationChannel(QUIET, "المزامنة والتنزيل", NotificationManager.IMPORTANCE_LOW)))
        fun show(ctx: Context, title: String, body: String, tag: String?, url: String?) {
            val pi = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java).putExtra("url", url).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val nb = NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_stat).setContentTitle(title).setContentText(body).setAutoCancel(true).setContentIntent(pi).build()
            runCatching { ctx.getSystemService(NotificationManager::class.java).notify(tag ?: title, 1, nb) }
        }
    }
}
