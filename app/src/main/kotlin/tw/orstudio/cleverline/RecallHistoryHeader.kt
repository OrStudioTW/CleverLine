package tw.orstudio.cleverline

import android.app.Activity
import android.app.Application
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.Parcelable
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.util.IdentityHashMap
import kotlin.math.roundToInt

internal fun Context.lineResource(type: String, name: String): Int =
    resources.getIdentifier(name, type, ModuleEntry.LINE_PACKAGE).also { check(it != 0) }

internal class RecallHistoryHeader(
    private val settings: ChatPrivacySettings,
    private val archive: RecallArchive,
) : Application.ActivityLifecycleCallbacks {
    private val sessions = IdentityHashMap<Activity, Session>()

    override fun onActivityResumed(activity: Activity) {
        runCatching {
            if (!activity.intent.hasExtra(RecallNavigation.EXTRA)) return
            val navigation = current(activity) ?: return
            if (sessions[activity]?.navigation?.chatId == navigation.chatId) return
            sessions.remove(activity)?.close()
            val session = Session(activity, navigation)
            sessions[activity] = session
            session.start()
        }.onFailure { ModuleEntry.log("Recall header unavailable: ${it.javaClass.simpleName}") }
    }

    @Suppress("DEPRECATION")
    private fun current(activity: Activity) =
        RecallNavigation.from(activity.intent.getParcelableExtra<Parcelable>(RecallNavigation.EXTRA))

    private inner class Session(
        val activity: Activity,
        val navigation: RecallNavigation,
    ) : ViewTreeObserver.OnGlobalLayoutListener, SharedPreferences.OnSharedPreferenceChangeListener {
        val root = activity.window.decorView
        val preferences = activity.getSharedPreferences("tw.orstudio.cleverline.settings", Context.MODE_PRIVATE)
        val headerId = activity.lineResource("id", "chat_ui_main_header")
        val listId = activity.lineResource("id", "chathistory_message_list")
        val layoutId = activity.lineResource("id", "header_button_layout")
        val imageId = activity.lineResource("id", "header_button_img")
        val iconId = activity.lineResource("drawable", "chat_ui_context_unsend")
        val label = activity.getString(activity.lineResource("string", "chat_more_search"))
        val buttonLabel = activity.getString(activity.lineResource("string", "access_common_button"), label)
        val fallbackTint = ColorStateList.valueOf(activity.getColor(activity.lineResource("color", "primaryText")))
        val entry = ImageView(activity).apply {
            contentDescription = "回收訊息紀錄"
            isFocusable = true
            setOnClickListener {
                runCatching { open() }.onFailure {
                    ModuleEntry.log("Recall history unavailable: ${it.javaClass.simpleName}")
                }
            }
        }
        var dialog: Dialog? = null
        var enabled = false
        var iconRatio = 1f

        fun start() {
            preferences.registerOnSharedPreferenceChangeListener(this)
            root.viewTreeObserver.addOnGlobalLayoutListener(this)
            refresh()
        }

        override fun onSharedPreferenceChanged(prefs: SharedPreferences, key: String?) = refresh()

        private fun refresh() {
            enabled = settings.showsRecallHistory(navigation.chatId)
            if (!enabled) {
                removeEntry()
                dialog?.dismiss()
            } else onGlobalLayout()
        }

        private fun search(view: View): View? {
            if (view.visibility != View.VISIBLE) return null
            if (view.id == layoutId && (view.contentDescription == label || view.contentDescription == buttonLabel)) {
                return view
            }
            if (view is ViewGroup) {
                for (index in 0 until view.childCount) search(view.getChildAt(index))?.let { return it }
            }
            return null
        }

        override fun onGlobalLayout() {
            if (!enabled) return
            runCatching {
                val header = root.findViewById<View>(headerId)
                val slot = header?.let(::search)
                val button = slot?.parent as? LinearLayout
                val icon = slot?.findViewById<ImageView>(imageId)
                if (button == null || icon == null || !icon.isShown || slot.width <= 0 ||
                    button.orientation != LinearLayout.HORIZONTAL ||
                    button.layoutParams.width != ViewGroup.LayoutParams.WRAP_CONTENT ||
                    root.findViewById<View>(listId) == null
                ) return removeEntry()
                if (entry.parent !== button) {
                    removeEntry()
                    val drawable = button.context.getDrawable(iconId)?.mutate() ?: return
                    val searchIcon = icon.drawable ?: return
                    iconRatio = runCatching { visibleWidth(searchIcon) / visibleWidth(drawable) }
                        .getOrDefault(24f / 38f)
                    entry.setImageDrawable(drawable)
                    entry.background = slot.background?.constantState?.newDrawable(button.resources)?.mutate()
                    val params = LinearLayout.LayoutParams(slot.width, ViewGroup.LayoutParams.MATCH_PARENT)
                    button.addView(entry, if (button.layoutDirection == View.LAYOUT_DIRECTION_RTL) 1 else 0, params)
                }
                if (entry.layoutParams.width != slot.width) {
                    entry.layoutParams = entry.layoutParams.apply { width = slot.width }
                }
                val tint = icon.imageTintList ?: fallbackTint
                if (entry.imageTintList !== tint) entry.imageTintList = tint
                val contentWidth = icon.width - icon.paddingLeft - icon.paddingRight
                val padding = ((slot.width - contentWidth * iconRatio) / 2f).roundToInt().coerceAtLeast(0)
                if (entry.paddingLeft != padding) entry.setPadding(padding, 0, padding, 0)
            }.onFailure {
                enabled = false
                removeEntry()
                ModuleEntry.log("Recall search slot unavailable: ${it.javaClass.simpleName}")
            }
        }

        private fun visibleWidth(drawable: Drawable): Float {
            val copy = requireNotNull(drawable.constantState).newDrawable(activity.resources).mutate()
            val size = 96
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            copy.setBounds(0, 0, size, size)
            copy.draw(Canvas(bitmap))
            val pixels = IntArray(size * size)
            bitmap.getPixels(pixels, 0, size, 0, 0, size, size)
            bitmap.recycle()
            var left = size
            var right = -1
            for (index in pixels.indices) {
                if (pixels[index] ushr 24 < 32) continue
                left = minOf(left, index % size)
                right = maxOf(right, index % size)
            }
            check(right >= left)
            return (right - left + 1).toFloat()
        }

        private fun open() {
            if (!valid() || dialog?.isShowing == true) return
            val header = root.findViewById<View>(headerId) ?: return
            val title = header.findViewById<TextView>(activity.lineResource("id", "header_title"))
            val name = if (navigation.chatId.startsWith("u")) title?.text?.toString() else null
            dialog = RecallHistoryDialog(activity, archive, navigation.chatId, name) { localId ->
                check(valid())
                val request = navigation.request(localId) as Parcelable
                activity.startActivity(Intent(activity, activity.javaClass).putExtra(RecallNavigation.EXTRA, request))
            }.show()
        }

        private fun valid() = !activity.isFinishing && !activity.isDestroyed &&
            settings.showsRecallHistory(navigation.chatId) && current(activity)?.chatId == navigation.chatId

        private fun removeEntry() {
            (entry.parent as? ViewGroup)?.removeView(entry)
        }

        fun close() {
            enabled = false
            preferences.unregisterOnSharedPreferenceChangeListener(this)
            root.viewTreeObserver.takeIf { it.isAlive }?.removeOnGlobalLayoutListener(this)
            removeEntry()
            dialog?.dismiss()
        }
    }

    override fun onActivityStopped(activity: Activity) { sessions.remove(activity)?.close() }
    override fun onActivityDestroyed(activity: Activity) { sessions.remove(activity)?.close() }
    override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
}
