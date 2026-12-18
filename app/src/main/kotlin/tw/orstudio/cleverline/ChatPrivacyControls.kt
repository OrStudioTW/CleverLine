package tw.orstudio.cleverline

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowInsets
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.CheckedTextView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors

object ChatPrivacyControls {
    private var activeDialog: Dialog? = null
    private val writes = Executors.newSingleThreadExecutor { task -> Thread(task, "CleverLine-settings") }
    private val main = Handler(Looper.getMainLooper())

    internal fun showChatPrivacyDialog(
        activity: Activity?, chatId: String?, nativeHeader: View?, source: RecallDiagnostics.Source,
        nativeNotifications: () -> Boolean?,
    ) {
        if (activity == null || activity!!.isFinishing() || activity!!.isDestroyed()) return
        if (!ChatPrivacySettings.isSupportedChatId(chatId)) return

        dismissActiveDialog()

        var pendingDialog: Dialog? = null
        try {
            val context = nativeHeader!!.getContext()
            val dialog = Dialog(context)
            pendingDialog = dialog
            dialog.setOwnerActivity(activity)
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
            dialog.setCancelable(true)
            dialog.setCanceledOnTouchOutside(true)

            val rootLayout = LinearLayout(context)
            rootLayout.setOrientation(LinearLayout.VERTICAL)
            rootLayout.setLayoutParams(
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
            )

            // Chat headers can be transparent over a wallpaper; settings need an opaque

            // LINE surface so the underlying conversation cannot show through.

            rootLayout.setBackgroundColor(
                context!!.getColor(resource(context, "color", "primaryBackground"))
            )

            rootLayout.setOnApplyWindowInsetsListener({ v, insets ->
                if (Build.VERSION.SDK_INT >= 30) {
                    val bars =
                        insets!!.getInsets(
                            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
                        )
                    v!!.setPadding(bars!!.left, bars!!.top, bars!!.right, bars!!.bottom)
                } else {
                    v!!.setPadding(
                        insets!!.getSystemWindowInsetLeft(),
                        insets!!.getSystemWindowInsetTop(),
                        insets!!.getSystemWindowInsetRight(),
                        insets!!.getSystemWindowInsetBottom(),
                    )
                }
                insets
            })

            val headerView =
                LayoutInflater.from(context)!!.inflate(
                    resource(context, "layout", "common_header"),
                    rootLayout,
                    false,
                )
            val headerTitle =
                requireType<TextView>(headerView, context, "header_title", TextView::class.java)
            headerTitle!!.setText("CleverLine")
            headerTitle!!.setAccessibilityHeading(true)

            val backIcon =
                requireType<ImageView>(
                    headerView,
                    context,
                    "header_up_button",
                    ImageView::class.java,
                )
            val backButton = requireView(headerView, context, "header_up_button_bg")
            backButton!!.setVisibility(View.VISIBLE)
            backButton!!.setMinimumWidth(dpToPx(context, 48))
            backButton!!.setMinimumHeight(dpToPx(context, 48))
            backButton!!.setContentDescription(
                context!!.getString(resource(context, "string", "access_back"))
            )
            backButton!!.setFocusable(true)
            backButton!!.setOnClickListener({ v -> dialog.dismiss() })
            backIcon!!.setImageTintList(headerTitle!!.getTextColors())

            val leftPadding = requireView(headerView, context, "header_left_padding")
            val leftParams = leftPadding!!.getLayoutParams()
            leftParams!!.width =
                context!!
                    .getResources()!!
                    .getDimensionPixelSize(
                        resource(context, "dimen", "header_up_button_left_padding_new_design")
                    )
            leftPadding!!.setLayoutParams(leftParams)
            rootLayout.addView(headerView)

            val settings = ChatPrivacySettings(context)
            fun report(action: String) {
                val detail = RecallDiagnostics.context(source, chatId, settings.unsendChoice(chatId))
                ModuleEntry.log("Recall settings $action $detail master=${settings.isEnabled} history=${settings.isRecallHistoryEnabled(chatId)} localMute=${settings.isLocalMuteEnabled(chatId)}")
            }
            fun persist(option: String, enabled: Boolean, write: () -> Boolean): Boolean {
                val saved = runCatching(write).getOrDefault(false)
                runCatching { report("option=$option requested=$enabled committed=$saved") }
                return saved
            }

            val scroll = ScrollView(context)
            val container = LinearLayout(context)
            container.setOrientation(LinearLayout.VERTICAL)

            val readAvail = ReadReceiptBlocker.isAvailable
            val readDependents = arrayOfNulls<View?>(2)
            val row1 =
                createLabRow(
                    context,
                    container,
                    "避免顯示已讀",
                    if (readAvail) "不向對方送出已讀標記。關閉後再次閱讀時，先前訊息也可能顯示已讀。" else "目前 LINE 環境無法使用此功能。",
                    readAvail,
                    readAvail && settings.isReadBlocked(chatId),
                    { isChecked ->
                        if (readAvail) settings.setReadBlocked(chatId, isChecked)
                        for (dependent in readDependents) {
                            if (dependent != null)
                                updateDependency(
                                    dependent,
                                    context,
                                    ReplyReadHooks.isAvailable && settings.isReadBlocked(chatId),
                                )
                        }
                    },
                )
            container.addView(row1)

            val behaviorAvail = ReplyReadHooks.isAvailable
            val replyRow =
                createLabRow(
                    context,
                    container,
                    "回覆後送出已讀",
                    if (behaviorAvail) "成功送出訊息後，讓對方看到送出前已閱讀訊息的已讀。需開啟「避免顯示已讀」。"
                    else "目前 LINE 環境無法使用此功能。",
                    behaviorAvail,
                    settings.isReadOnReply(chatId),
                    { checked -> settings.setReadOnReply(chatId, checked) },
                )
            val unreadRow =
                createLabRow(
                    context,
                    container,
                    "閱讀後保留未讀",
                    if (behaviorAvail) "閱讀但未回覆時保留原未讀數量，成功回覆後清除至回覆前的讀點。需開啟「避免顯示已讀」。"
                    else "目前 LINE 環境無法使用此功能。",
                    behaviorAvail,
                    settings.isKeepUnread(chatId),
                    { checked -> settings.setKeepUnread(chatId, checked) },
                )
            readDependents[0] = replyRow
            readDependents[1] = unreadRow
            for (dependent in readDependents) {
                updateDependency(
                    dependent,
                    context,
                    behaviorAvail && settings.isReadBlocked(chatId),
                )
                container.addView(dependent)
            }

            val sourceDesc =
                requireType<TextView>(row1, context, "setting_description", TextView::class.java)

            if (!settings.isEnabled) {
                val note = TextView(context)
                note.setText("CleverLine 總開關目前處於關閉狀態，請至 LINE Labs 開啟後生效。")
                note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                note.setTextColor(sourceDesc!!.getTextColors())
                note.setPadding(
                    row1!!.getPaddingLeft(),
                    dpToPx(context, 12),
                    row1!!.getPaddingRight(),
                    dpToPx(context, 8),
                )
                rootLayout.addView(note)
            }

            val unsendAvail = UnsendBlocker.isAvailable
            val history = createLabRow(
                context, container, "回收訊息紀錄",
                "在聊天室搜尋左側顯示入口，可搜尋對方已回收的訊息。關閉入口會保留紀錄。",
                unsendAvail, settings.isRecallHistoryEnabled(chatId),
                commit = { enabled ->
                    persist("history", enabled) { settings.setRecallHistoryEnabled(chatId, enabled) }
                },
            )
            fun showHistory(enabled: Boolean) {
                history?.visibility = if (unsendAvail && enabled) View.VISIBLE else View.GONE
            }
            showHistory(settings.isUnsendBlocked(chatId))
            val row2 =
                createLabRow(
                    context,
                    container,
                    "避免回收訊息",
                    if (unsendAvail) "保存已收到的回收文字；圖片須在回收當下有可讀的本機檔案。無法復原先前已收回的內容。" else "目前 LINE 環境無法使用此功能。",
                    unsendAvail,
                    unsendAvail && settings.isUnsendBlocked(chatId),
                    { showHistory(it) },
                    commit = { enabled ->
                        persist("protection", enabled) { settings.setUnsendBlocked(chatId, enabled) }
                    },
                )
            container.addView(row2)
            container.addView(history)
            fun notifications() = runCatching(nativeNotifications).getOrNull()
            var notificationOn = notifications()
            var muteRow: View? = null
            fun refreshMute(saved: Boolean) {
                val row = muteRow ?: return
                val available = LocalChatMute.isAvailable
                val description = when {
                    !available -> "目前無法攔截本機通知。"
                    notificationOn == false -> "LINE 已將此聊天室靜音。請先開啟聊天室提醒，才能使用本機靜音。"
                    notificationOn == null -> "無法確認 LINE 提醒狀態，請重新開啟聊天室設定。"
                    else -> "只在本機隱藏此聊天室的新訊息通知。混合或無法辨識的摘要仍可能顯示。"
                } + if (saved && (!available || notificationOn != true)) "已保留本機設定，可點選關閉。" else ""
                requireType<TextView>(row, context, "setting_description", TextView::class.java)!!.text = description
                row.contentDescription = "本機靜音，$description"
                updateDependency(row, context, saved || (available && notificationOn == true))
            }
            val savedMute = settings.isLocalMuteEnabled(chatId)
            muteRow = createLabRow(
                context, container, "本機靜音", "", true, savedMute,
                { saved ->
                    notificationOn = notifications()
                    refreshMute(saved)
                },
                beforeCommit = { enabled ->
                    notificationOn = notifications()
                    val allowed = !enabled || (LocalChatMute.isAvailable && notificationOn == true)
                    if (!allowed) refreshMute(false)
                    allowed
                },
                commit = { enabled ->
                    persist("localMute", enabled) { settings.setLocalMuteEnabled(chatId, enabled, notificationOn) }
                },
            )
            refreshMute(savedMute)
            container.addView(muteRow)

            scroll.addView(container)
            rootLayout.addView(
                scroll,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f),
            )

            dialog.setContentView(rootLayout)

            val window = dialog.getWindow()
            if (window != null) {
                window!!.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                if (Build.VERSION.SDK_INT >= 30) {
                    window!!.setDecorFitsSystemWindows(false)
                    if (
                        (window!!.getInsetsController() != null &&
                            activity!!.getWindow()!!.getInsetsController() != null)
                    ) {
                        window!!
                            .getInsetsController()!!
                            .setSystemBarsAppearance(
                                activity!!
                                    .getWindow()!!
                                    .getInsetsController()!!
                                    .getSystemBarsAppearance(),
                                (android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                                    android.view.WindowInsetsController
                                        .APPEARANCE_LIGHT_NAVIGATION_BARS),
                            )
                    }
                } else {
                    window!!
                        .getDecorView()!!
                        .setSystemUiVisibility(
                            (activity!!.getWindow()!!.getDecorView()!!.getSystemUiVisibility() or
                                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION)
                        )
                }
                window!!.setStatusBarColor(Color.TRANSPARENT)
                window!!.setNavigationBarColor(Color.TRANSPARENT)
            }

            dialog.setOnDismissListener({ d ->
                if (activeDialog === dialog) activeDialog = null
            })

            dialog.show()
            activeDialog = dialog
            report("opened")

            if (window != null) {
                window!!.setLayout(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                rootLayout.requestApplyInsets()
            }
        } catch (error: Throwable) {
            if (pendingDialog != null) {
                try {
                    pendingDialog!!.dismiss()
                } catch (ignored: Throwable) {}
            }
            ModuleEntry.log("Chat dialog failed: " + error!!.javaClass.getSimpleName()!!)
        }
    }

    private fun createLabRow(
        context: Context?,
        parent: ViewGroup?,
        title: String?,
        desc: String?,
        isSupported: Boolean,
        isChecked: Boolean,
        listener: OnToggleListener? = null,
        beforeCommit: ((Boolean) -> Boolean)? = null,
        commit: ((Boolean) -> Boolean)? = null,
    ): View? {
        val row =
            LayoutInflater.from(context)!!.inflate(
                resource(context, "layout", "line_user_settings_lab_feature_item"),
                parent,
                false,
            )
        val rowGroup = row as? ViewGroup ?: throw IllegalStateException("Lab row layout changed")

        val titleView = requireType<TextView>(row, context, "setting_title", TextView::class.java)
        val descView =
            requireType<TextView>(row, context, "setting_description", TextView::class.java)
        val toggle =
            requireType<CheckedTextView>(
                row,
                context,
                "setting_switch",
                CheckedTextView::class.java,
            )
        val clickTarget = requireView(row, context, "setting_title_accessibility_wrapper")

        for (i in rowGroup!!.getChildCount() - 1 downTo 0) {
            val child = rowGroup!!.getChildAt(i)
            if (child !== clickTarget && child !== descView) rowGroup!!.removeViewAt(i)
        }

        row!!.setPadding(
            row!!.getPaddingLeft(),
            dpToPx(context, 12),
            row!!.getPaddingRight(),
            dpToPx(context, 12),
        )

        titleView!!.setText(title)
        descView!!.setText(desc)

        toggle!!.setChecked(isSupported && isChecked)
        toggle!!.setEnabled(isSupported)
        toggle!!.setClickable(false)
        toggle!!.setFocusable(false)

        row!!.setMinimumHeight(dpToPx(context, 48))
        row!!.setEnabled(isSupported)
        row!!.setAlpha(if (isSupported) 1.0f else 0.45f)
        row!!.setContentDescription(title + "，" + desc)
        row!!.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES)
        row!!.setFocusable(isSupported)
        row!!.setClickable(isSupported)

        clickTarget!!.setFocusable(false)
        clickTarget!!.setClickable(false)
        clickTarget!!.setImportantForAccessibility(
            View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        )
        descView!!.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO)

        row!!.setAccessibilityDelegate(
            object : View.AccessibilityDelegate() {
                public override fun onInitializeAccessibilityNodeInfo(
                    host: View,
                    info: AccessibilityNodeInfo,
                ) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info!!.setCheckable(isSupported)
                    info!!.setChecked(toggle!!.isChecked())
                }
            }
        )

        if (isSupported) {
            row!!.setOnClickListener({ v ->
                try {
                    val next = !toggle!!.isChecked()
                    if (commit == null) {
                        listener!!.onToggle(next)
                        toggle.isChecked = next
                    } else {
                        if (!row.isEnabled || beforeCommit?.invoke(next) == false) return@setOnClickListener
                        row.isEnabled = false
                        writes.execute {
                            val saved = runCatching { commit(next) }.getOrDefault(false)
                            main.post {
                                if (!saved) {
                                    Toast.makeText(row.context.applicationContext,
                                        "設定未能儲存，請重新開啟設定確認。", Toast.LENGTH_SHORT).show()
                                }
                                if (!row.isAttachedToWindow) return@post
                                row.isEnabled = true
                                if (saved) {
                                    toggle.isChecked = next
                                    listener?.onToggle(next)
                                }
                            }
                        }
                    }
                } catch (error: RuntimeException) {
                    ModuleEntry.log(
                        "Chat setting save failed: " + error!!.javaClass.getSimpleName()!!
                    )
                }
            })
        }

        return row
    }

    private fun interface OnToggleListener {
        fun onToggle(isChecked: Boolean)
    }

    private fun updateDependency(row: View?, context: Context?, enabled: Boolean) {
        row!!.setEnabled(enabled)
        row!!.setClickable(enabled)
        row!!.setFocusable(enabled)
        row!!.setAlpha(if (enabled) 1.0f else 0.45f)
        requireType<CheckedTextView>(row, context, "setting_switch", CheckedTextView::class.java)!!
            .setEnabled(enabled)
    }

    private fun resource(context: Context?, type: String?, name: String?): Int {
        val id = context!!.getResources()!!.getIdentifier(name, type, context!!.getPackageName())
        if (id == 0) throw IllegalStateException("Resource missing: " + type + "/" + name)
        return id
    }

    private fun requireView(root: View?, context: Context?, name: String?): View? {
        val id = resource(context, "id", name)
        val found = root!!.findViewById<View?>(id)
        if (found == null) throw IllegalStateException("View missing: " + name!!)
        return found
    }

    private fun <T : View> requireType(
        root: View?,
        context: Context?,
        name: String?,
        type: Class<T>?,
    ): T? {
        val found = requireView(root, context, name)
        if (!type!!.isInstance(found)) {
            throw IllegalStateException("View type mismatch: " + name!!)
        }
        return type!!.cast(found)
    }

    private fun dpToPx(context: Context?, dp: Int): Int {
        return (dp * context!!.getResources()!!.getDisplayMetrics()!!.density + 0.5f).toInt()
    }

    fun dismissOwnerDialog(activity: Activity?) {
        if (activeDialog != null && activeDialog!!.isShowing()) {
            if (activeDialog!!.getOwnerActivity() === activity) {
                try {
                    activeDialog!!.dismiss()
                } catch (ignored: Throwable) {}

                activeDialog = null
            }
        }
    }

    private fun dismissActiveDialog() {
        val dialog = activeDialog
        activeDialog = null
        if (dialog != null) {
            try {
                dialog!!.dismiss()
            } catch (ignored: RuntimeException) {}
        }
    }
}
