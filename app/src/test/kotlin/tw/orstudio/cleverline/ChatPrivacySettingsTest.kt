package tw.orstudio.cleverline

import android.content.SharedPreferences
import java.lang.reflect.Proxy
import java.util.HashMap
import org.junit.Assert.*
import org.junit.Test

class ChatPrivacySettingsTest {

    private val values: MutableMap<String?, Boolean?> = HashMap<String?, Boolean?>()
    private var commits = 0
    private var failNextCommit = false
    private var ignoreNextWrite = false

    @Test
    fun muteIsOptInPerChatAndIndependentOfHistoryAndRecall() {
        val settings = requireNotNull(settings())
        assertFalse(settings.isLocalMuteEnabled(FIRST))
        assertTrue(settings.setLocalMuteEnabled(FIRST, true, true))
        assertFalse(settings.mutesLocally(FIRST))
        values["module_enabled"] = true
        assertTrue(settings.mutesLocally(FIRST))
        assertFalse(settings.mutesLocally(SECOND))
        assertFalse(settings.preventsUnsend(FIRST))
        assertFalse(settings.showsRecallHistory(FIRST))
        settings.setUnsendBlocked(FIRST, true)
        assertTrue(settings.setLocalMuteEnabled(FIRST, false, true))
        assertFalse(settings.mutesLocally(FIRST))
        assertTrue(settings.preventsUnsend(FIRST))
        assertTrue(values.keys.none { it?.contains(FIRST) == true })
    }

    @Test
    fun muteDoesNotAcceptInvalidOrFailedWrites() {
        val settings = requireNotNull(settings())
        assertFalse(settings.setLocalMuteEnabled("invalid", true, true))
        failNextCommit = true
        assertFalse(settings.setLocalMuteEnabled(FIRST, true, true))
        assertFalse(settings.isLocalMuteEnabled(FIRST))
        assertTrue(values.isEmpty())
    }

    @Test
    fun nativeMuteOrUnknownBlocksOnlyEnabling() {
        val settings = requireNotNull(settings())
        for (state in listOf(false, null)) {
            val before = commits
            assertFalse(settings.setLocalMuteEnabled(FIRST, true, state))
            assertEquals(before, commits)
            assertFalse(settings.isLocalMuteEnabled(FIRST))
            assertTrue(settings.setLocalMuteEnabled(FIRST, true, true))
            assertTrue(settings.setLocalMuteEnabled(FIRST, false, state))
            assertFalse(settings.isLocalMuteEnabled(FIRST))
        }
    }

    @Test
    fun recallChoicesCommitAndDistinguishUnsetFromExplicitOff() {
        val settings = requireNotNull(settings())
        assertNull(settings.unsendChoice(FIRST))
        assertTrue(settings.setUnsendBlocked(FIRST, false))
        assertEquals(false, settings.unsendChoice(FIRST))
        assertTrue(settings.setRecallHistoryEnabled(FIRST, true))
        assertTrue(settings.isRecallHistoryEnabled(FIRST))
        assertNull(settings.unsendChoice(SECOND))
        settings.setReadBlocked(SECOND, true)
        assertEquals(2, commits)
    }

    @Test
    fun failedCommitRestoresMissingOrPreviousChoice() {
        val settings = requireNotNull(settings())
        failNextCommit = true
        assertFalse(settings.setUnsendBlocked(FIRST, true))
        assertNull(settings.unsendChoice(FIRST))
        assertTrue(settings.setUnsendBlocked(FIRST, true))
        failNextCommit = true
        assertFalse(settings.setUnsendBlocked(FIRST, false))
        assertTrue(settings.isUnsendBlocked(FIRST))
        assertEquals(5, commits)
    }

    @Test
    fun missingReadbackAndInvalidChatCannotReportSuccess() {
        val settings = requireNotNull(settings())
        ignoreNextWrite = true
        assertFalse(settings.setRecallHistoryEnabled(FIRST, true))
        assertFalse(settings.isRecallHistoryEnabled(FIRST))
        assertFalse(settings.setUnsendBlocked(null, true))
        assertFalse(settings.setRecallHistoryEnabled("invalid", true))
        assertTrue(values.isEmpty())
        assertEquals(2, commits)
    }

    @Test
    fun historyRequiresBothSwitchesAndDoesNotChangeCapture() {
        val settings = requireNotNull(settings())
        values["module_enabled"] = true
        settings.setUnsendBlocked(FIRST, true)
        assertFalse(settings.showsRecallHistory(FIRST))
        settings.setRecallHistoryEnabled(FIRST, true)
        assertTrue(settings.showsRecallHistory(FIRST))
        settings.setUnsendBlocked(SECOND, true)
        assertFalse(settings.showsRecallHistory(SECOND))
        settings.setUnsendBlocked(FIRST, false)
        assertFalse(settings.showsRecallHistory(FIRST))
        settings.setUnsendBlocked(FIRST, true)
        assertTrue(settings.showsRecallHistory(FIRST))
        values["module_enabled"] = false
        assertFalse(settings.showsRecallHistory(FIRST))
        values["module_enabled"] = true
        settings.setRecallHistoryEnabled(FIRST, false)
        assertTrue(settings.preventsUnsend(FIRST))
        assertFalse(settings.showsRecallHistory(FIRST))
        assertFalse(values.keys.any { it?.contains(FIRST) == true })
    }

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
                        if (!ignoreNextWrite) values.put(args!![0] as String, args!![1] as Boolean)
                        ignoreNextWrite = false
                        return@newProxyInstance proxy
                    }
                    if (method.name == "remove") {
                        values.remove(args!![0] as String)
                        return@newProxyInstance proxy
                    }
                    if (method.name == "commit") {
                        commits++
                        val success = !failNextCommit
                        failNextCommit = false
                        return@newProxyInstance success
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
                    if (method.name == "contains") return@newProxyInstance values.containsKey(args!![0] as String)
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
