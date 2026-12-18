package tw.orstudio.cleverline

import android.content.Context
import android.content.SharedPreferences

class RecallStore(preferences: SharedPreferences?) {
    private val preferences = requireNotNull(preferences)

    constructor(
        host: Context?
    ) : this(
        requireNotNull(host)
            .getSharedPreferences("tw.orstudio.cleverline.recalls", Context.MODE_PRIVATE)
    )

    fun mark(chatId: String?, serverId: String?): Boolean {
        val key = key(chatId, serverId) ?: return false
        if (!preferences.getBoolean(key, false)) return preferences.edit().putBoolean(key, true).commit()
        return true
    }

    fun contains(chatId: String?, serverId: String?): Boolean =
        key(chatId, serverId)?.let { preferences.getBoolean(it, false) } ?: false

    private fun key(chatId: String?, serverId: String?): String? =
        if (
            ChatPrivacySettings.isSupportedChatId(chatId) &&
                serverId != null &&
                serverPattern.matches(serverId)
        )
            "recalled." + PrivacyKeys.hash("$chatId\n$serverId")
        else null

    companion object {
        private val serverPattern = Regex("[0-9]{1,32}")
    }
}
