package tw.orstudio.cleverline

import io.github.libxposed.api.XposedInterface
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method

/** Per-invocation state; never retain the API 102 Chain beyond interception. */
class HookCall(val thisObject: Any?, val args: Array<Any?>) {
    private val extras = mutableMapOf<String, Any?>()
    private var value: Any? = null
    private var failure: Throwable? = null
    internal var stopped = false

    fun getResult(): Any? = value

    fun hasThrowable() = failure != null

    fun getThrowable(): Throwable? = failure

    fun setResult(result: Any?) {
        value = result
        failure = null
        stopped = true
    }

    fun setThrowable(error: Throwable) {
        failure = error
        value = null
        stopped = true
    }

    fun setObjectExtra(key: String, item: Any?) {
        extras[key] = item
    }

    fun getObjectExtra(key: String): Any? = extras[key]

    inline fun <reified T : Any> restoreExtra(key: String, local: ThreadLocal<T?>) {
        val previous = getObjectExtra(key) as T?
        if (previous == null) local.remove() else local.set(previous)
    }

    internal fun outcome(): Any? {
        failure?.let { throw it }
        return value
    }
}

abstract class HookCallback {
    open fun beforeHookedMethod(param: HookCall) {}

    open fun afterHookedMethod(param: HookCall) {}
}

/** All hooks use modern libxposed interceptors, with local callback isolation. */
object Hooks {
    lateinit var framework: XposedInterface
    @PublishedApi
    internal val registrations = ThreadLocal<MutableList<XposedInterface.HookHandle>?>()

    internal inline fun <T> transaction(block: () -> T): T {
        val previous = registrations.get()
        val current = mutableListOf<XposedInterface.HookHandle>()
        registrations.set(current)
        var completed = false
        try {
            val result = block()
            completed = true
            previous?.addAll(current)
            return result
        } finally {
            if (previous == null) registrations.remove() else registrations.set(previous)
            if (!completed) for (handle in current.asReversed()) runCatching { handle.unhook() }
        }
    }

    internal fun remember(handle: XposedInterface.HookHandle): XposedInterface.HookHandle {
        registrations.get()?.add(handle)
        return handle
    }

    fun log(message: String) = framework.log(android.util.Log.INFO, "CleverLine", message)

    fun hookMethod(method: Method?, callback: HookCallback): XposedInterface.HookHandle =
        remember(
            framework.hook(requireNotNull(method)).intercept { chain ->
                dispatch(chain.thisObject, chain.args.toTypedArray(), callback) { args ->
                    chain.proceed(args)
                }
            }
        )

    internal fun dispatch(
        receiver: Any?,
        arguments: Array<Any?>,
        callback: HookCallback,
        proceed: (Array<Any?>) -> Any?,
    ): Any? {
        val call = HookCall(receiver, arguments)
        val originalArgs = arguments.copyOf()
        try {
            callback.beforeHookedMethod(call)
        } catch (error: Throwable) {
            originalArgs.copyInto(arguments)
            call.setResult(null)
            call.stopped = false
            report(error)
        }
        if (!call.stopped) {
            try {
                call.setResult(proceed(arguments))
            } catch (error: Throwable) {
                call.setThrowable(error)
            }
        }
        val savedResult = call.getResult()
        val savedFailure = call.getThrowable()
        try {
            callback.afterHookedMethod(call)
        } catch (error: Throwable) {
            if (savedFailure != null) call.setThrowable(savedFailure)
            else call.setResult(savedResult)
            report(error)
        }
        return call.outcome()
    }

    private fun report(error: Throwable) {
        if (::framework.isInitialized) log("Hook callback skipped: ${error.javaClass.simpleName}")
    }

    fun findClass(name: String, loader: ClassLoader?): Class<*> = Class.forName(name, false, loader)

    fun findAndHookMethod(
        owner: Class<*>,
        name: String,
        vararg parameters: Any?,
    ): XposedInterface.HookHandle {
        val callback = parameters.last() as HookCallback
        val types = parameters.dropLast(1).map { it as Class<*> }.toTypedArray()
        return hookMethod(owner.getDeclaredMethod(name, *types), callback)
    }

    fun findAndHookMethod(
        name: String,
        loader: ClassLoader?,
        method: String,
        vararg parameters: Any?,
    ) = findAndHookMethod(findClass(name, loader), method, *parameters)

    fun callMethod(receiver: Any, name: String, vararg arguments: Any?): Any? {
        val types =
            when {
                name == "getValue" && arguments.isEmpty() -> emptyArray()
                name == "setValue" && arguments.size == 1 -> arrayOf(Any::class.java)
                else -> error("Unsupported reflective operation")
            }
        try {
            return receiver.javaClass.getMethod(name, *types).invoke(receiver, *arguments)
        } catch (error: InvocationTargetException) {
            throw error.targetException
        }
    }
}
