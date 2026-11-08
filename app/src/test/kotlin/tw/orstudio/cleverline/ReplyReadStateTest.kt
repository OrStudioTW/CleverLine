package tw.orstudio.cleverline

import org.junit.Assert.*
import org.junit.Test

class ReplyReadStateTest {

    @Test
    fun noReplyAndNoObservedReadCannotReleaseAnything() {
        val state = ReplyReadState()
        assertNull(state.begin(A, true, true))
        state.observe(A, 100)
        assertNull(state.begin(A, false, false))
    }

    @Test
    fun sendSnapshotExcludesReadsAndMessagesArrivingLater() {
        val state = ReplyReadState()
        state.observe(A, 100)
        val ticket = state.begin(A, true, true)
        state.observe(A, 200)
        assertEquals(100, ticket!!.boundary)
        state.localSucceeded(ticket!!)
        assertEquals(200, state.begin(A, true, true)!!.boundary)
    }

    @Test
    fun failedSendDoesNotCommitReadOrUnreadState() {
        val state = ReplyReadState()
        state.observe(A, 100)
        // No success callback: no completion is recorded.
        state.begin(A, true, true)
        val retry = state.begin(A, true, true)
        assertTrue(state.needsRemote(retry!!))
        assertTrue(state.needsLocal(retry!!))
    }

    @Test
    fun reversedAndRepeatedSuccessesNeverMoveReadPointsBackwards() {
        val state = ReplyReadState()
        state.observe(A, 100)
        val older = state.begin(A, true, true)
        state.observe(A, 200)
        val newer = state.begin(A, true, true)
        state.remoteSucceeded(newer!!)
        state.localSucceeded(newer!!)
        assertFalse(state.needsRemote(older!!))
        assertFalse(state.needsLocal(older!!))
        assertFalse(state.needsRemote(newer!!))
        assertFalse(state.needsLocal(newer!!))
    }

    @Test
    fun localUnreadReleaseAndRemoteReadAcknowledgementAreIndependent() {
        val state = ReplyReadState()
        state.observe(A, 100)
        val local = state.begin(A, false, true)
        assertFalse(state.needsRemote(local!!))
        assertTrue(state.needsLocal(local!!))
        state.localSucceeded(local!!)
        val remote = state.begin(A, true, false)
        assertTrue(state.needsRemote(remote!!))
        assertFalse(state.needsLocal(remote!!))
    }

    @Test
    fun conversationIsolationAndMonotonicReadObservations() {
        val state = ReplyReadState()
        state.observe(A, 200)
        state.observe(A, 100)
        state.observe(B, 50)
        state.observe("invalid", 999)
        state.observe(B, -1)
        assertEquals(200, state.begin(A, true, true)!!.boundary)
        assertEquals(50, state.begin(B, true, true)!!.boundary)
        assertNull(state.begin("invalid", true, true))
    }

    companion object {

        private val A: String = "u" + "a".repeat(32)!!

        private val B: String = "c" + "b".repeat(32)!!
    }
}
