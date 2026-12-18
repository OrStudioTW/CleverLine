package tw.orstudio.cleverline

object UnsendPolicy {

    fun incomingChat(
        operationChatId: String?,
        storedChatId: String?,
        senderMid: String?,
        currentUserMid: String?,
    ): String? {
        if (
            (!ChatPrivacySettings.isSupportedChatId(storedChatId) ||
                !isUserMid(senderMid) ||
                !isUserMid(currentUserMid) ||
                senderMid == currentUserMid)
        )
            return null
        val directRecipient = operationChatId == currentUserMid && storedChatId == senderMid
        if (ChatPrivacySettings.isSupportedChatId(operationChatId) &&
            storedChatId != operationChatId && !directRecipient)
            return null
        return storedChatId
    }

    private fun isUserMid(value: String?): Boolean {
        return ChatPrivacySettings.isSupportedChatId(value) && value!![0] == 'u'
    }
}
