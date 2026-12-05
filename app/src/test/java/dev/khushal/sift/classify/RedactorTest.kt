package dev.khushal.sift.classify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RedactorTest {
    @Test fun removesDigitsAmountsLinksAndCodes() {
        val r = Redactor.redact(
            "Rs.1,250.00 debited from a/c XX4521 on 21-10-24 to rahul@okaxis. OTP 552211. " +
                "Call 1800-258-6161 or visit https://hdfc.bank/x?id=99 mail care@hdfc.com",
        )
        assertFalse(r, r.any(Char::isDigit) && r.replace("0", "").any(Char::isDigit))
        assertFalse(r.contains("4521"))
        assertFalse(r.contains("552211"))
        assertFalse(r.contains("hdfc.bank"))
        assertFalse(r.contains("rahul@okaxis"))
        assertFalse(r.contains("care@hdfc.com"))
        assertTrue(r, r.contains("<AMT>"))
        assertTrue(r, r.contains("<ACCT>"))
        assertTrue(r, r.contains("<URL>"))
    }

    @Test fun keepsWording() {
        assertEquals("Your order has been delivered.", Redactor.redact("Your order has been delivered."))
    }

    @Test fun sameTemplateSameKey() {
        val a = Redactor.templateKey("a:MYNTRA", "Get 40% off, code SAVE40. Ends in 2 days")
        val b = Redactor.templateKey("a:MYNTRA", "Get 50% off, code SAVE40. Ends in 3 days")
        assertEquals(a, b)
    }

    @Test fun hidesPhoneSendersButKeepsBusinessIds() {
        assertEquals("<PHONE>", Redactor.sender("+919876543210"))
        assertEquals("VM-HDFCBK-S", Redactor.sender("VM-HDFCBK-S"))
    }
}
