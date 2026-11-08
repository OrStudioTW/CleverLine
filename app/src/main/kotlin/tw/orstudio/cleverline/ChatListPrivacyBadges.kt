package tw.orstudio.cleverline

import android.content.Context
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.ArrayList
import java.util.HashSet
import java.util.WeakHashMap

object ChatListPrivacyBadges {
    private var active: Controller? = null
    private var warningLogged: Boolean = false

    fun install(host: Context?, verifiedVersion: String?, settings: ChatPrivacySettings?) {
        try {
            Hooks.transaction {
                val version = HostBuild.knownVersion(verifiedVersion) ?: return
                val latest = version == "26.17.0"
                if (!latest && version != "26.7.0") return
                val loader = host!!.getClassLoader()
                val item = loader!!.loadClass(if (latest) "u32.j" else "in1.j")
                val data = loader.loadClass(if (latest) "u32.i" else "in1.i")
                val holder = loader.loadClass(if (latest) "a52.b" else "no1.b")
                val baseHolder = loader.loadClass("androidx.recyclerview.widget.RecyclerView\$e0")
                val adapter = loader.loadClass(if (latest) "s32.b" else "gn1.b")
                val listAdapter = loader.loadClass("androidx.recyclerview.widget.x")
                val selection = loader.loadClass(if (latest) "u32.n" else "in1.n")
                val fullBind =
                    checkedMethod(
                        adapter!!.getDeclaredMethod(
                            "onBindViewHolder",
                            baseHolder,
                            Int::class.javaPrimitiveType,
                        ),
                        Void.TYPE,
                    )
                val payloadBind =
                    checkedMethod(
                        adapter.getDeclaredMethod(
                            "onBindViewHolder",
                            baseHolder,
                            Int::class.javaPrimitiveType,
                            List::class.java,
                        ),
                        Void.TYPE,
                    )
                val getItem =
                    checkedMethod(
                        listAdapter!!.getDeclaredMethod("m", Int::class.javaPrimitiveType),
                        Any::class.java,
                    )
                val selectedItem = checkedField(selection, "a", item)
                if (
                    !listAdapter.isAssignableFrom(adapter) || !baseHolder!!.isAssignableFrom(holder)
                ) {
                    throw IllegalStateException("Chat list binding mismatch")
                }
                val common = item!!.getDeclaredMethod("f")
                if (common.getReturnType() != data || Modifier.isStatic(common.getModifiers())) {
                    throw IllegalStateException("Chat list model mismatch")
                }
                val chat = checkedField(data, "a", String::class.java)
                val root = checkedField(baseHolder, "a", View::class.java)
                for (name in
                    arrayOf<String?>("unread_message_count", "unread_alert_container")) resource(
                    host,
                    "id",
                    name,
                )
                for (name in
                    arrayOf<String?>(
                        "camera_slider_beauty_eye",
                        "camera_ic_ocr_instant_on",
                    )) resource(host, "drawable", name)
                resource(host, "color", "quaternaryNeutralFill")
                val controller = Controller(settings)
                val bindHook =
                    object : HookCallback() {
                        override fun beforeHookedMethod(param: HookCall) {
                            if (Looper.myLooper() != Looper.getMainLooper()) return
                            controller.note("adapter bind observed")
                            try {
                                // Snapshot the adapter item before its native full/payload bind.

                                // Do not depend on a shared static helper, which callers can
                                // inline.

                                var value: Any? = getItem!!.invoke(param.thisObject, param.args[1])
                                if (selection!!.isInstance(value)) value = selectedItem!!.get(value)
                                val model =
                                    if (item.isInstance(value)) common.invoke(value) else null
                                param.setObjectExtra(
                                    "cleverline.list.chat",
                                    if (model == null) null else chat!!.get(model),
                                )
                            } catch (error: Throwable) {
                                warn(error)
                            }
                        }

                        override fun afterHookedMethod(param: HookCall) {
                            if (
                                (param.hasThrowable() ||
                                    Looper.myLooper() != Looper.getMainLooper() ||
                                    !holder!!.isInstance(param.args[0]))
                            )
                                return
                            try {
                                val rootValue = root!!.get(param.args[0])
                                val view = rootValue as? ViewGroup ?: return
                                // This is the exact ChatListPageFragment adapter, not a
                                // context-name
                                // guess.

                                controller.bind(
                                    view,
                                    param.getObjectExtra("cleverline.list.chat") as String?,
                                )
                            } catch (error: Throwable) {
                                warn(error)
                            }
                        }
                    }
                Hooks.hookMethod(fullBind, bindHook)
                Hooks.hookMethod(payloadBind, bindHook)
                controller.listener = { prefs, key ->
                    controller.main.post(Runnable({ controller.refreshAll() }))
                }
                host
                    .getSharedPreferences("tw.orstudio.cleverline.settings", Context.MODE_PRIVATE)!!
                    .registerOnSharedPreferenceChangeListener(controller.listener)
                active = controller // Retain the weak preference listener for the process lifetime.
                ModuleEntry.log("Chat list adapter privacy hooks installed for " + version)
            }
        } catch (error: Throwable) {
            warn(error)
        }
    }

    private class Row(
        var chatId: String?,
        badges: LinearLayout?,
        read: ImageView?,
        recall: ImageView?,
        count: TextView?,
        container: FrameLayout?,
    ) {
        val badges: WeakReference<LinearLayout?>?
        val read: WeakReference<ImageView?>?
        val recall: WeakReference<ImageView?>?
        val count: WeakReference<TextView?>?
        val container: WeakReference<FrameLayout?>?

        init {
            this.badges = WeakReference<LinearLayout?>(badges)
            this.read = WeakReference<ImageView?>(read)
            this.recall = WeakReference<ImageView?>(recall)
            this.count = WeakReference<TextView?>(count)
            this.container = WeakReference<FrameLayout?>(container)
        }
    }

    private class Controller(val settings: ChatPrivacySettings?) {
        val main: Handler = Handler(Looper.getMainLooper())
        val rows: WeakHashMap<ViewGroup?, Row?> = WeakHashMap<ViewGroup?, Row?>()
        val diagnostics: MutableSet<String?> = HashSet<String?>()
        var listener: SharedPreferences.OnSharedPreferenceChangeListener? = null

        fun note(stage: String?) {
            if (diagnostics.add(stage)) ModuleEntry.log("Chat list badges: " + stage!!)
        }

        fun bind(root: ViewGroup?, chatId: String?) {
            var row = rows.get(root)
            if (!ChatPrivacySettings.isSupportedChatId(chatId)) {
                if (row != null) {
                    row.chatId = null
                    if (row.badges!!.get() != null) row.badges.get()!!.setVisibility(View.GONE)
                }
                note("unsupported chat identifier skipped")
                return
            }
            if (row == null) {
                val context = root!!.getContext()
                val counter =
                    root.findViewById<View?>(resource(context, "id", "unread_message_count"))
                val group =
                    root.findViewById<View?>(resource(context, "id", "unread_alert_container"))
                val count = counter as? TextView
                val container = group as? FrameLayout
                if ((count == null || container == null || count.getParent() !== container)) {
                    note("native counter/container mismatch")
                    return
                }
                // Keep the original FrameLayout and IDs in the native ConstraintLayout.

                // Its original mutually exclusive count/new/failure views remain in a FrameLayout.

                val nativeGroup = FrameLayout(context)
                val children = ArrayList<View?>()
                for (i in 0 until container.getChildCount()) children.add(container.getChildAt(i))
                for (child in children) {
                    val params = child!!.getLayoutParams()
                    container.removeView(child)
                    nativeGroup.addView(child, params)
                }
                val strip = LinearLayout(context)
                strip.setOrientation(LinearLayout.HORIZONTAL)
                strip.setGravity(Gravity.CENTER_VERTICAL)
                strip.addView(nativeGroup, LinearLayout.LayoutParams(-2, -2))
                val badges = LinearLayout(context)
                badges.setOrientation(LinearLayout.HORIZONTAL)
                val read = badge(context, "camera_slider_beauty_eye")
                val recall = badge(context, "camera_ic_ocr_instant_on")
                val size =
                    if (count.getBackground() == null) dp(context, 22)
                    else Math.max(dp(context, 22), count.getBackground()!!.getMinimumHeight())
                for (icon in arrayOf<ImageView?>(read, recall)) {
                    val params = LinearLayout.LayoutParams(size, size)
                    params.setMarginStart(dp(context, 4))
                    badges.addView(icon, params)
                }
                strip.addView(badges, LinearLayout.LayoutParams(-2, -2))
                container.addView(strip, FrameLayout.LayoutParams(-2, -2))
                row = Row(chatId, badges, read, recall, count, container)
                rows.put(root, row)
                note("privacy badges attached")
                badges.addOnLayoutChangeListener({ v, l, t, r, b, oldL, oldT, oldR, oldB ->
                    if (r > l && b > t) note("privacy badges laid out")
                })
            }
            row.chatId = chatId
            refresh(row)
        }

        fun refreshAll() {
            for (entry in rows.entries.toList()) refresh(entry.value)
        }

        fun refresh(row: Row?) {
            try {
                val badges = row!!.badges!!.get()
                val count = row.count!!.get()
                val container = row.container!!.get()
                if (badges == null || count == null || container == null || row.chatId == null)
                    return
                style(
                    row.read!!.get(),
                    count,
                    (settings!!.blocksReadReceipt(row.chatId) && ReadReceiptBlocker.isAvailable),
                    "避免顯示已讀",
                )
                style(
                    row.recall!!.get(),
                    count,
                    (settings.preventsUnsend(row.chatId) && UnsendBlocker.isAvailable),
                    "避免回收訊息",
                )
                badges.setVisibility(View.VISIBLE)
                container.setVisibility(View.VISIBLE)
            } catch (error: Throwable) {
                warn(error)
            }
        }

        fun style(icon: ImageView?, nativeCount: TextView?, enabled: Boolean, label: String?) {
            if (icon == null) return
            val background = nativeCount!!.getBackground()
            if (background == null || background.getConstantState() == null) return
            val context = icon.getContext()
            icon.setBackground(
                background
                    .getConstantState()!!
                    .newDrawable(context!!.getResources(), context.getTheme())
                    .mutate()
            )
            icon.setBackgroundTintList(
                if (enabled) nativeCount.getBackgroundTintList()
                else
                    ColorStateList.valueOf(
                        context.getColor(resource(context, "color", "quaternaryNeutralFill"))
                    )
            )
            icon.setImageTintList(nativeCount.getTextColors())
            icon.setContentDescription(label!! + (if (enabled) "：已開啟" else "：已關閉"))
        }
    }

    private fun badge(context: Context?, iconName: String?): ImageView? {
        val view = ImageView(context)
        view.setImageResource(resource(context, "drawable", iconName))
        view.setPadding(dp(context, 4), dp(context, 4), dp(context, 4), dp(context, 4))
        view.setScaleType(ImageView.ScaleType.FIT_CENTER)
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES)
        view.setClickable(false)
        return view
    }

    private fun checkedMethod(method: Method?, result: Class<*>?): Method? {
        if (
            (!Modifier.isPublic(method!!.getModifiers()) ||
                Modifier.isStatic(method.getModifiers()) ||
                method.getReturnType() != result)
        )
            throw IllegalStateException("List method mismatch")
        method.setAccessible(true)
        return method
    }

    @Throws(Exception::class)
    private fun checkedField(owner: Class<*>?, name: String?, type: Class<*>?): Field? {
        val field = owner!!.getDeclaredField(name)
        if (field.getType() != type || Modifier.isStatic(field.getModifiers()))
            throw IllegalStateException("List field mismatch")
        field.setAccessible(true)
        return field
    }

    private fun resource(context: Context?, type: String?, name: String?): Int {
        val id = context!!.getResources()!!.getIdentifier(name, type, ModuleEntry.LINE_PACKAGE)
        if (id == 0) throw IllegalStateException("List resource missing")
        return id
    }

    private fun dp(context: Context?, value: Int): Int {
        return Math.round(value * context!!.getResources()!!.getDisplayMetrics()!!.density)
    }

    private fun warn(error: Throwable?) {
        if (warningLogged) return
        warningLogged = true
        ModuleEntry.log("Chat list badge skipped: " + error!!.javaClass.getSimpleName())
    }
}
