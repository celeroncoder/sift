package dev.khushal.sift.classify

import java.security.MessageDigest

/**
 * Strips private details from a message before it leaves the phone for the AI step.
 * The result keeps enough wording to classify ("Your a/c <ACCT> debited <AMT>") but
 * not the codes, numbers, amounts, links or addresses themselves.
 */
object Redactor {
    private val opts = setOf(RegexOption.IGNORE_CASE)
    private val email = Regex("[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}", opts)
    private val upiId = Regex("\\b[a-z0-9._-]{2,}@[a-z]{2,}\\b", opts)
    private val account = Regex("\\b(?:x{2,}|\\*{2,})[0-9x*]*\\d{2,}\\b|\\b[x*]{1,}\\d{3,6}\\b", opts)
    private val longDigits = Regex("\\+?\\d[\\d\\s-]{1,}\\d")
    private val digit = Regex("\\d")

    /** Like [redact], but dates survive (amounts, codes and numbers still don't). Used to read bill due dates. */
    fun redactKeepingDates(body: String): String {
        val spans = BillParser.dateSpans(body).sortedBy { it.first }
            .fold(mutableListOf<IntRange>()) { acc, r -> if (acc.isNotEmpty() && r.first <= acc.last().last) acc else acc.apply { add(r) } }
        if (spans.isEmpty()) return redact(body)
        val dates = spans.map { body.substring(it) }
        // Swap dates for digit-free tokens, redact, then put them back.
        var s = body
        spans.reversed().forEachIndexed { i, r -> s = s.replaceRange(r, "⟦D${'a' + (spans.size - 1 - i)}⟧") }
        s = redact(s)
        dates.forEachIndexed { i, d -> s = s.replace("⟦D${'a' + i}⟧", d) }
        return s
    }

    fun redact(body: String): String {
        var s = body
        Signals.otp(body)?.let { code -> s = s.replace(code, "<OTP>") }
        s = Signals.url.replace(s, "<URL>")
        s = email.replace(s, "<EMAIL>")
        s = upiId.replace(s, "<UPI>")
        s = Signals.amount.replace(s, "<AMT>")
        s = account.replace(s, "<ACCT>")
        s = longDigits.replace(s) { m -> if (m.value.count(Char::isDigit) >= 3) "<NUM>" else m.value }
        // Any digit left over (single digits, dates like 4/5) becomes 0 so nothing numeric survives.
        s = digit.replace(s, "0")
        return s.trim()
    }

    /** Business sender IDs are kept (they carry the TRAI category); phone numbers are not. */
    fun sender(address: String): String = when (val s = Senders.parse(address)) {
        is SenderId.Phone -> "<PHONE>"
        is SenderId.Alpha -> if ('@' in address) (if (s.brand.startsWith("RCS ")) "<RCS_BUSINESS>" else s.brand) else address.trim()
        else -> address.trim()
    }

    /** Identifies a message "template", so repeats of the same promo share one AI result. */
    fun templateKey(senderKey: String, body: String): String {
        val normalized = redact(body).lowercase().replace(Regex("\\s+"), " ")
        val bytes = MessageDigest.getInstance("SHA-256").digest("$senderKey|$normalized".toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }.take(32)
    }
}
