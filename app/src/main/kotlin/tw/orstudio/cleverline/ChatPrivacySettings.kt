package tw.orstudio.cleverline

import android.content.Context
import android.content.SharedPreferences

class ChatPrivacySettings(preferences: SharedPreferences?) {
    private val preferences = requireNotNull(preferences)

    constructor(
        host: Context?
    ) : this(
        requireNotNull(host)
            .getSharedPreferences("tw.orstudio.cleverline.settings", Context.MODE_PRIVATE)
    )

    val isEnabled
        get() = preferences.getBoolean("module_enabled", false)

    fun isReadBlocked(chatId: String?) = saved("chat_read.", chatId)

    fun isUnsendBlocked(chatId: String?) = saved("chat_unsend.", chatId)

    fun isReadOnReply(chatId: String?) = saved("chat_read_reply.", chatId)

    fun isKeepUnread(chatId: String?) = saved("chat_keep_unread.", chatId)

    fun setReadBlocked(chatId: String?, enabled: Boolean) = save("chat_read.", chatId, enabled)

    fun setUnsendBlocked(chatId: String?, enabled: Boolean) = save("chat_unsend.", chatId, enabled)

    fun setReadOnReply(chatId: String?, enabled: Boolean) =
        save("chat_read_reply.", chatId, enabled)

    fun setKeepUnread(chatId: String?, enabled: Boolean) =
        save("chat_keep_unread.", chatId, enabled)

    fun readsOnReply(chatId: String?) = blocksReadReceipt(chatId) && isReadOnReply(chatId)

    fun keepsUnread(chatId: String?) = blocksReadReceipt(chatId) && isKeepUnread(chatId)

    fun blocksReadReceipt(chatId: String?) = isEnabled && isReadBlocked(chatId)

    fun preventsUnsend(chatId: String?) = isEnabled && isUnsendBlocked(chatId)

    private fun saved(prefix: String, chatId: String?) =
        isSupportedChatId(chatId) &&
            preferences.getBoolean(prefix + PrivacyKeys.hash(requireNotNull(chatId)), false)

    private fun save(prefix: String, chatId: String?, enabled: Boolean) {
        if (isSupportedChatId(chatId))
            preferences
                .edit()
                .putBoolean(prefix + PrivacyKeys.hash(requireNotNull(chatId)), enabled)
                .apply()
    }

    companion object {
        private val chatPattern = Regex("[ucr][0-9a-f]{32}")

        fun isSupportedChatId(chatId: String?) = chatId != null && chatPattern.matches(chatId)
    }
}
