package dev.khushal.sift.classify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MoneyTest {
    @Test fun hdfcUpiDebit() {
        val t = TxnParser.parse("Rs.1,250.00 debited from a/c XX4521 on 24-10-26 to VPA swiggy@icici UPI Ref 429817263544. Not you? Call 18002586161")!!
        assertEquals(1250.0, t.amount, 0.001)
        assertFalse(t.credit)
        assertEquals(TxnKind.SPEND, t.kind)
        assertEquals("Swiggy", t.counterparty)
        assertEquals("4521", t.account)
        assertEquals("UPI", t.mode)
    }

    @Test fun salaryCredit() {
        val t = TxnParser.parse("ICICI Bank Acct XX902 credited with INR 85,000.00 on 23-Oct-26 by NEFT-SALARY. Avl Bal INR 1,12,450.20")!!
        assertEquals(85000.0, t.amount, 0.001)
        assertTrue(t.credit)
        assertEquals(TxnKind.INCOME, t.kind)
        assertEquals("902", t.account)
        assertEquals(112450.20, t.balance!!, 0.001)
        assertEquals("NEFT", t.mode)
    }

    @Test fun cardSpend() {
        val t = TxnParser.parse("INR 499.00 spent on HDFC Bank Card x8812 at NETFLIX on 2026-10-20:10:11:12. Avl Lmt: INR 1,20,000")!!
        assertEquals(499.0, t.amount, 0.001)
        assertFalse(t.credit)
        assertEquals("8812", t.account)
        assertEquals("Netflix", t.counterparty)
        assertEquals("Card", t.mode)
    }

    @Test fun cardBillPaymentIsTransfer() {
        val t = TxnParser.parse("Payment of Rs 12,340.00 received on your HDFC Bank Credit Card ending 8812. Thank you.")!!
        assertEquals(TxnKind.CARD_PAYMENT, t.kind)
    }

    @Test fun paytmSent() {
        val t = TxnParser.parse("Rs 200 sent to Rahul Sharma from Paytm Payments Bank a/c XX1199. UPI Ref 619283746512")!!
        assertFalse(t.credit)
        assertEquals("Rahul Sharma", t.counterparty)
    }

    @Test fun refund() {
        assertEquals(TxnKind.REFUND, TxnParser.parse("Refund of Rs 349 credited to your a/c XX4521 for order from Amazon")!!.kind)
    }

    @Test fun ignoresNonTransactions() {
        assertNull(TxnParser.parse("Your Airtel bill of Rs 599.00 is due on 28-Oct. Pay now"))
        assertNull(TxnParser.parse("482913 is the OTP for txn of Rs 2,500 at AMAZON"))
        assertNull(TxnParser.parse("Flat 50% off, get Rs 100 cashback on your first order"))
        assertNull(TxnParser.parse("Rahul has requested money of Rs 500 from you on Google Pay"))
        assertNull(TxnParser.parse("You're pre-approved for a loan up to Rs 5,00,000"))
    }

    @Test fun billerConfirmationIsNotIncome() {
        assertEquals(TxnKind.BILL_PAYMENT, TxnParser.parse("Payment of Rs 1,240 received for your Tata Power account. Thank you!")!!.kind)
        // A real credit to your own account is still income.
        assertEquals(TxnKind.INCOME, TxnParser.parse("Rs 5,000 received in your a/c XX4521 from Rahul via UPI")!!.kind)
    }
}
