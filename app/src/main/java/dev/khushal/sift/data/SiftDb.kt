package dev.khushal.sift.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import dev.khushal.sift.classify.BuiltinTags
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
    entities = [
        TagEntity::class, MessageEntity::class, SenderEntity::class,
        RuleEntity::class, AiCacheEntity::class, AiLogEntity::class,
        TxnEntity::class, AlertEntity::class, AiCallEntity::class, BillQueueEntity::class,
    ],
    version = 4,
    exportSchema = true,
)
abstract class SiftDb : RoomDatabase() {
    abstract fun dao(): SiftDao

    companion object {
        @Volatile private var instance: SiftDb? = null

        fun get(context: Context): SiftDb = instance ?: synchronized(this) {
            instance ?: build(context.applicationContext).also { instance = it }
        }

        /** SQLCipher-encrypted; the passphrase is a random key wrapped by the Android Keystore. */
        private fun build(context: Context): SiftDb {
            System.loadLibrary("sqlcipher")
            val factory = SupportOpenHelperFactory(KeyVault.databasePassphrase(context))
            return Room.databaseBuilder(context, SiftDb::class.java, "sift.db")
                .openHelperFactory(factory)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .build()
        }
    }
}

/** v2 adds transactions, bills and AI usage. SQL copied from the exported schema (schemas/2.json). */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `txns` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `messageId` INTEGER NOT NULL, `threadKey` TEXT NOT NULL, `date` INTEGER NOT NULL, `amount` REAL NOT NULL, `credit` INTEGER NOT NULL, `kind` INTEGER NOT NULL, `counterparty` TEXT, `account` TEXT, `mode` TEXT, `balance` REAL)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_txns_messageId` ON `txns` (`messageId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_txns_date` ON `txns` (`date`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `alerts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `messageId` INTEGER NOT NULL, `threadKey` TEXT NOT NULL, `kind` INTEGER NOT NULL, `biller` TEXT NOT NULL, `amount` REAL, `dueDay` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `status` INTEGER NOT NULL, `reminded` INTEGER NOT NULL)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_alerts_messageId` ON `alerts` (`messageId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_alerts_status` ON `alerts` (`status`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `ai_calls` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `time` INTEGER NOT NULL, `model` TEXT NOT NULL, `kind` INTEGER NOT NULL, `promptTokens` INTEGER NOT NULL, `completionTokens` INTEGER NOT NULL, `messages` INTEGER NOT NULL, `ok` INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_calls_time` ON `ai_calls` (`time`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `bill_queue` (`messageId` INTEGER NOT NULL, `attempts` INTEGER NOT NULL, PRIMARY KEY(`messageId`))")
    }
}

/** v3 adds archiving, per-sender "not a bill / not a transaction", and logo domains. */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `senders` ADD COLUMN `archivedAt` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `senders` ADD COLUMN `noBills` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `senders` ADD COLUMN `noTxns` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `senders` ADD COLUMN `domain` TEXT")
    }
}

/** v4 adds the send status of messages written in Sift. */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `messages` ADD COLUMN `status` INTEGER NOT NULL DEFAULT 0")
    }
}

/** Built-in tags, seeded once. Colors are ARGB. */
object DefaultTags {
    data class Spec(
        val key: String, val name: String, val color: Long, val notify: Int,
        val inbox: Boolean, val description: String,
    )

    val specs = listOf(
        Spec("personal", "Personal", 0xFF8AB4FF, Notify.LOUD, true, "messages from people, friends, family, or unknown individuals writing personally"),
        Spec("transactions", "Transactions", 0xFF6FD6A0, Notify.LOUD, true, "bank debits/credits, UPI, card spends, bills, payment receipts, refunds"),
        Spec("otp", "OTP", 0xFFFFC56B, Notify.LOUD, true, "one-time passwords and verification codes"),
        Spec("updates", "Updates", 0xFFB9A6FF, Notify.SILENT, true, "service notifications: deliveries, bookings, appointments, account or plan alerts, government notices"),
        Spec("promotions", "Promotions", 0xFFFF9B85, Notify.OFF, false, "marketing, offers, sales, discounts, ads, loan or card offers from businesses"),
        Spec("spam", "Spam", 0xFF9A9A94, Notify.OFF, false, "scams, phishing, fake KYC/prize/job messages, unsolicited junk"),
    )

    private val seedLock = Mutex()

    /** Runs from several entry points on first launch (UI, receiver, workers), so it's serialized. */
    suspend fun seed(dao: SiftDao) = seedLock.withLock {
        if (dao.tagCount() > 0) return@withLock
        specs.forEachIndexed { i, s ->
            dao.insertTag(TagEntity(name = s.name, color = s.color, notify = s.notify, showInInbox = s.inbox, builtin = s.key, position = i, description = s.description))
        }
    }

    fun builtinIds(tags: List<TagEntity>): BuiltinTags {
        val byKey = tags.filter { it.builtin != null }.associate { it.builtin!! to it.id }
        return BuiltinTags(
            personal = byKey.getValue("personal"),
            transactions = byKey.getValue("transactions"),
            otp = byKey.getValue("otp"),
            updates = byKey.getValue("updates"),
            promotions = byKey.getValue("promotions"),
            spam = byKey.getValue("spam"),
        )
    }

    /** The first palette color no tag uses yet, so a new tag never looks like an existing one. */
    fun freeColor(tags: List<TagEntity>): Long {
        val used = tags.map { it.color }.toSet()
        return palette.firstOrNull { it !in used } ?: palette[tags.size % palette.size]
    }

    /** Palette offered when you create a tag. */
    val palette = listOf(0xFF8AB4FF, 0xFF6FD6A0, 0xFFFFC56B, 0xFFB9A6FF, 0xFFFF9B85, 0xFF5FD3E0, 0xFFF59AD0, 0xFFD4F25A, 0xFF9A9A94)
}
