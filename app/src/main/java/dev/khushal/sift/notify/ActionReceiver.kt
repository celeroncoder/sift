package dev.khushal.sift.notify

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle
import android.widget.Toast
import androidx.core.app.NotificationManagerCompat
import dev.khushal.sift.data.SiftDb
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Handles the "Copy OTP" and "Mark read" notification buttons. */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val notificationId = intent.getIntExtra(EXTRA_ID, 0)
        when (intent.action) {
            ACTION_COPY -> {
                val code = intent.getStringExtra(EXTRA_VALUE) ?: return
                val clip = ClipData.newPlainText("OTP", code)
                if (Build.VERSION.SDK_INT >= 33) {
                    clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
                }
                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
                if (Build.VERSION.SDK_INT < 33) Toast.makeText(context, "Copied $code", Toast.LENGTH_SHORT).show()
                NotificationManagerCompat.from(context).cancel(notificationId)
            }
            ACTION_DISMISS_OTP -> {
                val id = intent.getStringExtra(EXTRA_VALUE)?.toLongOrNull() ?: return
                val prefs = dev.khushal.sift.data.Prefs(context)
                prefs.dismissedOtps = prefs.dismissedOtps + id
                OtpEvents.changed()
            }
            ACTION_READ -> {
                val thread = intent.getStringExtra(EXTRA_VALUE) ?: return
                val pending = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        SiftDb.get(context).dao().markThreadRead(thread)
                    } finally {
                        pending.finish()
                    }
                }
                NotificationManagerCompat.from(context).cancel(notificationId)
            }
        }
    }

    companion object {
        private const val ACTION_COPY = "dev.khushal.sift.COPY_OTP"
        private const val ACTION_READ = "dev.khushal.sift.MARK_READ"
        private const val ACTION_DISMISS_OTP = "dev.khushal.sift.DISMISS_OTP"
        private const val EXTRA_VALUE = "value"
        private const val EXTRA_ID = "id"

        private fun pending(context: Context, action: String, value: String, id: Int, request: Int) =
            PendingIntent.getBroadcast(
                context, request,
                Intent(context, ActionReceiver::class.java).setAction(action).putExtra(EXTRA_VALUE, value).putExtra(EXTRA_ID, id),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

        fun copyOtp(context: Context, code: String, id: Int) = pending(context, ACTION_COPY, code, id, id * 31 + 1)
        fun markRead(context: Context, thread: String, id: Int) = pending(context, ACTION_READ, thread, id, id * 31 + 2)
        fun dismissOtp(context: Context, messageId: Long, id: Int) = pending(context, ACTION_DISMISS_OTP, messageId.toString(), id, id * 31 + 3)
    }
}

/** Tells the app UI that the set of removed codes changed (from a notification swipe). */
object OtpEvents {
    val version = kotlinx.coroutines.flow.MutableStateFlow(0)
    fun changed() { version.value++ }
}

