package dev.khushal.sift

import dev.khushal.sift.classify.AiPrompt
import dev.khushal.sift.classify.TxnKind
import dev.khushal.sift.data.AiCallEntity
import dev.khushal.sift.data.AiKind
import dev.khushal.sift.data.AiLogEntity
import dev.khushal.sift.data.TxnEntity
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

private val zone get() = ZoneId.systemDefault()

fun YearMonth.startMs(): Long = atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
fun YearMonth.endMs(): Long = plusMonths(1).startMs()
fun Long.localDate(): LocalDate = Instant.ofEpochMilli(this).atZone(zone).toLocalDate()

data class Party(val name: String, val amount: Double, val count: Int)
data class AccountTotal(val label: String, val spent: Double, val received: Double)

data class MoneySummary(
    val month: YearMonth,
    val spent: Double,
    val received: Double,
    val count: Int,
    val prevSpent: Double,
    val prevReceived: Double,
    /** Spend per day of the month, index 0 = the 1st. */
    val daily: List<Double>,
    val merchants: List<Party>,
    val accounts: List<AccountTotal>,
    val modes: List<Party>,
    val txns: List<TxnEntity>,
    val cardPayments: Double,
    val biggest: TxnEntity?,
) {
    val net get() = received - spent
}

object Insights {
    /**
     * The same payment often arrives twice (bank SMS + UPI app SMS). Keep the first of
     * any same-amount, same-direction pair within five minutes.
     */
    fun dedupe(txns: List<TxnEntity>): List<TxnEntity> {
        val kept = ArrayList<TxnEntity>()
        for (t in txns.sortedBy { it.date }) {
            val dup = kept.asReversed().takeWhile { t.date - it.date < 5 * 60_000 }
                .any { it.amount == t.amount && it.credit == t.credit && it.threadKey != t.threadKey }
            if (!dup) kept += t
        }
        return kept
    }

    fun money(month: YearMonth, current: List<TxnEntity>, previous: List<TxnEntity>, senderNames: Map<String, String>): MoneySummary {
        val txns = dedupe(current)
        val counted = txns.filter { !TxnKind.excluded(it.kind) }
        val spends = counted.filter { !it.credit }
        val credits = counted.filter { it.credit }
        val daily = MutableList(month.lengthOfMonth()) { 0.0 }
        spends.forEach { daily[it.date.localDate().dayOfMonth - 1] += it.amount }

        fun account(t: TxnEntity): String {
            val bank = senderNames[t.threadKey] ?: t.threadKey.substringAfter(':')
            return if (t.account != null) "$bank ••${t.account.takeLast(4)}" else bank
        }

        val prev = dedupe(previous).filter { !TxnKind.excluded(it.kind) }
        return MoneySummary(
            month = month,
            spent = spends.sumOf { it.amount },
            received = credits.sumOf { it.amount },
            count = counted.size,
            prevSpent = prev.filter { !it.credit }.sumOf { it.amount },
            prevReceived = prev.filter { it.credit }.sumOf { it.amount },
            daily = daily,
            merchants = spends.groupBy { it.counterparty ?: senderNames[it.threadKey] ?: "Other" }
                .map { (k, v) -> Party(k, v.sumOf { it.amount }, v.size) }.sortedByDescending { it.amount }.take(6),
            accounts = counted.groupBy(::account)
                .map { (k, v) -> AccountTotal(k, v.filter { !it.credit }.sumOf { it.amount }, v.filter { it.credit }.sumOf { it.amount }) }
                .sortedByDescending { it.spent + it.received },
            modes = spends.groupBy { it.mode ?: "Other" }
                .map { (k, v) -> Party(k, v.sumOf { it.amount }, v.size) }.sortedByDescending { it.amount },
            txns = txns.sortedByDescending { it.date },
            cardPayments = txns.filter { TxnKind.excluded(it.kind) }.sumOf { it.amount },
            biggest = spends.maxByOrNull { it.amount },
        )
    }

    data class Usage(
        val requests: Int,
        val errors: Int,
        val promptTokens: Int,
        val completionTokens: Int,
        val sorted: Int,
        val cacheHits: Int,
        val billsRead: Int,
        val rulesDrafted: Int,
        /** Requests per day for the last 30 days, oldest first. */
        val perDay: List<Int>,
        val todayRequests: Int,
    )

    fun usage(calls: List<AiCallEntity>, monthStart: Long, today: LocalDate): Usage {
        val month = calls.filter { it.time >= monthStart }
        val requests = month.filter { it.kind != AiKind.CACHE }
        val days = (29 downTo 0).map { today.minusDays(it.toLong()) }
        val byDay = calls.filter { it.kind != AiKind.CACHE }.groupingBy { it.time.localDate() }.eachCount()
        return Usage(
            requests = requests.size,
            errors = requests.count { !it.ok },
            promptTokens = requests.sumOf { it.promptTokens },
            completionTokens = requests.sumOf { it.completionTokens },
            sorted = month.filter { it.kind == AiKind.SORT && it.ok }.sumOf { it.messages },
            cacheHits = month.filter { it.kind == AiKind.CACHE }.sumOf { it.messages },
            billsRead = month.filter { it.kind == AiKind.BILL && it.ok }.sumOf { it.messages },
            rulesDrafted = month.count { it.kind == AiKind.RULE && it.ok },
            perDay = days.map { byDay[it] ?: 0 },
            todayRequests = byDay[today] ?: 0,
        )
    }

    data class SentItem(val text: String, val result: String?, val time: Long, val ok: Boolean, val bill: Boolean)
    data class SenderGroup(val sender: String, val items: List<SentItem>) {
        val lastTime get() = items.maxOf { it.time }
    }
    data class SentSummary(val groups: List<SenderGroup>, val messages: Int, val requests: Int, val rules: List<AiLogEntity>)

    /** Reads the request log back into "who was sent, and what came back", grouped by sender. */
    fun sent(log: List<AiLogEntity>, tagNames: Map<String, String>): SentSummary {
        val bySender = LinkedHashMap<String, MutableList<SentItem>>()
        val rules = ArrayList<AiLogEntity>()
        var requests = 0
        for (e in log) {
            val json = runCatching { JSONObject(e.request) }.getOrNull()
            val isBill = json?.has("bill_messages") == true
            val arr = json?.optJSONArray(if (isBill) "bill_messages" else "messages")
            if (arr == null) {
                if (json == null) rules += e // rule requests are logged as the plain sentence you typed
                continue
            }
            requests++
            val results: Map<Int, String> = if (!e.ok) emptyMap() else if (isBill) {
                AiPrompt.parseBills(e.response, arr.length()).mapValues { (_, r) -> if (r.isBill && r.due != null) "Bill due ${r.due}" else "Not a bill" }
            } else {
                AiPrompt.parse(e.response, arr.length(), tagNames.keys).mapValues { (_, r) -> tagNames[r.tag] ?: r.tag }
            }
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                bySender.getOrPut(o.optString("sender")) { ArrayList() } +=
                    SentItem(o.optString("text"), results[i], e.time, e.ok, isBill)
            }
        }
        val groups = bySender.map { (s, items) -> SenderGroup(s, items.sortedByDescending { it.time }) }
            .sortedWith(compareByDescending<SenderGroup> { it.items.size }.thenByDescending { it.lastTime })
        return SentSummary(groups, groups.sumOf { it.items.size }, requests, rules)
    }

    fun senderLabel(raw: String): String = when (raw) {
        "<PHONE>" -> "People (numbers hidden)"
        "<RCS_BUSINESS>" -> "Business chats"
        else -> raw
    }
}
