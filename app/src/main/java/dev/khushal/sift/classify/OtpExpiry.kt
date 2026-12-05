package dev.khushal.sift.classify

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * When a one-time code stops working, read from the message: "valid for 10 mins", "expires in
 * 2 minutes", "valid till 10:45 PM", "within 30 seconds", "for the next 1 hour". Messages that
 * don't say get [DEFAULT_MINUTES]. Everything is capped at a day.
 */
object OtpExpiry {
    const val DEFAULT_MINUTES = 10L
    private const val MAX_MS = 24 * 3_600_000L
    private val o = setOf(RegexOption.IGNORE_CASE)

    private const val UNIT = "(sec(?:ond)?s?|min(?:ute)?s?|mins?|hrs?|hours?)"
    // "valid for 10 mins", "expires in 2 minutes", "within 30 seconds", "for the next 1 hour", "10 min validity"
    private val duration = listOf(
        Regex("(?:valid|validity|expires?|expiring|expiry|active|usable)[^0-9.]{0,24}?(?:for|in|within|after|of)?\\s*(?:the\\s+next\\s+)?(\\d{1,3})\\s*$UNIT\\b", o),
        Regex("\\b(?:within|in the next|for the next|next)\\s+(\\d{1,3})\\s*$UNIT\\b", o),
        Regex("\\b(\\d{1,3})\\s*$UNIT\\s*(?:validity|valid)\\b", o),
    )
    // "valid till 10:45 PM", "valid until 22:45", "expires at 10.45am", "valid upto 24-10-2026 10:45"
    private val clock = Regex(
        "(?:valid|expires?|expiry|active)[^0-9]{0,20}?(?:till|until|upto|up to|at|by|before)\\s*(?:(\\d{1,2})[-/.](\\d{1,2})[-/.](\\d{2,4})\\s*,?\\s*)?(\\d{1,2})[:.](\\d{2})(?:[:.]\\d{2})?\\s*(am|pm|a\\.m\\.|p\\.m\\.)?",
        o,
    )

    /** Epoch millis at which the code in [body], received at [receivedMs], expires. */
    fun expiresAt(body: String, receivedMs: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        for (re in duration) {
            val m = re.find(body) ?: continue
            val n = m.groupValues[1].toLongOrNull() ?: continue
            val unit = m.groupValues[2].lowercase()
            val ms = when {
                unit.startsWith("s") -> n * 1_000
                unit.startsWith("h") -> n * 3_600_000
                else -> n * 60_000
            }
            if (ms > 0) return receivedMs + ms.coerceAtMost(MAX_MS)
        }
        clock.find(body)?.let { m ->
            var h = m.groupValues[4].toInt()
            val min = m.groupValues[5].toInt()
            val ampm = m.groupValues[6].lowercase()
            if (ampm.startsWith("p") && h < 12) h += 12
            if (ampm.startsWith("a") && h == 12) h = 0
            if (h in 0..23 && min in 0..59) {
                val received = Instant.ofEpochMilli(receivedMs).atZone(zone)
                val day = if (m.groupValues[1].isNotEmpty()) runCatching {
                    val y = m.groupValues[3].toInt().let { if (it < 100) 2000 + it else it }
                    LocalDate.of(y, m.groupValues[2].toInt(), m.groupValues[1].toInt())
                }.getOrNull() else null
                var at = (day ?: received.toLocalDate()).atTime(LocalTime.of(h, min)).atZone(zone)
                // A bare time earlier than the message means the next day (e.g. sent 23:58, valid till 00:08).
                if (day == null && at.isBefore(received)) at = at.plusDays(1)
                val ms = at.toInstant().toEpochMilli()
                if (ms > receivedMs) return minOf(ms, receivedMs + MAX_MS)
            }
        }
        return receivedMs + DEFAULT_MINUTES * 60_000
    }
}
