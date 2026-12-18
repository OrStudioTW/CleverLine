package tw.orstudio.cleverline

import org.junit.Assert.*
import org.junit.Test
import tw.orstudio.cleverline.RecallTimeline.Stage

class RecallTimelineTest {
    private val timeline = RecallTimeline()
    private val chat = "u" + "a".repeat(32)
    private val server = "1234567890123456789"
    private val normal = RecallState(1, true)
    private val removed = RecallState(27, false)

    @Test fun traceAppearsOnlyOnRecallAndExposesNoPlainIdentifiers() {
        val sync = RecallState.wire(0, true, mapOf("extra" to "private data"))
        assertNull(timeline.record(chat, server, Stage.SYNC, sync, 100))
        assertNull(timeline.record(chat, server, Stage.MODEL, normal, 110))
        val result = requireNotNull(timeline.record(chat, server, Stage.RECALL, removed, 125))
        assertTrue(result.contains("SYNC+0ms type=0 text=true"))
        assertTrue(result.contains("MODEL+10ms type=1 text=true"))
        assertTrue(result.contains("RECALL+25ms type=27 text=false unsent=true"))
        for (secret in listOf(chat, server, "private data")) assertFalse(result.contains(secret))
    }

    @Test fun lateConversionSharesTokenButOtherSessionsDoNot() {
        val first = requireNotNull(timeline.record(chat, server, Stage.RECALL, removed, 1))
        val late = requireNotNull(timeline.record(chat, server, Stage.MODEL, normal, 20))
        val other = requireNotNull(RecallTimeline().record(chat, server, Stage.RECALL, removed, 1))
        assertEquals(first.substringBefore(" RECALL"), late.substringBefore(" MODEL"))
        assertTrue(late.contains("MODEL+19ms"))
        assertNotEquals(first, other)
    }

    @Test fun invalidIdsAndDifferentChatsNeverJoin() {
        assertNull(timeline.record("invalid", server, Stage.RECALL, normal, 0))
        assertNull(timeline.record(chat, "sensitive", Stage.RECALL, normal, 0))
        timeline.record(chat, server, Stage.SYNC, normal, 0)
        val other = requireNotNull(timeline.record(chat.replace('u', 'c'), server, Stage.RECALL, removed, 20))
        assertFalse(other.contains("SYNC"))
        assertFalse(timeline.record(chat, "42", Stage.RECALL, removed, 20)!!.contains("SYNC"))
    }

    @Test fun expiresEventsAndBoundsHistory() {
        timeline.record(chat, server, Stage.SYNC, normal, 0)
        assertFalse(timeline.record(chat, server, Stage.RECALL, removed, 300000)!!.contains("SYNC"))
        repeat(129) { timeline.record(chat, "$it", Stage.MODEL, normal, 300000L + it) }
        assertFalse(timeline.record(chat, "0", Stage.RECALL, removed, 300200)!!.contains("MODEL"))
        assertTrue(timeline.record(chat, "128", Stage.RECALL, removed, 300201)!!.contains("MODEL"))
    }

    @Test fun wireMetadataAndDatabaseCodesHaveDifferentMeanings() {
        assertEquals(false, RecallState.wire(27, false, null).unsent)
        assertEquals(true, RecallState.wire(0, false, mapOf("UNSENT" to "TRUE")).unsent)
        assertEquals(true, RecallState.wire(0, false, mapOf("SILENTLY_UNSENT" to "1")).silent)
        assertEquals(false, RecallState.wire(0, true, mapOf("UNSENT" to "0")).unsent)
        for (type in listOf(27, 28, 38)) assertEquals(true, RecallState(type, false).unsent)
        assertNull(RecallState(9999, null).unsent)
        assertFalse(RecallState(9999, null).summary().contains("9999"))
    }
}
