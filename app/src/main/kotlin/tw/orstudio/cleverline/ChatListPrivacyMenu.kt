package tw.orstudio.cleverline

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Looper
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.util.ArrayList
import java.util.Collections
import java.util.IdentityHashMap

object ChatListPrivacyMenu {
    private var warned: Boolean = false
    @Volatile private var installed = false

    fun install(host: Context?, verifiedVersion: String?, binding: HostContract? = null) {
        if (host == null || installed) return
        if (binding == null) {
            SemanticRuntime.onReady("popup", "popup-menu") { install(host, verifiedVersion, it) }
            return
        }
        try {
            Hooks.transaction {
                val version = verifiedVersion
                val contract = Contract(binding)
                val latest = contract.latest
                val current = ThreadLocal<Frame?>()
                Hooks.hookMethod(
                    contract.actions,
                    object : HookCallback() {
                        override fun beforeHookedMethod(param: HookCall) {
                            param.setObjectExtra("cleverline.popup.previous", current.get())
                            current.remove()
                            if (!contract.ready || Looper.myLooper() != Looper.getMainLooper())
                                return
                            try {
                                val model = param.args[if (latest) 0 else 3]
                                if (!contract.chatModel!!.isInstance(model)) return
                                val id = contract.chatId!!.get(model) as String?
                                if (!ChatPrivacySettings.isSupportedChatId(id)) return
                                val type = contract.chatType!!.get(model)
                                val kind = type as? Enum<*>
                                if (
                                    kind == null ||
                                        !setOf("SINGLE", "GROUP", "ROOM", "OA").contains(kind.name)
                                )
                                    return
                                val dismiss: Any?
                                var buttons = 1
                                if (latest) {
                                    if (
                                        !contract.selectionDismiss!!
                                            .getDeclaringClass()
                                            .isInstance(param.args[1])
                                    )
                                        return
                                    dismiss = contract.selectionDismiss.get(param.args[1])
                                    buttons =
                                        (contract.actionList!!.invoke(null, model) as List<*>).size
                                } else dismiss = param.args[0]
                                if (buttons == 0) return
                                current.set(Frame(id, dismiss, buttons))
                                // Keep our sibling action in the same native restart group on every
                                // render.
                                val flags = if (latest) 3 else 5
                                param.args[flags] = param.args[flags] as Int or 4
                            } catch (error: Throwable) {
                                warn(error)
                            }
                        }

                        override fun afterHookedMethod(param: HookCall) {
                            param.restoreExtra<Frame>("cleverline.popup.previous", current)
                        }
                    },
                )
                Hooks.hookMethod(
                    contract.button,
                    object : HookCallback() {
                        override fun afterHookedMethod(param: HookCall) {
                            val frame = current.get()
                            if (
                                !contract.ready ||
                                    param.hasThrowable() ||
                                    frame == null ||
                                    frame.appended
                            )
                                return
                            if (--frame.remainingButtons > 0) return
                            // This runs before the native bottom-actions group closes, including
                            // restarts.
                            frame.appended = true
                            try {
                                val composer = param.args[4]
                                val context =
                                    contract.readLocal!!.invoke(composer, contract.contextKey)
                                val themed = context as? Context ?: return
                                val activity = activity(themed)
                                if (
                                    activity == null ||
                                        activity.isFinishing() ||
                                        activity.isDestroyed()
                                )
                                    return
                                val owner = WeakReference<Activity?>(activity)
                                val click =
                                    contract.callback(
                                        contract.function0,
                                        { args ->
                                            val target = owner.get()
                                            if (
                                                target == null ||
                                                    target.isFinishing() ||
                                                    target.isDestroyed()
                                            )
                                                return@callback
                                            try {
                                                contract.dismiss!!.invoke(frame.dismiss)
                                                ChatPrivacyControls.showChatPrivacyDialog(
                                                    target,
                                                    frame.chatId,
                                                    target.getWindow()!!.getDecorView(),
                                                )
                                            } catch (error: Throwable) {
                                                warn(error)
                                            }
                                        },
                                    )
                                val label =
                                    contract.callback(
                                        contract.function2,
                                        { args -> contract.label(args!![0]) },
                                    )
                                contract.button!!.invoke(
                                    null,
                                    click,
                                    null,
                                    null,
                                    label,
                                    composer,
                                    3076,
                                    6,
                                )
                                if (!contract.observed) {
                                    contract.observed = true
                                    ModuleEntry.log("Chat list privacy popup action appended")
                                }
                            } catch (error: Throwable) {
                                warn(error)
                            }
                        }
                    },
                )
                Hooks.hookMethod(
                    Activity::class.java.getDeclaredMethod("onDestroy"),
                    object : HookCallback() {
                        override fun beforeHookedMethod(param: HookCall) {
                            ChatPrivacyControls.dismissOwnerDialog(param.thisObject as Activity?)
                        }
                    },
                )
                contract.ready = true
                installed = true
                ModuleEntry.log("Chat list privacy popup hooks installed for " + version)
            }
        } catch (error: Throwable) {
            warn(error)
        }
    }

    private class Contract
    @Throws(Exception::class)
    constructor(binding: HostContract) {
        val latest = binding.flag("modern")
        val textModern = binding.flag("textModern")
        val chatModel: Class<*>?
        val function0: Class<*>?
        val function2: Class<*>?
        val chatId: Field?
        val chatType: Field?
        val selectionDismiss: Field?
        val actions: Method?
        val button: Method?
        val text: Method?
        val dismiss: Method?
        val readLocal: Method?
        val actionList: Method?
        val contextKey: Any?
        val unit: Any?
        @Volatile var ready: Boolean = false
        var observed: Boolean = false

        init {
            chatModel = binding.type("chatModel")
            function0 = binding.type("function0")
            function2 = binding.type("function2")
            chatId = binding.field("chatId")
            chatType = binding.field("chatType")
            selectionDismiss = if (latest) binding.field("selectionDismiss") else null
            actions = binding.method("actions")
            button = binding.method("button")
            text = binding.method("text")
            dismiss = binding.method("dismiss")
            readLocal = binding.method("readLocal")
            actionList = if (latest) binding.method("actionList") else null
            contextKey = binding.field("contextKey").get(null)
            unit = binding.field("unit").get(null)
        }

        @Throws(Exception::class)
        fun label(composer: Any?) {
            // Same native Text call and defaults as LINE's ordinary popup action labels.
            if (textModern)
                text!!.invoke(
                    null,
                    "CleverLine",
                    null,
                    0L,
                    null,
                    0L,
                    null,
                    null,
                    0L,
                    null,
                    null,
                    0L,
                    0,
                    false,
                    0,
                    0,
                    null,
                    null,
                    composer,
                    0,
                    0,
                    262142,
                )
            else
                text!!.invoke(
                    null,
                    "CleverLine",
                    null,
                    0L,
                    0L,
                    null,
                    null,
                    0L,
                    null,
                    null,
                    0L,
                    0,
                    false,
                    0,
                    0,
                    null,
                    null,
                    composer,
                    0,
                    0,
                    131070,
                )
        }

        fun callback(type: Class<*>?, action: Action?): Any? {
            return Proxy.newProxyInstance(
                type!!.getClassLoader(),
                arrayOf<Class<*>?>(type),
                { proxy, method, args ->
                    if (method!!.getDeclaringClass() == Any::class.java) {
                        return@newProxyInstance when (method.name) {
                            "equals" -> proxy === args?.get(0)
                            "hashCode" -> System.identityHashCode(proxy)
                            "toString" -> "CleverLine popup action"
                            else -> null
                        }
                    }
                    if (method.getName() == "invoke") {
                        action!!.invoke(args)
                        return@newProxyInstance unit
                    }
                    throw UnsupportedOperationException(method.getName())
                },
            )
        }
    }

    private fun interface Action {
        @Throws(Throwable::class) fun invoke(args: Array<Any?>?)
    }

    private class Frame(val chatId: String?, val dismiss: Any?, var remainingButtons: Int) {
        var appended: Boolean = false
    }

    private fun activity(context: Context?): Activity? {
        var context = context
        val seen = Collections.newSetFromMap<Context?>(IdentityHashMap<Context?, Boolean?>())
        while (context != null && seen.add(context)) {
            if (context is Activity) return context
            if (context !is ContextWrapper) return null
            context = (context as ContextWrapper).baseContext
        }
        return null
    }

    private fun warn(error: Throwable?) {
        if (!warned) {
            warned = true
            ModuleEntry.log("Chat list popup entry skipped: " + error!!.javaClass.getSimpleName())
        }
    }
}
