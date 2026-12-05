package dev.khushal.sift.ingest

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import androidx.work.ForegroundInfo
import kotlinx.coroutines.launch
import dev.khushal.sift.ai.AiWorker
import dev.khushal.sift.notify.Notifier
import java.util.concurrent.TimeUnit

object Work {
    fun syncSoon(context: Context, delaySeconds: Long = 2) {
        val req = OneTimeWorkRequestBuilder<SyncWorker>().setInitialDelay(delaySeconds, TimeUnit.SECONDS).build()
        WorkManager.getInstance(context).enqueueUniqueWork("sync", ExistingWorkPolicy.REPLACE, req)
    }

    /** Safety net in case a broadcast was missed while the phone was busy. */
    fun schedulePeriodicSync(context: Context) {
        val req = PeriodicWorkRequestBuilder<SyncWorker>(6, TimeUnit.HOURS).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork("sync-periodic", ExistingPeriodicWorkPolicy.KEEP, req)
    }

    fun runAi(context: Context, expedited: Boolean, limit: Int = 40) {
        val builder = OneTimeWorkRequestBuilder<AiWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .setInputData(workDataOf(AiWorker.KEY_LIMIT to limit))
        if (expedited) builder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        WorkManager.getInstance(context).enqueueUniqueWork("ai", ExistingWorkPolicy.APPEND_OR_REPLACE, builder.build())
    }

    /** Big imports go through [ImportWorker] so they survive app switches and process death. */
    fun importNow(context: Context, full: Boolean) {
        val req = OneTimeWorkRequestBuilder<ImportWorker>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setInputData(workDataOf("full" to full))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("import", if (full) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP, req)
    }

    /** Notifies messages still waiting on the AI step if it couldn't run (offline, rate-limited). */
    fun notifyLater(context: Context) {
        val req = OneTimeWorkRequestBuilder<NotifyWorker>().setInitialDelay(Notifier.AI_GRACE_MS + 5_000, TimeUnit.MILLISECONDS).build()
        WorkManager.getInstance(context).enqueueUniqueWork("notify", ExistingWorkPolicy.REPLACE, req)
    }
}

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        Sync.run(applicationContext)
        return Result.success()
    }
}

class NotifyWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        Notifier.notifyPending(applicationContext)
        return Result.success()
    }
}

/**
 * First-time and full imports. Runs as foreground work (progress notification) so it keeps
 * going if you switch apps; WorkManager resumes it if the process dies, and the import is
 * deduped, so a resume only redoes the unfinished part.
 */
class ImportWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        runCatching { setForeground(info(0, 0)) }
        kotlinx.coroutines.coroutineScope {
            val watcher = launch {
                var last = 0L
                Sync.state.collect { s ->
                    val now = System.currentTimeMillis()
                    if (s is ImportState.Background && now - last > 2_000) {
                        last = now
                        runCatching { setForeground(info(s.done, s.total)) }
                    }
                }
            }
            Sync.runNow(applicationContext, full = inputData.getBoolean("full", false))
            watcher.cancel()
        }
        return Result.success()
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = info(0, 0)

    private fun info(done: Int, total: Int): ForegroundInfo {
        Notifier.ensureChannels(applicationContext)
        val n = androidx.core.app.NotificationCompat.Builder(applicationContext, Notifier.CHANNEL_WORK)
            .setSmallIcon(dev.khushal.sift.R.drawable.ic_notification)
            .setContentTitle("Sorting your messages")
            .setContentText(if (total > 0) "%,d of %,d".format(done, total) else "Starting…")
            .setProgress(maxOf(total, 1), done, total == 0)
            .setOngoing(true)
            .setSilent(true)
            .build()
        return if (android.os.Build.VERSION.SDK_INT >= 29) ForegroundInfo(7002, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(7002, n)
    }
}
