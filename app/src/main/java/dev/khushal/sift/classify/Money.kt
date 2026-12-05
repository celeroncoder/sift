package dev.khushal.sift.classify

object TxnKind {
    const val SPEND = 0
    const val INCOME = 1
    /** Paying off a credit card: a transfer between your own accounts, left out of totals. */
    const val CARD_PAYMENT = 2
    const val REFUND = 3
    /** A biller confirming your payment ("payment of Rs 599 received, thank you"); the debit is counted elsewhere. */
    const val BILL_PAYMENT = 4

    fun excluded(kind: Int) = kind == CARD_PAYMENT || kind == BILL_PAYMENT
}

data class Txn(
    val amount: Double,
    val credit: Boolean,
    val kind: Int,
    val counterparty: String?,
    /** Last digits of the account or card, e.g. "4521". */
    val account: String?,
    val mode: String?,
    val balance: Double?,
)

/** Reads a bank / card / UPI SMS into a [Txn]. Returns null for anything that isn't a completed transaction. */
object TxnParser {
    private val o = setOf(RegexOption.IGNORE_CASE)
    private val amountRe = Regex("(?:rs\\.?|inr|₹)\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)", o)
    private val balanceBefore = Regex("(?:bal(?:ance)?|limit|avl|available)[^0-9]{0,24}$", o)

    private val debitWords = Regex("\\b(debited|debit(?:ed)? (?:of|for|by)|spent|withdrawn|withdrawal|paid|sent|purchase(?:d)?|transferred to|deducted|charged)\\b", o)
    private val creditWords = Regex("\\b(credited|received|deposited|refund(?:ed)?|reversed|reversal|cashback of|added to)\\b", o)
    private val notDone = Regex(
        "\\b(e-?bill|statement|payable|has been sent|sent to your (?:registered )?(?:e-?mail|mobile)|when you (?:spend|pay|shop)|get (?:rs|inr|₹|flat|up ?to|\\d)|earn (?:up ?to|rs|inr|₹|\\d)|due|will be (?:auto[- ]?)?(?:debited|charged|deducted)|requested|request(?:ing)? (?:money|rs|inr)|collect request|failed|declined|unsuccessful|insufficient|otp|scheduled|auto-?pay (?:set|registered)|mandate|pre-?approved|offer|eligible|limit (?:increased|enhanced))\\b",
        o,
    )
    private val cardPayment = Regex("(payment|pymt|pmt).{0,50}?(received|credited).{0,40}?card|card.{0,60}?(payment|pymt|pmt).{0,30}?(received|credited|successful)|thank you for (?:the )?payment.{0,40}?card", o)

    private val billPaid = Regex("payment.{0,50}?(received|successful)|thank you for (?:the |your )?payment|bill (?:is )?paid|recharge (?:is )?successful", o)
    private val ownAccountCredit = Regex("credited to (?:your )?(?:a/?c|acct|account)|(?:a/?c|acct|account)\\s*(?:no\\.?)?\\s*[x*]*\\d{3,}\\s*(?:is |has been )?credited", o)

    private val accountRe = listOf(
        Regex("(?:a/?c|acct|account)(?:\\s*(?:no\\.?|number|ending(?: in| with)?))?\\s*[:\\-]?\\s*[x*]*(\\d{3,6})\\b", o),
        Regex("card(?:\\s*(?:no\\.?|number|ending(?: in| with)?))?\\s*[:\\-]?\\s*[x*]+(\\d{4})\\b", o),
        Regex("card ending(?: in| with)?\\s*(\\d{4})\\b", o),
        Regex("\\b[x*]{2,}(\\d{3,6})\\b", o),
    )
    private val counterpartyRe = listOf(
        Regex("\\b(?:to|towards)\\s+vpa\\s+([a-z0-9._-]+)@", o),
        Regex("\\bfrom\\s+vpa\\s+([a-z0-9._-]+)@", o),
        Regex("\\binfo[:\\s-]+(?:upi[/-])?([a-z][a-z0-9 &.'*-]{2,28})", o),
        Regex("\\b(?:at|@)\\s+([a-z0-9][a-z0-9 &.'*_-]{1,30}?)(?=\\s+on\\b|\\s+via\\b|\\s+for\\b|\\s+ref|\\s+txn|\\s*[.,;]|\\s+avl|\\s+using|$)", o),
        Regex("\\b(?:to|paid to|sent to|transferred to)\\s+([a-z][a-z0-9 &.'_-]{1,30}?)(?=\\s+on\\b|\\s+via\\b|\\s+from\\b|\\s+ref|\\s+upi|\\s+txn|\\s*[.,;(]|\\s+avl|$)", o),
        Regex("\\bby\\s+(?:neft|imps|rtgs|upi)?[-\\s]*([a-z][a-z0-9 &.'_-]{2,30}?)(?=\\s+on\\b|\\s+ref|\\s*[.,;(]|\\s+avl|$)", o),
        Regex("\\bfrom\\s+([a-z][a-z0-9 &.'_-]{1,30}?)(?=\\s+on\\b|\\s+via\\b|\\s+ref|\\s*[.,;(]|\\s+avl|$)", o),
    )
    private val junkParty = Regex("^(your|you|a/?c|acct|account|card|the|rs|inr|bank|upi|ref|vpa|mobile|xx+\\d*)\\b", o)

    fun parse(body: String): Txn? {
        if (body.length > 600) return null
        if (notDone.containsMatchIn(body) || Signals.otp(body) != null) return null

        val amounts = amountRe.findAll(body).toList()
        val main = amounts.firstOrNull { !balanceBefore.containsMatchIn(body.substring(0, it.range.first)) } ?: return null
        val amount = main.groupValues[1].replace(",", "").toDoubleOrNull()?.takeIf { it > 0 } ?: return null
        val balance = amounts.firstOrNull { it != main && balanceBefore.containsMatchIn(body.substring(0, it.range.first)) }
            ?.groupValues?.get(1)?.replace(",", "")?.toDoubleOrNull()

        val d = debitWords.find(body)?.range?.first
        val c = creditWords.find(body)?.range?.first
        val credit = when {
            d == null && c == null -> return null
            d == null -> true
            c == null -> false
            else -> c < d
        }

        val kind = when {
            cardPayment.containsMatchIn(body) -> TxnKind.CARD_PAYMENT
            credit && billPaid.containsMatchIn(body) && !ownAccountCredit.containsMatchIn(body) -> TxnKind.BILL_PAYMENT
            credit && Regex("refund|reversed|reversal|cashback", o).containsMatchIn(body) -> TxnKind.REFUND
            credit -> TxnKind.INCOME
            else -> TxnKind.SPEND
        }

        return Txn(
            amount = amount,
            credit = credit,
            kind = kind,
            counterparty = counterparty(body, credit),
            account = accountRe.firstNotNullOfOrNull { it.find(body)?.groupValues?.get(1) },
            mode = mode(body),
            balance = balance,
        )
    }

    private fun counterparty(body: String, credit: Boolean): String? {
        // "to X" names the payee of a debit; "from/by X" names the payer of a credit.
        val order = if (credit) counterpartyRe.filterIndexed { i, _ -> i != 0 && i != 4 } + counterpartyRe[0]
        else counterpartyRe.filterIndexed { i, _ -> i != 1 && i != 5 && i != 6 }
        for (re in order) {
            val raw = re.find(body)?.groupValues?.get(1)?.trim()?.trimEnd('.', '-', '*') ?: continue
            if (raw.length < 2 || junkParty.containsMatchIn(raw) || raw.any(Char::isDigit) && raw.count(Char::isDigit) > 4) continue
            return prettify(raw)
        }
        return null
    }

    fun prettify(raw: String): String {
        val s = raw.replace(Regex("[._-]+"), " ").replace(Regex("\\s+"), " ").trim()
        return s.split(' ').joinToString(" ") { w ->
            if (w.length <= 3 && w.all(Char::isUpperCase)) w else w.lowercase().replaceFirstChar(Char::uppercase)
        }
    }

    private fun mode(body: String): String? {
        val b = body.lowercase()
        return when {
            "upi" in b || "vpa" in b -> "UPI"
            Regex("\\bneft\\b").containsMatchIn(b) -> "NEFT"
            Regex("\\bimps\\b").containsMatchIn(b) -> "IMPS"
            Regex("\\brtgs\\b").containsMatchIn(b) -> "RTGS"
            "atm" in b || "withdrawn" in b -> "ATM"
            "card" in b -> "Card"
            "netbanking" in b || "net banking" in b -> "NetBanking"
            else -> null
        }
    }
}
