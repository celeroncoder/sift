package dev.khushal.sift.classify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SignalsTest {
    @Test fun extractsOtps() {
        assertEquals("482913", Signals.otp("482913 is your OTP for login. Do not share it with anyone."))
        assertEquals("7731", Signals.otp("Your OTP is 7731. Valid for 10 mins."))
        assertEquals("123456", Signals.otp("G-123456 is your Google verification code."))
        assertEquals("90210", Signals.otp("Use code 90210 to sign in to Swiggy"))
        assertEquals("558120", Signals.otp("Dear customer, OTP for txn of Rs 2,500.00 at AMAZON is 558120. Do not share."))
    }

    @Test fun ignoresNonOtpMessages() {
        assertNull(Signals.otp("Rs 5000 debited from A/c XX1234 on 12-10-24. Not you? Call 18002586161"))
        assertNull(Signals.otp("Hey are we still on for dinner at 8?"))
    }

    @Test fun detectsTransactions() {
        assertTrue(Signals.isTransaction("Rs.1,250.00 debited from a/c XX4521 on 21-Oct via UPI. Avl Bal Rs 10,201"))
        assertTrue(Signals.isTransaction("INR 499 spent on your HDFC Credit Card ending 8812 at NETFLIX"))
        assertFalse(Signals.isTransaction("Flat 50% off on all shoes this weekend!"))
    }

    @Test fun scoresPromotions() {
        assertTrue(Signals.promoScore("Flat 60% OFF + extra cashback. Shop now: myntra.com/sale T&C") >= 3)
        assertEquals(0, Signals.promoScore("Your order has been delivered."))
    }

    @Test fun scoresSpam() {
        assertTrue(Signals.spamScore("Your KYC is pending, account will be blocked today. Update PAN card now") >= 2)
    }
}
