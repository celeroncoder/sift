package dev.khushal.sift.classify

/** Cheap text signals used by the static classifier. All matching is case-insensitive. */
object Signals {
    private val opts = setOf(RegexOption.IGNORE_CASE)

    private val otpContext = Regex(
        "\\b(otp|one[ -]?time|verification|verify|security code|login code|auth(entication)?|passcode|code|pin|password|2fa|token)\\b",
        opts,
    )
    private val otpPatterns = listOf(
        Regex("\\bG-(\\d{4,8})\\b"),
        Regex("(?:otp|code|pin|passcode|password)[^0-9a-z]{0,6}(?:is|:|=|-)?[^0-9]{0,12}?\\b(\\d{4,8})\\b", opts),
        Regex("\\b(\\d{4,8})\\b[^0-9]{0,24}?(?:is|as)\\s+(?:your|the)\\b[^.]{0,40}?(?:otp|code|pin|password)", opts),
    )
    private val anyCode = Regex("(?<![0-9₹]|[0-9][.,])\\b(\\d{4,8})\\b(?![0-9]|[.,][0-9])")
    private val amountBefore = Regex("(rs\\.?|inr|₹|usd|\\$)\\s*$", opts)

    val amount = Regex("(?:rs\\.?|inr|₹)\\s*[0-9][0-9,]*(?:\\.[0-9]+)?", opts)
    val url = Regex("(?:https?://|www\\.)\\S+|\\b[a-z0-9-]+\\.(?:com|in|ly|co|me|io|net|org|app|link|xyz|page)/\\S*", opts)

    private val txnWords = Regex(
        "\\b(debited|credited|debit|credit(ed)? to|a/c|acct|account (no|ending|xx)|txn|transaction|upi|neft|imps|rtgs|withdrawn|withdrawal|spent|purchase|avl\\.? ?bal|available balance|balance|payment of|paid to|received rs|sent rs|refund|emi|statement|due date|bill of)\\b",
        opts,
    )
    private val maskedAccount = Regex("\\b(?:x{2,}|\\*{2,})\\d{3,6}\\b|\\ba/c\\s*(?:no\\.?)?\\s*[x*]*\\d{3,}", opts)

    private val promoWords = listOf(
        "offer", "sale", "discount", "cashback", "% off", "flat ", "limited time", "limited period",
        "hurry", "shop now", "buy now", "order now", "deal", "coupon", "voucher", "promo code", "use code",
        "free", "exclusive", "subscribe", "recharge now", "pre-approved", "preapproved", "loan offer",
        "loan up to", "loan upto", "click", "t&c", "unsubscribe", "reply stop", "sms stop", "best price",
        "lowest price", "last chance", "ends tonight", "ends today", "festive", "new arrivals",
        "upgrade now", "book now", "install now", "download now", "save up to", "save upto", "win ",
    ).map { Regex(Regex.escape(it), opts) }

    private val spamWords = listOf(
        "lottery", "prize", "you have won", "you won", "congratulations", "kyc", "pan card", "pan update",
        "will be blocked", "will be suspended", "has been blocked", "suspended", "verify your account",
        "urgent", "work from home", "part time job", "part-time job", "earn rs", "earn ₹", "daily income",
        "investment", "crypto", "telegram", "whatsapp", "electricity will be disconnected",
        "disconnected tonight", "claim now", "gift card",
    ).map { Regex(Regex.escape(it), opts) }

    /** Returns the one-time code in [body], or null when it isn't an OTP message. */
    fun otp(body: String): String? {
        if (!otpContext.containsMatchIn(body)) return null
        for (p in otpPatterns) {
            p.find(body)?.let { return it.groupValues[1] }
        }
        // Fall back to the first standalone 4–8 digit number that isn't an amount or a year.
        for (m in anyCode.findAll(body)) {
            val code = m.groupValues[1]
            val before = body.substring(0, m.range.first)
            if (amountBefore.containsMatchIn(before)) continue
            if (code.length == 4 && code.startsWith("20")) continue
            return code
        }
        return null
    }

    /** "482913" → "482 913", "12345678" → "1234 5678"; shorter or odd codes stay as they are. */
    fun groupCode(code: String): String = when (code.length) {
        6 -> code.chunked(3).joinToString(" ")
        8 -> code.chunked(4).joinToString(" ")
        else -> code
    }

    fun isTransaction(body: String): Boolean {
        val words = txnWords.findAll(body).count()
        if (words == 0) return false
        return amount.containsMatchIn(body) || maskedAccount.containsMatchIn(body) || words >= 2
    }

    fun promoScore(body: String): Int =
        promoWords.count { it.containsMatchIn(body) } + if (url.containsMatchIn(body)) 1 else 0

    fun spamScore(body: String): Int = spamWords.count { it.containsMatchIn(body) }

    fun hasUrl(body: String): Boolean = url.containsMatchIn(body)
}
