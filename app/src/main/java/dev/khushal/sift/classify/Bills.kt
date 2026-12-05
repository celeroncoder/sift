package dev.khushal.sift.classify

import java.time.LocalDate
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale

object BillKind {
    const val CARD = 0
    const val PHONE = 1
    const val RECHARGE = 2
    const val UTILITY = 3
    const val EMI = 4
    const val INSURANCE = 5
    const val OTHER = 6

    fun label(kind: Int) = when (kind) {
        CARD -> "Credit card bill"
        PHONE -> "Phone bill"
        RECHARGE -> "Recharge"
        UTILITY -> "Utility bill"
        EMI -> "EMI"
        INSURANCE -> "Insurance premium"
        else -> "Bill"
    }

    fun key(kind: Int) = when (kind) {
        CARD -> "card"; PHONE -> "phone"; RECHARGE -> "recharge"; UTILITY -> "utility"
        EMI -> "emi"; INSURANCE -> "insurance"; else -> "other"
    }

    fun fromKey(key: String?) = when (key?.lowercase()) {
        "card" -> CARD; "phone" -> PHONE; "recharge" -> RECHARGE; "utility" -> UTILITY
        "emi" -> EMI; "insurance" -> INSURANCE; else -> OTHER
    }
}

data class Bill(val kind: Int, val amount: Double?, val due: LocalDate?)

/** Finds bills, dues and expiries in an SMS: "Total amt due Rs 12,340 by 28-Oct", "plan expires on 30/10/2026"... */
object BillParser {
    private val o = setOf(RegexOption.IGNORE_CASE)
    private val dueWords = Regex("\\b(due|payable|pay by|pay before|last date|overdue|expir(?:e|es|ed|ing|y)|validity|valid till|will be deactivated|services? (?:will )?stop|bill (?:of|amount|amt|for|is)|bill generated|statement (?:generated|is ready))", o)
    private val paidWords = Regex("\\b(payment (?:of [^.]{0,30})?(?:is )?(?:received|successful|credited)|paid successfully|recharge (?:is )?successful|successfully recharged|thank you for (?:the |your )?payment|thank you for paying|paid towards|we have received (?:your )?payment|bill paid)\\b", o)
    // A due date only counts when it follows one of these.
    private val dueAnchor = Regex("\\b(due(?: date)?|pay(?:able)?(?: on or)? (?:by|before|on)|payment due(?: date)?|last date|expir(?:e|es|ed|ing|y)(?: date)?|valid (?:till|until|upto)|will be (?:deactivated|disconnected|suspended|barred))\\b", o)
    private val ownership = Regex("\\b(?:your|ur|a/c|acct|account|policy|loan|ca no|consumer no|connection)\\b|card\\s*(?:no|ending|[x*]+\\d)", o)
    private val strongOwnership = Regex("\\byour (?:\\w+ ){0,3}(?:plan|bill|card|policy|loan|emi|number|account|connection|subscription|pack|premium|dues?)\\b", o)
    private val offerWords = Regex("\\b(offer|cashback|discount|% off|win|apply (?:now|before)|pre-?approved|no cost emi|emi (?:starting|from)|starting at|exclusive|save \\d|deal|shop now|book (?:your|now|before)|t&c)", o)
    private val neverBills = Regex("\\b(otp|one time password|link (?:will |is )?(?:expire|valid)|code (?:will )?expire|valid for \\d+ ?min|voucher|coupon|reward points?|points (?:will )?expire|delivered by|delivery|order|kyc)\\b", o)
    private val amountRe = Regex("(?:rs\\.?|inr|₹)\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)", o)
    private val totalDue = Regex("(?:total|tot)\\.?\\s*(?:amt|amount)?\\.?\\s*(?:due|payable)[^0-9₹]{0,12}(?:rs\\.?|inr|₹)\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)", o)
    private val minDue = Regex("min(?:imum)?\\.?\\s*(?:amt|amount)?\\.?\\s*due", o)

    private const val MON = "(jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*"
    private val dmyNum = Regex("\\b(\\d{1,2})[-/.](\\d{1,2})[-/.](\\d{2,4})\\b")
    private val dMonY = Regex("\\b(\\d{1,2})(?:st|nd|rd|th)?[-\\s/.,]*$MON[-\\s/.,']*(\\d{2,4})?\\b", o)
    private val monDY = Regex("\\b$MON[-\\s/.]*(\\d{1,2})(?:st|nd|rd|th)?(?:[,\\s]+(\\d{4}))?\\b", o)
    private val ymd = Regex("\\b(20\\d{2})-(\\d{2})-(\\d{2})\\b")
    private val relative = Regex("\\b(today|tonight|tomorrow|in (\\d{1,2}) days?)\\b", o)
    // "3rd of next month", "end of this month"
    private val ofMonth = Regex("\\b(?:(\\d{1,2})(?:st|nd|rd|th)?|(end)) of (this|the current|next|the coming|the next) month\\b", o)

    /** Where dates appear in [body], so redaction can leave them readable for the AI bill step. */
    fun dateSpans(body: String): List<IntRange> =
        listOf(ymd, dmyNum, dMonY, monDY).flatMap { re -> re.findAll(body).map { it.range } }

    fun isPaymentConfirmation(body: String) = paidWords.containsMatchIn(body)

    /** Bill-like wording, used to decide whether the AI should take a look when [parse] finds no date. */
    fun looksLikeBill(body: String) = dueWords.containsMatchIn(body) && !isPaymentConfirmation(body)

    fun parse(body: String, received: LocalDate): Bill? {
        if (!looksLikeBill(body) || Signals.otp(body) != null) return null
        if (neverBills.containsMatchIn(body) || !ownership.containsMatchIn(body)) return null
        // Marketing that mentions a validity date isn't a reminder about *your* plan.
        if (offerWords.containsMatchIn(body) && !strongOwnership.containsMatchIn(body)) return null
        val due = anchoredDate(body, received) ?: return null
        if (due.isBefore(received.minusDays(1)) && !Regex("expired|overdue", o).containsMatchIn(body)) return null
        return Bill(kind(body), amount(body), due)
    }

    fun kind(body: String): Int {
        val b = body.lowercase()
        return when {
            Regex("credit card|card ending|card no|card xx|statement|\\bcc\\b").containsMatchIn(b) -> BillKind.CARD
            Regex("recharge|validity|plan (?:has )?expir|pack (?:has )?expir|plan (?:will )?expire|prepaid").containsMatchIn(b) -> BillKind.RECHARGE
            Regex("postpaid|mobile bill|broadband|fiber|fibre|airtel|jio|\\bvi\\b|vodafone|bsnl|dth|landline").containsMatchIn(b) -> BillKind.PHONE
            Regex("electricity|power|bescom|tneb|msedcl|bses|tata power|adani|water|gas|piped|lpg|cylinder").containsMatchIn(b) -> BillKind.UTILITY
            Regex("\\bemi\\b|loan").containsMatchIn(b) -> BillKind.EMI
            Regex("premium|policy|insurance").containsMatchIn(b) -> BillKind.INSURANCE
            else -> BillKind.OTHER
        }
    }

    fun amount(body: String): Double? {
        totalDue.find(body)?.let { return it.groupValues[1].replace(",", "").toDoubleOrNull() }
        val amounts = amountRe.findAll(body).toList()
        if (amounts.isEmpty()) return null
        // Skip a "minimum amount due" when a second figure exists.
        val pick = if (amounts.size > 1 && minDue.containsMatchIn(body.substring(0, amounts[0].range.first))) amounts[1] else amounts[0]
        return pick.groupValues[1].replace(",", "").toDoubleOrNull()
    }

    /** The first date that directly follows a due/expiry phrase ("due on 27-Oct", "expires tomorrow"). */
    fun anchoredDate(body: String, received: LocalDate): LocalDate? {
        for (m in dueAnchor.findAll(body)) {
            val window = body.substring(m.range.last + 1).take(48)
            findDate(window, received)?.let { return it }
        }
        return null
    }

    fun date(body: String, received: LocalDate): LocalDate? {
        // Prefer a date that follows the due/expiry wording.
        val anchor = dueWords.find(body)?.range?.first ?: 0
        val tail = body.substring(anchor)
        return findDate(tail, received) ?: findDate(body, received)
    }

    private fun findDate(s: String, received: LocalDate): LocalDate? {
        ofMonth.find(s)?.let { m ->
            val month = if (m.groupValues[3].lowercase().let { "next" in it || "coming" in it }) received.plusMonths(1) else received
            return if (m.groupValues[2].isNotEmpty()) month.withDayOfMonth(month.lengthOfMonth())
            else runCatching { month.withDayOfMonth(m.groupValues[1].toInt()) }.getOrNull()
        }
        relative.find(s)?.let { m ->
            return when {
                m.groupValues[2].isNotEmpty() -> received.plusDays(m.groupValues[2].toLong())
                m.groupValues[1].lowercase() == "tomorrow" -> received.plusDays(1)
                else -> received
            }
        }
        ymd.find(s)?.let { m -> return safe(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()) }
        dmyNum.find(s)?.let { m ->
            val y = year(m.groupValues[3])
            return safe(y, m.groupValues[2].toInt(), m.groupValues[1].toInt())
        }
        dMonY.find(s)?.let { m ->
            val month = month(m.groupValues[2]) ?: return@let
            val day = m.groupValues[1].toInt()
            return if (m.groupValues[3].isNotEmpty()) safe(year(m.groupValues[3]), month, day) else nearest(received, month, day)
        }
        monDY.find(s)?.let { m ->
            val month = month(m.groupValues[1]) ?: return@let
            val day = m.groupValues[2].toInt()
            return if (m.groupValues[3].isNotEmpty()) safe(m.groupValues[3].toInt(), month, day) else nearest(received, month, day)
        }
        return null
    }

    private fun year(s: String) = s.toInt().let { if (it < 100) 2000 + it else it }

    private fun month(s: String): Int? = Month.entries.firstOrNull {
        s.lowercase().startsWith(it.getDisplayName(TextStyle.SHORT, Locale.ENGLISH).lowercase())
    }?.value

    /** A date without a year means the next occurrence, give or take a few weeks for "expired on". */
    private fun nearest(received: LocalDate, month: Int, day: Int): LocalDate? {
        val thisYear = safe(received.year, month, day) ?: return null
        return if (thisYear.isBefore(received.minusMonths(2))) safe(received.year + 1, month, day) else thisYear
    }

    private fun safe(y: Int, m: Int, d: Int): LocalDate? =
        if (y in 2000..2100) runCatching { LocalDate.of(y, m, d) }.getOrNull() else null
}
