package dev.khushal.sift.classify

object Source {
    const val NONE = 0
    const val RULE = 1
    const val OTP = 2
    const val SENDER = 3
    const val CONTACT = 4
    const val HEURISTIC = 5
    const val AI = 6
    const val USER = 7
    const val LEARNED = 8

    fun label(source: Int): String = when (source) {
        RULE -> "your rule"
        OTP -> "OTP detector"
        SENDER -> "sender ID"
        CONTACT -> "a contact or someone you've texted"
        HEURISTIC -> "keywords"
        AI -> "AI"
        USER -> "you"
        LEARNED -> "learned from you"
        else -> "unsorted"
    }
}

object RuleType {
    const val SENDER = 0
    const val KEYWORD = 1
    const val REGEX = 2
}

data class Rule(val type: Int, val pattern: String, val tagId: Long)

/** Database ids of the built-in tags. */
data class BuiltinTags(
    val personal: Long,
    val transactions: Long,
    val otp: Long,
    val updates: Long,
    val promotions: Long,
    val spam: Long,
)

data class Verdict(
    val tagId: Long,
    val confidence: Float,
    val source: Int,
    val needsAi: Boolean,
    val otp: String?,
)

/**
 * The static part of the pipeline. Runs in this order and stops at the first confident answer:
 * your rules → OTP → senders you've re-tagged → contacts → DLT sender suffix + keywords.
 * Anything below [CONFIDENT] is marked [Verdict.needsAi] with a best-guess tag.
 */
class Classifier(
    private val tags: BuiltinTags,
    rules: List<Rule>,
    private val learned: Map<String, Long>,
) {
    private class Compiled(val rule: Rule, val regex: Regex)

    private val compiled: List<Compiled> = rules.mapNotNull { r ->
        val p = r.pattern.trim()
        if (p.isEmpty()) return@mapNotNull null
        val regex = runCatching {
            if (r.type == RuleType.REGEX) Regex(p, RegexOption.IGNORE_CASE)
            else Regex(Regex.escape(p), RegexOption.IGNORE_CASE)
        }.getOrNull() ?: return@mapNotNull null
        Compiled(r, regex)
    }

    /** [knownPerson]: the sender is in your contacts or you've texted them before. */
    fun classify(address: String, body: String, knownPerson: Boolean): Verdict {
        val otp = Signals.otp(body)

        for (c in compiled) {
            val target = if (c.rule.type == RuleType.SENDER) address else body
            if (c.regex.containsMatchIn(target)) return Verdict(c.rule.tagId, 1f, Source.RULE, false, otp)
        }
        if (otp != null) return Verdict(tags.otp, 0.99f, Source.OTP, false, otp)

        learned[Senders.threadKey(address)]?.let { return Verdict(it, 0.95f, Source.LEARNED, false, null) }
        if (knownPerson) return Verdict(tags.personal, 1f, Source.CONTACT, false, null)

        val (tag, confidence, source) = guess(Senders.parse(address), body)
        return Verdict(tag, confidence, source, confidence < CONFIDENT, null)
    }

    private fun guess(sender: SenderId, body: String): Triple<Long, Float, Int> {
        val txn = Signals.isTransaction(body)
        val promo = Signals.promoScore(body)
        val spam = Signals.spamScore(body)

        return when (sender) {
            is SenderId.Alpha -> when (sender.suffix) {
                'P' -> Triple(tags.promotions, 0.95f, Source.SENDER)
                'G' -> Triple(tags.updates, 0.9f, Source.SENDER)
                'T' -> if (txn) Triple(tags.transactions, 0.95f, Source.SENDER)
                       else Triple(tags.updates, 0.85f, Source.SENDER)
                'S' -> when {
                    txn -> Triple(tags.transactions, 0.9f, Source.SENDER)
                    promo >= 2 -> Triple(tags.promotions, 0.8f, Source.SENDER)
                    else -> Triple(tags.updates, 0.8f, Source.SENDER)
                }
                else -> brandGuess(txn, promo, spam)
            }
            is SenderId.ShortCode -> brandGuess(txn, promo, spam)
            is SenderId.Phone -> when {
                spam >= 2 || (spam >= 1 && Signals.hasUrl(body)) -> Triple(tags.spam, 0.85f, Source.HEURISTIC)
                promo >= 3 -> Triple(tags.promotions, 0.8f, Source.HEURISTIC)
                spam == 1 -> Triple(tags.spam, 0.55f, Source.HEURISTIC)
                promo >= 1 && Signals.hasUrl(body) -> Triple(tags.promotions, 0.6f, Source.HEURISTIC)
                else -> Triple(tags.personal, 0.5f, Source.HEURISTIC)
            }
        }
    }

    /** Business sender without a category suffix: decide from the text alone. */
    private fun brandGuess(txn: Boolean, promo: Int, spam: Int): Triple<Long, Float, Int> = when {
        txn && promo <= 1 -> Triple(tags.transactions, 0.85f, Source.HEURISTIC)
        spam >= 2 -> Triple(tags.spam, 0.8f, Source.HEURISTIC)
        promo >= 2 -> Triple(tags.promotions, 0.85f, Source.HEURISTIC)
        promo == 1 -> Triple(tags.promotions, 0.6f, Source.HEURISTIC)
        txn -> Triple(tags.transactions, 0.65f, Source.HEURISTIC)
        else -> Triple(tags.updates, 0.6f, Source.HEURISTIC)
    }

    companion object {
        const val CONFIDENT = 0.75f
    }
}
