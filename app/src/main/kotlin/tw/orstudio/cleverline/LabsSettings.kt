package tw.orstudio.cleverline

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Build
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
import java.util.EnumMap
import org.xmlpull.v1.XmlPullParser

object LabsSettings {
    private val TAG: String = "tw.orstudio.cleverline.labs.row"
    private var activeDialog: Dialog? = null

    @Throws(Exception::class)
    fun attach(rootView: View?) {
        val root = rootView as? ViewGroup ?: throw IllegalStateException("Labs root")
        if (root.findViewWithTag<View?>(TAG) != null) return
        val context = root.getContext()
        val version = LineIdentity.verify(context)
        if (root.javaClass.getName() != "androidx.constraintlayout.widget.ConstraintLayout") {
            throw IllegalStateException("Labs layout changed")
        }
        val list = requireView(root, context, "setting_list")
        val header = requireView(root, context, "header_barrier")
        if (
            (list!!.getParent() !== root ||
                header!!.getParent() !== root ||
                list.javaClass.getName() != "androidx.recyclerview.widget.RecyclerView")
        ) {
            throw IllegalStateException("Labs list changed")
        }

        val listParams = list.getLayoutParams()
        verifyAnchorXml(context, list.getId(), header.getId())
        val top = ConstraintAnchor.find(listParams, header.getId())
        val originalTop = top!!.getInt(listParams)
        if (listParams!!.height != 0) {
            throw IllegalStateException("Labs constraints changed")
        }

        val row =
            LayoutInflater.from(context)!!.inflate(
                resource(context, "layout", "line_user_settings_lab_feature_item"),
                root,
                false,
            )
        val rowGroup = row as? ViewGroup ?: throw IllegalStateException("Labs row changed")
        val title = requireType<TextView>(row, context, "setting_title", TextView::class.java)
        val description =
            requireType<TextView>(row, context, "setting_description", TextView::class.java)
        val toggle =
            requireType<CheckedTextView>(
                row,
                context,
                "setting_switch",
                CheckedTextView::class.java,
            )
        val clickTarget = requireView(row, context, "setting_title_accessibility_wrapper")
        if (
            (clickTarget!!.getParent() !== row ||
                description!!.getParent() !== row ||
                title!!.getParent() !== clickTarget ||
                toggle!!.getParent() !== clickTarget)
        ) {
            throw IllegalStateException("Labs row hierarchy changed")
        }

        // Keep the native title, description and check mark. LINE's links/examples

        // do not apply to our row, and must never launch another Labs feature.

        for (i in 0 until rowGroup.getChildCount()) {
            val child = rowGroup.getChildAt(i)
            if (child !== clickTarget && child !== description) child!!.setVisibility(View.GONE)
        }
        title.setText("CleverLine")
        description.setText("啟用 CleverLine\n點擊此處開啟 CleverLine 設定")
        val settings = CleverLineSettings(context)
        toggle.setChecked(settings.isEnabled)
        toggle.setClickable(false)
        toggle.setFocusable(false)
        clickTarget.setMinimumHeight(
            (48 * context!!.getResources()!!.getDisplayMetrics()!!.density + 0.5f).toInt()
        )
        clickTarget.setContentDescription("啟用 CleverLine")
        clickTarget.setAccessibilityDelegate(
            object : View.AccessibilityDelegate() {
                public override fun onInitializeAccessibilityNodeInfo(
                    host: View,
                    info: AccessibilityNodeInfo,
                ) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.setCheckable(true)
                    info.setChecked(toggle.isChecked())
                }
            }
        )
        clickTarget.setOnClickListener({ view ->
            try {
                val enabled = !toggle.isChecked()
                settings.isEnabled = enabled
                toggle.setChecked(enabled)
                HomeCleaner.refresh()
            } catch (error: RuntimeException) {
                ModuleEntry.log("Setting save failed: " + error.javaClass.getSimpleName())
            }
        })

        description.setClickable(true)
        description.setFocusable(true)
        description.setOnClickListener({ view ->
            try {
                showHomeSettingsDialog(root, row, settings)
            } catch (error: Throwable) {
                ModuleEntry.log("Settings launch failed: " + error.javaClass.getSimpleName())
            }
        })

        row.addOnAttachStateChangeListener(
            object : View.OnAttachStateChangeListener {
                public override fun onViewAttachedToWindow(v: View) {}

                public override fun onViewDetachedFromWindow(v: View) {
                    dismissActiveDialog()
                }
            }
        )

        row.setId(View.generateViewId())
        row.setTag(TAG)
        val rowParams = row.getLayoutParams()
        if (
            (rowParams!!.javaClass != listParams.javaClass ||
                rowParams.width != ViewGroup.LayoutParams.MATCH_PARENT ||
                rowParams.height != ViewGroup.LayoutParams.WRAP_CONTENT ||
                top.getInt(rowParams) != -1)
        ) {
            throw IllegalStateException("Labs row constraints changed")
        }
        top.setInt(rowParams, header.getId())
        try {
            root.addView(row, root.indexOfChild(list), rowParams)
            top.setInt(listParams, row.getId())
            list.setLayoutParams(listParams)
        } catch (error: Exception) {
            top.setInt(listParams, originalTop)
            if (row.getParent() === root) root.removeView(row)
            list.setLayoutParams(listParams)
            throw error
        }

        ModuleEntry.log("Labs row attached to LINE " + version)
    }

    private fun showHomeSettingsDialog(
        labsRoot: View?,
        sourceRow: View?,
        settings: CleverLineSettings?,
    ) {
        var pendingDialog: Dialog? = null
        try {
            val context = labsRoot!!.getContext()
            val activity = findActivity(context)
            if (activity == null || activity.isFinishing() || activity.isDestroyed()) return

            dismissActiveDialog()

            // Keep LINE's view context, including its selected theme/resource configuration.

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

            // The visible Labs surface is authoritative; Android colorBackground can disagree

            // with LINE's night/custom theme while native row text already follows LINE.

            rootLayout.setBackground(
                copyDrawable(
                    labsRoot.getBackground(),
                    context,
                    resource(context, "color", "primaryBackground"),
                )
            )

            // Insets handling to prevent cutouts and gesture navigation bar overlap on API 36+.

            rootLayout.setOnApplyWindowInsetsListener({ v, insets ->
                if (Build.VERSION.SDK_INT >= 30) {
                    val bars =
                        insets.getInsets(
                            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
                        )
                    v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                } else {
                    v.setPadding(
                        insets.getSystemWindowInsetLeft(),
                        insets.getSystemWindowInsetTop(),
                        insets.getSystemWindowInsetRight(),
                        insets.getSystemWindowInsetBottom(),
                    )
                }
                insets
            })

            val nativeHeader =
                LayoutInflater.from(context)!!.inflate(
                    resource(context, "layout", "common_header"),
                    rootLayout,
                    false,
                )
            val headerTitle =
                requireType<TextView>(nativeHeader, context, "header_title", TextView::class.java)
            val sourceTitle =
                requireType<TextView>(sourceRow, context, "setting_title", TextView::class.java)
            val sourceDescription =
                requireType<TextView>(
                    sourceRow,
                    context,
                    "setting_description",
                    TextView::class.java,
                )
            headerTitle!!.setText("CleverLine 設定")
            headerTitle.setAccessibilityHeading(true)
            headerTitle.setTextColor(sourceTitle!!.getTextColors())
            val backIcon =
                requireType<ImageView>(
                    nativeHeader,
                    context,
                    "header_up_button",
                    ImageView::class.java,
                )
            val backButton = requireView(nativeHeader, context, "header_up_button_bg")
            backButton!!.setVisibility(View.VISIBLE)
            backButton.setMinimumWidth(dpToPx(context, 48))
            backButton.setMinimumHeight(dpToPx(context, 48))
            backButton.setContentDescription(
                context!!.getString(resource(context, "string", "access_back"))
            )
            backButton.setFocusable(true)
            backButton.setOnClickListener({ v -> dialog.dismiss() })
            backIcon!!.setImageTintList(sourceTitle.getTextColors())
            // Same spacing adjustment as LINE Header when its up button is visible.

            val leftPadding = requireView(nativeHeader, context, "header_left_padding")
            val leftParams = leftPadding!!.getLayoutParams()
            leftParams!!.width =
                context
                    .getResources()!!
                    .getDimensionPixelSize(
                        resource(context, "dimen", "header_up_button_left_padding_new_design")
                    )
            leftPadding.setLayoutParams(leftParams)
            rootLayout.addView(nativeHeader)

            val headerSubtitle = TextView(context)
            headerSubtitle.setText("各項功能需在 CleverLine 總開關開啟時生效。")
            headerSubtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            headerSubtitle.setTextColor(sourceDescription!!.getTextColors())
            headerSubtitle.setPadding(
                sourceRow!!.getPaddingLeft(),
                dpToPx(context, 12),
                sourceRow.getPaddingRight(),
                dpToPx(context, 12),
            )

            val scrollView = ScrollView(context)
            scrollView.setLayoutParams(
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f)
            )

            val itemsContainer = LinearLayout(context)
            itemsContainer.setOrientation(LinearLayout.VERTICAL)
            itemsContainer.setLayoutParams(
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
            )

            itemsContainer.addView(headerSubtitle)

            val density = context.getResources()!!.getDisplayMetrics()!!.density
            val minTouchHeight = (48 * density + 0.5f).toInt()
            val featureRows = EnumMap<HomeFeature, View?>(HomeFeature::class.java)

            for (feature in HomeFeature.values()) {
                val itemRow =
                    LayoutInflater.from(context)!!.inflate(
                        resource(context, "layout", "line_user_settings_lab_feature_item"),
                        itemsContainer,
                        false,
                    )
                if (itemRow is ViewGroup) {
                    val itemTitle =
                        requireType<TextView>(
                            itemRow,
                            context,
                            "setting_title",
                            TextView::class.java,
                        )
                    val itemDesc =
                        requireType<TextView>(
                            itemRow,
                            context,
                            "setting_description",
                            TextView::class.java,
                        )
                    val itemToggle =
                        requireType<CheckedTextView>(
                            itemRow,
                            context,
                            "setting_switch",
                            CheckedTextView::class.java,
                        )
                    val itemClick =
                        requireView(itemRow, context, "setting_title_accessibility_wrapper")

                    // Only title/check and description are used here. Remove the Labs

                    // links/example chain so hidden widgets cannot reserve empty space.

                    for (i in itemRow.getChildCount() - 1 downTo 0) {
                        val child = itemRow.getChildAt(i)
                        if (child !== itemClick && child !== itemDesc) itemRow.removeViewAt(i)
                    }
                    itemRow.setPadding(
                        itemRow.getPaddingLeft(),
                        dpToPx(context, 12),
                        itemRow.getPaddingRight(),
                        dpToPx(context, 12),
                    )

                    itemTitle!!.setTextColor(sourceTitle.getTextColors())
                    itemDesc!!.setTextColor(sourceDescription.getTextColors())
                    itemTitle.setText(feature.title)
                    itemDesc.setText(feature.description)
                    itemToggle!!.setChecked(settings!!.isFeatureEnabled(feature))
                    itemToggle.setClickable(false)
                    itemToggle.setFocusable(false)

                    // The whole compact row is one touch/accessibility target, rather

                    // than adding empty height between its title and description.

                    itemRow.setMinimumHeight(minTouchHeight)
                    itemRow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES)
                    itemRow.setFocusable(true)
                    itemClick!!.setFocusable(false)
                    itemClick.setClickable(false)
                    itemClick.setImportantForAccessibility(
                        View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                    )
                    itemDesc.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO)
                    itemRow.setAccessibilityDelegate(
                        object : View.AccessibilityDelegate() {
                            public override fun onInitializeAccessibilityNodeInfo(
                                host: View,
                                info: AccessibilityNodeInfo,
                            ) {
                                super.onInitializeAccessibilityNodeInfo(host, info)
                                info.setCheckable(true)
                                info.setChecked(itemToggle.isChecked())
                            }
                        }
                    )

                    val toggleAction =
                        View.OnClickListener { v ->
                            try {
                                if (!settings.isFeatureEditable(feature)) return@OnClickListener
                                val next = !itemToggle.isChecked()
                                settings.setFeatureEnabled(feature, next)
                                refreshFeatureRows(context, featureRows, settings)
                                HomeCleaner.refresh()
                            } catch (error: Throwable) {
                                ModuleEntry.log(
                                    "Feature setting save failed: " +
                                        error.javaClass.getSimpleName()
                                )
                            }
                        }

                    itemRow.setOnClickListener(toggleAction)

                    featureRows.put(feature, itemRow)
                    itemsContainer.addView(itemRow)
                }
            }
            refreshFeatureRows(context, featureRows, settings)

            if (PremiumMessageHooks.supports(LineIdentity.verify(context))) {
            val experimentTitle = TextView(context)
            experimentTitle.setText("訊息功能試驗")
            experimentTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            experimentTitle.setTextColor(sourceTitle.getTextColors())
            experimentTitle.setPadding(
                sourceRow!!.getPaddingLeft(), dpToPx(context, 20),
                sourceRow.getPaddingRight(), dpToPx(context, 8),
            )
            itemsContainer.addView(experimentTitle)

            val messageSettings = PremiumMessageSettings(context)
            for (feature in PremiumMessageFeature.values()) {
                val item = LayoutInflater.from(context)!!.inflate(
                    resource(context, "layout", "line_user_settings_lab_feature_item"),
                    itemsContainer, false,
                ) as? ViewGroup ?: continue
                val title = requireType<TextView>(
                    item, context, "setting_title", TextView::class.java,
                )!!
                val description = requireType<TextView>(
                    item, context, "setting_description", TextView::class.java,
                )!!
                val check = requireType<CheckedTextView>(
                    item, context, "setting_switch", CheckedTextView::class.java,
                )!!
                val click = requireView(item, context, "setting_title_accessibility_wrapper")!!
                for (i in item.childCount - 1 downTo 0) {
                    val child = item.getChildAt(i)
                    if (child !== click && child !== description) item.removeViewAt(i)
                }
                title.setTextColor(sourceTitle.getTextColors())
                description.setTextColor(sourceDescription.getTextColors())
                title.text = feature.title
                description.text = feature.description
                check.isChecked = messageSettings.selected(feature)
                if (!feature.available) check.visibility = View.GONE
                check.isClickable = false
                check.isFocusable = false
                item.minimumHeight = minTouchHeight
                item.isFocusable = true
                item.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                click.isFocusable = false
                click.isClickable = false
                click.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                description.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                item.accessibilityDelegate = object : View.AccessibilityDelegate() {
                    override fun onInitializeAccessibilityNodeInfo(
                        host: View, info: AccessibilityNodeInfo,
                    ) {
                        super.onInitializeAccessibilityNodeInfo(host, info)
                        info.isCheckable = feature.available
                        info.isChecked = check.isChecked
                    }
                }
                if (feature.available) item.setOnClickListener {
                    try {
                        val next = !check.isChecked
                        messageSettings.select(feature, next)
                        check.isChecked = next
                    } catch (error: Throwable) {
                        ModuleEntry.log("Message setting save failed: ${error.javaClass.simpleName}")
                    }
                }
                itemsContainer.addView(item)
            }
            }
            scrollView.addView(itemsContainer)
            rootLayout.addView(scrollView)

            dialog.setContentView(rootLayout)
            val window = dialog.getWindow()
            if (window != null) {
                window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                // Insets are applied once by rootLayout, including gesture bars/cutouts.

                if (Build.VERSION.SDK_INT >= 30) {
                    window.setDecorFitsSystemWindows(false)
                    if (
                        (window.getInsetsController() != null &&
                            activity.getWindow()!!.getInsetsController() != null)
                    ) {
                        window
                            .getInsetsController()!!
                            .setSystemBarsAppearance(
                                activity
                                    .getWindow()!!
                                    .getInsetsController()!!
                                    .getSystemBarsAppearance(),
                                (android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                                    android.view.WindowInsetsController
                                        .APPEARANCE_LIGHT_NAVIGATION_BARS),
                            )
                    }
                } else {
                    window
                        .getDecorView()
                        .setSystemUiVisibility(
                            (activity.getWindow()!!.getDecorView().getSystemUiVisibility() or
                                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION)
                        )
                }
                window.setStatusBarColor(Color.TRANSPARENT)
                window.setNavigationBarColor(Color.TRANSPARENT)
            }

            dialog.setOnDismissListener({ d -> if (activeDialog === dialog) activeDialog = null })

            dialog.show()
            activeDialog = dialog

            // Set window layout AFTER show() so the window manager does not reset them to
            // wrap_content.

            if (window != null) {
                window.setLayout(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                rootLayout.requestApplyInsets()
            }
        } catch (error: Throwable) {
            if (pendingDialog != null) pendingDialog.dismiss()
            ModuleEntry.log("Settings dialog unavailable: " + error.javaClass.getSimpleName())
        }
    }

    private fun refreshFeatureRows(
        context: Context?,
        rows: EnumMap<HomeFeature, View?>?,
        settings: CleverLineSettings?,
    ) {
        for (entry in rows!!.entries) {
            val feature = entry.key
            val row = entry.value
            val editable = settings!!.isFeatureEditable(feature)
            row!!.setEnabled(editable)
            row.setAlpha(if (editable) 1.0f else 0.45f)
            requireView(row, context, "setting_title_accessibility_wrapper")!!.setEnabled(editable)
            requireView(row, context, "setting_title")!!.setEnabled(editable)
            val toggle =
                requireType<CheckedTextView>(
                    row,
                    context,
                    "setting_switch",
                    CheckedTextView::class.java,
                )
            toggle!!.setEnabled(editable)
            toggle.setChecked(settings.isFeatureEnabled(feature))
            val description =
                requireType<TextView>(row, context, "setting_description", TextView::class.java)
            description!!.setEnabled(editable)
            val text =
                if (editable) feature!!.description
                else feature!!.description!! + "\n已開啟「刪除服務列表」，此選項暫時鎖定。"
            description.setText(text)
            row.setContentDescription(feature.title + "，" + text)
        }
    }

    private fun dismissActiveDialog() {
        if (activeDialog != null && activeDialog!!.isShowing()) {
            try {
                activeDialog!!.dismiss()
            } catch (ignored: Throwable) {}

            activeDialog = null
        }
    }

    private fun copyDrawable(source: Drawable?, context: Context?, fallbackColor: Int): Drawable? {
        if (source is ColorDrawable) return ColorDrawable(source.color)
        if (source != null && source.getConstantState() != null) {
            return source
                .getConstantState()!!
                .newDrawable(context!!.getResources(), context.getTheme())
                .mutate()
        }
        return ColorDrawable(context!!.getColor(fallbackColor))
    }

    private fun findActivity(context: Context?): Activity? {
        var current = context
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return null
    }

    private fun dpToPx(context: Context?, dp: Int): Int {
        return (dp * context!!.getResources()!!.getDisplayMetrics()!!.density + 0.5f).toInt()
    }

    @Throws(Exception::class)
    private fun verifyAnchorXml(context: Context?, listId: Int, headerId: Int) {
        val xml =
            context!!
                .getResources()!!
                .getLayout(resource(context, "layout", "line_user_settings_fragment"))
        try {
            while (xml.next() != XmlPullParser.END_DOCUMENT) {
                if (
                    (xml.getEventType() != XmlPullParser.START_TAG ||
                        xml.getAttributeResourceValue(
                            "http://schemas.android.com/apk/res/android",
                            "id",
                            0,
                        ) != listId)
                )
                    continue
                var top = false
                var bottom = false
                for (i in 0 until xml.getAttributeCount()) {
                    val name = xml.getAttributeName(i)
                    if ("layout_constraintTop_toBottomOf" == name) {
                        top = xml.getAttributeResourceValue(i, 0) == headerId
                    } else if ("layout_constraintBottom_toBottomOf" == name) {
                        bottom = xml.getAttributeIntValue(i, -1) == 0
                    } else if ("layout_constraintTop_toTopOf" == name) {
                        throw IllegalStateException("Conflicting Labs anchor")
                    }
                }
                if (top && bottom) return
                throw IllegalStateException("Labs XML constraints changed")
            }
            throw IllegalStateException("Labs XML list missing")
        } finally {
            xml.close()
        }
    }

    @SuppressLint("DiscouragedApi") // Host numeric IDs change between LINE builds.
    private fun resource(context: Context?, type: String?, name: String?): Int {
        val id = context!!.getResources()!!.getIdentifier(name, type, ModuleEntry.LINE_PACKAGE)
        if (id == 0) throw IllegalStateException("Missing host resource: " + type + "/" + name)
        return id
    }

    private fun requireView(root: View?, context: Context?, name: String?): View? {
        val view = root!!.findViewById<View?>(resource(context, "id", name))
        if (view == null) throw IllegalStateException("Missing host view: " + name!!)
        return view
    }

    private fun <T : View> requireType(
        root: View?,
        context: Context?,
        name: String?,
        type: Class<T>?,
    ): T? {
        val view = requireView(root, context, name)
        if (!type!!.isInstance(view))
            throw IllegalStateException("Host view type changed: " + name!!)
        return type.cast(view)
    }
}
