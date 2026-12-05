package dev.khushal.sift.ingest

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SmsManager
import dev.khushal.sift.classify.Senders
import dev.khushal.sift.data.MessageEntity
import dev.khushal.sift.data.SenderEntity
import dev.khushal.sift.data.SendStatus
import dev.khushal.sift.data.SiftDb
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Sends SMS without being the default messaging app. Android files messages sent this way
 * in the shared SMS store itself; the next sync links that copy to the one stored here.
 */
object Outbox {
    private const val ACTION_SENT = "dev.khushal.sift.SMS_SENT"
    private const val EXTRA_ID = "id"

    fun canSend(context: Context) =
        context.checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED

    /** Stores the message as "sending", hands it to the radio and returns its id. */
    suspend fun send(context: Context, address: String, text: String): Long {
        val dao = SiftDb.get(context).dao()
        val threadKey = Senders.threadKey(address)
        if (dao.sender(threadKey) == null) {
            val name = Contacts.load(context)[Senders.phoneKey(address) ?: ""]
            dao.upsertSender(SenderEntity(threadKey, name ?: Senders.displayName(address), name != null))
        }
        val now = System.currentTimeMillis()
        val id = dao.insertMessage(
            MessageEntity(
                providerId = null, isMms = false, address = address, threadKey = threadKey, body = text,
                date = now, dateSent = now, inbound = false, read = true, tagId = null, confidence = 0f,
                source = 0, needsAi = false, notified = true, otp = null,
                dedupeKey = "out:" + UUID.randomUUID(), status = SendStatus.SENDING,
            ),
        )
        transmit(context, id, address, text)
        return id
    }

    /** Tries a failed message again. */
    suspend fun retry(context: Context, m: MessageEntity) {
        SiftDb.get(context).dao().setStatus(m.id, SendStatus.SENDING)
        transmit(context, m.id, m.address, m.body)
    }

    private suspend fun transmit(context: Context, id: Long, address: String, text: String) {
        val dao = SiftDb.get(context).dao()
        try {
            val sms = if (Build.VERSION.SDK_INT >= 31) context.getSystemService(SmsManager::class.java) else @Suppress("DEPRECATION") SmsManager.getDefault()
            val parts = sms.divideMessage(text)
            // One "sent" callback per part; the last one decides the status.
            val intents = ArrayList<PendingIntent>(parts.size)
            parts.indices.forEach { i ->
                intents += PendingIntent.getBroadcast(
                    context, (id * 31 + i).toInt(),
                    Intent(context, SentReceiver::class.java).setAction(ACTION_SENT).putExtra(EXTRA_ID, id).putExtra("last", i == parts.size - 1),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            }
            sms.sendMultipartTextMessage(address, null, parts, intents, null)
        } catch (e: Exception) {
            dao.setStatus(id, SendStatus.FAILED)
        }
    }

    class SentReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != ACTION_SENT) return
            val id = intent.getLongExtra(EXTRA_ID, -1)
            val ok = resultCode == Activity.RESULT_OK
            if (id < 0 || (ok && !intent.getBooleanExtra("last", true))) return
            val pending = goAsync()
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                try {
                    SiftDb.get(context).dao().setStatus(id, if (ok) SendStatus.DONE else SendStatus.FAILED)
                    if (ok) Work.syncSoon(context.applicationContext, delaySeconds = 5)
                } finally {
                    pending.finish()
                }
            }
        }
    }
}
