package dev.khushal.sift.classify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiPromptTest {
    private val allowed = setOf("personal", "promotions", "spam")

    @Test fun parsesWrappedJsonAndDropsBadEntries() {
        val reply = """Sure! ```json
            {"results":[{"i":0,"tag":"Spam","confidence":0.92},{"i":1,"tag":"weird","confidence":1},
            {"i":7,"tag":"personal"},{"i":2,"tag":"personal","confidence":3}]}
            ```"""
        val out = AiPrompt.parse(reply, 3, allowed)
        assertEquals(AiPrompt.Result("spam", 0.92f), out[0])
        assertEquals(null, out[1])
        assertEquals(AiPrompt.Result("personal", 1f), out[2])
        assertEquals(2, out.size)
    }

    @Test fun garbageReturnsEmpty() {
        assertTrue(AiPrompt.parse("no idea", 2, allowed).isEmpty())
    }

    @Test fun userPayloadContainsOnlyGivenText() {
        val u = AiPrompt.user(listOf(AiPrompt.Item("AD-X-P", "Get <AMT> off")), emptyList())
        assertTrue(u.contains("Get <AMT> off"))
        assertTrue(u.contains("\"i\":0"))
    }
}
