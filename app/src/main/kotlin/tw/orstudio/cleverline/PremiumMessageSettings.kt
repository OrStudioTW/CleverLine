package tw.orstudio.cleverline

import android.content.Context

enum class PremiumMessageFeature(val key: String, val title: String, val description: String) {
    UNSEND(
        "prototype_premium_unsend",
        "7 天／未讀無痕收回（試驗）",
        "使用 LINE 原生 Premium 收回流程；送出結果仍由 LINE 判定。",
    ),
    EDIT(
        "prototype_message_edit",
        "編輯訊息（暫停）",
        "LINE 拒絕編輯請求，編輯未生效；本機試驗已停用。",
    ),
    MUTE(
        "prototype_mute_message",
        "無聲訊息（暫停）",
        "線上資訊使用協議出錯，送出尚未驗證；本機試驗已停用。",
    ),
    LOCAL_MEMBERSHIP(
        "prototype_local_membership",
        "本地會員（試驗）",
        "僅用於收回試驗的本機判定；LINE 帳號與服務端權益不變。",
    );

    val available: Boolean get() = this == UNSEND || this == LOCAL_MEMBERSHIP
}

class PremiumMessageSettings(private val context: Context) {
    private val preferences = context.getSharedPreferences(
        "tw.orstudio.cleverline.settings", Context.MODE_PRIVATE,
    )

    fun enabled(feature: PremiumMessageFeature): Boolean =
        feature.available && CleverLineSettings(context).isEnabled &&
            preferences.getBoolean(feature.key, false)

    fun selected(feature: PremiumMessageFeature): Boolean =
        feature.available && preferences.getBoolean(feature.key, false)

    fun select(feature: PremiumMessageFeature, value: Boolean) {
        if (!feature.available) return
        preferences.edit().putBoolean(feature.key, value).apply()
    }
}
