package tw.orstudio.cleverline

import com.highcapable.yukihookapi.runtime.bridge.HookRegistrationBridge
import com.highcapable.yukihookapi.runtime.bridge.hooker.ChainHookerBridge
import com.highcapable.yukihookapi.runtime.bridge.hooker.HookPoint
import com.highcapable.yukihookapi.runtime.bridge.hooker.HookerBridge
import java.lang.reflect.Member
import org.junit.Assert.*
import org.junit.Test

class YukiHookBackendTest {
    private val method = String::class.java.getMethod("substring", Int::class.javaPrimitiveType)
    private val secondMethod = String::class.java.getMethod("length")

    @Test
    fun blockedRecallSkipsOriginalEvenWhenArchiveHasNoContent() {
        val registrations = Registrations()
        val backend = YukiHookBackend(registrations)
        val success = Any()
        var originalCalls = 0
        backend.register(method, object : HookCallback() {
            override fun beforeHookedMethod(param: HookCall) {
                param.setResult(success)
                runCatching { error("archive unavailable") }
            }
        })
        val result = registrations.active.getValue(method).intercept(chain { originalCalls++ })
        assertSame(success, result)
        assertEquals(0, originalCalls)
    }

    @Test
    fun chainPreservesReceiverArgumentsResultAndOriginalFailure() {
        val registrations = Registrations()
        val backend = YukiHookBackend(registrations)
        val hostFailure = IllegalArgumentException("host failure")
        val handle = backend.register(method, object : HookCallback() {
            override fun beforeHookedMethod(param: HookCall) {
                assertEquals("host", param.thisObject)
                param.args[0] = 2
            }

            override fun afterHookedMethod(param: HookCall) {
                if (!param.hasThrowable()) param.setResult("${param.getResult()}!")
            }
        })

        val interceptor = registrations.active.getValue(method)
        assertEquals("2!", interceptor.intercept(chain { it.single() }))
        assertSame(hostFailure, assertThrows(IllegalArgumentException::class.java) {
            interceptor.intercept(chain { throw hostFailure })
        })
        handle.remove()
        assertTrue(registrations.active.isEmpty())
    }

    @Test
    fun rejectedRegistrationRollsBackPreviouslyRegisteredYukiHooks() {
        val registrations = Registrations()
        val backend = YukiHookBackend(registrations)
        val callback = object : HookCallback() {}
        registrations.rejected = secondMethod

        val failure = assertThrows(IllegalStateException::class.java) {
            Hooks.transaction {
                Hooks.remember(backend.register(method, callback))
                Hooks.remember(backend.register(secondMethod, callback))
            }
        }

        assertEquals("rejected registration", failure.message)
        assertEquals(listOf(method), registrations.removed)
        assertTrue(registrations.active.isEmpty())
        assertNull(Hooks.registrations.get())
    }

    private fun chain(original: (Array<out Any?>) -> Any?) = object : ChainHookerBridge.Chain {
        override val member = method
        override val instance = "host"
        override val args = listOf(1)
        override fun getArg(index: Int) = args[index]
        override fun proceed() = error("Expected explicit arguments")
        override fun proceed(args: Array<out Any?>) = original(args)
        override fun proceedWith(instance: Any) = error("Unexpected receiver change")
        override fun proceedWith(instance: Any, args: Array<out Any?>) = error("Unexpected receiver change")
    }

    private class Registrations : HookRegistrationBridge {
        override val defaultPriority = 50
        override val lowestPriority = 0
        override val highestPriority = 100
        val active = mutableMapOf<Member, ChainHookerBridge>()
        val removed = mutableListOf<Member>()
        var rejected: Member? = null

        override fun hook(target: HookPoint, priority: Int, hooker: HookerBridge, id: String?): HookerBridge {
            assertEquals(defaultPriority, priority)
            assertNull(id)
            val member = (target as HookPoint.Executable).value
            check(member != rejected) { "rejected registration" }
            active[member] = hooker as ChainHookerBridge
            return object : HookerBridge {
                override fun remove() {
                    active.remove(member)
                    removed.add(member)
                }
            }
        }

        override fun deoptimize(member: Member) = error("Unexpected deoptimization")
        override fun replace(handle: HookerBridge, replacement: HookerBridge) =
            error("Unexpected replacement")
    }
}
