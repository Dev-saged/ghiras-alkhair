package org.ghiras.app.data

import android.content.Context
import androidx.work.*
import org.ghiras.app.App
import java.util.concurrent.TimeUnit

// مزامنة دورية في الخلفية (أقل فاصل يسمح به النظام: 15 دقيقة)
class SyncWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result { val c = (applicationContext as App).cloud; if (!c.linked && !c.restore()) return Result.success(); c.sync(); return Result.success() }
    companion object {
        fun schedule(ctx: Context) = WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("sync", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build())
    }
}
