package dev.khushal.sift.ai

import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import dev.khushal.sift.R
import dev.khushal.sift.classify.AiPrompt
import dev.khushal.sift.classify.BillKind
import dev.khushal.sift.classify.Redactor
import dev.khushal.sift.data.AiCacheEntity
import dev.khushal.sift.data.AiCallEntity
import dev.khushal.sift.data.AiKind
import dev.khushal.sift.data.AiLogEntity
import dev.khushal.sift.data.AlertEntity
import dev.khushal.sift.data.AlertStatus
import dev.khushal.sift.data.Prefs
import dev.khushal.sift.data.SiftDao
import dev.khushal.sift.data.SiftDb
import dev.khushal.sift.ingest.Activity
import dev.khushal.sift.ingest.Extract
import dev.khushal.sift.notify.BillReminders
import dev.khushal.sift.notify.Notifier
import java.time.LocalDate

/**
 * Sends undecided messages to the hosted model, redacted, in small batches, then asks it for
 * the due dates of bill-like messages the static parser couldn't read.
 * Sorting results are cached per sender + template so repeat promos never hit the network again.
 */
class AiWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val prefs = Prefs(ctx)
        val dao = SiftDb.get(ctx).dao()
        val apiKey = prefs.apiKey
        if (!prefs.aiEnabled || apiKey.isNullOrBlank()) {
            Notifier.notifyPending(ctx)
            return Result.success()
        }
        val trace = dev.khushal.sift.CrashReports.aiJob("sort")
        total = dao.pendingAiNow()
        // Long runs become foreground work with a progress notification, so Android keeps them
        // going while you use other apps (instead of pausing or killing them).
        if (total > PAGE) runCatching { setForeground(foregroundInfo()) }
        val rateLimited = try {
            var limited = false
            // Page through the whole backlog; stop on rate limits, fatal errors, or when Android asks.
            while (!isStopped && fatal == null) {
                val before = done
                limited = sort(dao, prefs, apiKey)
                if (limited || done == before) break
            }
            limited || (fatal == null && !isStopped && bills(dao, prefs, apiKey))
        } finally {
            Activity.end(Activity.AI)
            Activity.end(Activity.BILLS)
            trace.finish()
        }
        dao.trimLog()
        Notifier.notifyPending(ctx)
        BillReminders.check(ctx)
        prefs.aiLastError = when {
            fatal != null -> fatal
            rateLimited && runAttemptCount >= 5 -> "NVIDIA kept rate-limiting; try again later."
            else -> null
        }
        return if (rateLimited && runAttemptCount < 5) Result.retry() else Result.success()
    }

    /** Returns true when the provider rate-limited us. */
    private suspend fun sort(dao: SiftDao, prefs: Prefs, apiKey: String): Boolean {
        val tags = dao.tags()
        val keyOf = tags.associate { it.id to tagKey(it.name, it.builtin) }
        val idOf = keyOf.entries.associate { (id, key) -> key to id }
        val choices = tags.map { AiPrompt.Choice(keyOf.getValue(it.id), it.description.ifBlank { "messages you tag as ${it.name}" }) }
        val examples = dao.userLabeled(8).mapNotNull { m ->
            val key = m.tagId?.let(keyOf::get) ?: return@mapNotNull null
            AiPrompt.Example(Redactor.sender(m.address), Redactor.redact(m.body), key)
        }
        // Contacts and people you've texted are people you know; their messages never leave the phone.
        // Checked again here (not only at import) in case someone became a contact while messages were queued.
        val replied = dao.threadsWithOutbound().toSet() + dao.senders().filter { it.isContact }.map { it.threadKey }
        val pending = dao.pendingAi(PAGE)
        if (pending.isEmpty()) return false

        // Senders the AI has already judged consistently (3+ answers, 90% agreeing) skip the request.
        val consensus = dao.aiTagCounts().groupBy { it.threadKey }.mapNotNull { (key, rows) ->
            val total = rows.sumOf { it.count }
            val top = rows.maxBy { it.count }
            if (total >= 3 && top.count * 10 >= total * 9) key to top.tagId else null
        }.toMap()
        val tagIds = tags.map { it.id }.toSet()

        var cacheHits = 0
        progress()
        try {
            for (batch in pending.chunked(BATCH)) {
                // Cheapest answers first: people you've texted, sender consensus, then the template caches.
                val uncached = batch.filter { m ->
                    if (m.threadKey in replied) { dao.clearNeedsAi(m.id); return@filter false }
                    consensus[m.threadKey]?.takeIf { it in tagIds }?.let { dao.setAiTag(m.id, it, 0.85f); cacheHits++; return@filter false }
                    val cached = dao.aiCache(Redactor.templateKey(m.threadKey, m.body))
                        ?: dao.aiCache(Redactor.templateKey("*", m.body)) // same text from another sender ID
                    if (cached != null && cached.tagId in tagIds) {
                        dao.setAiTag(m.id, cached.tagId, cached.confidence)
                        cacheHits++
                        false
                    } else true
                }
                // Identical templates in one batch are asked about once.
                val groups = uncached.groupBy { Redactor.templateKey(it.threadKey, it.body) }
                val reps = groups.values.map { it.first() }
                if (reps.isNotEmpty()) {
                    val items = reps.map { AiPrompt.Item(Redactor.sender(it.address), Redactor.redact(it.body)) }
                    val user = AiPrompt.user(items, examples)
                    try {
                        val reply = AiClient.withFallback(prefs, apiKey) { it.complete(AiPrompt.system(choices), user) }
                        record(dao, prefs, AiKind.SORT, user, reply, uncached.size)
                        val results = AiPrompt.parse(reply.content, items.size, idOf.keys)
                        reps.forEachIndexed { i, rep ->
                            val r = results[i]
                            val tagId = r?.let { idOf[it.tag] }
                            val members = groups.getValue(Redactor.templateKey(rep.threadKey, rep.body))
                            if (r != null && tagId != null && r.confidence >= MIN_CONFIDENCE) {
                                members.forEach { dao.setAiTag(it.id, tagId, r.confidence) }
                                dao.putAiCache(AiCacheEntity(Redactor.templateKey(rep.threadKey, rep.body), tagId, r.confidence))
                                dao.putAiCache(AiCacheEntity(Redactor.templateKey("*", rep.body), tagId, r.confidence))
                            } else {
                                members.forEach { dao.clearNeedsAi(it.id) } // keep the static best guess
                            }
                        }
                        cacheHits += uncached.size - reps.size
                    } catch (e: Exception) {
                        dao.bumpAiAttempts(uncached.map { it.id })
                        recordError(dao, prefs, AiKind.SORT, user, e, uncached.size)
                        if (e is AiClient.RateLimited) return true
                        if (e is AiClient.BadKey || e is AiClient.ModelUnavailable) { fatal = AiClient.explain(e); return false }
                    }
                }
                done += batch.size
                progress()
                if (isStopped) return false
            }
        } finally {
            if (cacheHits > 0) {
                dao.insertCall(AiCallEntity(time = System.currentTimeMillis(), model = prefs.aiModel, kind = AiKind.CACHE, promptTokens = 0, completionTokens = 0, messages = cacheHits, ok = true))
            }
        }
        return false
    }

    private suspend fun bills(dao: SiftDao, prefs: Prefs, apiKey: String): Boolean {
        val queue = dao.billQueue(24)
        if (queue.isEmpty()) return false
        val names = dao.senders().associate { it.threadKey to it.displayName }
        var done = 0
        Activity.update(Activity.BILLS, "Reading bill dates", 0, queue.size)
        for (batch in queue.chunked(8)) {
            val msgs = batch.mapNotNull { q -> dao.message(q.messageId) ?: run { dao.unqueueBill(q.messageId); null } }
            if (msgs.isEmpty()) continue
            val items = msgs.map { AiPrompt.BillItem(Redactor.sender(it.address), Extract.day(it.date).toString(), Redactor.redactKeepingDates(it.body)) }
            val prompt = AiPrompt.billPrompt(LocalDate.now(), items)
            try {
                val reply = AiClient.withFallback(prefs, apiKey) { it.completePrompt(prompt) }
                record(dao, prefs, AiKind.BILL, prompt.substringAfterLast("\n\n"), reply, msgs.size)
                val results = AiPrompt.parseBills(reply.content, msgs.size)
                msgs.forEachIndexed { i, m ->
                    val r = results[i]
                    val due = r?.due?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                    if (r != null && r.isBill && due != null) {
                        val kind = BillKind.fromKey(r.kind)
                        dao.openAlerts(m.threadKey, kind).filter { it.createdAt <= m.date }.forEach { dao.setAlertStatus(it.id, AlertStatus.DISMISSED) }
                        dao.insertAlert(
                            AlertEntity(
                                messageId = m.id, threadKey = m.threadKey, kind = kind,
                                biller = names[m.threadKey] ?: m.address,
                                amount = dev.khushal.sift.classify.BillParser.amount(m.body),
                                dueDay = due.toEpochDay(), createdAt = m.date, status = AlertStatus.OPEN,
                            ),
                        )
                    }
                    dao.unqueueBill(m.id)
                }
            } catch (e: Exception) {
                dao.bumpBillAttempts(msgs.map { it.id })
                recordError(dao, prefs, AiKind.BILL, prompt.substringAfterLast("\n\n"), e, msgs.size)
                if (e is AiClient.RateLimited) return true
                if (e is AiClient.BadKey || e is AiClient.ModelUnavailable) { fatal = AiClient.explain(e); return false }
            }
            done += batch.size
            Activity.update(Activity.BILLS, "Reading bill dates", done, queue.size)
        }
        return false
    }

    private var total = 0
    private var done = 0
    private var fatal: String? = null
    private var lastNotified = 0L

    /** In-app progress every batch; the notification at most every 2 seconds. */
    private suspend fun progress() {
        Activity.update(Activity.AI, "Sorting with AI", done, maxOf(total, done))
        val now = System.currentTimeMillis()
        if (total > PAGE && now - lastNotified > 2_000) {
            lastNotified = now
            runCatching { setForeground(foregroundInfo()) }
        }
    }

    private fun foregroundInfo(): ForegroundInfo {
        Notifier.ensureChannels(applicationContext)
        val n = NotificationCompat.Builder(applicationContext, Notifier.CHANNEL_WORK)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Sorting with AI")
            .setContentText(if (total > 0) "%,d of %,d messages".format(done, total) else "Starting…")
            .setProgress(maxOf(total, 1), done, total == 0)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        return if (android.os.Build.VERSION.SDK_INT >= 29) ForegroundInfo(7001, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(7001, n)
    }

    // Expedited work on Android 11 and lower runs as a foreground service and needs this.
    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo()

    companion object {
        const val KEY_LIMIT = "limit"
        private const val BATCH = 20
        private const val PAGE = 60
        private const val MIN_CONFIDENCE = 0.5f

        fun tagKey(name: String, builtin: String?) =
            builtin ?: name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')

        suspend fun record(dao: SiftDao, prefs: Prefs, kind: Int, request: String, reply: AiClient.Completion, messages: Int) {
            val now = System.currentTimeMillis()
            dao.insertLog(AiLogEntity(time = now, model = prefs.aiModel, request = request, response = reply.content, ok = true))
            dao.insertCall(AiCallEntity(time = now, model = prefs.aiModel, kind = kind, promptTokens = reply.promptTokens, completionTokens = reply.completionTokens, messages = messages, ok = true))
        }

        suspend fun recordError(dao: SiftDao, prefs: Prefs, kind: Int, request: String, e: Exception, messages: Int) {
            val now = System.currentTimeMillis()
            dao.insertLog(AiLogEntity(time = now, model = prefs.aiModel, request = request, response = e.message ?: e.javaClass.simpleName, ok = false))
            dao.insertCall(AiCallEntity(time = now, model = prefs.aiModel, kind = kind, promptTokens = 0, completionTokens = 0, messages = messages, ok = false))
        }
    }
}
