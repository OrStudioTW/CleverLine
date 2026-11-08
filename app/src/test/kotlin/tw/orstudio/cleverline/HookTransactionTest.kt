package tw.orstudio.cleverline

import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Executable
import org.junit.Assert.*
import org.junit.Test

class HookTransactionTest {
    private fun handle(name: String, removed: MutableList<String>) =
        object : XposedInterface.HookHandle {
            override fun getExecutable(): Executable = Any::class.java.getMethod("toString")

            override fun getId(): String = name

            override fun unhook() {
                removed.add(name)
            }

            override fun replaceHook(hooker: XposedInterface.Hooker): XposedInterface.HookHandle =
                this
        }

    @Test
    fun failedFeatureUnhooksInReverseRegistrationOrder() {
        val removed = mutableListOf<String>()
        assertThrows(IllegalStateException::class.java) {
            Hooks.transaction {
                Hooks.remember(handle("first", removed))
                Hooks.remember(handle("second", removed))
                error("registration failed")
            }
        }
        assertEquals(listOf("second", "first"), removed)
        assertNull(Hooks.registrations.get())
    }

    @Test
    fun nestedSuccessIsStillRolledBackIfItsOwnerFails() {
        val removed = mutableListOf<String>()
        assertThrows(IllegalStateException::class.java) {
            Hooks.transaction {
                Hooks.remember(handle("outer", removed))
                Hooks.transaction { Hooks.remember(handle("inner", removed)) }
                error("outer failed")
            }
        }
        assertEquals(listOf("inner", "outer"), removed)
    }

    @Test
    fun successfulFeatureKeepsHooksAndClearsTransactionState() {
        val removed = mutableListOf<String>()
        Hooks.transaction { Hooks.remember(handle("keep", removed)) }
        assertTrue(removed.isEmpty())
        assertNull(Hooks.registrations.get())
    }
}
