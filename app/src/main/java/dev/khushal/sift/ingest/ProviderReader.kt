package dev.khushal.sift.ingest

import android.content.Context
import android.net.Uri
import android.provider.Telephony
import dev.khushal.sift.classify.RichCard

/** Reads SMS and MMS from the system provider (needs READ_SMS). */
object ProviderReader {
    private const val SMS_SELECTION = "${Telephony.Sms._ID} > ? AND ${Telephony.Sms.TYPE} IN (1, 2)"

    fun smsCount(context: Context): Int = context.contentResolver.query(
        Telephony.Sms.CONTENT_URI, arrayOf(Telephony.Sms._ID), SMS_SELECTION, arrayOf("0"), null,
    )?.use { it.count } ?: 0

    fun mmsCount(context: Context): Int = context.contentResolver.query(
        Telephony.Mms.CONTENT_URI, arrayOf(Telephony.Mms._ID), "${Telephony.Mms.MESSAGE_BOX} IN (1, 2)", null, null,
    )?.use { it.count } ?: 0

    suspend fun sms(
        context: Context,
        afterId: Long,
        batchSize: Int = 500,
        newestFirst: Boolean = false,
        limit: Int = Int.MAX_VALUE,
        onBatch: suspend (List<RawMessage>) -> Unit,
    ) {
        val projection = arrayOf(
            Telephony.Sms._ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE,
            Telephony.Sms.DATE_SENT, Telephony.Sms.TYPE, Telephony.Sms.READ,
        )
        context.contentResolver.query(
            Telephony.Sms.CONTENT_URI, projection,
            SMS_SELECTION, arrayOf(afterId.toString()),
            "${Telephony.Sms._ID} ${if (newestFirst) "DESC" else "ASC"}",
        )?.use { c ->
            val batch = ArrayList<RawMessage>(batchSize)
            var read = 0
            while (read < limit && c.moveToNext()) {
                read++
                val address = c.getString(1) ?: continue
                batch += RawMessage(
                    providerId = c.getLong(0),
                    isMms = false,
                    address = address,
                    body = c.getString(2) ?: "",
                    date = c.getLong(3),
                    dateSent = c.getLong(4).takeIf { it > 0 } ?: c.getLong(3),
                    inbound = c.getInt(5) == Telephony.Sms.MESSAGE_TYPE_INBOX,
                    read = c.getInt(6) == 1,
                )
                if (batch.size >= batchSize) { onBatch(batch.toList()); batch.clear() }
            }
            if (batch.isNotEmpty()) onBatch(batch.toList())
        }
    }

    suspend fun mms(context: Context, afterId: Long, onBatch: suspend (List<RawMessage>) -> Unit) {
        val out = ArrayList<RawMessage>()
        context.contentResolver.query(
            Telephony.Mms.CONTENT_URI,
            arrayOf(Telephony.Mms._ID, Telephony.Mms.DATE, Telephony.Mms.MESSAGE_BOX, Telephony.Mms.READ),
            "${Telephony.Mms._ID} > ? AND ${Telephony.Mms.MESSAGE_BOX} IN (1, 2)", arrayOf(afterId.toString()),
            "${Telephony.Mms._ID} ASC",
        )?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val inbound = c.getInt(2) == Telephony.Mms.MESSAGE_BOX_INBOX
                val address = mmsAddress(context, id, inbound) ?: continue
                val dateMs = c.getLong(1) * 1000 // MMS dates are in seconds
                out += RawMessage(
                    providerId = id, isMms = true, address = address,
                    body = mmsText(context, id).ifBlank { "[Media message]" },
                    date = dateMs, dateSent = dateMs, inbound = inbound, read = c.getInt(3) == 1,
                )
                if (out.size >= 200) { onBatch(out.toList()); out.clear() }
            }
        }
        if (out.isNotEmpty()) onBatch(out)
    }

    private fun mmsAddress(context: Context, id: Long, inbound: Boolean): String? {
        val type = if (inbound) 137 else 151 // PduHeaders.FROM / PduHeaders.TO
        context.contentResolver.query(
            Uri.parse("content://mms/$id/addr"), arrayOf("address"), "type = ?", arrayOf(type.toString()), null,
        )?.use { c ->
            while (c.moveToNext()) {
                val a = c.getString(0)
                if (!a.isNullOrBlank() && a != "insert-address-token") return a
            }
        }
        return null
    }

    private fun readPart(context: Context, partId: Long): String? = runCatching {
        context.contentResolver.openInputStream(Uri.parse("content://mms/part/$partId"))?.use { input ->
            input.readBytes().takeIf { it.size < 256_000 }?.toString(Charsets.UTF_8)
        }
    }.getOrNull()

    private fun mmsText(context: Context, id: Long): String {
        val parts = mutableListOf<String>()
        val rich = mutableListOf<String>()
        context.contentResolver.query(
            Uri.parse("content://mms/part"), arrayOf("_id", "ct", "text", "_data"), "mid = ?", arrayOf(id.toString()), null,
        )?.use { c ->
            while (c.moveToNext()) {
                val ct = c.getString(1)?.lowercase() ?: continue
                val inline = c.getString(2)
                when {
                    ct == "text/plain" -> inline?.let { parts += it }
                    // RCS business rich cards: JSON, either inline or in the part's file.
                    "json" in ct || "botmessage" in ct || "rcs" in ct -> {
                        val json = inline ?: if (c.getString(3) != null) readPart(context, c.getLong(0)) else null
                        json?.let(RichCard::text)?.let { rich += it }
                    }
                }
            }
        }
        return (parts + rich).joinToString("\n")
    }
}
