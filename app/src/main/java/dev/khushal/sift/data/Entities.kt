package dev.khushal.sift.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

object Notify {
    const val OFF = 0
    const val SILENT = 1
    const val LOUD = 2

    fun label(mode: Int) = when (mode) {
        LOUD -> "Loud"
        SILENT -> "Silent"
        else -> "Off"
    }
}

@Entity(tableName = "tags")
data class TagEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val color: Long,
    val notify: Int,
    val showInInbox: Boolean,
    /** Key of a built-in tag ("otp", "spam"...), null for tags you created. */
    val builtin: String?,
    val position: Int,
    val description: String = "",
)

@Entity(
    tableName = "messages",
    indices = [
        Index(value = ["dedupeKey"], unique = true),
        Index(value = ["threadKey", "date"]),
        Index(value = ["tagId"]),
        Index(value = ["needsAi"]),
    ],
)
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** `_id` in the system SMS/MMS provider, once known. */
    val providerId: Long?,
    val isMms: Boolean,
    val address: String,
    val threadKey: String,
    val body: String,
    val date: Long,
    val dateSent: Long,
    val inbound: Boolean,
    val read: Boolean,
    val tagId: Long?,
    val confidence: Float,
    val source: Int,
    val needsAi: Boolean,
    val aiAttempts: Int = 0,
    val notified: Boolean,
    val otp: String?,
    val dedupeKey: String,
    /** Outgoing messages sent from Sift: see [SendStatus]. */
    @ColumnInfo(defaultValue = "0") val status: Int = SendStatus.DONE,
)

object SendStatus {
    const val DONE = 0
    const val SENDING = 1
    const val FAILED = 2
}

@Entity(tableName = "senders")
data class SenderEntity(
    @PrimaryKey val threadKey: String,
    val displayName: String,
    val isContact: Boolean,
    /** Tag you chose for everything from this sender; feeds the classifier. */
    val userTagId: Long? = null,
    /** Archived until a message newer than this arrives. 0 = not archived. */
    @ColumnInfo(defaultValue = "0") val archivedAt: Long = 0,
    /** You said this sender's messages aren't bills; skip bill detection for it. */
    @ColumnInfo(defaultValue = "0") val noBills: Boolean = false,
    /** You said this sender's messages aren't transactions. */
    @ColumnInfo(defaultValue = "0") val noTxns: Boolean = false,
    /** Website used for the sender's logo: null = not looked up yet, "" = none found. */
    val domain: String? = null,
)

@Entity(tableName = "rules")
data class RuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: Int,
    val pattern: String,
    val tagId: Long,
)

@Entity(tableName = "ai_cache")
data class AiCacheEntity(
    @PrimaryKey val templateKey: String,
    val tagId: Long,
    val confidence: Float,
)

@Entity(tableName = "ai_log")
data class AiLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val time: Long,
    val model: String,
    val request: String,
    val response: String,
    val ok: Boolean,
)

data class ThreadRow(
    val threadKey: String,
    val address: String,
    val snippet: String,
    val lastDate: Long,
    val tagId: Long?,
    val unread: Int,
    val total: Int,
)

data class TagCount(val tagId: Long?, val count: Int)

object AlertStatus {
    const val OPEN = 0
    const val DONE = 1
    const val DISMISSED = 2
}

object AiKind {
    const val SORT = 0
    const val RULE = 1
    const val BILL = 2
    /** Messages answered from the template cache, with no request made. */
    const val CACHE = 3
}

@Entity(tableName = "txns", indices = [Index(value = ["messageId"], unique = true), Index(value = ["date"])])
data class TxnEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val messageId: Long,
    val threadKey: String,
    val date: Long,
    val amount: Double,
    val credit: Boolean,
    val kind: Int,
    val counterparty: String?,
    val account: String?,
    val mode: String?,
    val balance: Double?,
)

@Entity(tableName = "alerts", indices = [Index(value = ["messageId"], unique = true), Index(value = ["status"])])
data class AlertEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val messageId: Long,
    val threadKey: String,
    val kind: Int,
    val biller: String,
    val amount: Double?,
    /** Due date as an epoch day. */
    val dueDay: Long,
    val createdAt: Long,
    val status: Int,
    /** Reminder stage already notified: 0 none, 1 "due soon", 2 "due today". */
    val reminded: Int = 0,
)

@Entity(tableName = "ai_calls", indices = [Index(value = ["time"])])
data class AiCallEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val time: Long,
    val model: String,
    val kind: Int,
    val promptTokens: Int,
    val completionTokens: Int,
    val messages: Int,
    val ok: Boolean,
)

/** Bill-like messages the static parser couldn't date; the AI step reads the due date. */
@Entity(tableName = "bill_queue")
data class BillQueueEntity(
    @PrimaryKey val messageId: Long,
    val attempts: Int = 0,
)
