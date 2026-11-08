package tw.orstudio.cleverline

import android.content.SharedPreferences
import java.lang.reflect.Proxy
import java.util.HashMap
import org.junit.Assert.*
import org.junit.Test

class ReplyReadTicketsTest {

    private val values: MutableMap<String?, String?> = HashMap<String?, String?>()

    @Test
    fun retryAndRecreationRetainFirstBoundaryAndOptions() {
        val first = store()
        assertEquals(100, first!!.first(CHAT, 7, { ticket(100) })!!.boundary)
        val retry = store()!!.first(CHAT, 7, { ReplyReadState.Ticket(CHAT, 200, false, true) })
        assertEquals(100, retry!!.boundary)
        assertTrue(retry!!.remote)
        assertFalse(retry!!.local)
        assertEquals(300, store()!!.first(CHAT, 8, { ticket(300) })!!.boundary)
    }

    @Test
    fun successfulSendCannotBeReinterpretedAsANewerReply() {
        val store = store()
        store!!.first(CHAT, 7, { ticket(100) })
        store!!.complete(CHAT, 7)
        assertNull(store()!!.first(CHAT, 7, { ticket(300) }))
        assertTrue(values.containsValue("done"))
    }

    @Test
    fun invalidKeysAndCorruptRecordsNeverInventAReadBoundary() {
        val store = store()
        assertNull(store!!.first("invalid", 7, { ticket(100) }))
        assertNull(store!!.first(CHAT, -1, { ticket(100) }))
        assertTrue(values.isEmpty())
        store!!.first(CHAT, 7, { ticket(100) })
        val key = values.keys.iterator()!!.next()
        assertTrue(key!!.matches(("reply\\.[0-9a-f]{64}").toRegex()))
        assertFalse(key!!.contains(CHAT))
        values.put(key, "broken")
        assertNull(store!!.first(CHAT, 7, { ticket(999) }))
    }

    private fun ticket(boundary: Long): ReplyReadState.Ticket? {
        return ReplyReadState.Ticket(CHAT, boundary, true, false)
    }

    private fun store(): ReplyReadTickets? {
        val editor =
            Proxy.newProxyInstance(
                SharedPreferences.Editor::class.java!!.getClassLoader(),
                arrayOf<Class<*>?>(SharedPreferences.Editor::class.java),
                { proxy, method, args ->
                    if (method!!.getName() == "putString") {
                        values.put(args!![0] as String, args!![1] as String?)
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
                    if (method!!.getName() == "getString")
                        return@newProxyInstance (values as java.util.Map<String?, String?>?)!!
                            .getOrDefault(args!![0] as String, args!![1] as String?)
                    if (method!!.getName() == "edit") return@newProxyInstance editor
                    throw UnsupportedOperationException(method!!.getName())
                },
            ) as SharedPreferences?
        return ReplyReadTickets(prefs)
    }

    companion object {

        private val CHAT: String = "u" + "a".repeat(32)!!
    }
}
