package tw.orstudio.cleverline

import java.util.ArrayList
import org.junit.Assert.*
import org.junit.Test

class ComposeBadgeListTest {

    @Test
    fun preservesNativeCounterAndFailureModelsWithoutMutatingInput() {
        val counter = Any()
        val failure = Any()
        val nativeModels = ArrayList<Any?>(listOf(counter, failure))
        val result = badges(A, nativeModels, "owned.read.on", "owned.recall.off")
        assertEquals(2, nativeModels.size.toLong())
        assertEquals(4, result!!.size.toLong())
        assertSame(counter, result!!.get(0))
        assertSame(failure, result!!.get(1))
        assertEquals("owned.read.on", result!!.get(2))
        assertEquals("owned.recall.off", result!!.get(3))
    }

    @Test
    fun zeroUnreadStillHasTwoStatusModels() {
        val result = badges(A, emptyList<Any?>(), "owned.read.off", "owned.recall.off")
        assertEquals(2, result!!.size.toLong())
        assertEquals(A, result!!.chatId)
    }

    @Test
    fun independentRestartsReplaceOwnedModelsAndRetainChatIdentity() {
        val first = badges(A, listOf(4), "owned.read.off", "owned.recall.off")
        val restarted = badges(first!!.chatId, first, "owned.read.on", "owned.recall.on")
        assertEquals(listOf<Any?>(4, "owned.read.on", "owned.recall.on"), restarted)
        assertEquals(A, restarted!!.chatId)
        val other = badges(B, listOf(2), "owned.read.off", "owned.recall.off")
        assertEquals(B, other!!.chatId)
        assertEquals(2, other!!.get(0))
        assertEquals(4, first!!.get(0))
    }

    @Test
    fun renderArgumentsAreImmutableSnapshots() {
        val nativeModels = ArrayList<Any?>(listOf(4))
        val result = badges(A, nativeModels, "owned.read.on", "owned.recall.on")
        nativeModels.clear()
        assertEquals(4, result!!.get(0))
        assertThrows<UnsupportedOperationException>(
            UnsupportedOperationException::class.java,
            { result!!.add(7) },
        )
        assertThrows<IllegalArgumentException>(
            IllegalArgumentException::class.java,
            { badges("invalid", emptyList<Any?>(), "owned.read.on", "owned.recall.on") },
        )
    }

    companion object {

        private val A: String = "u" + "a".repeat(32)!!

        private val B: String = "c" + "b".repeat(32)!!

        private fun badges(
            chat: String?,
            models: List<*>?,
            read: Any?,
            recall: Any?,
        ): ComposeBadgeList? {
            return ComposeBadgeList(
                chat,
                models,
                { value -> value is String && (value as String).startsWith("owned.") },
                read,
                recall,
            )
        }
    }
}
