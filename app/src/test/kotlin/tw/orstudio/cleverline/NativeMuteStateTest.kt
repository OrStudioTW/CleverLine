package tw.orstudio.cleverline

import org.junit.Assert.*
import org.junit.Test
import tw.orstudio.cleverline.resolver.Bindings

class NativeMuteStateTest {
    class Model(@JvmField var chat: String, @JvmField var on: Boolean, @JvmField var valid: Boolean)

    private val first = "u" + "a".repeat(32)
    private val second = "c" + "b".repeat(32)
    private val model = Model(first, true, true)

    private fun contract(validity: Boolean, known: Boolean = true): HostContract {
        val owner = "L${Model::class.java.name.replace('.', '/')};"
        val fields = mutableMapOf("chatId" to "$owner->chat:Ljava/lang/String;")
        if (known) fields["notificationOn"] = "$owner->on:Z"
        if (validity) fields["validChat"] = "$owner->valid:Z"
        return HostContract(Bindings("test", emptyMap(), emptyMap(), fields), javaClass.classLoader!!)
    }

    @Test fun rereadsNotificationAndRejectsMovedChat() {
        val binding = contract(false)
        assertEquals(true, NativeMuteState.read(binding, model, first))
        model.on = false
        assertEquals(false, NativeMuteState.read(binding, model, first))
        model.chat = second
        assertNull(NativeMuteState.read(binding, model, first))
        assertEquals(false, NativeMuteState.read(binding, model, second))
    }

    @Test fun incompatibleUnknownAndInvalidRowsFailClosed() {
        val binding = contract(true)
        assertNull(NativeMuteState.read(contract(false, false), model, first))
        assertNull(NativeMuteState.read(binding, "invalid", first))
        assertNull(NativeMuteState.read(binding, null, first))
        model.valid = false
        assertNull(NativeMuteState.read(binding, model, first))
        model.valid = true
        model.chat = "unsupported"
        assertNull(NativeMuteState.read(binding, model, model.chat))
    }

    @Test fun onlyLocalMuteWithNativeNotificationsOnGetsColor() {
        for (on in listOf(true, false, null)) {
            assertEquals(on == true, NativeMuteState.colored(on, true, true))
            assertFalse(NativeMuteState.colored(on, false, true))
            assertFalse(NativeMuteState.colored(on, true, false))
        }
    }

    @Test fun titleUsesNativePositionAndPreservesHostList() {
        val original = listOf("block", "scheduled_message", "draft")
        val decorated = ComposeMuteTitle.decorate(original, { it as String }) { ComposeMuteTitle.TAG }
        assertEquals(listOf("block", ComposeMuteTitle.TAG, "scheduled_message", "draft"), decorated)
        assertEquals(3, original.size)
        assertSame(decorated, ComposeMuteTitle.decorate(decorated, { it as String }) { error("duplicate") })
        assertEquals(listOf(ComposeMuteTitle.TAG), ComposeMuteTitle.decorate(emptyList<Any>(), { null }) { ComposeMuteTitle.TAG })
    }

    @Test fun existingNativeMuteIsNeverRecoloredOrDuplicated() {
        val original = listOf("mute", "draft")
        assertSame(original, ComposeMuteTitle.decorate(original, { it as String }) { error("native") })
    }
}
