package org.ghiras.app.push

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import org.ghiras.app.MainActivity
import org.ghiras.app.R

// الرمز الجديد يلتقطه الموقع عند فتحه التالي (hello → push) فيُسجَّل من جلسة المستخدم نفسها
class Messaging : FirebaseMessagingService() {
    override fun onNewToken(token: String) { getSharedPreferences("ghiras.shell", MODE_PRIVATE).edit().putString("fcm", token).apply() }
    override fun onMessageReceived(m: RemoteMessage) {
        val title = m.notification?.title ?: m.data["title"] ?: return
        show(this, title, m.notification?.body ?: m.data["body"] ?: "", m.data["tag"], m.data["url"])
    }
    companion object {
        const val CHANNEL = "ghiras_main"
        fun channel(ctx: Context) = ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, "إشعارات الجمعية", NotificationManager.IMPORTANCE_DEFAULT))
        fun show(ctx: Context, title: String, body: String, tag: String?, url: String?) {
            val pi = PendingIntent.getActivity(ctx, (tag ?: title).hashCode(), Intent(ctx, MainActivity::class.java).putExtra("url", url).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val nb = NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_stat).setContentTitle(title).setContentText(body).setStyle(NotificationCompat.BigTextStyle().bigText(body)).setAutoCancel(true).setContentIntent(pi).build()
            runCatching { ctx.getSystemService(NotificationManager::class.java).notify(tag ?: title, 1, nb) }
        }
    }
}
