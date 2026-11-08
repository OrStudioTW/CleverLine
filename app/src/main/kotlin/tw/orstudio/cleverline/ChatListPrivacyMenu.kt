package tw.orstudio.cleverline

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Looper
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.lang.reflect.Proxy
import java.util.ArrayList
import java.util.Collections
import java.util.IdentityHashMap

object ChatListPrivacyMenu {
    private var warned: Boolean = false

    fun install(host: Context?, verifiedVersion: String?) {
        try {
            Hooks.transaction {
                val version = HostBuild.knownVersion(verifiedVersion) ?: return
                val latest = version == "26.17.0"
                if (!latest && version != "26.7.0") return
                val contract = Contract(host!!.getClassLoader(), latest)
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
                ModuleEntry.log("Chat list privacy popup hooks installed for " + version)
            }
        } catch (error: Throwable) {
            warn(error)
        }
    }

    private class Contract
    @Throws(Exception::class)
    constructor(loader: ClassLoader?, val latest: Boolean) {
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
            val composer = loader!!.loadClass(if (latest) "j3.q" else "z2.k")
            val modifier = loader.loadClass(if (latest) "b4.m" else "androidx.compose.ui.e")
            function0 = loader.loadClass(if (latest) "ev8.a" else "lj8.a")
            function2 = loader.loadClass(if (latest) "ev8.p" else "lj8.p")
            val function1 = loader.loadClass(if (latest) "ev8.l" else "lj8.l")
            if (!function0!!.isInterface() || !function2!!.isInterface())
                throw IllegalStateException("Popup callback mismatch")
            val model = loader.loadClass(if (latest) "ej1.b" else "qv0.c3")
            chatModel = if (latest) model else loader.loadClass(model!!.getName() + "\$a")
            chatId = chatModel!!.getDeclaredField("a")
            if (
                chatId!!.getType() != String::class.java || Modifier.isStatic(chatId.getModifiers())
            ) {
                throw IllegalStateException("Popup chat model mismatch")
            }
            chatId.setAccessible(true)
            chatType = chatModel.getField("b")
            if (chatType!!.getType() != loader.loadClass(if (latest) "ej1.a" else "qv0.o2"))
                throw IllegalStateException("Popup chat type mismatch")
            if (latest) {
                actions =
                    nativeStatic(
                        loader
                            .loadClass("n71.f")!!
                            .getDeclaredMethod(
                                "a",
                                model,
                                function1,
                                composer,
                                Int::class.javaPrimitiveType,
                            )
                    )
                actionList = loader.loadClass("n71.f")!!.getDeclaredMethod("b", model)
                if (
                    actionList!!.getReturnType() != ArrayList::class.java ||
                        !Modifier.isStatic(actionList.getModifiers())
                ) {
                    throw IllegalStateException("Popup action list mismatch")
                }
                selectionDismiss = loader.loadClass("o71.g")!!.getField("a")
                if (
                    selectionDismiss!!.getType() != function0 ||
                        Modifier.isStatic(selectionDismiss.getModifiers())
                ) {
                    throw IllegalStateException("Popup dismiss callback mismatch")
                }
            } else {
                actions =
                    nativeStatic(
                        loader
                            .loadClass("rv0.l")!!
                            .getDeclaredMethod(
                                "b",
                                function0,
                                function1,
                                function1,
                                model,
                                composer,
                                Int::class.javaPrimitiveType,
                            )
                    )
                actionList = null
                selectionDismiss = null
            }
            button =
                nativeStatic(
                    loader
                        .loadClass(if (latest) "pa2.r" else "yt1.t")!!
                        .getDeclaredMethod(
                            "a",
                            function0,
                            modifier,
                            function2,
                            function2,
                            composer,
                            Int::class.javaPrimitiveType,
                            Int::class.javaPrimitiveType,
                        )
                )
            text =
                if (latest)
                    nativeStatic(
                        loader
                            .loadClass("d3.dh")!!
                            .getDeclaredMethod(
                                "c",
                                String::class.java,
                                modifier,
                                Long::class.javaPrimitiveType,
                                loader.loadClass("l2.x3"),
                                Long::class.javaPrimitiveType,
                                loader.loadClass("q5.i0"),
                                loader.loadClass("q5.o"),
                                Long::class.javaPrimitiveType,
                                loader.loadClass("x5.i"),
                                loader.loadClass("x5.h"),
                                Long::class.javaPrimitiveType,
                                Int::class.javaPrimitiveType,
                                Boolean::class.javaPrimitiveType,
                                Int::class.javaPrimitiveType,
                                Int::class.javaPrimitiveType,
                                function1,
                                loader.loadClass("m5.v3"),
                                composer,
                                Int::class.javaPrimitiveType,
                                Int::class.javaPrimitiveType,
                                Int::class.javaPrimitiveType,
                            )
                    )
                else
                    nativeStatic(
                        loader
                            .loadClass("u2.se")!!
                            .getDeclaredMethod(
                                "b",
                                String::class.java,
                                modifier,
                                Long::class.javaPrimitiveType,
                                Long::class.javaPrimitiveType,
                                loader.loadClass("z4.j0"),
                                loader.loadClass("z4.p"),
                                Long::class.javaPrimitiveType,
                                loader.loadClass("g5.i"),
                                loader.loadClass("g5.h"),
                                Long::class.javaPrimitiveType,
                                Int::class.javaPrimitiveType,
                                Boolean::class.javaPrimitiveType,
                                Int::class.javaPrimitiveType,
                                Int::class.javaPrimitiveType,
                                function1,
                                loader.loadClass("v4.c1"),
                                composer,
                                Int::class.javaPrimitiveType,
                                Int::class.javaPrimitiveType,
                                Int::class.javaPrimitiveType,
                            )
                    )
            dismiss = function0.getMethod("invoke")
            readLocal =
                loader
                    .loadClass(if (latest) "j3.b1" else "z2.l")!!
                    .getDeclaredMethod(
                        if (latest) "K" else "i",
                        loader.loadClass(if (latest) "j3.j3" else "z2.h2"),
                    )
            if (
                readLocal!!.getReturnType() != Any::class.java ||
                    Modifier.isStatic(readLocal.getModifiers())
            ) {
                throw IllegalStateException("Popup composition context mismatch")
            }
            val key =
                loader
                    .loadClass("androidx.compose.ui.platform.AndroidCompositionLocals_androidKt")!!
                    .getField("b")
            if (
                key.getType() != loader.loadClass(if (latest) "j3.c5" else "z2.z3") ||
                    !Modifier.isStatic(key.getModifiers())
            ) {
                throw IllegalStateException("Popup local context key mismatch")
            }
            contextKey = key.get(null)
            unit =
                loader
                    .loadClass(if (latest) "nu8.i0" else "kotlin.Unit")!!
                    .getField(if (latest) "a" else "INSTANCE")
                    .get(null)
        }

        @Throws(Exception::class)
        fun label(composer: Any?) {
            // Same native Text call and defaults as LINE's ordinary popup action labels.
            if (latest)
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

    private fun nativeStatic(method: Method?): Method? {
        if (
            (method!!.getReturnType() != Void.TYPE ||
                !Modifier.isPublic(method.getModifiers()) ||
                !Modifier.isStatic(method.getModifiers()))
        )
            throw IllegalStateException("Popup method mismatch")
        return method
    }

    private fun warn(error: Throwable?) {
        if (!warned) {
            warned = true
            ModuleEntry.log("Chat list popup entry skipped: " + error!!.javaClass.getSimpleName())
        }
    }
}
