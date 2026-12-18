package tw.orstudio.cleverline

import org.junit.Assert.*
import org.junit.Test

class MessageNoticePolicyTest {
    private val policy = MessageNoticePolicy()
    private val direct = "u" + "a".repeat(32)
    private val group = "c" + "b".repeat(32)

    @Test fun shortcutMustBeSupportedAndConsistentWithChatExtras() {
        assertEquals(group, policy.owner(group, group, false))
        assertEquals(direct, policy.owner(direct, null, false))
        assertNull(policy.owner(group, direct, false))
        assertNull(policy.owner(null, group, false))
        assertNull(policy.owner(group, group, true))
        assertNull(policy.owner("invalid", null, false))
    }

    @Test fun interleavedUnmutedPostProtectsSummaryBeforeSystemListCatchesUp() {
        assertFalse(policy.suppress(direct, false, true, false, 0) { true })
        assertTrue(policy.suppress(group, false, true, true, 10) { true })
        assertFalse(policy.suppress(group, true, true, true, 15) { true })
        assertTrue(policy.suppress(group, false, true, true, 2000) { true })
        assertTrue(policy.suppress(group, true, true, true, 2010) { true })
    }

    @Test fun childAndMatchingSummaryAreSuppressedOnlyOnce() {
        assertTrue(policy.suppress(direct, false, true, true, 10) { error("unexpected query") })
        assertTrue(policy.suppress(direct, true, true, true, 25) { true })
        assertFalse(policy.suppress(direct, true, true, true, 26) { true })
    }

    @Test fun mixedOtherChatAndExpiredSummariesPassThrough() {
        assertTrue(policy.suppress(group, false, true, true, 0) { true })
        assertFalse(policy.suppress(group, true, true, true, 10) { false })
        assertTrue(policy.suppress(direct, false, true, true, 20) { true })
        assertFalse(policy.suppress(group, true, true, true, 30) { true })
        assertTrue(policy.suppress(group, false, true, true, 40) { true })
        assertFalse(policy.suppress(group, true, true, true, 1541) { true })
    }

    @Test fun invalidDisabledAndUnrecognizedNoticesInvalidatePendingSummary() {
        assertFalse(policy.suppress(null, false, true, true, 0) { true })
        assertFalse(policy.suppress("invalid", false, true, true, 0) { true })
        assertTrue(policy.suppress(group, false, true, true, 0) { true })
        assertFalse(policy.suppress(direct, false, true, false, 8) { true })
        assertFalse(policy.suppress(group, true, true, true, 10) { true })
        assertFalse(policy.suppress(group, false, false, true, 12) { true })
        assertFalse(policy.suppress(group, true, true, true, 13) { true })
    }
}
