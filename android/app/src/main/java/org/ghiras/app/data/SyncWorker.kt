package org.ghiras.app.data

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest
import org.ghiras.app.App
import org.ghiras.app.MainActivity
import org.ghiras.app.R
import org.ghiras.app.push.Messaging
import java.util.concurrent.TimeUnit

// المزامنة التلقائية: بعد كل حفظ، عند فتح التطبيق، عند عودة الإنترنت، وكل 20 ثانية والتطبيق ظاهر؛ والعامل يكمل بعد الخروج
class AutoSync(private val app: Context, private val cloud: Cloud, private val vault: Vault) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loop: Job? = null
    @Volatile private var online = true

    fun start() {
        val cm = app.getSystemService(ConnectivityManager::class.java)
        online = cm.activeNetwork != null
        runCatching { cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(n: Network) { online = true; if (loop != null) now() }
            override fun onLost(n: Network) { online = false }
        }) }
        scope.launch { cloud.dirty.collectLatest { delay(1200); if (online) cloud.sync(); if (cloud.state.value.unfinished || !online) { SyncWorker.now(app); runCatching { vault.mirror() } } else runCatching { vault.mirror() } } }
    }
    fun now() { scope.launch { cloud.sync() } }
    fun foreground(on: Boolean) {
        loop?.cancel(); loop = null
        if (!on) { if (cloud.linked && cloud.state.value.unfinished || cloud.store.pending() > 0) SyncWorker.now(app); return }
        loop = scope.launch {
            var wait = 20_000L
            while (isActive) {
                if (cloud.linked && online) { cloud.sync(); wait = if (cloud.state.value.status in setOf("error", "offline", "partial")) (wait * 2).coerceAtMost(120_000L) else 20_000L; if (!cloud.state.value.unfinished) runCatching { vault.mirror() } }
                delay(wait)
            }
        }
    }
}

class SyncWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        val a = applicationContext as App; val c = a.cloud
        if (c.linked || c.restore()) {
            c.sync(); runCatching { a.vault.mirror() }
            if (tags.contains(PERIODIC)) { runCatching { a.vault.daily() } } else if (c.state.value.unfinished && runAttemptCount < 12) return Result.retry()
        }
        if (tags.contains(PERIODIC)) runCatching { a.updater.check() }
        return Result.success()
    }
    // أندرويد 11 وأقدم يشغّل العمل المستعجل كخدمة ظاهرة بإشعار صغير
    override suspend fun getForegroundInfo(): ForegroundInfo = foreground(SYNC_NOTE, NotificationCompat.Builder(applicationContext, Messaging.QUIET).setSmallIcon(R.drawable.ic_stat)
        .setContentTitle("مزامنة غراس الخير").setContentText("رفع التعديلات إلى السحابة").setProgress(0, 0, true).setOngoing(true).setContentIntent(open(applicationContext)).build())

    companion object {
        private const val PERIODIC = "periodic"; private const val SYNC_NOTE = 41
        fun foreground(id: Int, n: Notification) = if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(id, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else ForegroundInfo(id, n)
        fun open(ctx: Context, dest: String = ""): PendingIntent = PendingIntent.getActivity(ctx, dest.hashCode(), Intent(ctx, MainActivity::class.java).putExtra("open", dest).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        private val net = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        fun schedule(ctx: Context) = WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("sync", ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).setConstraints(net).addTag(PERIODIC).build())
        // يبقى مجدولاً بعد إغلاق التطبيق وإعادة تشغيل الهاتف، ويعمل فور توفر الاتصال
        fun now(ctx: Context) = runCatching { WorkManager.getInstance(ctx).enqueueUniqueWork("sync-now", ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(net).setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS).build()) }
    }
}
