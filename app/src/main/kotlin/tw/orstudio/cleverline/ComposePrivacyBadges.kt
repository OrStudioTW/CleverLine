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
import java.util.concurrent.atomic.AtomicLong
import tw.orstudio.cleverline.resolver.ComposeIconLayout

object ComposePrivacyBadges {
    private val READ: String = "cleverline.avoid_read"
    private val RECALL: String = "cleverline.prevent_unsend"
    private const val READ_LABEL = "避免顯示已讀"
    @Volatile private var active: Controller? = null
    private var warned: Boolean = false

    fun install(host: Context?, verifiedVersion: String?, settings: ChatPrivacySettings?, contract: HostContract? = null) {
        if (host == null || active != null) return
        if (contract == null) {
            SemanticRuntime.onReady("compose", "compose-badges") { install(host, verifiedVersion, settings, it) }
            return
        }
        try {
            Hooks.transaction {
                val version = verifiedVersion
                val latest = contract.flag("modern")
                val chat = contract.field("chatId")
                val tag = contract.field("badgeTag")
                val badge = contract.type("badge")
                val pairType = badge.declaredConstructors.single { it.parameterTypes.size == 8 }.parameterTypes[1]
                val construct = badge.getConstructor(List::class.java, pairType, Int::class.javaObjectType,
                    Set::class.java, Long::class.javaPrimitiveType, Set::class.java, String::class.java, Int::class.javaPrimitiveType)
                val pair = pairType.getConstructor(Any::class.java, Any::class.java)
                val trailing = contract.method("trailing")
                val icons = contract.method("icons")
                val iconLayout = ComposeIconLayout.resolve(icons.parameterTypes.toList(),
                    Int::class.javaPrimitiveType!!, trailing.parameterTypes[1],
                    trailing.parameterTypes[4], String::class.java, List::class.java)
                val listIndex = iconLayout.icons
                val composerIndex = iconLayout.composer
                val badgeRender = contract.method("badgeRender")
                val iconRow = contract.method("iconRow")
                val start = contract.field("startArrangement").get(null)
                val spaced = contract.type("spacing").getConstructor(Float::class.javaPrimitiveType,
                    Boolean::class.javaPrimitiveType, contract.type("spacingFunction")).newInstance(4.0f, true, null)
                val rowPolicy = contract.method("rowPolicy")
                val image = contract.method("image")
                val whiteTint: Any? = if (contract.flag("tintModern")) {
                    contract.type("tint").getConstructor(Int::class.javaPrimitiveType, Long::class.javaPrimitiveType)
                        .newInstance(5, (Color.WHITE.toLong() and 0xffffffffL) shl 32)
                } else if (Build.VERSION.SDK_INT >= 29) {
                    contract.type("tint").getConstructor(Long::class.javaPrimitiveType, Int::class.javaPrimitiveType,
                        BlendModeColorFilter::class.java).newInstance((Color.WHITE.toLong() and 0xffffffffL) shl 32,
                            5, BlendModeColorFilter(Color.WHITE, BlendMode.SRC_IN))
                } else null
                val flowType = contract.type("flow")
                val makeFlow = contract.method("makeFlow")
                val collect = contract.method("collect")
                val value = contract.method("value")
                val themeKey = contract.field("paletteKey").get(null)
                val readPalette = contract.method("readPalette")
                val paletteColor = contract.method("paletteColor")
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
                                param.args[iconLayout.mask] =
                                    (param.args[iconLayout.mask] as Int and 896.inv()) or 256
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
                            if (label.startsWith(READ_LABEL)) defaults = defaults or 16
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
                runCatching {
                    ComposeMuteTitle.install(host, contract, requireNotNull(settings),
                        observe = { composer -> value.invoke(collect.invoke(null, flow, composer, 0)) },
                        color = { composer -> paletteColor.invoke(readPalette.invoke(composer, themeKey), green) as Long },
                    )
                }.onFailure { ModuleEntry.log("Local mute title unavailable: ${it.javaClass.simpleName}") }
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
                if ((READ + ".on") == name) return "$READ_LABEL：已開啟"
                if ((READ + ".off") == name) return "$READ_LABEL：已關閉"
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
