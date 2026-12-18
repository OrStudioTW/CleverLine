package tw.orstudio.cleverline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatListPrivacyMenuTest {
    enum class Kind { SINGLE, GROUP, MEMO }
    class Model(@JvmField var id: String, @JvmField var kind: Kind)

    @Test
    fun regularAndPreviewAppendOnceAfterTheLastNativeRow() {
        for (extra in listOf(false, true)) {
            for (count in 1..6) {
                val rows = ChatListPrivacyMenu.Rows(count, extra)
                val total = count + if (extra) 1 else 0
                assertEquals(listOf(total), (1..total + 2).filter { rows.appendAfter(false) })
            }
        }
    }

    @Test
    fun emptyOrInterruptedGroupsNeverAppend() {
        assertFalse(ChatListPrivacyMenu.Rows(0, true).appendAfter(false))
        val rows = ChatListPrivacyMenu.Rows(2)
        assertFalse(rows.appendAfter(false))
        assertFalse(rows.appendAfter(true))
        assertFalse(rows.appendAfter(false))
    }

    @Test
    fun nestedRenderRestoresOnlyTheOuterCounter() {
        val current = ThreadLocal<ChatListPrivacyMenu.Rows?>()
        val outer = ChatListPrivacyMenu.Rows(2)
        current.set(outer)
        assertFalse(outer.appendAfter(false))
        Hooks.dispatch(null, emptyArray(), object : HookCallback() {
            override fun beforeHookedMethod(param: HookCall) {
                param.setObjectExtra("previous", current.get())
                current.set(ChatListPrivacyMenu.Rows(1))
            }
            override fun afterHookedMethod(param: HookCall) {
                param.restoreExtra<ChatListPrivacyMenu.Rows>("previous", current)
            }
        }) { assertTrue(current.get()!!.appendAfter(false)) }
        assertTrue(current.get()!!.appendAfter(false))
        assertFalse(outer.appendAfter(false))
    }

    @Test
    fun stalePreviewCannotOpenAnotherChat() {
        val type = Model::class.java
        val selection = ChatListPrivacyMenu.Selection(type, type.getField("id"), type.getField("kind"))
        val chat = "u" + "1".repeat(32)
        val model = Model(chat, Kind.SINGLE)
        assertTrue(selection.matches(model, chat))
        assertFalse(selection.matches(Model("c" + "2".repeat(32), Kind.GROUP), chat))
        model.kind = Kind.MEMO
        assertFalse(selection.matches(model, chat))
        assertFalse(selection.matches(null, chat))
    }
}
