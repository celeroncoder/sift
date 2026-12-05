package dev.khushal.sift.classify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiPromptExtraTest {
    @Test fun keepsDatesButNotAmounts() {
        val r = Redactor.redactKeepingDates("Your Jio bill of Rs 599 for 9876543210 is due on 28-10-2026. Pay at jio.com/pay")
        assertTrue(r, r.contains("28-10-2026"))
        assertFalse(r, r.contains("599"))
        assertFalse(r, r.contains("9876543210"))
        assertFalse(r, r.contains("jio.com/pay"))
    }

    @Test fun parsesRules() {
        val reply = """{"rules":[{"type":"sender","pattern":"JIOINF","tag":"Updates"},{"type":"regex","pattern":"([","tag":"X"},
            {"type":"text","pattern":"recharge","tag":"Recharges"}],"note":"Jio messages go to Updates."}"""
        val r = AiPrompt.parseRules(reply)!!
        assertEquals(2, r.rules.size)
        assertEquals(AiPrompt.RuleDraft(RuleType.SENDER, "JIOINF", "Updates"), r.rules[0])
        assertEquals(RuleType.KEYWORD, r.rules[1].type)
        assertEquals("Jio messages go to Updates.", r.note)
    }

    @Test fun parsesBills() {
        val r = AiPrompt.parseBills("""{"results":[{"i":0,"bill":true,"kind":"phone","due":"2026-10-28"},{"i":1,"bill":false,"due":"soon"}]}""", 2)
        assertEquals(AiPrompt.BillResult(true, "phone", "2026-10-28"), r[0])
        assertEquals(null, r[1]!!.due)
    }
}
