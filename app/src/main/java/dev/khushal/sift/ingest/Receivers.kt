package dev.khushal.sift.ingest

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/**
 * Gets every incoming SMS, even when Sift isn't running. The default SMS app still
 * stores the message in the system provider; Sift keeps its own classified copy.
 */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        val now = System.currentTimeMillis()
        // A long SMS arrives as several parts from the same sender; join them back up.
        val raws = parts.filterNotNull().groupBy { it.displayOriginatingAddress ?: it.originatingAddress ?: "" }
            .filterKeys { it.isNotBlank() }
            .map { (address, pdus) ->
                RawMessage(
                    providerId = null, isMms = false, address = address,
                    body = pdus.joinToString("") { it.displayMessageBody ?: it.messageBody ?: "" },
                    date = now, dateSent = pdus.first().timestampMillis.takeIf { it > 0 } ?: now,
                    inbound = true, read = false,
                )
            }
        val pending = goAsync()
        receiverScope.launch {
            try {
                Pipeline.ingest(context.applicationContext, raws, live = true)
            } finally {
                pending.finish()
            }
            // Pick up the provider ids once the default app has written the message.
            Work.syncSoon(context.applicationContext, delaySeconds = 20)
        }
    }
}

/** MMS content is downloaded by the default app after this push, so sync a little later. */
class MmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.WAP_PUSH_RECEIVED_ACTION) return
        Work.syncSoon(context.applicationContext, delaySeconds = 45)
    }
}
