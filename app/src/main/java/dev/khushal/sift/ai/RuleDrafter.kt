package dev.khushal.sift.ai

import android.content.Context
import dev.khushal.sift.classify.AiPrompt
import dev.khushal.sift.data.AiKind
import dev.khushal.sift.data.Prefs
import dev.khushal.sift.data.SiftDb
import dev.khushal.sift.ingest.Activity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Turns "anything from Jio about recharges goes to Updates" into editable rules.
 * Only your request, tag names and business sender IDs are sent; no message text.
 */
object RuleDrafter {
    suspend fun draft(context: Context, request: String): Result<AiPrompt.RuleReply> = withContext(Dispatchers.IO) {
        val prefs = Prefs(context)
        val key = prefs.apiKey ?: return@withContext Result.failure(IllegalStateException("Add an NVIDIA API key in Settings first."))
        val dao = SiftDb.get(context).dao()
        val tags = dao.tags()
        val tagName = tags.associate { it.id to it.name }
        val senders = dao.topBusinessSenders(120).map { AiPrompt.SenderInfo(it.displayName, it.count, it.tagId?.let(tagName::get)) }
        val prompt = AiPrompt.rulePrompt(request, tags.map { it.name }, senders)
        val trace = dev.khushal.sift.CrashReports.aiJob("rule")
        try { Activity.track(Activity.RULE, "Drafting your rule") {
            try {
                val reply = AiClient.withFallback(prefs, key) { it.completePrompt(prompt) }
                AiWorker.record(dao, prefs, AiKind.RULE, request, reply, 0)
                AiPrompt.parseRules(reply.content)?.takeIf { it.rules.isNotEmpty() }
                    ?.let { Result.success(it) }
                    ?: Result.failure(IllegalStateException("Couldn't turn that into a rule. Try naming the sender or the words to look for."))
            } catch (e: Exception) {
                AiWorker.recordError(dao, prefs, AiKind.RULE, request, e, 0)
                Result.failure(IllegalStateException(AiClient.explain(e)))
            }
        } } finally { trace.finish() }
    }
}
