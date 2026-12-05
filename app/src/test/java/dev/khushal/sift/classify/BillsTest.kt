package dev.khushal.sift.classify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class BillsTest {
    private val today = LocalDate.of(2026, 10, 24)

    @Test fun phoneBill() {
        val b = BillParser.parse("Your Airtel bill of Rs 599.00 is due on 28-Oct. Pay now via Airtel Thanks app to avoid late fee.", today)!!
        assertEquals(BillKind.PHONE, b.kind)
        assertEquals(599.0, b.amount!!, 0.001)
        assertEquals(LocalDate.of(2026, 10, 28), b.due)
    }

    @Test fun cardStatementPrefersTotal() {
        val b = BillParser.parse(
            "HDFC Bank Credit Card XX8812 statement: Minimum amount due Rs 620.00, Total amount due Rs 12,340.50. Payment due date 05/11/2026.",
            today,
        )!!
        assertEquals(BillKind.CARD, b.kind)
        assertEquals(12340.50, b.amount!!, 0.001)
        assertEquals(LocalDate.of(2026, 11, 5), b.due)
    }

    @Test fun rechargeExpiry() {
        val b = BillParser.parse("Your Jio plan will expire on 30 Oct 2026. Recharge now to continue enjoying services.", today)!!
        assertEquals(BillKind.RECHARGE, b.kind)
        assertEquals(LocalDate.of(2026, 10, 30), b.due)
    }

    @Test fun relativeAndNextYear() {
        assertEquals(today.plusDays(1), BillParser.parse("Your electricity bill of Rs 1,240 is due tomorrow.", today)!!.due)
        assertEquals(
            LocalDate.of(2027, 1, 5),
            BillParser.parse("EMI of Rs 4,500 for your loan is due on 5th Jan", today.withMonth(12))!!.due,
        )
    }

    @Test fun skipsPaymentsAndPromos() {
        assertNull(BillParser.parse("Payment of Rs 599 received for your Airtel bill. Thank you!", today))
        assertTrue(BillParser.isPaymentConfirmation("Recharge successful for Jio number. Plan valid till 30-Nov"))
        assertNull(BillParser.parse("Flat 40% off! Offer valid till 31-Oct. Shop now, use code X. T&C apply", today))
    }

    @Test fun relativeMonthPhrases() {
        val act = BillParser.parse("Your ACT Fibernet bill of Rs 1,178 has been generated and is due on the 3rd of next month.", today)!!
        assertEquals(LocalDate.of(2026, 11, 3), act.due)
        assertEquals(1178.0, act.amount!!, 0.001)
        assertEquals(LocalDate.of(2026, 10, 31), BillParser.parse("Your BESCOM electricity bill is due by end of this month.", today)!!.due)
    }
}
