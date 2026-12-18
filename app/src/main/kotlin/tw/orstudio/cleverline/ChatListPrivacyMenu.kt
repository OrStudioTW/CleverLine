package tw.orstudio.cleverline

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Looper
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Proxy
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
                                if (model == null || contract.selection.currentChat(model) == null) return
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
                                current.set(Frame(model, dismiss, buttons))
                                // Keep our sibling action in the same native restart group on every
                                // render.
                                val flags = if (latest) 3 else 5
                                param.args[flags] = (param.args[flags] as Int and 14.inv()) or 4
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
                            if (!contract.ready || frame == null || !frame.rows.appendAfter(param.hasThrowable())) return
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
                                val click = contract.click(activity, { frame.model }) {
                                    contract.dismiss!!.invoke(frame.dismiss)
                                } ?: return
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
                if ("previewActions" in binding.description.methods) {
                    runCatching { installPreview(binding, contract) }.onFailure {
                        ModuleEntry.log("Chat preview hooks unavailable: ${it.javaClass.simpleName}")
                    }
                } else if (latest) ModuleEntry.log("Chat preview actions not resolved")
            }
        } catch (error: Throwable) {
            warn(error)
        }
    }

    private fun installPreview(binding: HostContract, contract: Contract) {
        val items = binding.field("previewItems")
        val getter = binding.method("previewModel")
        val button = binding.method("previewButton")
        val lambda = binding.method("previewLambda")
        val text = binding.method("previewText")
        val current = ThreadLocal<Rows?>()
        val previous = "cleverline.preview.previous"
        val label = contract.callback(contract.function2) { args ->
            text.invoke(null, "CleverLine", args!![0], 6)
        }
        var observed = false
        Hooks.transaction {
            Hooks.hookMethod(binding.method("previewActions"), object : HookCallback() {
                override fun beforeHookedMethod(param: HookCall) {
                    param.setObjectExtra(previous, current.get())
                    current.remove()
                    if (Looper.myLooper() != Looper.getMainLooper()) return
                    val list = items.get(param.args[0]) as? List<*> ?: return
                    if (list.isEmpty()) return
                    current.set(Rows(list.size, param.args[1] != null))
                    param.args[5] = (param.args[5] as Int and 14.inv()) or 4
                }

                override fun afterHookedMethod(param: HookCall) {
                    param.restoreExtra<Rows>(previous, current)
                }
            })
            Hooks.hookMethod(button, object : HookCallback() {
                override fun afterHookedMethod(param: HookCall) {
                    if (current.get()?.appendAfter(param.hasThrowable()) != true) return
                    try {
                        val composer = param.args[2]
                        val context = contract.readLocal!!.invoke(composer, contract.contextKey) as? Context
                        val owner = activity(context) ?: return
                        if (!getter.declaringClass.isInstance(owner) || owner.isFinishing || owner.isDestroyed) return
                        val click = contract.click(owner, { getter.invoke(it) }) ?: return
                        val content = lambda.invoke(null, "CleverLine.preview".hashCode(), label, composer)
                        button.invoke(null, click, content, composer, 48)
                        if (!observed) {
                            observed = true
                            ModuleEntry.log("Chat preview privacy action appended")
                        }
                    } catch (error: Throwable) {
                        warn(error)
                    }
                }
            })
        }
        ModuleEntry.log("Chat preview privacy hooks installed")
    }

    internal class Selection(private val modelType: Class<*>, private val id: Field, private val type: Field) {
        fun matches(model: Any?, expected: String) = model != null && currentChat(model) == expected

        fun currentChat(model: Any): String? {
            if (!modelType.isInstance(model)) return null
            val kind = type.get(model) as? Enum<*> ?: return null
            if (kind.name !in setOf("SINGLE", "GROUP", "ROOM", "OA")) return null
            return (id.get(model) as? String)?.takeIf { ChatPrivacySettings.isSupportedChatId(it) }
        }
    }

    private class Contract
    @Throws(Exception::class)
    constructor(private val binding: HostContract) {
        val latest = binding.flag("modern")
        val textModern = binding.flag("textModern")
        val selection = Selection(binding.type("chatModel"), binding.field("chatId"), binding.field("chatType"))
        val function0: Class<*>?
        val function2: Class<*>?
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
            function0 = binding.type("function0")
            function2 = binding.type("function2")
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

        fun click(activity: Activity, model: (Activity) -> Any?, dismissPopup: () -> Unit = {}): Any? {
            val selected = selection.currentChat(model(activity) ?: return null) ?: return null
            val owner = WeakReference(activity)
            return callback(function0) {
                val target = owner.get() ?: return@callback
                if (target.isFinishing || target.isDestroyed) return@callback
                try {
                    if (!selection.matches(model(target), selected)) return@callback
                    dismissPopup()
                    ChatPrivacyControls.showChatPrivacyDialog(
                        target, selected, target.window.decorView, RecallDiagnostics.Source.CHAT_LIST,
                    ) {
                        val latestModel = model(target)
                        if (selection.matches(latestModel, selected))
                            NativeMuteState.read(binding, latestModel, selected)
                        else null
                    }
                } catch (error: Throwable) {
                    warn(error)
                }
            }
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

    private class Frame(val model: Any, val dismiss: Any?, buttons: Int) {
        val rows = Rows(buttons)
    }

    internal class Rows(count: Int, extra: Boolean = false) {
        private var remaining = if (count > 0 && extra) count + 1 else count

        fun appendAfter(failed: Boolean): Boolean {
            if (failed) remaining = 0
            return remaining > 0 && --remaining == 0
        }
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
