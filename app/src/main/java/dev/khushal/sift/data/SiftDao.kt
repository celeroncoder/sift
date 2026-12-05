package dev.khushal.sift.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface SiftDao {
    // Tags
    @Query("SELECT * FROM tags ORDER BY position, id") fun tagsFlow(): Flow<List<TagEntity>>
    @Query("SELECT * FROM tags ORDER BY position, id") suspend fun tags(): List<TagEntity>
    @Query("SELECT COUNT(*) FROM tags") suspend fun tagCount(): Int
    @Insert suspend fun insertTag(tag: TagEntity): Long
    @Update suspend fun updateTag(tag: TagEntity)
    @Query("DELETE FROM tags WHERE id = :id AND builtin IS NULL") suspend fun deleteCustomTag(id: Long)

    // Messages
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertMessage(m: MessageEntity): Long
    @Update suspend fun updateMessages(ms: List<MessageEntity>)
    @Query("SELECT * FROM messages WHERE dedupeKey = :key LIMIT 1") suspend fun byDedupeKey(key: String): MessageEntity?

    /** A live-received message the provider hasn't confirmed yet (the receiver doesn't know its `_id`). */
    @Query(
        "SELECT * FROM messages WHERE threadKey = :threadKey AND body = :body AND providerId IS NULL " +
            "AND ABS(date - :date) < 600000 LIMIT 1",
    )
    suspend fun unlinkedMatch(threadKey: String, body: String, date: Long): MessageEntity?

    @Query("UPDATE messages SET providerId = :providerId WHERE id = :id") suspend fun linkProvider(id: Long, providerId: Long)
    @Query("UPDATE messages SET status = :status WHERE id = :id") suspend fun setStatus(id: Long, status: Int)
    @Query("SELECT * FROM messages WHERE threadKey = :threadKey ORDER BY date DESC LIMIT 1") suspend fun latestIn(threadKey: String): MessageEntity?
    @Query("SELECT * FROM messages WHERE threadKey = :key ORDER BY date ASC") fun threadFlow(key: String): Flow<List<MessageEntity>>
    @Query("UPDATE messages SET read = 1 WHERE threadKey = :key AND read = 0") suspend fun markThreadRead(key: String)
    @Query("SELECT COUNT(*) FROM messages") fun messageCount(): Flow<Int>
    @Query("SELECT * FROM messages WHERE inbound = 1 AND source != 7") suspend fun reclassifiable(): List<MessageEntity>
    @Query("SELECT DISTINCT threadKey FROM messages WHERE inbound = 0") suspend fun threadsWithOutbound(): List<String>

    /** How the AI has tagged each sender so far: one row per sender and tag. */
    @Query("SELECT threadKey, tagId, COUNT(*) AS count FROM messages WHERE source = 6 AND tagId IS NOT NULL GROUP BY threadKey, tagId")
    suspend fun aiTagCounts(): List<SenderTagCount>

    @Query(
        """
        SELECT m.threadKey AS threadKey,
          (SELECT address FROM messages x WHERE x.threadKey = m.threadKey ORDER BY x.date DESC LIMIT 1) AS address,
          (SELECT body FROM messages x WHERE x.threadKey = m.threadKey ORDER BY x.date DESC LIMIT 1) AS snippet,
          MAX(m.date) AS lastDate,
          (SELECT tagId FROM messages x WHERE x.threadKey = m.threadKey AND x.inbound = 1 ORDER BY x.date DESC LIMIT 1) AS tagId,
          SUM(CASE WHEN m.inbound = 1 AND m.read = 0 THEN 1 ELSE 0 END) AS unread,
          COUNT(*) AS total
        FROM messages m GROUP BY m.threadKey ORDER BY lastDate DESC
        """,
    )
    fun threadsFlow(): Flow<List<ThreadRow>>

    /** Every conversation with at least one message in [tagId], previewing its latest such message. */
    @Query(
        """
        SELECT m.threadKey AS threadKey,
          (SELECT address FROM messages x WHERE x.threadKey = m.threadKey AND x.tagId = :tagId ORDER BY x.date DESC LIMIT 1) AS address,
          (SELECT body FROM messages x WHERE x.threadKey = m.threadKey AND x.tagId = :tagId ORDER BY x.date DESC LIMIT 1) AS snippet,
          MAX(m.date) AS lastDate,
          :tagId AS tagId,
          SUM(CASE WHEN m.read = 0 THEN 1 ELSE 0 END) AS unread,
          COUNT(*) AS total
        FROM messages m WHERE m.tagId = :tagId AND m.inbound = 1 GROUP BY m.threadKey ORDER BY lastDate DESC
        """,
    )
    fun threadsByTagFlow(tagId: Long): Flow<List<ThreadRow>>

    @Query("SELECT tagId, COUNT(*) AS count FROM messages WHERE inbound = 1 AND read = 0 GROUP BY tagId")
    fun unreadByTagFlow(): Flow<List<TagCount>>

    @Query(
        "SELECT * FROM messages WHERE body LIKE '%' || :q || '%' OR address LIKE '%' || :q || '%' " +
            "ORDER BY date DESC LIMIT 200",
    )
    fun searchFlow(q: String): Flow<List<MessageEntity>>

    @Query("UPDATE messages SET tagId = :tagId, confidence = 1, source = 7, needsAi = 0 WHERE id = :id")
    suspend fun setUserTag(id: Long, tagId: Long)

    @Query(
        "UPDATE messages SET tagId = :tagId, confidence = 0.95, source = 8, needsAi = 0 " +
            "WHERE threadKey = :threadKey AND inbound = 1 AND source NOT IN (1, 2, 7)",
    )
    suspend fun applyLearned(threadKey: String, tagId: Long)

    @Query("UPDATE messages SET tagId = :tagId, confidence = :confidence, source = 6, needsAi = 0 WHERE id = :id")
    suspend fun setAiTag(id: Long, tagId: Long, confidence: Float)

    @Query("UPDATE messages SET needsAi = 0 WHERE id = :id") suspend fun clearNeedsAi(id: Long)
    @Query("UPDATE messages SET aiAttempts = aiAttempts + 1 WHERE id IN (:ids)") suspend fun bumpAiAttempts(ids: List<Long>)

    @Query("SELECT * FROM messages WHERE needsAi = 1 AND inbound = 1 AND aiAttempts < 3 ORDER BY date DESC LIMIT :limit")
    suspend fun pendingAi(limit: Int): List<MessageEntity>

    @Query("SELECT COUNT(*) FROM messages WHERE needsAi = 1 AND inbound = 1") fun pendingAiCount(): Flow<Int>
    @Query("SELECT COUNT(*) FROM messages WHERE needsAi = 1 AND inbound = 1 AND aiAttempts < 3") suspend fun pendingAiNow(): Int
    /** One-time codes from the last day; callers drop expired and dismissed ones. */
    @Query("SELECT * FROM messages WHERE otp IS NOT NULL AND inbound = 1 AND date > :since ORDER BY date DESC")
    fun recentOtps(since: Long): Flow<List<MessageEntity>>
    @Query("SELECT * FROM messages WHERE inbound = 1 AND notified = 0 AND date > :since ORDER BY date ASC")
    suspend fun unnotified(since: Long): List<MessageEntity>
    @Query("UPDATE messages SET notified = 1 WHERE id IN (:ids)") suspend fun markNotified(ids: List<Long>)
    @Query("UPDATE messages SET notified = 1 WHERE notified = 0") suspend fun markAllNotified()
    /** Messages you re-tagged by hand, used as AI examples. Only business senders: a person's messages never leave the phone. */
    @Query("""
        SELECT m.* FROM messages m LEFT JOIN senders s ON s.threadKey = m.threadKey
        WHERE m.source = 7 AND m.threadKey NOT LIKE 'p:%' AND COALESCE(s.isContact, 0) = 0
          AND m.threadKey NOT IN (SELECT DISTINCT threadKey FROM messages WHERE inbound = 0)
        ORDER BY m.date DESC LIMIT :limit
    """)
    suspend fun userLabeled(limit: Int): List<MessageEntity>
    @Query("UPDATE messages SET tagId = :to, source = 0 WHERE tagId = :from") suspend fun moveTag(from: Long, to: Long)

    // Senders
    @Query("SELECT * FROM senders") fun sendersFlow(): Flow<List<SenderEntity>>
    @Query("SELECT * FROM senders") suspend fun senders(): List<SenderEntity>
    @Query("SELECT * FROM senders WHERE threadKey = :key") suspend fun sender(key: String): SenderEntity?
    @Upsert suspend fun upsertSender(s: SenderEntity)
    @Query("UPDATE senders SET archivedAt = :time WHERE threadKey = :threadKey") suspend fun setArchived(threadKey: String, time: Long)
    @Query("UPDATE senders SET noBills = :on WHERE threadKey = :threadKey") suspend fun setNoBills(threadKey: String, on: Boolean)
    @Query("UPDATE senders SET noTxns = :on WHERE threadKey = :threadKey") suspend fun setNoTxns(threadKey: String, on: Boolean)
    @Query("UPDATE senders SET domain = :domain WHERE threadKey = :threadKey") suspend fun setDomain(threadKey: String, domain: String)
    @Query("SELECT * FROM senders WHERE domain IS NULL AND isContact = 0 AND threadKey NOT LIKE 'p:%'") suspend fun sendersWithoutDomain(): List<SenderEntity>
    @Query("SELECT body FROM messages WHERE threadKey = :threadKey AND inbound = 1 ORDER BY date DESC LIMIT :limit") suspend fun recentBodies(threadKey: String, limit: Int): List<String>
    @Query("DELETE FROM txns WHERE messageId = :messageId") suspend fun deleteTxn(messageId: Long)
    @Query("DELETE FROM txns WHERE threadKey = :threadKey") suspend fun deleteTxnsFor(threadKey: String)
    @Query("UPDATE alerts SET status = 2 WHERE threadKey = :threadKey AND status = 0") suspend fun dismissAlertsFor(threadKey: String)
    @Query("DELETE FROM txns") suspend fun clearTxns()
    @Query("SELECT * FROM messages WHERE threadKey = :threadKey AND inbound = 1") suspend fun threadMessages(threadKey: String): List<MessageEntity>
    @Query("DELETE FROM alerts WHERE status = 0") suspend fun clearOpenAlerts()
    @Query("DELETE FROM bill_queue") suspend fun clearBillQueue()
    @Query("UPDATE messages SET read = 0 WHERE id = (SELECT id FROM messages WHERE threadKey = :threadKey AND inbound = 1 ORDER BY date DESC LIMIT 1)")
    suspend fun markThreadUnread(threadKey: String)
    @Query("UPDATE senders SET userTagId = NULL WHERE userTagId = :tagId") suspend fun forgetSenderTag(tagId: Long)

    // Rules
    @Query("SELECT * FROM rules ORDER BY id") fun rulesFlow(): Flow<List<RuleEntity>>
    @Query("SELECT * FROM rules ORDER BY id") suspend fun rules(): List<RuleEntity>
    @Insert suspend fun insertRule(r: RuleEntity): Long
    @Query("DELETE FROM rules WHERE id = :id") suspend fun deleteRule(id: Long)
    @Query("DELETE FROM rules WHERE tagId = :tagId") suspend fun deleteRulesFor(tagId: Long)

    // AI
    @Query("SELECT * FROM ai_cache WHERE templateKey = :key") suspend fun aiCache(key: String): AiCacheEntity?
    @Upsert suspend fun putAiCache(e: AiCacheEntity)
    @Insert suspend fun insertLog(e: AiLogEntity)
    @Query("SELECT * FROM ai_log ORDER BY time DESC LIMIT 100") fun logFlow(): Flow<List<AiLogEntity>>
    @Query("DELETE FROM ai_log WHERE id NOT IN (SELECT id FROM ai_log ORDER BY time DESC LIMIT 500)") suspend fun trimLog()

    // Read state
    @Query("UPDATE messages SET read = 1 WHERE read = 0 AND inbound = 1 AND (tagId IS NULL OR tagId IN (SELECT id FROM tags WHERE showInInbox = 1))")
    suspend fun markInboxRead()
    @Query("UPDATE messages SET read = 1 WHERE read = 0 AND tagId = :tagId") suspend fun markTagRead(tagId: Long)
    @Query("SELECT * FROM messages WHERE id = :id") suspend fun message(id: Long): MessageEntity?
    @Query("SELECT * FROM messages WHERE inbound = 1 AND id > :afterId ORDER BY id LIMIT :limit") suspend fun inboundPage(afterId: Long, limit: Int): List<MessageEntity>
    @Query("SELECT id, body, address FROM messages WHERE inbound = 1") suspend fun allBodies(): List<BodyRow>
    @Query("SELECT COUNT(*) FROM messages WHERE inbound = 1") suspend fun inboundCount(): Int
    @Query("SELECT id, body, address FROM messages WHERE threadKey = :threadKey AND inbound = 1 AND date > :date") suspend fun messagesAfter(threadKey: String, date: Long): List<BodyRow>

    // Transactions
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertTxn(t: TxnEntity)
    @Query("SELECT * FROM txns WHERE date >= :from AND date < :to ORDER BY date DESC") fun txnsBetween(from: Long, to: Long): Flow<List<TxnEntity>>
    @Query("SELECT MIN(date) FROM txns") fun firstTxnDate(): Flow<Long?>

    // Bills
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertAlert(a: AlertEntity): Long
    @Update suspend fun updateAlert(a: AlertEntity)
    @Query("SELECT * FROM alerts WHERE status = 0 AND threadKey = :threadKey AND kind = :kind") suspend fun openAlerts(threadKey: String, kind: Int): List<AlertEntity>
    @Query("SELECT * FROM alerts WHERE status = 0 AND threadKey = :threadKey") suspend fun openAlertsFor(threadKey: String): List<AlertEntity>
    @Query("SELECT * FROM alerts WHERE status = 0 ORDER BY dueDay") suspend fun openAlertsAll(): List<AlertEntity>
    @Query("SELECT * FROM alerts WHERE status = 0 AND dueDay >= :fromDay ORDER BY dueDay") fun upcomingAlerts(fromDay: Long): Flow<List<AlertEntity>>
    @Query("SELECT * FROM alerts WHERE dueDay >= :fromDay OR status = 0 ORDER BY status, dueDay") fun recentAlerts(fromDay: Long): Flow<List<AlertEntity>>
    @Query("UPDATE alerts SET status = :status WHERE id = :id") suspend fun setAlertStatus(id: Long, status: Int)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun queueBill(q: BillQueueEntity)
    @Query("SELECT * FROM bill_queue WHERE attempts < 3 LIMIT :limit") suspend fun billQueue(limit: Int): List<BillQueueEntity>
    @Query("DELETE FROM bill_queue WHERE messageId = :id") suspend fun unqueueBill(id: Long)
    @Query("UPDATE bill_queue SET attempts = attempts + 1 WHERE messageId IN (:ids)") suspend fun bumpBillAttempts(ids: List<Long>)
    @Query("SELECT COUNT(*) FROM bill_queue WHERE attempts < 3") fun billQueueCount(): Flow<Int>

    // AI usage
    @Insert suspend fun insertCall(c: AiCallEntity)
    @Query("SELECT * FROM ai_calls WHERE time >= :from ORDER BY time") fun callsSince(from: Long): Flow<List<AiCallEntity>>
    @Query("SELECT * FROM ai_log ORDER BY time DESC LIMIT 500") fun logAllFlow(): Flow<List<AiLogEntity>>

    // Rules preview: senders you've heard from, busiest first.
    @Query(
        """
        SELECT s.threadKey AS threadKey, s.displayName AS displayName, COUNT(m.id) AS count,
          (SELECT tagId FROM messages x WHERE x.threadKey = s.threadKey AND x.inbound = 1 ORDER BY x.date DESC LIMIT 1) AS tagId
        FROM senders s JOIN messages m ON m.threadKey = s.threadKey AND m.inbound = 1
        WHERE s.isContact = 0 AND s.threadKey NOT LIKE 'p:%'
        GROUP BY s.threadKey ORDER BY count DESC LIMIT :limit
        """,
    )
    suspend fun topBusinessSenders(limit: Int): List<SenderCount>
}
