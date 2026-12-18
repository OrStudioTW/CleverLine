package tw.orstudio.cleverline

internal object NativeMuteState {
    fun read(binding: HostContract, model: Any?, expected: String?): Boolean? {
        if (model == null || !ChatPrivacySettings.isSupportedChatId(expected) ||
            "notificationOn" !in binding.description.fields) return null
        return runCatching {
            if (binding.field("chatId").get(model) != expected) return null
            if ("validChat" in binding.description.fields && !binding.field("validChat").getBoolean(model)) return null
            binding.field("notificationOn").getBoolean(model)
        }.getOrNull()
    }

    fun colored(notificationOn: Boolean?, local: Boolean, available: Boolean) =
        notificationOn == true && local && available
}
