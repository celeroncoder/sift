package dev.khushal.sift.classify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/** Messages that look bill-ish but aren't reminders to pay. Each must parse to null. */
class BillsFalsePositiveTest {
    private val today = LocalDate.of(2026, 10, 25)

    private val notBills = listOf(
        "Your 21-Oct-2026 e-bill for Jio Number 9000012345 has been sent to your registered email. Amount payable Rs 649.",
        "Get unlimited 5G! Recharge with Rs 349 plan, offer valid till 31-Oct-2026. T&C apply.",
        "Your OTP is 448812. It will expire in 10 minutes. Do not share.",
        "Click the link to complete KYC. Link will expire on 26-Oct-2026.",
        "No Cost EMI starting at Rs 1,999/month on iPhone 17. Offer valid till 2-Nov. Shop now on Amazon.",
        "Your order will be delivered by 28-Oct. Track: amzn.in/xyz",
        "Your Amazon Pay voucher of Rs 100 expires on 30-Oct-2026. Use it now!",
        "Dear customer, your reward points 1,200 will expire on 31-Oct-2026. Redeem now.",
        "Exclusive: pre-approved personal loan up to Rs 5 lakh. Apply before 30-Oct. EMI from Rs 999.",
        "Avail festive cashback on bill payments till 31-Oct. Pay your electricity bill on PhonePe and win.",
        "Your statement for HDFC Bank Credit Card XX8812 dated 20-Oct-2026 is now available on NetBanking.",
        "Thank you for paying Rs 599 towards your Airtel bill on 24-Oct-2026.",
        "Book your Diwali flights before 28-Oct and save 20%.",
        "Your Swiggy One membership renews on 30-Oct-2026 for Rs 99. Enjoy free deliveries!",
    )

    @Test fun rejectsLookalikes() {
        val wrong = notBills.filter { BillParser.parse(it, today) != null }.map { it + " -> " + BillParser.parse(it, today) }
        assertEquals(wrong.joinToString("\n"), 0, wrong.size)
    }

    @Test fun stillFindsRealBills() {
        val real = mapOf(
            "Your Airtel postpaid bill of Rs 599.00 is due on 27-Oct. Pay now via Airtel Thanks app." to LocalDate.of(2026, 10, 27),
            "HDFC Bank Credit Card XX8812: Total amount due Rs 12,340.50, Minimum amount due Rs 620. Payment due date 05/11/2026." to LocalDate.of(2026, 11, 5),
            "Your Jio plan will expire on 26 Oct 2026. Recharge now to continue enjoying services." to LocalDate.of(2026, 10, 26),
            "Your BSES electricity bill of Rs 2,310 for CA 1500 is due tomorrow. Pay now to avoid disconnection." to LocalDate.of(2026, 10, 26),
            "Dear customer, EMI of Rs 4,500 for loan a/c XX7781 is due on 02-Nov-2026. Maintain sufficient balance." to LocalDate.of(2026, 11, 2),
            "Your Jio number's plan has expired on 24-Oct-2026. Recharge to resume services." to LocalDate.of(2026, 10, 24),
            "Premium of Rs 18,200 for your LIC policy 51xxxx is due on 10-Nov-2026." to LocalDate.of(2026, 11, 10),
        )
        val wrong = real.filter { (m, due) -> BillParser.parse(m, today)?.due != due }.map { (m, due) -> "$m -> ${BillParser.parse(m, today)} (want $due)" }
        assertEquals(wrong.joinToString("\n"), 0, wrong.size)
    }
}
