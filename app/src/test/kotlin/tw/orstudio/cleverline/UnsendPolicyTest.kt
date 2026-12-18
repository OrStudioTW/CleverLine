package tw.orstudio.cleverline

import org.junit.Assert.*
import org.junit.Test

class UnsendPolicyTest {

    @Test
    fun incomingMessagesResolveToTheirStoredConversation() {
        for (chat in arrayOf<String?>(PEER, GROUP, ROOM)) {
            assertEquals(chat, UnsendPolicy.incomingChat(chat, chat, PEER, SELF))
        }
    }

    @Test
    fun ownMessagesStayRecallableInDirectGroupAndRoomChats() {
        // Sender ownership is independent of the device that initiated the recall.
        for (chat in arrayOf<String?>(PEER, GROUP, ROOM)) {
            assertNull(UnsendPolicy.incomingChat(chat, chat, SELF, SELF))
        }
    }

    @Test
    fun operationCannotRetargetARecordInAnotherChat() {
        assertNull(UnsendPolicy.incomingChat(GROUP, PEER, PEER, SELF))
        assertNull(UnsendPolicy.incomingChat(PEER, GROUP, PEER, SELF))
    }

    @Test
    fun directRecipientIsAcceptedOnlyWhenTheStoredPeerIsTheSender() {
        val stranger = "u" + "e".repeat(32)
        assertEquals(PEER, UnsendPolicy.incomingChat(SELF, PEER, PEER, SELF))
        assertNull(UnsendPolicy.incomingChat(SELF, PEER, SELF, SELF))
        assertNull(UnsendPolicy.incomingChat(SELF, PEER, stranger, SELF))
        assertNull(UnsendPolicy.incomingChat(stranger, PEER, PEER, SELF))
        assertNull(UnsendPolicy.incomingChat(SELF, GROUP, PEER, SELF))
        assertNull(UnsendPolicy.incomingChat(SELF, ROOM, PEER, SELF))
    }

    @Test
    fun missingOrUnsupportedStoredRecordIsNeverPreserved() {
        for (stored in arrayOf<String?>(null, "", "invalid", "s" + "c".repeat(32)!!)) {
            assertNull(UnsendPolicy.incomingChat(GROUP, stored, PEER, SELF))
        }
    }

    @Test
    fun ownershipMustResolveToTwoValidUserMids() {
        for (unknown in arrayOf<String?>(null, "", "u123", GROUP, ROOM)) {
            assertNull(UnsendPolicy.incomingChat(GROUP, GROUP, unknown, SELF))
            assertNull(UnsendPolicy.incomingChat(GROUP, GROUP, PEER, unknown))
        }
    }

    @Test
    fun absentOperationMidCanUseAnExistingServerIdLookupWithoutGuessing() {
        assertEquals(GROUP, UnsendPolicy.incomingChat(null, GROUP, PEER, SELF))
        assertEquals(ROOM, UnsendPolicy.incomingChat("", ROOM, PEER, SELF))
    }

    companion object {

        private val SELF: String = "u" + "a".repeat(32)!!

        private val PEER: String = "u" + "b".repeat(32)!!

        private val GROUP: String = "c" + "c".repeat(32)!!

        private val ROOM: String = "r" + "d".repeat(32)!!
    }
}
