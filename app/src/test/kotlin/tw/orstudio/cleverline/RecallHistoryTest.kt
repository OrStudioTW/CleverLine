package tw.orstudio.cleverline

import org.junit.Assert.*
import org.junit.Test

class RecallHistoryTest {
    class RelocatedMove(val keywords: List<String>?, val id: Long?, val results: List<Long>?)
    class RelocatedRequest(val chatId: String, val isGroup: Boolean, val highlightAndMove: RelocatedMove)

    @Test
    fun jumpRequiresUniqueExactKeyWithinChatEvenWhenTimestampsMatch() {
        val chat = "u" + "a".repeat(32)
        val key = PrivacyKeys.hash("$chat\n888")
        val candidates = sequenceOf(45L to "887", 46L to "888")
        assertEquals(46L, RecallNavigation.match(chat, key, candidates))
        assertNull(RecallNavigation.match("c" + "a".repeat(32), key, candidates))
        assertNull(RecallNavigation.match(chat, key, candidates + (47L to "888")))
        assertNull(RecallNavigation.match(chat, key, emptySequence()))
        assertNull(RecallNavigation.match(chat, key, sequenceOf(0L to "888")))
    }

    @Test
    fun resolvesRequestFromRuntimeTypesAndKeepsGroup() {
        val chat = "c" + "1".repeat(32)
        val original = RelocatedRequest(chat, true, RelocatedMove(listOf("old"), 1, listOf(1)))
        val navigation = requireNotNull(RecallNavigation.from(original))
        val request = navigation.request(4_294_967_299L) as RelocatedRequest
        assertEquals(chat, request.chatId)
        assertTrue(request.isGroup)
        assertEquals(4_294_967_299L, request.highlightAndMove.id)
        assertNull(request.highlightAndMove.keywords)
        assertNull(request.highlightAndMove.results)
        assertEquals(1L, original.highlightAndMove.id)
        assertThrows(IllegalArgumentException::class.java) { navigation.request(0) }
    }

    @Test
    fun ignoresUnsupportedConversations() {
        assertNull(RecallNavigation.from(null))
        assertNull(RecallNavigation.from(RelocatedRequest("invalid", false, RelocatedMove(null, null, null))))
    }

    @Test
    fun literalHighlightingHandlesRepeatedMatchesAndEmptySearch() {
        assertEquals(listOf(0..1, 3..4), RecallSnippet.matches("Ab AB", "ab"))
        assertEquals(listOf(2..3), RecallSnippet.matches("測試%_訊息", "%_"))
        assertTrue(RecallSnippet.matches("測試", "").isEmpty())
    }

    @Test
    fun previewKeepsMatchInLongTextAndPreservesEmoji() {
        val text = "字".repeat(210) + "🐦" + "句".repeat(11) + "命中\n下一行"
        assertEquals("…🐦" + "句".repeat(11) + "命中 下一行", RecallSnippet.preview(text, "命中"))
        assertEquals("字".repeat(179) + "🐦…", RecallSnippet.preview("字".repeat(179) + "🐦結尾", ""))
    }
}
