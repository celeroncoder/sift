package dev.khushal.sift.ingest

import android.content.Context
import androidx.room.withTransaction
import dev.khushal.sift.classify.BillParser
import dev.khushal.sift.classify.BuiltinTags
import dev.khushal.sift.classify.SenderId
import dev.khushal.sift.classify.Senders
import dev.khushal.sift.classify.TxnKind
import dev.khushal.sift.classify.TxnParser
import dev.khushal.sift.data.AlertEntity
import dev.khushal.sift.data.AlertStatus
import dev.khushal.sift.data.BillQueueEntity
import dev.khushal.sift.data.DefaultTags
import dev.khushal.sift.data.MessageEntity
import dev.khushal.sift.data.Prefs
import dev.khushal.sift.data.SiftDao
import dev.khushal.sift.data.SenderEntity
import dev.khushal.sift.data.SiftDb
import dev.khushal.sift.data.TxnEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Pulls transactions and bills out of messages, and closes bills once a payment shows up. */
object Extract {
    /** Bump to re-run [backfill] over every stored message after the parsers change. */
    const val VERSION = 2

    fun day(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()

    /** Returns true when the message was queued for the AI bill step. */
    /**
     * Brand family used to match bills and payments across a company's senders
     * (JIOINF, JIOPAY and JIOSVC are all "JIO").
     */
    fun family(name: String): String = name.uppercase().filter(Char::isLetter).take(3)

    suspend fun onMessage(dao: SiftDao, m: MessageEntity, tags: BuiltinTags, senderName: String, sender: SenderEntity? = null): Boolean {
        if (!m.inbound || m.id == 0L) return false
        val id = Senders.parse(m.address)
        // People don't send bank alerts, and promotional (-P) senders can't send yours.
        if (id is SenderId.Phone || (id is SenderId.Alpha && id.suffix == 'P')) return false
        if (m.tagId == tags.spam || m.tagId == tags.promotions) return false
        val s = sender ?: dao.sender(m.threadKey)

        val txn = if (s?.noTxns != true) TxnParser.parse(m.body) else null
        if (txn != null) {
            dao.insertTxn(
                TxnEntity(
                    messageId = m.id, threadKey = m.threadKey, date = m.date, amount = txn.amount, credit = txn.credit,
                    kind = txn.kind, counterparty = txn.counterparty, account = txn.account, mode = txn.mode, balance = txn.balance,
                ),
            )
        }

        if (BillParser.isPaymentConfirmation(m.body) || txn?.kind == TxnKind.CARD_PAYMENT) {
            closePaid(dao, m, senderName)
            return false
        }
        if (s?.noBills == true) return false

        val bill = BillParser.parse(m.body, day(m.date))
        if (bill?.due != null) {
            // A newer reminder replaces older ones for the same company and kind, from any of its senders.
            dao.openAlertsAll().filter { it.kind == bill.kind && family(it.biller) == family(senderName) && it.createdAt <= m.date }
                .forEach { dao.setAlertStatus(it.id, AlertStatus.DISMISSED) }
            dao.insertAlert(
                AlertEntity(
                    messageId = m.id, threadKey = m.threadKey, kind = bill.kind, biller = senderName,
                    amount = bill.amount, dueDay = bill.due.toEpochDay(), createdAt = m.date, status = AlertStatus.OPEN,
                ),
            )
        } else if (BillParser.looksLikeBill(m.body) && m.date > System.currentTimeMillis() - 45L * 86_400_000) {
            // Recent and bill-like, but no date we could read: let the AI step try.
            dao.queueBill(BillQueueEntity(m.id))
            return true
        }
        return false
    }

    /** A payment closes open bills from the same sender, or from the same company if the text names it. */
    private suspend fun closePaid(dao: SiftDao, m: MessageEntity, senderName: String) {
        val text = m.body.uppercase()
        dao.openAlertsAll().filter { a ->
            a.createdAt <= m.date && (a.threadKey == m.threadKey || family(a.biller) == family(senderName) || family(a.biller).let { it.length == 3 && Regex("\\b$it").containsMatchIn(text) })
        }.forEach { dao.setAlertStatus(it.id, AlertStatus.DONE) }
    }

    /**
     * Imports run newest-first, so a payment can be read before its bill. This settles that:
     * older duplicates are dismissed and bills with a later payment message are marked paid.
     */
    suspend fun reconcile(context: Context) {
        val dao = SiftDb.get(context).dao()
        val open = dao.openAlertsAll()
        SiftDb.get(context).withTransaction {
            open.groupBy { family(it.biller) to it.kind }.values.forEach { group ->
                group.sortedBy { it.createdAt }.dropLast(1).forEach { dao.setAlertStatus(it.id, AlertStatus.DISMISSED) }
            }
            dao.openAlertsAll().forEach { a ->
                val paid = dao.messagesAfter(a.threadKey, a.createdAt).any {
                    BillParser.isPaymentConfirmation(it.body) || TxnParser.parse(it.body)?.kind == TxnKind.CARD_PAYMENT
                }
                if (paid) dao.setAlertStatus(a.id, AlertStatus.DONE)
            }
        }
    }

    /** Runs the extractors over messages stored before they existed (upgrades from 0.1). */
    suspend fun backfill(context: Context) {
        val prefs = Prefs(context)
        if (prefs.extractVersion >= VERSION) return
        val db = SiftDb.get(context)
        val dao = db.dao()
        // The parsers changed: drop what the old ones found (bills you closed stay closed) and look again.
        if (prefs.extractVersion > 0) db.withTransaction { dao.clearTxns(); dao.clearOpenAlerts(); dao.clearBillQueue() }
        val senders = dao.senders().associateBy { it.threadKey }
        val tags = DefaultTags.builtinIds(dao.tags())
        val names = dao.senders().associate { it.threadKey to it.displayName }
        val total = dao.inboundCount()
        var done = 0
        var after = 0L
        Activity.update(Activity.EXTRACT, "Finding transactions and bills", 0, total)
        try {
            while (true) {
                val page = dao.inboundPage(after, 300)
                if (page.isEmpty()) break
                db.withTransaction { page.forEach { onMessage(dao, it, tags, names[it.threadKey] ?: Senders.displayName(it.address), senders[it.threadKey]) } }
                after = page.last().id
                done += page.size
                Activity.update(Activity.EXTRACT, "Finding transactions and bills", done, total)
            }
            reconcile(context)
            prefs.extractVersion = VERSION
        } finally {
            Activity.end(Activity.EXTRACT)
        }
    }
}
