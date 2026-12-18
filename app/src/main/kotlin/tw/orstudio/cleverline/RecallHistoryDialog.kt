package tw.orstudio.cleverline

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.graphics.BitmapFactory
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowInsets
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.Executors
import kotlin.math.roundToInt

internal class RecallHistoryDialog(
    private val activity: Activity,
    private val archive: RecallArchive,
    private val chatId: String,
    name: String?,
    private val jump: (Long) -> Unit,
) {
    private fun dp(value: Int) = (activity.resources.displayMetrics.density * value).roundToInt()
    private fun color(name: String) = activity.getColor(activity.lineResource("color", name))
    private val primary = color("primaryText")
    private val secondary = color("secondaryText")
    private val backgroundColor = color("primaryBackground")
    private val surface = color("secondaryBackground")
    private val accent = color("brandingText")
    private val direct = chatId.startsWith('u')
    private val fallback = name?.takeIf { it.isNotBlank() } ?: if (direct) "對方" else "群組成員"
    private val senders = runCatching { visibleSenders() }.getOrDefault(emptyMap())
    private val dialog = Dialog(activity)
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val rows = ArrayList<RecallArchive.Entry>()
    private val list = ListView(activity)
    private val summary = text(15, primary).apply { setPadding(dp(16), dp(14), dp(16), dp(12)) }
    private val more = text(15, accent).apply {
        gravity = Gravity.CENTER
        minHeight = dp(48)
        text = "顯示更多"
        setOnClickListener { load(false) }
    }
    private val adapter = Results()
    private var keyword = ""
    private var generation = 0
    private var details: Dialog? = null
    private val reload = Runnable { load(true) }

    private data class Sender(val name: String?, val avatar: Drawable.ConstantState?)

    private fun visibleSenders(): Map<String, Sender> {
        val messages = activity.findViewById<ViewGroup>(activity.lineResource("id", "chathistory_message_list"))
            ?: return emptyMap()
        val timestampId = activity.lineResource("id", "chat_ui_row_timestamp")
        val senderId = activity.lineResource("id", "chat_ui_row_sender")
        val avatarId = activity.lineResource("id", "chat_ui_row_thumbnail")
        val visible = mutableMapOf<String, Sender>()
        for (index in 0 until messages.childCount) {
            val row = messages.getChildAt(index)
            val timestamp = row.findViewById<TextView>(timestampId) ?: continue
            val key = RecallMarker.visibleKey(timestamp, chatId) ?: continue
            val sender = row.findViewById<TextView>(senderId)?.takeIf { it.isShown }?.text?.toString()
            val avatar = row.findViewById<ImageView>(avatarId)?.takeIf { it.isShown }?.drawable?.constantState
            visible[key] = Sender(sender?.takeIf { it.isNotBlank() }, avatar)
        }
        return visible
    }

    private fun text(size: Int, tint: Int) = TextView(activity).apply {
        textSize = size.toFloat()
        setTextColor(tint)
    }

    private fun icon(resource: String, description: String) = ImageView(activity).apply {
        setImageResource(activity.lineResource("drawable", resource))
        setColorFilter(primary)
        contentDescription = description
        scaleType = ImageView.ScaleType.FIT_CENTER
        setPadding(dp(8), dp(8), dp(8), dp(8))
    }

    fun show(): Dialog {
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setOwnerActivity(activity)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(backgroundColor)
        }
        val bar = LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(8), dp(16), dp(8))
        }
        bar.addView(icon("search_header_ic_back_new_design", "返回").apply {
            setOnClickListener { dialog.dismiss() }
        }, dp(44), dp(44))
        val field = LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply { cornerRadius = dp(24).toFloat(); setColor(surface) }
        }
        field.addView(icon("top_action_ic_search", "搜尋"), dp(42), dp(42))
        val clear = icon("search_common_header_ic_searchbar_x", "清除搜尋").apply { visibility = View.GONE }
        val search = EditText(activity).apply {
            background = null
            hint = "搜尋回收訊息"
            setHintTextColor(secondary)
            setTextColor(primary)
            textSize = 16f
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(value: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(value: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(value: Editable) {
                    clear.visibility = if (value.isEmpty()) View.GONE else View.VISIBLE
                    keyword = value.toString().trim()
                    generation++
                    list.isEnabled = false
                    more.isEnabled = false
                    main.removeCallbacks(reload)
                    main.postDelayed(reload, 160)
                }
            })
        }
        clear.setOnClickListener { search.text.clear() }
        field.addView(search, LinearLayout.LayoutParams(0, dp(44), 1f))
        field.addView(clear, dp(42), dp(42))
        bar.addView(field, LinearLayout.LayoutParams(0, dp(44), 1f))
        root.addView(bar)
        root.addView(summary)
        list.divider = null
        list.addFooterView(more, null, false)
        list.adapter = adapter
        list.setOnItemClickListener { _, _, index, _ ->
            val entry = rows.getOrNull(index) ?: return@setOnItemClickListener
            list.isEnabled = false
            val token = generation
            async({ archive.localId(chatId, entry) }) { result ->
                if (token != generation) return@async
                list.isEnabled = true
                val localId = result.getOrNull()
                if (localId == null) notice("找不到原訊息，仍可長按查看保存內容。")
                else runCatching { jump(localId) }
                    .onSuccess { dialog.dismiss() }
                    .onFailure { notice("此版本暫時無法定位原訊息。") }
            }
        }
        list.setOnItemLongClickListener { _, _, index, _ ->
            rows.getOrNull(index)?.let(::showDetails)
            true
        }
        root.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        dialog.setContentView(root)
        val window = requireNotNull(dialog.window)
        window.setBackgroundDrawable(ColorDrawable(backgroundColor))
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            root.setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or
                    WindowInsets.Type.ime())
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                insets
            }
        }
        dialog.setOnDismissListener {
            details?.dismiss()
            main.removeCallbacksAndMessages(null)
            worker.shutdownNow()
        }
        dialog.show()
        window.setLayout(-1, -1)
        root.requestApplyInsets()
        load(true)
        return dialog
    }

    private fun <T> async(action: () -> T, done: (Result<T>) -> Unit) {
        if (!dialog.isShowing || worker.isShutdown) return
        worker.execute {
            val result = runCatching(action)
            main.post { if (dialog.isShowing) done(result) }
        }
    }

    private fun load(reset: Boolean) {
        val token = ++generation
        val query = keyword
        val offset = if (reset) 0 else rows.size
        val pageSize = 50
        more.isEnabled = false
        summary.text = "回收訊息紀錄　讀取中…"
        async({ archive.list(chatId, query, offset, pageSize + 1) }) { result ->
            if (generation != token) return@async
            if (reset) rows.clear()
            val page = result.getOrNull().orEmpty()
            rows.addAll(page.take(pageSize))
            val hasMore = page.size > pageSize
            more.visibility = if (hasMore) View.VISIBLE else View.GONE
            more.isEnabled = hasMore
            list.isEnabled = true
            adapter.notifyDataSetChanged()
            if (reset) list.setSelection(0)
            summary.text = when {
                result.isFailure -> "目前無法讀取回收訊息紀錄。"
                rows.isEmpty() && query.isEmpty() -> "此聊天室尚無對方的回收訊息。"
                rows.isEmpty() -> "找不到符合的回收訊息。"
                else -> "回收訊息紀錄　${rows.size}${if (hasMore) "+" else ""}"
            }
        }
    }

    private fun showDetails(entry: RecallArchive.Entry) {
        val image = ImageView(activity).apply { adjustViewBounds = true; contentDescription = "已保存的圖片" }
        val popup = AlertDialog.Builder(activity)
            .setTitle("回收訊息紀錄")
            .setMessage(entry.text)
            .setPositiveButton("關閉", null)
            .setNegativeButton("刪除保存副本") { _, _ ->
                async({ archive.delete(chatId, entry.key) }) {
                    if (it.getOrNull() == true) load(true) else notice("無法刪除保存副本。")
                }
            }
        val file = entry.image
        if (file != null) popup.setView(image)
        val shown = popup.show()
        details = shown
        shown.findViewById<TextView>(android.R.id.message)?.setTextIsSelectable(true)
        if (file != null) async({
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, options)
            options.inJustDecodeBounds = false
            options.inSampleSize = 1
            while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > 1024) {
                options.inSampleSize *= 2
            }
            BitmapFactory.decodeFile(file.path, options)
        }) { result ->
            if (shown.isShowing) result.getOrNull()?.let(image::setImageBitmap) ?: notice("無法開啟圖片。")
        }
    }

    private fun notice(message: String) = Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()

    private inner class Results : BaseAdapter() {
        private val date = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
        override fun getCount() = rows.size
        override fun getItem(position: Int) = rows[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = convertView as? Row ?: Row()
            val entry = getItem(position)
            val sender = senders[entry.key]
            val title = sender?.name ?: fallback
            val avatar = sender?.avatar ?: if (direct) senders.values.firstNotNullOfOrNull { it.avatar } else null
            row.name.text = title
            row.initial.text = title.take(Character.charCount(title.codePointAt(0)))
            row.initial.visibility = if (avatar == null) View.VISIBLE else View.GONE
            row.avatar.visibility = if (avatar == null) View.GONE else View.VISIBLE
            row.avatar.setImageDrawable(avatar?.newDrawable(activity.resources))
            val time = if (entry.created in 1..99_999_999_999L) entry.created * 1000 else entry.created
            row.time.text = date.format(Date(time))
            val body = entry.text?.takeIf { it.isNotBlank() } ?: if (entry.image != null) "［圖片］" else "［附件無法讀取］"
            val snippet = RecallSnippet.preview(body, keyword)
            row.message.text = SpannableString(snippet).apply {
                for (range in RecallSnippet.matches(snippet, keyword)) {
                    setSpan(ForegroundColorSpan(accent), range.first, range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
            return row
        }
    }

    private inner class Row : LinearLayout(activity) {
        val time = text(12, secondary)
        val name = text(16, primary).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
        val initial = text(17, primary).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(surface) }
        }
        val avatar = ImageView(activity).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(surface) }
            clipToOutline = true
            scaleType = ImageView.ScaleType.CENTER_CROP
        }
        val message = text(14, secondary).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END }
        init {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(10))
            addView(initial, dp(44), dp(44))
            addView(avatar, dp(44), dp(44))
            val content = LinearLayout(activity).apply {
                orientation = VERTICAL
                setPadding(dp(12), 0, 0, 0)
            }
            val top = LinearLayout(activity)
            top.addView(name, LayoutParams(0, -2, 1f))
            top.addView(time)
            content.addView(top)
            content.addView(message)
            addView(content, LayoutParams(0, -2, 1f))
        }
    }
}
