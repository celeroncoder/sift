package dev.khushal.sift.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.khushal.sift.MainActivity
import dev.khushal.sift.R
import dev.khushal.sift.classify.BillKind
import dev.khushal.sift.data.SiftDb
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/** Reminds you about bills: once two days before the due date, and again on the day. */
object BillReminders {
    const val CHANNEL = "bills"
    const val EXTRA_OPEN_BILLS = "open_bills"

    fun schedule(context: Context) {
        val req = PeriodicWorkRequestBuilder<Worker>(12, TimeUnit.HOURS).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork("bill-reminders", ExistingPeriodicWorkPolicy.KEEP, req)
    }

    suspend fun check(context: Context) {
        val dao = SiftDb.get(context).dao()
        val today = LocalDate.now().toEpochDay()
        val canPost = Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!canPost) return
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Bill reminders", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Credit card, phone and other bills that are due soon"
            },
        )
        val accent = NotificationArt.accent(context)
        val domains = dao.senders().associate { it.threadKey to it.domain }
        for (a in dao.openAlertsAll()) {
            val days = a.dueDay - today
            val stage = when {
                days < 0 -> continue
                days == 0L -> 2
                days <= 2 -> 1
                else -> continue
            }
            if (a.reminded >= stage) continue
            val what = BillKind.label(a.kind).lowercase()
            val amount = a.amount?.let { " · " + rupees(it) } ?: ""
            val title = when {
                stage == 2 -> "${a.biller} $what due today"
                days == 1L -> "${a.biller} $what due tomorrow"
                else -> "${a.biller} $what due in $days days"
            }
            val open = PendingIntent.getActivity(
                context, a.id.toInt(),
                Intent(context, MainActivity::class.java).putExtra(EXTRA_OPEN_BILLS, true)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val picture = NotificationArt.avatar(context, a.biller, a.threadKey.substringAfter(':'), domains[a.threadKey], accent)
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setLargeIcon(picture)
                .setColor(accent)
                .setContentTitle(title)
                .setContentText(BillKind.label(a.kind) + amount)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            try {
                NotificationManagerCompat.from(context).notify(100_000 + a.id.toInt(), n)
            } catch (_: SecurityException) {
            }
            dao.updateAlert(a.copy(reminded = stage))
        }
    }

    fun rupees(v: Double): String = "₹" + java.text.NumberFormat.getIntegerInstance(java.util.Locale("en", "IN")).format(Math.round(v))

    class Worker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            check(applicationContext)
            return Result.success()
        }
    }
}
