package tw.orstudio.cleverline

import android.content.SharedPreferences
import java.lang.reflect.Proxy
import java.util.HashMap
import org.junit.Assert.*
import org.junit.Test

class ChatPrivacySettingsTest {

    private val values: MutableMap<String?, Boolean?> = HashMap<String?, Boolean?>()

    @Test
    fun choicesAreIndependentAcrossFeaturesAndConversations() {
        val settings = settings()
        values.put("module_enabled", true)
        settings!!.setReadBlocked(FIRST, true)
        settings!!.setUnsendBlocked(SECOND, true)
        assertTrue(settings!!.blocksReadReceipt(FIRST))
        assertFalse(settings!!.preventsUnsend(FIRST))
        assertFalse(settings!!.blocksReadReceipt(SECOND))
        assertTrue(settings!!.preventsUnsend(SECOND))
    }

    @Test
    fun masterOffPreservesChoicesAndRestoresThemWhenEnabled() {
        val settings = settings()
        settings!!.setReadBlocked(FIRST, true)
        settings!!.setUnsendBlocked(FIRST, true)
        assertTrue(settings!!.isReadBlocked(FIRST))
        assertTrue(settings!!.isUnsendBlocked(FIRST))
        assertFalse(settings!!.blocksReadReceipt(FIRST))
        assertFalse(settings!!.preventsUnsend(FIRST))
        values.put("module_enabled", true)
        assertTrue(settings!!.blocksReadReceipt(FIRST))
        assertTrue(settings!!.preventsUnsend(FIRST))
    }

    @Test
    fun reentryRetainsFlagsAndTurningOneOffDoesNotClearTheOther() {
        val first = settings()
        first!!.setReadBlocked(FIRST, true)
        first!!.setUnsendBlocked(FIRST, true)
        val second = settings()
        assertTrue(second!!.isReadBlocked(FIRST))
        assertTrue(second!!.isUnsendBlocked(FIRST))
        second!!.setReadBlocked(FIRST, false)
        assertFalse(first!!.isReadBlocked(FIRST))
        assertTrue(first!!.isUnsendBlocked(FIRST))
    }

    @Test
    fun unsupportedIdentifiersStayOffAndDoNotWrite() {
        val settings = settings()
        for (invalid in
            arrayOf<String?>(null, "", "u123", FIRST!! + "extra", "x" + "a".repeat(32)!!)) {
            settings!!.setReadBlocked(invalid, true)
            settings!!.setUnsendBlocked(invalid, true)
            assertFalse(settings!!.isReadBlocked(invalid))
            assertFalse(settings!!.isUnsendBlocked(invalid))
        }
        assertTrue(values.isEmpty())
    }

    @Test
    fun preferenceKeysDoNotExposeTheConversationIdentifier() {
        settings()!!.setReadBlocked(FIRST, true)
        assertEquals(1, values.size.toLong())
        val key = values.keys.iterator()!!.next()
        assertTrue(key!!.matches(("chat_read\\.[0-9a-f]{64}").toRegex()))
        assertFalse(key!!.contains(FIRST))
    }

    @Test
    fun replyAndUnreadOptionsDefaultOffAndRequireReadProtection() {
        val settings = settings()
        values.put("module_enabled", true)
        assertFalse(settings!!.isReadOnReply(FIRST))
        assertFalse(settings!!.isKeepUnread(FIRST))
        settings!!.setReadOnReply(FIRST, true)
        settings!!.setKeepUnread(FIRST, true)
        assertFalse(settings!!.readsOnReply(FIRST))
        assertFalse(settings!!.keepsUnread(FIRST))
        settings!!.setReadBlocked(FIRST, true)
        assertTrue(settings!!.readsOnReply(FIRST))
        assertTrue(settings!!.keepsUnread(FIRST))
        settings!!.setReadBlocked(FIRST, false)
        assertTrue(settings!!.isReadOnReply(FIRST))
        assertTrue(settings!!.isKeepUnread(FIRST))
        assertFalse(settings!!.readsOnReply(FIRST))
    }

    @Test
    fun newReadOptionsStayIndependentAcrossChatsAndRespectMaster() {
        val settings = settings()
        settings!!.setReadBlocked(FIRST, true)
        settings!!.setReadOnReply(FIRST, true)
        settings!!.setKeepUnread(SECOND, true)
        assertFalse(settings!!.readsOnReply(FIRST))
        values.put("module_enabled", true)
        assertTrue(settings!!.readsOnReply(FIRST))
        assertFalse(settings!!.keepsUnread(FIRST))
        assertFalse(settings!!.readsOnReply(SECOND))
        assertFalse(settings!!.keepsUnread(SECOND))
    }

    private fun settings(): ChatPrivacySettings? {
        val editor =
            Proxy.newProxyInstance(
                SharedPreferences.Editor::class.java!!.getClassLoader(),
                arrayOf<Class<*>?>(SharedPreferences.Editor::class.java),
                { proxy, method, args ->
                    if (method!!.getName() == "putBoolean") {
                        values.put(args!![0] as String, args!![1] as Boolean)
                        return@newProxyInstance proxy
                    }
                    if (method!!.getName() == "apply") return@newProxyInstance null
                    throw UnsupportedOperationException(method!!.getName())
                },
            ) as SharedPreferences.Editor?
        val prefs =
            Proxy.newProxyInstance(
                SharedPreferences::class.java!!.getClassLoader(),
                arrayOf<Class<*>?>(SharedPreferences::class.java),
                { proxy, method, args ->
                    if (method!!.getName() == "getBoolean")
                        return@newProxyInstance (values as java.util.Map<String?, Boolean?>?)!!
                            .getOrDefault(args!![0] as String, args!![1] as Boolean)
                    if (method!!.getName() == "edit") return@newProxyInstance editor
                    throw UnsupportedOperationException(method!!.getName())
                },
            ) as SharedPreferences?
        return ChatPrivacySettings(prefs)
    }

    companion object {

        private val FIRST: String = "u" + "a".repeat(32)!!

        private val SECOND: String = "c" + "b".repeat(32)!!
    }
}
