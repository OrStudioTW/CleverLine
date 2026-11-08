package tw.orstudio.cleverline

/** A later message must never enlarge a ticket captured before sending. */
class ReplyReadState {
    data class Ticket(
        val chatId: String?,
        val boundary: Long,
        val remote: Boolean,
        val local: Boolean,
    )

    private val observed = mutableMapOf<String?, Long>()
    private val remoteDone = mutableMapOf<String?, Long>()
    private val localDone = mutableMapOf<String?, Long>()

    @Synchronized
    fun observe(chatId: String?, boundary: Long) {
        if (ChatPrivacySettings.isSupportedChatId(chatId) && boundary > 0)
            observed[chatId] = maxOf(boundary, observed[chatId] ?: 0L)
    }

    @Synchronized
    fun begin(chatId: String?, remote: Boolean, local: Boolean): Ticket? {
        val boundary = observed[chatId] ?: 0L
        return if (boundary > 0 && (remote || local)) Ticket(chatId, boundary, remote, local)
        else null
    }

    @Synchronized
    fun needsRemote(ticket: Ticket) =
        ticket.remote && ticket.boundary > (remoteDone[ticket.chatId] ?: 0L)

    @Synchronized
    fun needsLocal(ticket: Ticket) =
        ticket.local && ticket.boundary > (localDone[ticket.chatId] ?: 0L)

    @Synchronized
    fun remoteSucceeded(ticket: Ticket) {
        remoteDone[ticket.chatId] = maxOf(ticket.boundary, remoteDone[ticket.chatId] ?: 0L)
    }

    @Synchronized
    fun localSucceeded(ticket: Ticket) {
        localDone[ticket.chatId] = maxOf(ticket.boundary, localDone[ticket.chatId] ?: 0L)
    }
}
