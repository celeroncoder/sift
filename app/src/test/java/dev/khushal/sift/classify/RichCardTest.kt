package dev.khushal.sift.classify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RichCardTest {
    @Test fun readsCardTitleAndDescription() {
        val json = """{"message":{"generalPurposeCard":{"content":{"title":"Diwali sale is live","description":"Up to 70% off on AJIO","suggestions":[{"action":{"text":"Shop now"}}]}}}}"""
        assertEquals("Diwali sale is live\nUp to 70% off on AJIO\nShop now", RichCard.text(json))
    }

    @Test fun notJson() {
        assertNull(RichCard.text("hello"))
    }
}
