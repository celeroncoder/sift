package dev.khushal.sift.classify

/** What kind of sender an SMS address is. */
sealed interface SenderId {
    /** A normal phone number. [digits] keeps the country code when present. */
    data class Phone(val digits: String) : SenderId

    /** A short code such as 57575. */
    data class ShortCode(val code: String) : SenderId

    /**
     * An alphanumeric sender ID. Indian DLT headers look like `VM-HDFCBK-S`:
     * a two-letter operator/circle prefix, the brand header, and a TRAI category suffix.
     */
    data class Alpha(val brand: String, val suffix: Char?) : SenderId
}

object Senders {
    private val dltHeader = Regex("^[A-Z]{2}-([A-Z0-9]{3,9})(?:-([PSTG]))?$")
    // RCS business chats (Google RBM), stored by Google Messages like MMS: "ajio_fbngmv3q_agent@rbm.goog".
    private val rbmAgent = Regex("^(.+?)_[a-z0-9]+_agent@rbm\\.goog$", RegexOption.IGNORE_CASE)
    private val rcsBot = Regex("@bot\\.rcs\\.google\\.com$", RegexOption.IGNORE_CASE)
    private val phoneChars = Regex("^[+0-9()\\-\\s.]+$")

    fun parse(address: String): SenderId {
        rbmAgent.matchEntire(address.trim())?.let { m ->
            return SenderId.Alpha(m.groupValues[1].uppercase().replace(Regex("[^A-Z0-9]+"), " ").trim(), null)
        }
        if (rcsBot.containsMatchIn(address)) {
            // Opaque bot id with no brand in it; keep each bot as its own conversation.
            return SenderId.Alpha("RCS " + address.substringBefore('@').filter(Char::isLetterOrDigit).take(6).uppercase(), null)
        }
        val a = address.trim().uppercase()
        dltHeader.matchEntire(a)?.let { m ->
            return SenderId.Alpha(m.groupValues[1], m.groupValues[2].firstOrNull())
        }
        if (phoneChars.matches(a)) {
            val digits = a.filter(Char::isDigit)
            if (digits.isNotEmpty()) {
                return if (digits.length <= 6) SenderId.ShortCode(digits) else SenderId.Phone(digits)
            }
        }
        val brand = a.replace(Regex("[^A-Z0-9]"), "").ifEmpty { a }
        return SenderId.Alpha(brand, null)
    }

    /**
     * Groups messages into one conversation per sender. The operator prefix of a DLT
     * header changes by circle (VM-, AD-, JD-...), so only the brand is kept; phone
     * numbers are compared on their last 10 digits so +91 and local forms match.
     */
    fun threadKey(address: String): String = when (val s = parse(address)) {
        is SenderId.Phone -> "p:" + s.digits.takeLast(10)
        is SenderId.ShortCode -> "s:" + s.code
        is SenderId.Alpha -> "a:" + s.brand.replace(" ", "")
    }

    fun displayName(address: String): String = when (val s = parse(address)) {
        is SenderId.Alpha -> if (s.brand.startsWith("RCS ")) "Business chat" else s.brand
        is SenderId.ShortCode -> s.code
        is SenderId.Phone -> formatPhone(s.digits, address.trim().startsWith("+"))
    }

    /** "+919876543210" → "+91 98765 43210"; other numbers are grouped loosely. */
    fun formatPhone(digits: String, plus: Boolean): String = when {
        digits.length == 12 && digits.startsWith("91") -> "+91 ${digits.substring(2, 7)} ${digits.substring(7)}"
        digits.length == 10 && !plus -> "${digits.substring(0, 5)} ${digits.substring(5)}"
        else -> (if (plus) "+" else "") + digits
    }

    /** Key used to match a phone number against the contacts list. */
    fun phoneKey(number: String): String? {
        val digits = number.filter(Char::isDigit)
        return if (digits.length >= 7) digits.takeLast(10) else null
    }
}
