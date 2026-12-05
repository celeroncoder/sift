package dev.khushal.sift.classify

import org.junit.Assert.assertEquals
import org.junit.Test

/** Money-ish messages that aren't completed transactions. Each must parse to null. */
class MoneyFalsePositiveTest {
    private val notTxns = listOf(
        "Your 21-Oct-2026 e-bill for Jio Number 9000012345 has been sent. Amount payable Rs 649.",
        "Rs 349 will be auto debited from your a/c XX4521 on 28-Oct for Netflix via e-mandate.",
        "Get Rs 500 cashback credited when you spend Rs 5,000 on your HDFC Credit Card this festive season.",
        "Earn up to Rs 2,000 back on UPI payments. Pay with CRED and get rewarded.",
        "Rahul has requested Rs 500 from you on Google Pay. Pay now or decline.",
        "Your txn of Rs 2,500 at AMAZON failed. Any amount debited will be refunded in 5-7 days.",
        "Reminder: your EMI of Rs 4,500 will be debited on 02-Nov. Maintain sufficient balance.",
        "Your credit card limit has been increased to Rs 2,00,000. Enjoy more spends!",
        "Dear customer, your loan of Rs 3,00,000 is pre-approved. Get it credited in 2 minutes.",
        "HDFC Bank: Minimum amount due Rs 620, Total due Rs 12,340 by 05-Nov. Pay now.",
    )

    @Test fun rejectsLookalikes() {
        val wrong = notTxns.filter { TxnParser.parse(it) != null }.map { it + " -> " + TxnParser.parse(it) }
        assertEquals(wrong.joinToString("\n"), 0, wrong.size)
    }
}
