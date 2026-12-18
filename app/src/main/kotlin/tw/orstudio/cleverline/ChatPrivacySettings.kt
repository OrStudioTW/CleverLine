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

    internal fun unsendChoice(chatId: String?): Boolean? {
        if (!isSupportedChatId(chatId)) return null
        val key = "chat_unsend." + PrivacyKeys.hash(requireNotNull(chatId))
        return if (preferences.contains(key)) preferences.getBoolean(key, false) else null
    }

    fun isRecallHistoryEnabled(chatId: String?) = saved("chat_recall_history.", chatId)

    fun isLocalMuteEnabled(chatId: String?) = saved("chat_local_mute.", chatId)

    fun mutesLocally(chatId: String?) = isEnabled && isLocalMuteEnabled(chatId)

    fun setLocalMuteEnabled(chatId: String?, enabled: Boolean, notificationOn: Boolean?) =
        (!enabled || notificationOn == true) && commitRecall("chat_local_mute.", chatId, enabled)

    fun showsRecallHistory(chatId: String?) = preventsUnsend(chatId) && isRecallHistoryEnabled(chatId)

    fun setRecallHistoryEnabled(chatId: String?, enabled: Boolean) =
        commitRecall("chat_recall_history.", chatId, enabled)

    fun isReadOnReply(chatId: String?) = saved("chat_read_reply.", chatId)

    fun isKeepUnread(chatId: String?) = saved("chat_keep_unread.", chatId)

    fun setReadBlocked(chatId: String?, enabled: Boolean) = save("chat_read.", chatId, enabled)

    fun setUnsendBlocked(chatId: String?, enabled: Boolean) = commitRecall("chat_unsend.", chatId, enabled)

    fun setReadOnReply(chatId: String?, enabled: Boolean) =
        save("chat_read_reply.", chatId, enabled)

    fun setKeepUnread(chatId: String?, enabled: Boolean) =
        save("chat_keep_unread.", chatId, enabled)

    fun readsOnReply(chatId: String?) = blocksReadReceipt(chatId) && isReadOnReply(chatId)

    fun keepsUnread(chatId: String?) = blocksReadReceipt(chatId) && isKeepUnread(chatId)

    fun blocksReadReceipt(chatId: String?) = isEnabled && isReadBlocked(chatId)

    fun preventsUnsend(chatId: String?) = isEnabled && isUnsendBlocked(chatId)

    private fun commitRecall(prefix: String, chatId: String?, enabled: Boolean): Boolean {
        if (!isSupportedChatId(chatId)) return false
        val key = prefix + PrivacyKeys.hash(requireNotNull(chatId))
        val previous = if (preferences.contains(key)) preferences.getBoolean(key, false) else null
        val success = runCatching {
            preferences.edit().putBoolean(key, enabled).commit() &&
                preferences.getBoolean(key, !enabled) == enabled
        }.getOrDefault(false)
        if (!success) {
            val restored = runCatching {
                val editor = preferences.edit()
                if (previous == null) editor.remove(key) else editor.putBoolean(key, previous)
                editor.commit()
            }.getOrDefault(false)
            if (!restored) Hooks.log("Recall setting rollback unconfirmed")
        }
        return success
    }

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
