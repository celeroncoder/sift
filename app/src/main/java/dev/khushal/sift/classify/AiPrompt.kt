package dev.khushal.sift.classify

import org.json.JSONArray
import org.json.JSONObject

/** Builds the classification request for the hosted model and parses its reply. */
object AiPrompt {
    data class Item(val sender: String, val redactedBody: String)
    data class Example(val sender: String, val redactedBody: String, val tag: String)
    data class Choice(val tag: String, val description: String)
    data class Result(val tag: String, val confidence: Float)

    fun system(choices: List<Choice>): String = buildString {
        appendLine("You sort SMS messages received on a phone in India into exactly one category each.")
        appendLine("Categories:")
        choices.forEach { appendLine("- ${it.tag}: ${it.description}") }
        appendLine()
        appendLine("Private details are replaced with placeholders like <OTP>, <AMT>, <ACCT>, <NUM>, <URL>, <PHONE> (an individual's phone number).")
        appendLine("Sender IDs ending in -P are promotional, -S service, -T transactional, -G government.")
        appendLine("Reply with JSON only, no prose, in this exact shape:")
        append("{\"results\":[{\"i\":0,\"tag\":\"<category>\",\"confidence\":0.0}]}")
    }

    fun user(items: List<Item>, examples: List<Example>): String {
        val root = JSONObject()
        if (examples.isNotEmpty()) {
            root.put("labeled_examples", JSONArray(examples.map {
                JSONObject().put("sender", it.sender).put("text", it.redactedBody).put("tag", it.tag)
            }))
        }
        root.put("messages", JSONArray(items.mapIndexed { i, it ->
            JSONObject().put("i", i).put("sender", it.sender).put("text", it.redactedBody)
        }))
        return root.toString()
    }

    // Bills

    data class BillItem(val sender: String, val received: String, val text: String)
    data class BillResult(val isBill: Boolean, val kind: String?, val due: String?)

    fun billPrompt(today: java.time.LocalDate, items: List<BillItem>): String = buildString {
        appendLine("Each SMS below may remind the recipient to pay or renew something by a date (credit card bill, phone/postpaid bill, prepaid recharge expiry, electricity/water/gas bill, EMI, insurance premium).")
        // Small models get relative dates wrong without explicit anchors.
        val weekday = today.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)
        appendLine("Today is $weekday $today. This month ends ${today.withDayOfMonth(today.lengthOfMonth())}; next month starts ${today.plusMonths(1).withDayOfMonth(1)}.")
        appendLine("Each message has the date it was received; resolve relative dates (\"tomorrow\", \"3rd of next month\", \"in 5 days\") from that received date.")
        appendLine("For each message decide whether it is such a reminder for the recipient's own account, and if so the due or expiry date.")
        appendLine("Marketing that only mentions an offer's validity is not a bill. Amounts and numbers are hidden as placeholders; dates are kept.")
        appendLine("kind is one of: card, phone, recharge, utility, emi, insurance, other. due is YYYY-MM-DD or null when no date is given.")
        appendLine("Reply with JSON only:")
        appendLine("{\"results\":[{\"i\":0,\"bill\":true,\"kind\":\"phone\",\"due\":\"2026-10-28\"}]}")
        appendLine()
        append(JSONObject().put("bill_messages", JSONArray(items.mapIndexed { i, it ->
            JSONObject().put("i", i).put("sender", it.sender).put("received", it.received).put("text", it.text)
        })).toString())
    }

    fun parseBills(content: String, count: Int): Map<Int, BillResult> {
        val arr = jsonObject(content)?.optJSONArray("results") ?: return emptyMap()
        val out = mutableMapOf<Int, BillResult>()
        for (k in 0 until arr.length()) {
            val o = arr.optJSONObject(k) ?: continue
            val i = o.optInt("i", -1)
            if (i !in 0 until count) continue
            val due = o.optString("due").takeIf { Regex("\\d{4}-\\d{2}-\\d{2}").matches(it) }
            out[i] = BillResult(o.optBoolean("bill", false), o.optString("kind").ifBlank { null }, due)
        }
        return out
    }

    // Rules

    data class SenderInfo(val id: String, val count: Int, val tag: String?)
    data class RuleDraft(val type: Int, val pattern: String, val tag: String)
    data class RuleReply(val rules: List<RuleDraft>, val note: String?)

    fun rulePrompt(request: String, tags: List<String>, senders: List<SenderInfo>): String = buildString {
        appendLine("You turn a request into message-sorting rules for an SMS app in India.")
        appendLine("Rule types:")
        appendLine("- sender: matches when the sender ID contains the pattern (case-insensitive). Sender IDs look like HDFCBK, JIOINF, AMAZON.")
        appendLine("- text: matches when the message text contains the phrase (case-insensitive).")
        appendLine("- regex: a Java regular expression matched against the message text.")
        appendLine("Prefer sender rules when the request names companies, using IDs from the sender list when they fit; one rule per sender ID. Use text or regex rules for topics.")
        appendLine("Tags: if the request names a tag, use exactly that name, even when it isn't in the existing list (the app creates it). Otherwise use the existing tag that fits best.")
        appendLine("Existing tags: ${tags.joinToString(", ")}")
        appendLine("Senders on this phone (id · messages · current tag):")
        senders.forEach { appendLine("${it.id} · ${it.count} · ${it.tag ?: "-"}") }
        appendLine()
        appendLine("Reply with JSON only:")
        appendLine("{\"rules\":[{\"type\":\"sender\",\"pattern\":\"JIOINF\",\"tag\":\"Updates\"}],\"note\":\"one short sentence on what these rules do\"}")
        appendLine()
        append(JSONObject().put("request", request).toString())
    }

    fun parseRules(content: String): RuleReply? {
        val json = jsonObject(content) ?: return null
        val arr = json.optJSONArray("rules") ?: return null
        val rules = (0 until arr.length()).mapNotNull { k ->
            val o = arr.optJSONObject(k) ?: return@mapNotNull null
            val type = when (o.optString("type").lowercase()) {
                "sender" -> RuleType.SENDER
                "text", "keyword" -> RuleType.KEYWORD
                "regex" -> RuleType.REGEX
                else -> return@mapNotNull null
            }
            val pattern = o.optString("pattern").trim()
            val tag = o.optString("tag").trim()
            if (pattern.isEmpty() || tag.isEmpty()) return@mapNotNull null
            if (type == RuleType.REGEX && runCatching { Regex(pattern) }.isFailure) return@mapNotNull null
            RuleDraft(type, pattern, tag)
        }
        return RuleReply(rules, json.optString("note").ifBlank { null })
    }

    private fun jsonObject(content: String): JSONObject? {
        val start = content.indexOf('{')
        val end = content.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return runCatching { JSONObject(content.substring(start, end + 1)) }.getOrNull()
    }

    /** Parses the model reply. Unknown tags and out-of-range indexes are dropped. */
    fun parse(content: String, count: Int, allowed: Set<String>): Map<Int, Result> {
        val start = content.indexOf('{')
        val end = content.lastIndexOf('}')
        if (start < 0 || end <= start) return emptyMap()
        val json = runCatching { JSONObject(content.substring(start, end + 1)) }.getOrNull() ?: return emptyMap()
        val arr = json.optJSONArray("results") ?: return emptyMap()
        val out = mutableMapOf<Int, Result>()
        for (k in 0 until arr.length()) {
            val o = arr.optJSONObject(k) ?: continue
            val i = o.optInt("i", -1)
            val tag = o.optString("tag").trim().lowercase()
            if (i !in 0 until count || tag !in allowed) continue
            val conf = o.optDouble("confidence", 0.7).toFloat().coerceIn(0f, 1f)
            out[i] = Result(tag, conf)
        }
        return out
    }
}
