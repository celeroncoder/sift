package dev.khushal.sift.classify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClassifierTest {
    private val t = BuiltinTags(personal = 1, transactions = 2, otp = 3, updates = 4, promotions = 5, spam = 6)
    private fun c(rules: List<Rule> = emptyList(), learned: Map<String, Long> = emptyMap()) = Classifier(t, rules, learned)

    @Test fun otpWins() {
        val v = c().classify("VM-HDFCBK-T", "552211 is your OTP for login", false)
        assertEquals(t.otp, v.tagId)
        assertEquals("552211", v.otp)
    }

    @Test fun traiSuffixes() {
        assertEquals(t.promotions, c().classify("AD-MYNTRA-P", "New arrivals are here", false).tagId)
        assertEquals(t.transactions, c().classify("VM-HDFCBK-S", "Rs 500 debited from a/c XX1234 via UPI", false).tagId)
        assertEquals(t.updates, c().classify("JD-BLUDRT-S", "Your shipment is out for delivery", false).tagId)
        assertEquals(t.updates, c().classify("VK-UIDAI-G", "Aadhaar update completed", false).tagId)
    }

    @Test fun contactsArePersonal() {
        val v = c().classify("+919876543210", "Flat 50% off sale, shop now!", true)
        assertEquals(t.personal, v.tagId)
        assertFalse(v.needsAi)
    }

    @Test fun unknownNumberIsUndecided() {
        val v = c().classify("+919812345678", "hey, it's me. new number", false)
        assertEquals(t.personal, v.tagId)
        assertTrue(v.needsAi)
    }

    @Test fun scammyUnknownNumberIsSpam() {
        val v = c().classify("+918888888888", "Your KYC expired, account will be blocked. Update at bit.ly/xyz", false)
        assertEquals(t.spam, v.tagId)
        assertFalse(v.needsAi)
    }

    @Test fun rulesBeatEverything() {
        val custom = 42L
        val rules = listOf(Rule(RuleType.SENDER, "zomato", custom), Rule(RuleType.REGEX, "^bad[", custom))
        assertEquals(custom, c(rules).classify("AD-ZOMATO-P", "123456 is your OTP", false).tagId)
    }

    @Test fun learnedSenderWinsOverHeuristics() {
        val v = c(learned = mapOf("a:SWIGGY" to t.updates)).classify("AD-SWIGGY-P", "50% off tonight", false)
        assertEquals(t.updates, v.tagId)
    }
}
