package tw.orstudio.cleverline

internal object RecallDiagnostics {
    enum class Source { CHAT_MENU, CHAT_LIST, NOTIFIED_DESTROY_MESSAGE }

    fun context(source: Source, chatId: String?, enabled: Boolean?): String {
        val tag = if (ChatPrivacySettings.isSupportedChatId(chatId)) {
            PrivacyKeys.hash(requireNotNull(chatId)).take(10)
        } else "unknown"
        val choice = when (enabled) {
            true -> "on"
            false -> "off"
            null -> "unset"
        }
        return "module=${BuildConfig.VERSION_NAME} source=$source chat=$tag protection=$choice"
    }

    fun types(message: String?, attachment: String?): String {
        fun code(value: String?) = value?.toIntOrNull()?.takeIf { it in 0..999 }?.toString() ?: "unknown"
        return "messageType=${code(message)} attachmentType=${code(attachment)}"
    }
}
