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
import androidx.core.app.Person
import androidx.core.graphics.drawable.IconCompat
import dev.khushal.sift.MainActivity
import dev.khushal.sift.R
import dev.khushal.sift.data.Notify
import dev.khushal.sift.data.Prefs
import dev.khushal.sift.data.SiftDb
import dev.khushal.sift.data.MessageEntity
import dev.khushal.sift.classify.OtpExpiry

object Notifier {
    const val CHANNEL_LOUD = "messages_loud"
    const val CHANNEL_SILENT = "messages_silent"
    const val CHANNEL_WORK = "work_progress"
    const val EXTRA_THREAD = "thread"

    /** How long a new message may wait for its AI tag before it's notified with the best guess. */
    const val AI_GRACE_MS = 45_000L

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_LOUD, "Important messages", NotificationManager.IMPORTANCE_HIGH)
                    .apply { description = "Tags set to Loud: personal, OTPs, transactions" },
                NotificationChannel(CHANNEL_SILENT, "Quiet messages", NotificationManager.IMPORTANCE_LOW)
                    .apply { description = "Tags set to Silent" },
                NotificationChannel(CHANNEL_WORK, "Background sorting", NotificationManager.IMPORTANCE_LOW)
                    .apply { description = "Progress while Sift imports or sorts messages"; setShowBadge(false) },
            ),
        )
    }

    /** Posts notifications for new messages whose tag is final (or that waited long enough). */
    suspend fun notifyPending(context: Context) {
        val dao = SiftDb.get(context).dao()
        val now = System.currentTimeMillis()
        val aiReady = Prefs(context).aiReady
        val ready = dao.unnotified(now - 6 * 3_600_000).filter {
            !it.needsAi || !aiReady || it.aiAttempts > 0 || now - it.date > AI_GRACE_MS
        }
        if (ready.isEmpty()) return

        val tags = dao.tags().associateBy { it.id }
        val senders = dao.senders().associateBy { it.threadKey }
        val canPost = Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        ensureChannels(context)
        val nm = NotificationManagerCompat.from(context)

        val accent = NotificationArt.accent(context)
        val otpMode = tags.values.firstOrNull { it.builtin == "otp" }?.notify ?: Notify.LOUD
        for (m in ready.filter { it.otp != null }) {
            if (canPost && otpMode != Notify.OFF) postOtp(context, nm, m, senders[m.threadKey]?.displayName ?: m.address, senders[m.threadKey]?.domain, accent, otpMode)
        }
        for ((threadKey, msgs) in ready.filter { it.otp == null }.groupBy { it.threadKey }) {
            val latest = msgs.last()
            val tag = latest.tagId?.let(tags::get)
            val mode = tag?.notify ?: Notify.LOUD
            if (mode == Notify.OFF || !canPost) continue

            val name = senders[threadKey]?.displayName ?: latest.address
            // Same picture the app shows: logo, contact photo, or initials in the tag's color.
            val picture = NotificationArt.avatar(context, name, latest.address, senders[threadKey]?.domain, (tag?.color ?: 0xFF9C9C96).toInt())
            val person = Person.Builder().setName(name).setKey(threadKey).setIcon(IconCompat.createWithBitmap(picture)).build()
            val style = NotificationCompat.MessagingStyle(Person.Builder().setName("You").build())
            msgs.takeLast(5).forEach { style.addMessage(it.body, it.date, person) }

            val id = threadKey.hashCode()
            val open = PendingIntent.getActivity(
                context, id,
                Intent(context, MainActivity::class.java).putExtra(EXTRA_THREAD, threadKey)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val builder = NotificationCompat.Builder(context, if (mode == Notify.LOUD) CHANNEL_LOUD else CHANNEL_SILENT)
                .setSmallIcon(R.drawable.ic_notification)
                .setStyle(style)
                .setSubText(tag?.name)
                .setLargeIcon(picture)
                .setColor(accent)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setContentIntent(open)
                .setAutoCancel(true)
                .setOnlyAlertOnce(false)
                .setSilent(mode == Notify.SILENT)
                .addAction(0, "Mark read", ActionReceiver.markRead(context, threadKey, id))
            latest.otp?.let { builder.addAction(0, "Copy $it", ActionReceiver.copyOtp(context, it, id)) }
            try {
                nm.notify(id, builder.build())
            } catch (_: SecurityException) {
            }
        }
        dao.markNotified(ready.map { it.id })
    }

    /**
     * A one-time code as its own notification: the code as the title, a live countdown,
     * Copy, and it removes itself when the code expires. Swiping it away removes it in the app too.
     */
    private suspend fun postOtp(
        context: Context, nm: NotificationManagerCompat, m: MessageEntity, sender: String, domain: String?, accent: Int, mode: Int,
    ) {
        val code = m.otp ?: return
        val expires = OtpExpiry.expiresAt(m.body, m.date)
        val left = expires - System.currentTimeMillis()
        if (left <= 0) return
        val id = otpNotificationId(m.id)
        val picture = NotificationArt.avatar(context, sender, m.address, domain, accent)
        val open = PendingIntent.getActivity(
            context, id,
            Intent(context, MainActivity::class.java).putExtra(EXTRA_THREAD, m.threadKey)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(context, if (mode == Notify.LOUD) CHANNEL_LOUD else CHANNEL_SILENT)
            .setSmallIcon(R.drawable.ic_notification)
            .setLargeIcon(picture)
            .setColor(accent)
            .setContentTitle(dev.khushal.sift.classify.Signals.groupCode(code))
            .setContentText("$sender · code")
            .setSubText("One-time code")
            .setStyle(NotificationCompat.BigTextStyle().bigText(m.body))
            .setWhen(expires)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setTimeoutAfter(left)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setContentIntent(open)
            .setDeleteIntent(ActionReceiver.dismissOtp(context, m.id, id))
            .setSilent(mode == Notify.SILENT)
            .setOnlyAlertOnce(true)
            .addAction(0, "Copy code", ActionReceiver.copyOtp(context, code, id))
            .build()
        try { nm.notify(id, n) } catch (_: SecurityException) {}
    }

    fun otpNotificationId(messageId: Long) = 200_000 + (messageId % 100_000).toInt()

    fun cancelOtp(context: Context, messageId: Long) = NotificationManagerCompat.from(context).cancel(otpNotificationId(messageId))
}
