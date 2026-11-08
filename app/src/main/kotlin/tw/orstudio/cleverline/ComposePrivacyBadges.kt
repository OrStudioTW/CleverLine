package tw.orstudio.cleverline

import android.content.Context
import android.content.SharedPreferences
import android.graphics.BlendMode
import android.graphics.BlendModeColorFilter
import android.graphics.Color
import android.os.Build
import android.os.Looper
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.atomic.AtomicLong

object ComposePrivacyBadges {
    private val READ: String = "cleverline.avoid_read"
    private val RECALL: String = "cleverline.prevent_unsend"
    private var active: Controller? = null
    private var warned: Boolean = false

    fun install(host: Context?, verifiedVersion: String?, settings: ChatPrivacySettings?) {
        try {
            Hooks.transaction {
                val version = HostBuild.knownVersion(verifiedVersion) ?: return
                val latest = version == "26.17.0"
                if (!latest && version != "26.7.0") return
                val loader = host!!.getClassLoader()
                val pkg = if (latest) "p71." else "sv0."
                val renderer = loader!!.loadClass(pkg + (if (latest) "j1" else "k1"))
                val common = loader.loadClass(pkg + "i")
                val badge = loader.loadClass(pkg + "d")
                val composer = loader.loadClass(if (latest) "j3.q" else "z2.k")
                val modifier = loader.loadClass(if (latest) "b4.m" else "androidx.compose.ui.e")
                val function = loader.loadClass(if (latest) "ev8.a" else "lj8.a")
                val chat = field(common, "a", String::class.java)
                field(common, "i", Int::class.javaObjectType)
                val tag = field(badge, "g", String::class.java)
                val construct =
                    badge!!.getConstructor(
                        List::class.java,
                        loader.loadClass("kotlin.Pair"),
                        Int::class.javaObjectType,
                        Set::class.java,
                        Long::class.javaPrimitiveType,
                        Set::class.java,
                        String::class.java,
                        Int::class.javaPrimitiveType,
                    )
                val pair =
                    loader
                        .loadClass("kotlin.Pair")!!
                        .getConstructor(Any::class.java, Any::class.java)
                val trailing =
                    method(
                        renderer!!.getDeclaredMethod(
                            "b",
                            common,
                            modifier,
                            Set::class.java,
                            function,
                            composer,
                            Int::class.javaPrimitiveType,
                            Int::class.javaPrimitiveType,
                        ),
                        Void.TYPE,
                    )
                val icons =
                    method(
                        if (latest)
                            renderer.getDeclaredMethod(
                                "a",
                                Int::class.javaPrimitiveType,
                                modifier,
                                composer,
                                String::class.java,
                                List::class.java,
                            )
                        else
                            renderer.getDeclaredMethod(
                                "a",
                                Int::class.javaPrimitiveType,
                                modifier,
                                String::class.java,
                                List::class.java,
                                composer,
                            ),
                        Void.TYPE,
                    )
                val listIndex = if (latest) 4 else 3
                val composerIndex = if (latest) 2 else 4
                val badgeRender =
                    method(
                        renderer.getDeclaredMethod(
                            "c",
                            badge,
                            modifier,
                            composer,
                            Int::class.javaPrimitiveType,
                        ),
                        Void.TYPE,
                    )
                val iconRow =
                    method(
                        if (latest)
                            renderer.getDeclaredMethod(
                                "d",
                                List::class.java,
                                modifier,
                                composer,
                                Int::class.javaPrimitiveType,
                            )
                        else
                            renderer.getDeclaredMethod(
                                "d",
                                Int::class.javaPrimitiveType,
                                modifier,
                                List::class.java,
                                composer,
                            ),
                        Void.TYPE,
                    )
                val arrangement = loader.loadClass(if (latest) "c2.i" else "a2.b")
                val start = arrangement!!.getField("a").get(null)
                val spaced =
                    loader
                        .loadClass(if (latest) "c2.i\$j" else "a2.b\$j")!!
                        .getConstructor(
                            Float::class.javaPrimitiveType,
                            Boolean::class.javaPrimitiveType,
                            loader.loadClass(if (latest) "c2.i\$k" else "lj8.p"),
                        )
                        .newInstance(4.0f, true, null)
                val rowPolicy =
                    method(
                        loader
                            .loadClass(if (latest) "c2.v3" else "a2.t1")!!
                            .getDeclaredMethod(
                                "a",
                                loader.loadClass(if (latest) "c2.i\$e" else "a2.b\$e"),
                                loader.loadClass(if (latest) "b4.b\$c" else "m3.d\$c"),
                                composer,
                                Int::class.javaPrimitiveType,
                            ),
                        loader.loadClass(if (latest) "c2.x3" else "a2.u1"),
                    )
                val image =
                    method(
                        loader
                            .loadClass(if (latest) "u1.t1" else "s1.c1")!!
                            .getDeclaredMethod(
                                "a",
                                loader.loadClass(if (latest) "m4.a" else "x3.b"),
                                String::class.java,
                                modifier,
                                loader.loadClass(if (latest) "b4.b" else "m3.d"),
                                loader.loadClass(if (latest) "z4.n" else "i4.m"),
                                Float::class.javaPrimitiveType,
                                loader.loadClass(if (latest) "i4.d0" else "t3.d0"),
                                composer,
                                Int::class.javaPrimitiveType,
                                Int::class.javaPrimitiveType,
                            ),
                        Void.TYPE,
                    )
                var whiteTint: Any? = null
                if (latest) {
                    whiteTint =
                        loader
                            .loadClass("i4.t")!!
                            .getConstructor(
                                Int::class.javaPrimitiveType,
                                Long::class.javaPrimitiveType,
                            )
                            .newInstance(5, (Color.WHITE.toLong() and 0xffffffffL) shl 32)
                } else if (Build.VERSION.SDK_INT >= 29) {
                    whiteTint =
                        loader
                            .loadClass("t3.r")!!
                            .getConstructor(
                                Long::class.javaPrimitiveType,
                                Int::class.javaPrimitiveType,
                                BlendModeColorFilter::class.java,
                            )
                            .newInstance(
                                (Color.WHITE.toLong() and 0xffffffffL) shl 32,
                                5,
                                BlendModeColorFilter(Color.WHITE, BlendMode.SRC_IN),
                            )
                }
                val flowType = loader.loadClass(if (latest) "ly8.b3" else "pm8.f3")
                val makeFlow =
                    method(
                        loader
                            .loadClass(if (latest) "ly8.d3" else "pm8.h3")!!
                            .getDeclaredMethod("a", Any::class.java),
                        loader.loadClass(if (latest) "ly8.c3" else "pm8.g3"),
                    )
                val collect =
                    method(
                        loader
                            .loadClass(if (latest) "ap4.c" else "z2.o3")!!
                            .getDeclaredMethod(
                                if (latest) "c" else "b",
                                flowType,
                                composer,
                                Int::class.javaPrimitiveType,
                            ),
                        loader.loadClass(if (latest) "j3.l2" else "z2.p1"),
                    )
                val value = collect!!.getReturnType().getMethod("getValue")
                val paletteKey = loader.loadClass(if (latest) "ra2.r" else "au1.v")!!.getField("a")
                if (
                    (!Modifier.isStatic(paletteKey.getModifiers()) ||
                        (paletteKey.getType() !=
                            loader.loadClass(if (latest) "j3.c5" else "z2.z3")))
                )
                    throw IllegalStateException("Compose palette mismatch")
                val themeKey = paletteKey.get(null)
                val readPalette =
                    instanceMethod(
                        loader
                            .loadClass(if (latest) "j3.b1" else "z2.l")!!
                            .getDeclaredMethod(
                                if (latest) "K" else "i",
                                loader.loadClass(if (latest) "j3.j3" else "z2.h2"),
                            ),
                        Any::class.java,
                    )
                val paletteColor =
                    instanceMethod(
                        loader
                            .loadClass(if (latest) "p92.a" else "ys1.a")!!
                            .getDeclaredMethod("a", Int::class.javaPrimitiveType),
                        Long::class.javaPrimitiveType,
                    )
                val flow = makeFlow!!.invoke(null, 0L)
                if (!flowType!!.isInstance(flow))
                    throw IllegalStateException("Compose flow mismatch")
                val setValue = flow!!.javaClass.getMethod("setValue", Any::class.java)
                setValue.setAccessible(true)
                val readIcon = resource(host, "drawable", "camera_slider_beauty_eye")
                val recallIcon = resource(host, "drawable", "camera_ic_ocr_instant_on")
                val green = resource(host, "color", "primaryFill")
                val gray = resource(host, "color", "quaternaryNeutralFill")
                val controller =
                    Controller(construct, pair, tag, collect, value, flow, readIcon, recallIcon)
                val currentChat = ThreadLocal<String?>()
                Hooks.hookMethod(
                    trailing,
                    object : HookCallback() {
                        override fun beforeHookedMethod(param: HookCall) {
                            param.setObjectExtra("cleverline.compose.previous", currentChat.get())
                            currentChat.remove()
                            if (!controller.ready || Looper.myLooper() != Looper.getMainLooper())
                                return
                            controller.noteRender()
                            try {
                                val id = chat!!.get(param.args[0]) as String?
                                if (!ChatPrivacySettings.isSupportedChatId(id)) return
                                currentChat.set(id)
                                // A preference-flow invalidation must rebuild the native trailing
                                // list.

                                param.args[5] = (param.args[5] as Int and 14.inv()) or 4
                            } catch (error: Throwable) {
                                warn(error)
                            }
                        }

                        override fun afterHookedMethod(param: HookCall) {
                            param.restoreExtra<String>("cleverline.compose.previous", currentChat)
                        }
                    },
                )
                Hooks.hookMethod(
                    icons,
                    object : HookCallback() {
                        override fun beforeHookedMethod(param: HookCall) {
                            if (!controller.ready || Looper.myLooper() != Looper.getMainLooper())
                                return
                            try {
                                val original = param.args[listIndex] as List<*>?
                                val id =
                                    if (original is ComposeBadgeList) original.chatId
                                    else currentChat.get()
                                if (!ChatPrivacySettings.isSupportedChatId(id)) return
                                // Observe in the native caller's composition scope, on both
                                // preference
                                // states.

                                val observed =
                                    controller.collect!!.invoke(
                                        null,
                                        controller.flow,
                                        param.args[composerIndex],
                                        0,
                                    )
                                controller.value!!.invoke(observed)
                                val palette =
                                    readPalette!!.invoke(param.args[composerIndex], themeKey)
                                val activeColor = (paletteColor!!.invoke(palette, green) as Long?)!!
                                val inactiveColor = (paletteColor.invoke(palette, gray) as Long?)!!
                                val read =
                                    controller.badge(
                                        READ,
                                        controller.readIcon,
                                        settings!!.blocksReadReceipt(id) &&
                                            ReadReceiptBlocker.isAvailable,
                                        activeColor,
                                        inactiveColor,
                                    )
                                val recall =
                                    controller.badge(
                                        RECALL,
                                        controller.recallIcon,
                                        settings.preventsUnsend(id) && UnsendBlocker.isAvailable,
                                        activeColor,
                                        inactiveColor,
                                    )
                                param.args[listIndex] =
                                    ComposeBadgeList(
                                        id,
                                        original,
                                        java.util.function.Predicate<Any?>({
                                            controller.isOwned(it)
                                        }),
                                        read,
                                        recall,
                                    )
                                param.args[0] = (param.args[0] as Int and 896.inv()) or 256
                                controller.noteAppend()
                            } catch (error: Throwable) {
                                warn(error)
                            }
                        }
                    },
                )
                val ownedIcon = ThreadLocal<String?>()
                val ownedRow = ThreadLocal<Boolean?>()
                Hooks.hookMethod(
                    iconRow,
                    object : HookCallback() {
                        override fun beforeHookedMethod(param: HookCall) {
                            param.setObjectExtra("cleverline.row.previous", ownedRow.get())
                            ownedRow.set(
                                controller.ready &&
                                    param.args[if (latest) 0 else 2] is ComposeBadgeList
                            )
                        }

                        override fun afterHookedMethod(param: HookCall) {
                            param.restoreExtra<Boolean>("cleverline.row.previous", ownedRow)
                        }
                    },
                )
                Hooks.hookMethod(
                    rowPolicy,
                    object : HookCallback() {
                        override fun beforeHookedMethod(param: HookCall) {
                            // Only the outer end-icon row uses Start; the badge's inner Row uses
                            // Center.

                            if (java.lang.Boolean.TRUE == ownedRow.get() && param.args[0] === start)
                                param.args[0] = spaced
                        }
                    },
                )
                Hooks.hookMethod(
                    badgeRender,
                    object : HookCallback() {
                        override fun beforeHookedMethod(param: HookCall) {
                            param.setObjectExtra("cleverline.icon.previous", ownedIcon.get())
                            ownedIcon.remove()
                            if (controller.ready)
                                ownedIcon.set(controller.description(param.args[0]))
                        }

                        override fun afterHookedMethod(param: HookCall) {
                            param.restoreExtra<String>("cleverline.icon.previous", ownedIcon)
                        }
                    },
                )
                val tint = whiteTint
                Hooks.hookMethod(
                    image,
                    object : HookCallback() {
                        override fun beforeHookedMethod(param: HookCall) {
                            val label = ownedIcon.get()
                            if (!controller.ready || label == null) return
                            param.args[1] = label
                            var defaults = param.args[9] as Int and 2.inv()
                            if (tint != null) {
                                param.args[6] = tint
                                defaults = defaults and 64.inv()
                            }
                            param.args[9] = defaults
                        }
                    },
                )
                controller.listener = { prefs, key ->
                    try {
                        setValue.invoke(flow, controller.revision.incrementAndGet())
                    } catch (error: Throwable) {
                        warn(error)
                    }
                }
                host
                    .getSharedPreferences("tw.orstudio.cleverline.settings", Context.MODE_PRIVATE)!!
                    .registerOnSharedPreferenceChangeListener(controller.listener)
                active = controller
                controller.ready = true
                ModuleEntry.log("Compose chat privacy badge hooks installed for " + version)
            }
        } catch (error: Throwable) {
            warn(error)
        }
    }

    private class Controller(
        val construct: Constructor<*>?,
        val pair: Constructor<*>?,
        val tag: Field?,
        val collect: Method?,
        val value: Method?,
        val flow: Any?,
        val readIcon: Int,
        val recallIcon: Int,
    ) {
        val revision: AtomicLong = AtomicLong()
        var listener: SharedPreferences.OnSharedPreferenceChangeListener? = null
        @Volatile var ready: Boolean = false
        var renderSeen: Boolean = false
        var appendSeen: Boolean = false

        @Throws(Exception::class)
        fun badge(
            name: String?,
            icon: Int,
            enabled: Boolean,
            activeColor: Long,
            inactiveColor: Long,
        ): Any? {
            val color = if (enabled) activeColor else inactiveColor
            return ComposeBadgeFactory.create(
                construct,
                pair,
                icon,
                color,
                name!! + (if (enabled) ".on" else ".off"),
            )
        }

        fun isOwned(badge: Any?): Boolean {
            return description(badge) != null
        }

        fun description(badge: Any?): String? {
            if (!tag!!.getDeclaringClass().isInstance(badge)) return null
            try {
                val name = tag.get(badge)
                if ((READ + ".on") == name) return "避免顯示已讀：已開啟"
                if ((READ + ".off") == name) return "避免顯示已讀：已關閉"
                if ((RECALL + ".on") == name) return "避免回收訊息：已開啟"
                if ((RECALL + ".off") == name) return "避免回收訊息：已關閉"
                return null
            } catch (error: IllegalAccessException) {
                throw IllegalStateException(error)
            }
        }

        fun noteRender() {
            if (!renderSeen) {
                renderSeen = true
                ModuleEntry.log("Compose chat badges: trailing renderer observed")
            }
        }

        fun noteAppend() {
            if (!appendSeen) {
                appendSeen = true
                ModuleEntry.log("Compose chat badges: native status models appended")
            }
        }
    }

    private fun method(method: Method?, result: Class<*>?): Method? {
        if (
            (!Modifier.isPublic(method!!.getModifiers()) ||
                !Modifier.isStatic(method.getModifiers()) ||
                method.getReturnType() != result)
        )
            throw IllegalStateException("Compose method mismatch")
        method.setAccessible(true)
        return method
    }

    private fun instanceMethod(method: Method?, result: Class<*>?): Method? {
        if (
            (!Modifier.isPublic(method!!.getModifiers()) ||
                Modifier.isStatic(method.getModifiers()) ||
                method.getReturnType() != result)
        )
            throw IllegalStateException("Compose palette method mismatch")
        method.setAccessible(true)
        return method
    }

    @Throws(Exception::class)
    private fun field(owner: Class<*>?, name: String?, type: Class<*>?): Field? {
        val field = owner!!.getDeclaredField(name)
        if (field.getType() != type || Modifier.isStatic(field.getModifiers()))
            throw IllegalStateException("Compose field mismatch")
        field.setAccessible(true)
        return field
    }

    private fun resource(host: Context?, type: String?, name: String?): Int {
        val id = host!!.getResources()!!.getIdentifier(name, type, ModuleEntry.LINE_PACKAGE)
        if (id == 0) throw IllegalStateException("Compose resource missing")
        return id
    }

    private fun warn(error: Throwable?) {
        if (warned) return
        warned = true
        ModuleEntry.log("Compose chat badges skipped: " + error!!.javaClass.getSimpleName())
    }
}
