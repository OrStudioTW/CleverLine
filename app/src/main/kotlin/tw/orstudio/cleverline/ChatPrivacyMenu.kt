package tw.orstudio.cleverline

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.widget.TextView
import java.lang.ref.WeakReference
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.lang.reflect.Proxy
import java.util.ArrayList
import java.util.Collections
import java.util.HashMap
import java.util.WeakHashMap

object ChatPrivacyMenu {
    private val FRAGMENT: String = "com.linecorp.chathistory.menu.ChatHistoryMenuFragment"
    private val contracts: MutableMap<String?, Contract?> = HashMap<String?, Contract?>()
    private var warningLogged: Boolean = false

    fun install(loader: ClassLoader?) {
        try {
            val fragment = loader!!.loadClass(FRAGMENT)
            val created =
                fragment!!.getDeclaredMethod("onViewCreated", View::class.java, Bundle::class.java)
            val destroyed = inheritedMethod(fragment, "onDestroyView")
            Hooks.hookMethod(
                created,
                object : HookCallback() {
                    override fun afterHookedMethod(param: HookCall) {
                        if (param.hasThrowable()) return
                        try {
                            val activity =
                                fragment.getMethod("getActivity").invoke(param.thisObject)
                                    as Activity?
                            if (activity == null || activity.isFinishing()) return
                            val version =
                                HostBuild.knownVersion(LineIdentity.verify(activity)) ?: return
                            if (version != "26.17.0" && version != "26.7.0") return
                            var contract = contracts.get(version)
                            if (contract == null) {
                                contract = Contract(loader, fragment, version == "26.17.0")
                                contracts.put(version, contract)
                            }
                            contract.attach(param.thisObject, activity)
                        } catch (error: Throwable) {
                            warn(error)
                        }
                    }
                },
            )
            Hooks.hookMethod(
                destroyed,
                object : HookCallback() {
                    override fun beforeHookedMethod(param: HookCall) {
                        if (FRAGMENT != param.thisObject!!.javaClass.name) return
                        try {
                            val activity =
                                fragment.getMethod("getActivity").invoke(param.thisObject)
                                    as Activity?
                            if (activity != null) ChatPrivacyControls.dismissOwnerDialog(activity)
                        } catch (error: Throwable) {
                            warn(error)
                        }
                    }
                },
            )
        } catch (error: Throwable) {
            warn(error)
        }
    }

    private class Contract
    @Throws(Exception::class)
    constructor(loader: ClassLoader?, fragment: Class<*>?, latest: Boolean) {
        val fragmentAdapter: Field?
        val fragmentData: Field?
        val chatId: Field?
        val items: Field?
        val titleResource: Field?
        val itemConstructor: Constructor<*>?
        val callbackType: Class<*>?
        val unit: Any?
        val notifyInserted: Method?
        val getActivity: Method?
        val getView: Method?
        val owned: MutableSet<Any?>? =
            Collections.newSetFromMap<Any?>(WeakHashMap<Any?, Boolean?>())

        init {
            val adapter = loader!!.loadClass(if (latest) "w50.s" else "xy.q")
            val adapterBase = loader.loadClass(if (latest) "ak8.f" else "i88.f")
            val data = loader.loadClass(if (latest) "w50.c3" else "xy.v2")
            val item = loader.loadClass(if (latest) "a60.z" else "bz.z")
            val itemBase = loader.loadClass(if (latest) "a60.a" else "bz.a")
            val itemInterface = loader.loadClass(if (latest) "ak8.f\$c" else "i88.f\$c")
            val holder = loader.loadClass(if (latest) "g60.o0" else "hz.n0")
            callbackType = loader.loadClass(if (latest) "ev8.l" else "lj8.l")
            if (
                (!adapterBase!!.isAssignableFrom(adapter) ||
                    !itemBase!!.isAssignableFrom(item) ||
                    !itemInterface!!.isAssignableFrom(item) ||
                    !callbackType!!.isInterface())
            ) {
                throw IllegalStateException("Native menu hierarchy mismatch")
            }
            fragmentAdapter = field(fragment, "c", adapter)
            fragmentData = field(fragment, "e", data)
            chatId = field(data, "a", String::class.java)
            items = field(adapterBase, "c", ArrayList::class.java)
            titleResource = field(itemBase, "c", Int::class.javaPrimitiveType)
            itemConstructor =
                item!!.getDeclaredConstructor(
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Boolean::class.javaPrimitiveType,
                    Boolean::class.javaPrimitiveType,
                    callbackType,
                )
            val invoke = callbackType.getMethod("invoke", Any::class.java)
            if (invoke.getReturnType() != Any::class.java)
                throw IllegalStateException("Callback mismatch")
            val unitType = loader.loadClass(if (latest) "nu8.i0" else "kotlin.Unit")
            val unitField = unitType!!.getDeclaredField(if (latest) "a" else "INSTANCE")
            if (unitField.getType() != unitType || !Modifier.isStatic(unitField.getModifiers())) {
                throw IllegalStateException("Native Unit mismatch")
            }
            unit = unitField.get(null)
            notifyInserted = adapter!!.getMethod("notifyItemInserted", Int::class.javaPrimitiveType)
            getActivity = fragment!!.getMethod("getActivity")
            getView = fragment.getMethod("getView")
            val bind = holder!!.getDeclaredMethod(if (latest) "I0" else "G0", itemInterface)
            val title = field(holder, "u", TextView::class.java)
            if (bind.getReturnType() != Void.TYPE || Modifier.isStatic(bind.getModifiers())) {
                throw IllegalStateException("Native row bind mismatch")
            }
            // Register only after every required native field/constructor/method has passed.
            Hooks.hookMethod(
                bind,
                object : HookCallback() {
                    override fun afterHookedMethod(param: HookCall) {
                        if (param.hasThrowable() || !owned!!.contains(param.args[0])) return
                        try {
                            val label = title!!.get(param.thisObject) as TextView?
                            label!!.setText("CleverLine")
                        } catch (error: Throwable) {
                            warn(error)
                        }
                    }
                },
            )
        }

        @Throws(Exception::class)
        fun attach(fragment: Any?, activity: Activity?) {
            val selectedChat = currentChat(fragment)
            if (!ChatPrivacySettings.isSupportedChatId(selectedChat)) return
            val adapter = fragmentAdapter!!.get(fragment)
            if (adapter == null) return
            val list = items!!.get(adapter) as ArrayList<Any?>?
            for (value in list!!) if (owned!!.contains(value)) return
            val settingsId = resource(activity, "string", "chatmenu_mainlist_button_othersettings")
            val row = resource(activity, "layout", "chathistory_menu_text_with_icon_item")
            val icon = resource(activity, "drawable", "chatmenu_ic_lock")
            var position = -1
            for (i in list.indices) {
                if (titleResource!!.getInt(list.get(i)) == settingsId) {
                    if (position >= 0) throw IllegalStateException("Ambiguous native settings row")
                    position = i + 1
                }
            }
            if (position < 0) return
            val owner = WeakReference<Any?>(fragment)
            val callback =
                Proxy.newProxyInstance(
                    callbackType!!.getClassLoader(),
                    arrayOf<Class<*>?>(callbackType),
                    { proxy, method, args ->
                        when (method!!.getName()) {
                            "hashCode" -> return@newProxyInstance System.identityHashCode(proxy)
                            "equals" ->
                                return@newProxyInstance args != null &&
                                    args.size == 1 &&
                                    proxy === args[0]
                            "toString" -> return@newProxyInstance "CleverLine chat menu action"
                            "invoke" -> {
                                try {
                                    val current = owner.get()
                                    if (current == null) return@newProxyInstance unit
                                    val currentActivity = getActivity!!.invoke(current) as Activity?
                                    val root = getView!!.invoke(current) as View?
                                    val currentChat = currentChat(current)
                                    if (
                                        (currentActivity != null &&
                                            root != null &&
                                            ChatPrivacySettings.isSupportedChatId(currentChat))
                                    ) {
                                        ChatPrivacyControls.showChatPrivacyDialog(
                                            currentActivity,
                                            currentChat,
                                            root,
                                        )
                                    }
                                } catch (error: Throwable) {
                                    warn(error)
                                }

                                return@newProxyInstance unit
                            }
                            else -> throw UnsupportedOperationException(method.getName())
                        }
                    },
                )
            // The host title resource is valid during native binding; the owned bind hook
            // replaces only this item's displayed label, preserving native icon/theme/click
            // handling.
            val entry = itemConstructor!!.newInstance(row, icon, settingsId, true, true, callback)
            owned!!.add(entry)
            list.add(position, entry)
            try {
                notifyInserted!!.invoke(adapter, position)
            } catch (error: Throwable) {
                list.remove(entry)
                owned.remove(entry)
                throw error
            }

            ModuleEntry.log("Chat menu privacy row attached")
        }

        @Throws(IllegalAccessException::class)
        fun currentChat(fragment: Any?): String? {
            val data = fragmentData!!.get(fragment)
            return if (data == null) null else chatId!!.get(data) as String?
        }
    }

    private fun resource(context: Activity?, type: String?, name: String?): Int {
        val id = context!!.getResources()!!.getIdentifier(name, type, ModuleEntry.LINE_PACKAGE)
        if (id == 0) throw IllegalStateException("Native menu resource missing")
        return id
    }

    @Throws(NoSuchMethodException::class)
    private fun inheritedMethod(type: Class<*>?, name: String?): Method? {
        var current = type
        while (current != null) {
            try {
                return current.getDeclaredMethod(name)
            } catch (ignored: NoSuchMethodException) {}

            current = current.getSuperclass()
        }
        throw NoSuchMethodException(name)
    }

    @Throws(Exception::class)
    private fun field(owner: Class<*>?, name: String?, type: Class<*>?): Field? {
        val field = owner!!.getDeclaredField(name)
        if (field.getType() != type || Modifier.isStatic(field.getModifiers())) {
            throw IllegalStateException("Native menu field mismatch")
        }
        field.setAccessible(true)
        return field
    }

    private fun warn(error: Throwable?) {
        if (warningLogged) return
        warningLogged = true
        ModuleEntry.log("Chat menu entry skipped: " + error!!.javaClass.getSimpleName())
    }
}
