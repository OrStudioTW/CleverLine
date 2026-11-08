package tw.orstudio.cleverline

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.view.View
import android.widget.TextView
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.WeakHashMap

object RecallMarker {
    @Volatile private var active: Controller? = null
    private var warningLogged: Boolean = false

    fun install(
        host: Context?,
        verifiedVersion: String?,
        store: RecallStore?,
        settings: ChatPrivacySettings?,
    ) {
        try {
            Hooks.transaction {
                val version = HostBuild.knownVersion(verifiedVersion) ?: return
                val latest = "26.17.0" == version
                if (!latest && "26.7.0" != version) return
                val loader = host!!.getClassLoader()
                val holder = loader!!.loadClass(if (latest) "jr1.j" else "de1.j")
                val data = loader.loadClass(if (latest) "ve1.h" else "t21.h")
                val common = loader.loadClass(if (latest) "ve1.c" else "t21.c")
                val footer = loader.loadClass(if (latest) "cs1.f" else "ve1.b")
                val clock = loader.loadClass(if (latest) "cs1.g" else "ve1.c")
                val bind =
                    holder!!.getDeclaredMethod(
                        if (latest) "K0" else "J0",
                        loader.loadClass(if (latest) "ne1.e" else "l21.c"),
                        loader.loadClass(if (latest) "gh1.b" else "d51.b"),
                        data,
                        Int::class.javaPrimitiveType,
                        loader.loadClass(if (latest) "xi6.n" else "lp5.m"),
                        loader.loadClass(if (latest) "w52.b" else "jp1.b"),
                        Boolean::class.javaPrimitiveType,
                    )
                requireMethod(bind, Void.TYPE)
                val getFooter = holder.getDeclaredMethod("M0")
                requireMethod(getFooter, footer)
                val getCommon = data!!.getDeclaredMethod("b")
                requireMethod(getCommon, common)
                val getClock = checkedField(footer, if (latest) "z" else "s", clock)
                val getText = checkedField(clock, "a", TextView::class.java)
                val getChat = checkedField(common, "a", String::class.java)
                val getServer = checkedField(common, "c", Long::class.javaPrimitiveType)
                val timestampId =
                    host
                        .getResources()!!
                        .getIdentifier("chat_ui_row_timestamp", "id", ModuleEntry.LINE_PACKAGE)
                if (timestampId == 0) throw IllegalStateException("Native timestamp missing")
                val controller =
                    Controller(
                        store,
                        settings,
                        getFooter,
                        getCommon,
                        getClock,
                        getText,
                        getChat,
                        getServer,
                        timestampId,
                    )
                Hooks.hookMethod(
                    bind,
                    object : HookCallback() {
                        override fun beforeHookedMethod(param: HookCall) {
                            if (Looper.myLooper() != Looper.getMainLooper()) return
                            try {
                                // Restore only our previous suffix before LINE reuses this row.
                                val view = controller.timestamp(param.thisObject)
                                if (view != null) controller.unbind(view)
                            } catch (error: Throwable) {
                                warn(error)
                            }
                        }

                        override fun afterHookedMethod(param: HookCall) {
                            if (param.hasThrowable() || Looper.myLooper() != Looper.getMainLooper())
                                return
                            try {
                                val view = controller.timestamp(param.thisObject)
                                if (view == null) return
                                val model = param.args[2]
                                val value = if (model == null) null else getCommon.invoke(model)
                                if (value == null) return
                                val chatId = getChat!!.get(value) as String?
                                val serverId = getServer!!.getLong(value)
                                if (!ChatPrivacySettings.isSupportedChatId(chatId) || serverId <= 0)
                                    return
                                controller.bind(view, chatId, java.lang.Long.toString(serverId))
                            } catch (error: Throwable) {
                                warn(error)
                            }
                        }
                    },
                )
                val prefs =
                    host.getSharedPreferences(
                        "tw.orstudio.cleverline.settings",
                        Context.MODE_PRIVATE,
                    )
                controller.preferenceListener = { preferences, key ->
                    if ("module_enabled" == key)
                        controller.main.post(Runnable({ controller.refreshAll() }))
                }
                prefs!!.registerOnSharedPreferenceChangeListener(controller.preferenceListener)
                active = controller
                ModuleEntry.log("Recall timestamp annotation installed for " + version)
            }
        } catch (error: Throwable) {
            warn(error)
        }
    }

    fun onRecalled(chatId: String?, serverId: String?) {
        val controller = active
        if (controller == null) return
        controller.main.post({
            for (entry in controller.rows.entries.toList()) {
                val stamp = entry.value
                if (stamp!!.chatId == chatId && stamp.serverId == serverId) {
                    controller.refresh(entry.key, stamp)
                }
            }
        })
    }

    @Throws(Exception::class)
    private fun checkedField(owner: Class<*>?, name: String?, type: Class<*>?): Field? {
        val field = owner!!.getDeclaredField(name)
        if (field.getType() != type || Modifier.isStatic(field.getModifiers())) {
            throw IllegalStateException("Native field mismatch")
        }
        field.setAccessible(true)
        return field
    }

    private fun requireMethod(method: Method?, result: Class<*>?) {
        if (
            (method!!.getReturnType() != result ||
                Modifier.isStatic(method.getModifiers()) ||
                !Modifier.isPublic(method.getModifiers()))
        ) {
            throw IllegalStateException("Native method mismatch")
        }
        method.setAccessible(true)
    }

    private fun warn(error: Throwable?) {
        if (warningLogged) return
        warningLogged = true
        ModuleEntry.log("Recall annotation skipped: " + error!!.javaClass.getSimpleName())
    }

    private class MarkerSpan

    private class Stamp(view: TextView?, val chatId: String?, val serverId: String?) {
        val original: CharSequence?
        val description: CharSequence?
        val visibility: Int
        val token: MarkerSpan = MarkerSpan()
        var shown: Boolean = false

        init {
            this.original = SpannableStringBuilder(view!!.getText())
            this.description = view.getContentDescription()
            this.visibility = view.getVisibility()
        }
    }

    private class Controller(
        val store: RecallStore?,
        val settings: ChatPrivacySettings?,
        val getFooter: Method?,
        val getCommon: Method?,
        val getClock: Field?,
        val getText: Field?,
        val getChat: Field?,
        val getServer: Field?,
        val timestampId: Int,
    ) {
        val main: Handler = Handler(Looper.getMainLooper())
        val rows: WeakHashMap<TextView?, Stamp?> = WeakHashMap<TextView?, Stamp?>()
        var preferenceListener: SharedPreferences.OnSharedPreferenceChangeListener? = null

        @Throws(Exception::class)
        fun timestamp(holder: Any?): TextView? {
            val footer = getFooter!!.invoke(holder)
            val clock = if (footer == null) null else getClock!!.get(footer)
            val value = if (clock == null) null else getText!!.get(clock)
            return if (value is TextView && value.id == timestampId) value else null
        }

        fun bind(view: TextView?, chatId: String?, serverId: String?) {
            val stamp = Stamp(view, chatId, serverId)
            rows.put(view, stamp)
            refresh(view, stamp)
        }

        fun unbind(view: TextView?) {
            val stamp = rows.remove(view)
            if (stamp != null) restore(view, stamp)
        }

        fun refreshAll() {
            for (entry in rows.entries.toList()) {
                refresh(entry.key, entry.value)
            }
        }

        fun refresh(view: TextView?, stamp: Stamp?) {
            if (view == null) return
            try {
                val show = settings!!.isEnabled && store!!.contains(stamp!!.chatId, stamp.serverId)
                if (!show) {
                    restore(view, stamp)
                    return
                }
                if (stamp.shown && owns(view, stamp)) return
                // Hidden native clocks may contain a placeholder time; show just the recall fact.
                val text = SpannableStringBuilder()
                if (stamp.visibility == View.VISIBLE && stamp.original!!.length > 0) {
                    text.append(stamp.original).append(" · ")
                }
                val start = text.length
                text.append("已回收")
                text.setSpan(stamp.token, start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                view.setText(text)
                val base =
                    if (stamp.description != null) stamp.description
                    else if (stamp.visibility == View.VISIBLE) stamp.original else ""
                view.setContentDescription(
                    if (base!!.length == 0) "已回收" else base.toString() + "，已回收"
                )
                view.setVisibility(View.VISIBLE)
                stamp.shown = true
            } catch (error: Throwable) {
                warn(error)
            }
        }

        private fun owns(view: TextView?, stamp: Stamp?): Boolean {
            val spanned = view!!.text as? Spanned ?: return false
            return spanned.getSpanStart(stamp!!.token) >= 0
        }

        private fun restore(view: TextView?, stamp: Stamp?) {
            if (!stamp!!.shown) return
            // Never overwrite a newer native text update that removed our token.
            if (owns(view, stamp)) {
                view!!.setText(stamp.original)
                view.setContentDescription(stamp.description)
                view.setVisibility(stamp.visibility)
            }
            stamp.shown = false
        }
    }
}
