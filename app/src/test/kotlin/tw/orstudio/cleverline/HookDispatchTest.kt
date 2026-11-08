package tw.orstudio.cleverline

import org.junit.Assert.*
import org.junit.Test

class HookDispatchTest {
    @Test
    fun nullableThreadScopeIsRestoredAfterNestedCalls() {
        val owned = ThreadLocal<Boolean?>()
        val callback =
            object : HookCallback() {
                override fun beforeHookedMethod(param: HookCall) {
                    param.setObjectExtra("previous", owned.get())
                    owned.set(true)
                }

                override fun afterHookedMethod(param: HookCall) {
                    param.restoreExtra<Boolean>("previous", owned)
                }
            }
        Hooks.dispatch(null, emptyArray(), callback) {
            assertEquals(true, owned.get())
            Hooks.dispatch(null, emptyArray(), callback) { null }
            assertEquals(true, owned.get())
        }
        assertNull(owned.get())
        owned.set(false)
        Hooks.dispatch(null, emptyArray(), callback) { null }
        assertEquals(false, owned.get())
        owned.remove()
    }

    @Test
    fun argumentsAndResultUseOneInvocation() {
        var calls = 0
        val result =
            Hooks.dispatch(
                null,
                arrayOf(1),
                object : HookCallback() {
                    override fun beforeHookedMethod(param: HookCall) {
                        param.args[0] = 2
                        param.setObjectExtra("value", 3)
                    }

                    override fun afterHookedMethod(param: HookCall) {
                        param.setResult(
                            (param.getResult() as Int) + (param.getObjectExtra("value") as Int)
                        )
                    }
                },
            ) { args ->
                calls++
                args[0]
            }
        assertEquals(5, result)
        assertEquals(1, calls)
    }

    @Test
    fun nullEarlyReturnStillRunsAfterWithoutOriginal() {
        var after = false
        val result =
            Hooks.dispatch(
                null,
                emptyArray(),
                object : HookCallback() {
                    override fun beforeHookedMethod(param: HookCall) {
                        param.setResult(null)
                    }

                    override fun afterHookedMethod(param: HookCall) {
                        after = true
                    }
                },
            ) {
                fail("Original must be suppressed")
            }
        assertNull(result)
        assertTrue(after)
    }

    @Test
    fun beforeFailureRestoresArgumentsAndRunsOriginalOnce() {
        var calls = 0
        val result =
            Hooks.dispatch(
                null,
                arrayOf(1),
                object : HookCallback() {
                    override fun beforeHookedMethod(param: HookCall) {
                        param.args[0] = 2
                        param.setResult(10)
                        error("callback")
                    }
                },
            ) { args ->
                calls++
                args[0]
            }
        assertEquals(1, result)
        assertEquals(1, calls)
    }

    @Test
    fun afterFailurePreservesOriginalExceptionWithoutRetry() {
        val original = IllegalArgumentException("original")
        var calls = 0
        val actual =
            assertThrows(IllegalArgumentException::class.java) {
                Hooks.dispatch(
                    null,
                    emptyArray(),
                    object : HookCallback() {
                        override fun afterHookedMethod(param: HookCall) {
                            assertSame(original, param.getThrowable())
                            error("callback")
                        }
                    },
                ) {
                    calls++
                    throw original
                }
            }
        assertSame(original, actual)
        assertEquals(1, calls)
    }

    @Test
    fun nestedCallsDoNotShareExtras() {
        val callback =
            object : HookCallback() {
                override fun beforeHookedMethod(param: HookCall) {
                    assertNull(param.getObjectExtra("x"))
                    param.setObjectExtra("x", param.args[0])
                }

                override fun afterHookedMethod(param: HookCall) {
                    assertEquals(param.args[0], param.getObjectExtra("x"))
                }
            }
        assertEquals(
            "inner",
            Hooks.dispatch(null, arrayOf("outer"), callback) {
                Hooks.dispatch(null, arrayOf("inner"), callback) { args -> args[0] }
            },
        )
    }
}
