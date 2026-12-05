package dev.khushal.sift.ingest

import android.content.Context
import androidx.room.withTransaction
import dev.khushal.sift.classify.Classifier
import dev.khushal.sift.classify.Rule
import dev.khushal.sift.classify.Senders
import dev.khushal.sift.classify.Source
import dev.khushal.sift.data.DefaultTags
import dev.khushal.sift.data.MessageEntity
import dev.khushal.sift.data.Prefs
import dev.khushal.sift.data.SenderEntity
import dev.khushal.sift.data.SiftDb
import dev.khushal.sift.notify.Notifier
import java.security.MessageDigest

/** A message as read from the provider or the SMS broadcast, before classification. */
data class RawMessage(
    val providerId: Long?,
    val isMms: Boolean,
    val address: String,
    val body: String,
    val date: Long,
    val dateSent: Long,
    val inbound: Boolean,
    val read: Boolean,
)

/** Shared path for every new message: dedupe → classify → store → (notify, queue AI). */
object Pipeline {
    suspend fun classifier(context: Context): Classifier {
        val dao = SiftDb.get(context).dao()
        DefaultTags.seed(dao)
        val builtins = DefaultTags.builtinIds(dao.tags())
        val rules = dao.rules().map { Rule(it.type, it.pattern, it.tagId) }
        val learned = dao.senders().mapNotNull { s -> s.userTagId?.let { s.threadKey to it } }.toMap()
        return Classifier(builtins, rules, learned)
    }

    /**
     * Stores [raws]. With [live] = true the messages are new arrivals: they get notified,
     * and undecided ones are sent to the AI step. History imports pass false.
     * Returns how many messages were inserted.
     */
    suspend fun ingest(context: Context, raws: List<RawMessage>, live: Boolean): Int {
        if (raws.isEmpty()) return 0
        val db = SiftDb.get(context)
        val dao = db.dao()
        val classifier = classifier(context)
        val builtins = DefaultTags.builtinIds(dao.tags())
        val contacts = Contacts.load(context)
        val knownSenders = dao.senders().associateBy { it.threadKey }.toMutableMap()
        val replied = (dao.threadsWithOutbound() + raws.filter { !it.inbound }.map { Senders.threadKey(it.address) }).toSet()
        var inserted = 0
        var needsAi = false

        db.withTransaction {
            for (raw in raws) {
                val threadKey = Senders.threadKey(raw.address)
                val key = dedupeKey(raw)

                val existing = dao.byDedupeKey(key)
                if (existing != null) {
                    if (existing.providerId == null && raw.providerId != null) dao.linkProvider(existing.id, raw.providerId)
                    continue
                }
                if (raw.providerId != null) {
                    val unlinked = dao.unlinkedMatch(threadKey, raw.body, raw.date)
                    if (unlinked != null) {
                        dao.linkProvider(unlinked.id, raw.providerId)
                        continue
                    }
                }

                val contactName = Senders.phoneKey(raw.address)?.let { contacts[it] }
                val sender = knownSenders[threadKey]
                val name = contactName ?: Senders.displayName(raw.address)
                if (sender == null || sender.displayName != name || sender.isContact != (contactName != null)) {
                    val updated = (sender ?: SenderEntity(threadKey, name, false)).copy(displayName = name, isContact = contactName != null)
                    dao.upsertSender(updated)
                    knownSenders[threadKey] = updated
                }

                val verdict = if (raw.inbound) classifier.classify(raw.address, raw.body, contactName != null || threadKey in replied) else null
                val id = dao.insertMessage(
                    MessageEntity(
                        providerId = raw.providerId,
                        isMms = raw.isMms,
                        address = raw.address,
                        threadKey = threadKey,
                        body = raw.body,
                        date = raw.date,
                        dateSent = raw.dateSent,
                        inbound = raw.inbound,
                        read = raw.read || !raw.inbound,
                        tagId = verdict?.tagId,
                        confidence = verdict?.confidence ?: 0f,
                        source = verdict?.source ?: Source.NONE,
                        needsAi = verdict?.needsAi ?: false,
                        notified = !live || !raw.inbound,
                        otp = verdict?.otp,
                        dedupeKey = key,
                    ),
                )
                if (id > 0) {
                    if (Extract.onMessage(dao, dao.message(id)!!, builtins, name, knownSenders[threadKey]) && live) needsAi = true
                    inserted++
                    if (live && verdict?.needsAi == true) needsAi = true
                }
            }
        }

        if (live && inserted > 0) {
            if (needsAi && Prefs(context).aiReady) Work.runAi(context, expedited = true)
            Work.notifyLater(context)
            Notifier.notifyPending(context)
        }
        return inserted
    }

    /** Re-runs the static classifier on everything you haven't tagged by hand (after rule changes). */
    suspend fun reclassifyAll(context: Context) {
        val dao = SiftDb.get(context).dao()
        val classifier = classifier(context)
        val builtins = DefaultTags.builtinIds(dao.tags())
        val contacts = Contacts.load(context)
        val replied = dao.threadsWithOutbound().toSet()
        val changed = dao.reclassifiable().mapNotNull { m ->
            val known = m.threadKey in replied || Senders.phoneKey(m.address)?.let { contacts[it] } != null
            val v = classifier.classify(m.address, m.body, known)
            // An AI answer is better than a low-confidence guess, so keep it unless a rule or learned tag now applies.
            if (m.source == Source.AI && v.needsAi) return@mapNotNull null
            if (v.tagId == m.tagId && v.source == m.source && v.otp == m.otp) return@mapNotNull null
            m.copy(tagId = v.tagId, confidence = v.confidence, source = v.source, needsAi = v.needsAi, otp = v.otp)
        }
        SiftDb.get(context).withTransaction { changed.chunked(500).forEach { dao.updateMessages(it) } }
    }

    private fun dedupeKey(raw: RawMessage): String {
        val basis = if (raw.isMms && raw.providerId != null) "mms:${raw.providerId}"
        else "sms:${Senders.threadKey(raw.address)}|${raw.dateSent / 1000}|${raw.body}"
        val digest = MessageDigest.getInstance("SHA-1").digest(basis.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }
}
