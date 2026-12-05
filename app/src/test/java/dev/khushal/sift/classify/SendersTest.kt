package dev.khushal.sift.classify

import org.junit.Assert.assertEquals
import org.junit.Test

class SendersTest {
    @Test fun parsesDltHeaderWithSuffix() {
        assertEquals(SenderId.Alpha("HDFCBK", 'S'), Senders.parse("VM-HDFCBK-S"))
        assertEquals(SenderId.Alpha("MYNTRA", 'P'), Senders.parse("ad-myntra-p"))
    }

    @Test fun parsesLegacyDltHeader() {
        assertEquals(SenderId.Alpha("AIRTEL", null), Senders.parse("AX-AIRTEL"))
    }

    @Test fun parsesPhonesAndShortCodes() {
        assertEquals(SenderId.Phone("919876543210"), Senders.parse("+91 98765 43210"))
        assertEquals(SenderId.ShortCode("57575"), Senders.parse("57575"))
    }

    @Test fun threadKeyIgnoresOperatorPrefixAndCountryCode() {
        assertEquals(Senders.threadKey("VM-HDFCBK-S"), Senders.threadKey("JD-HDFCBK-T"))
        assertEquals(Senders.threadKey("+919876543210"), Senders.threadKey("09876543210"))
    }

    @Test fun formatsIndianNumbers() {
        assertEquals("+91 98765 43210", Senders.displayName("+919876543210"))
        assertEquals("98765 43210", Senders.displayName("9876543210"))
    }

    @Test fun parsesRcsBusinessSenders() {
        assertEquals("AJIO", Senders.displayName("ajio_fbngmv3q_agent@rbm.goog"))
        assertEquals("RUSH APP", Senders.displayName("rush_app_2zmhifdq_agent@rbm.goog"))
        assertEquals("Business chat", Senders.displayName("o5uw46tpl5twc3lfonpxa6ly=@bot.rcs.google.com"))
        assertEquals("<RCS_BUSINESS>", Redactor.sender("o5uw46tpl5twc3lfonpxa6ly=@bot.rcs.google.com"))
        assertEquals("KOTAK", Redactor.sender("kotak_811dyc3jyzx_agent@rbm.goog"))
    }
}
