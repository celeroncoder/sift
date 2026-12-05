package dev.khushal.sift.classify

import dev.khushal.sift.ingest.Logos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LogosTest {
    @Test fun brandTable() {
        assertEquals("hdfcbank.com", Logos.brandDomain("HDFCBK"))
        assertEquals("hdfclife.com", Logos.brandDomain("HDFCLI"))
        assertEquals("jio.com", Logos.brandDomain("JIOINF"))
        assertNull(Logos.brandDomain("XYZABC"))
    }

    @Test fun domainFromLinks() {
        val bodies = listOf(
            "Track your order at https://www.bluedart.com/track?id=1",
            "Short link bit.ly/abc and bluedart.com/help",
            "Download our app play.google.com/store/apps/details?id=x",
        )
        assertEquals("bluedart.com", Logos.domainFromText(bodies))
        assertEquals("irctc.co.in", Logos.domainFromText(listOf("Book at www.irctc.co.in/nget")))
        assertNull(Logos.domainFromText(listOf("Click bit.ly/xyz now")))
    }
}
