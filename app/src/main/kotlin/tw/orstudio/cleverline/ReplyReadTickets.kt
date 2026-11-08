package tw.orstudio.cleverline

import android.content.Context
import android.content.SharedPreferences

class ReplyReadTickets(preferences: SharedPreferences?) {
    private val preferences = requireNotNull(preferences)

    constructor(
        host: Context?
    ) : this(
        requireNotNull(host)
            .getSharedPreferences("tw.orstudio.cleverline.reply-tickets", Context.MODE_PRIVATE)
    )

    @Synchronized
    fun first(
        chatId: String?,
        localId: Long,
        factory: () -> ReplyReadState.Ticket?,
    ): ReplyReadState.Ticket? {
        val key = key(chatId, localId) ?: return null
        val saved = preferences.getString(key, null)
        if (saved != null) {
            if (saved == "done") return null
            val parts = saved.split(',')
            if (parts.size != 2) return null
            val boundary = parts[0].toLongOrNull() ?: return null
            val flags = parts[1].toIntOrNull() ?: return null
            return if (boundary > 0 && flags in 1..3)
                ReplyReadState.Ticket(chatId, boundary, flags and 1 != 0, flags and 2 != 0)
            else null
        }
        val ticket = factory()
        if (ticket != null) {
            val flags = (if (ticket.remote) 1 else 0) or (if (ticket.local) 2 else 0)
            preferences.edit().putString(key, "${ticket.boundary},$flags").apply()
        }
        return ticket
    }

    @Synchronized
    fun complete(chatId: String?, localId: Long) {
        key(chatId, localId)?.let { preferences.edit().putString(it, "done").apply() }
    }

    private fun key(chatId: String?, localId: Long): String? =
        if (ChatPrivacySettings.isSupportedChatId(chatId) && localId > 0)
            "reply." + PrivacyKeys.hash("$chatId\n$localId")
        else null
}
