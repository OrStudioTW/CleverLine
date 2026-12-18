package tw.orstudio.cleverline

import android.content.SharedPreferences
import java.lang.reflect.Proxy
import java.util.HashMap
import org.junit.Assert.*
import org.junit.Test

class RecallStoreTest {

    private val persisted: MutableMap<String?, Boolean?> = HashMap<String?, Boolean?>()

    private var writes: Int = 0

    @Test
    fun receivedRecallSurvivesStoreRecreationAndIsIsolatedByChatAndMessage() {
        assertTrue(store()!!.mark(CHAT, "123456789012345"))
        val reopened = store()
        assertTrue(reopened!!.contains(CHAT, "123456789012345"))
        assertFalse(reopened!!.contains(GROUP, "123456789012345"))
        assertFalse(reopened!!.contains(CHAT, "123456789012346"))
    }

    @Test
    fun repeatedServerEventsDoNotCreateAdditionalWrites() {
        val store = store()
        assertTrue(store!!.mark(CHAT, "123"))
        assertTrue(store!!.mark(CHAT, "123"))
        assertEquals(1, writes.toLong())
        assertEquals(1, persisted.size.toLong())
    }

    @Test
    fun invalidIdentifiersNeverBecomeMarks() {
        val store = store()
        for (invalid in
            arrayOf<String?>(null, "", "hello", "123\n456", "-1", " 123", "1".repeat(33))) {
            assertFalse(store!!.mark(CHAT, invalid))
            assertFalse(store!!.contains(CHAT, invalid))
        }
        for (invalid in
            arrayOf<String?>(null, "", "u123", "x" + "a".repeat(32)!!, CHAT!! + "extra")) {
            assertFalse(store!!.mark(invalid, "123"))
            assertFalse(store!!.contains(invalid, "123"))
        }
        assertTrue(persisted.isEmpty())
    }

    @Test
    fun unobservedHistoricalMessagesAreNeverInferredAsRecalled() {
        val store = store()
        assertFalse(store!!.contains(CHAT, "1"))
        store!!.mark(GROUP, "2")
        assertFalse(store!!.contains(CHAT, "1"))
        assertFalse(store!!.contains(CHAT, "2"))
    }

    @Test
    fun storedMetadataExposesNeitherChatNorServerIdentifiers() {
        store()!!.mark(CHAT, "987654321012345678")
        val key = persisted.keys.iterator()!!.next()
        assertTrue(key!!.matches(("recalled\\.[0-9a-f]{64}").toRegex()))
        assertFalse(key!!.contains(CHAT))
        assertFalse(key!!.contains("987654321012345678"))
        assertEquals(java.lang.Boolean.TRUE, persisted.get(key))
    }

    private fun store(): RecallStore? {
        val staged = HashMap<String?, Boolean?>()
        val editor =
            Proxy.newProxyInstance(
                SharedPreferences.Editor::class.java!!.getClassLoader(),
                arrayOf<Class<*>?>(SharedPreferences.Editor::class.java),
                { proxy, method, args ->
                    if (method!!.getName() == "putBoolean") {
                        staged.put(args!![0] as String, args!![1] as Boolean)
                        return@newProxyInstance proxy
                    }
                    if (method!!.getName() == "commit" || method.getName() == "apply") {
                        persisted.putAll(staged)
                        staged.clear()
                        writes++
                        return@newProxyInstance if (method.getName() == "commit") true else null
                    }
                    throw UnsupportedOperationException(method!!.getName())
                },
            ) as SharedPreferences.Editor?
        val prefs =
            Proxy.newProxyInstance(
                SharedPreferences::class.java!!.getClassLoader(),
                arrayOf<Class<*>?>(SharedPreferences::class.java),
                { proxy, method, args ->
                    if (method!!.getName() == "getBoolean")
                        return@newProxyInstance (persisted as java.util.Map<String?, Boolean?>?)!!
                            .getOrDefault(args!![0] as String, args!![1] as Boolean)
                    if (method!!.getName() == "edit") return@newProxyInstance editor
                    throw UnsupportedOperationException(method!!.getName())
                },
            ) as SharedPreferences?
        return RecallStore(prefs)
    }

    companion object {

        private val CHAT: String = "u" + "a".repeat(32)!!

        private val GROUP: String = "c" + "b".repeat(32)!!
    }
}
