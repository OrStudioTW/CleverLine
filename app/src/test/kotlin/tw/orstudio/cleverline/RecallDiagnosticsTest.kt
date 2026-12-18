package tw.orstudio.cleverline

import org.junit.Assert.*
import org.junit.Test

class RecallDiagnosticsTest {
    enum class Kind { SINGLE, GROUP, SQUARE }
    class Model(@JvmField var room: String?, @JvmField var kind: Kind)

    @Test
    fun popupRechecksBothFieldsWhenTheModelChanges() {
        val type = Model::class.java
        val selection = ChatListPrivacyMenu.Selection(type, type.getField("room"), type.getField("kind"))
        val first = "u" + "a".repeat(32)
        val second = "c" + "b".repeat(32)
        val model = Model(first, Kind.SINGLE)
        assertEquals(first, selection.currentChat(model))
        model.room = second
        model.kind = Kind.GROUP
        assertEquals(second, selection.currentChat(model))
        model.kind = Kind.SQUARE
        assertNull(selection.currentChat(model))
        model.kind = Kind.SINGLE
        model.room = null
        assertNull(selection.currentChat(model))
        assertNull(selection.currentChat("unsupported"))
    }

    @Test
    fun settingsAndEventsShareOnlyShortChatTag() {
        val chat = "u" + "a".repeat(32)
        val digest = PrivacyKeys.hash(chat)
        for (source in RecallDiagnostics.Source.entries) {
            val message = RecallDiagnostics.context(source, chat, true)
            assertEquals("module=${BuildConfig.VERSION_NAME} source=$source chat=${digest.take(10)} protection=on", message)
            assertFalse(message.contains(chat))
            assertFalse(message.contains(digest))
        }
        assertTrue(RecallDiagnostics.context(RecallDiagnostics.Source.CHAT_LIST, chat, false).endsWith("protection=off"))
        assertTrue(RecallDiagnostics.context(RecallDiagnostics.Source.CHAT_MENU, "invalid", null)
            .endsWith("chat=unknown protection=unset"))
    }

    @Test
    fun diagnosticTypesNeverEchoFreeTextOrLargeIdentifiers() {
        assertEquals("messageType=1 attachmentType=0", RecallDiagnostics.types("1", "0"))
        val unavailable = "messageType=unknown attachmentType=unknown"
        assertEquals(unavailable, RecallDiagnostics.types(null, null))
        assertEquals(unavailable, RecallDiagnostics.types("message", "file:///test.jpg"))
        assertEquals(unavailable, RecallDiagnostics.types("-1", "12345678901234"))
    }
}
