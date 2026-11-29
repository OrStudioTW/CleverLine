package tw.orstudio.cleverline

import android.content.Context
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

object ReplyReadHooks {
    @Volatile
    var isAvailable: Boolean = false
        private set

    private val scope: ThreadLocal<Scope?> = ThreadLocal<Scope?>()
    @Volatile private var warningLogged: Boolean = false

    fun allowsReceipt(chatId: String?, lastMessageId: String?): Boolean {
        val value = scope.get()
        return (value != null &&
            value.remote &&
            value.ticket.chatId.equals(chatId) &&
            java.lang.Long.toString(value.ticket.boundary) == lastMessageId)
    }

    fun install(host: Context?, verifiedVersion: String?, settings: ChatPrivacySettings?, contract: HostContract? = null) {
        if (host == null || verifiedVersion == null || settings == null || isAvailable) return
        if (contract == null) {
            SemanticRuntime.onReady("reply", "reply") { resolved ->
                if (ReadReceiptBlocker.isAvailable) install(host, verifiedVersion, settings, resolved)
                else SemanticRuntime.onReady("read", "reply-after-read") {
                    install(host, verifiedVersion, settings, resolved)
                }
            }
            return
        }
        if (!ReadReceiptBlocker.isAvailable) return
        try {
            Hooks.transaction {
                val version = verifiedVersion
                val manager = contract.type("manager")
                val message = contract.type("message")
                val read = contract.method("read")
                val send = contract.method("send")
                val success = contract.method("success")
                val failure = contract.method("failure")
                val receipt = requireNotNull(ReadReceiptBlocker.transport)
                val sequence = contract.method("sequence")
                val destination = contract.field("destination")
                val messageId = contract.field("messageId")
                val senderOwner = contract.field("senderOwner")
                val senderMessage = contract.field("senderMessage")
                val senderManager = contract.field("senderManager")
                val providerMode = contract.flag("provider")
                val managerProvider = if (providerMode) contract.field("managerProvider") else null
                val provideManager = if (providerMode) contract.method("provideManager") else null
                val localIdField = contract.field("localId")
                val localChatField = contract.field("localChat")
                val runtime = Runtime(host, settings, read, receipt, sequence)
                Hooks.hookMethod(
                    read,
                    object : HookCallback() {
                        override fun beforeHookedMethod(param: HookCall) {
                            if (!isAvailable) return
                            try {
                                val chatId = param.args[1] as String?
                                val boundary = param.args[0] as Long
                                val release = scope.get()
                                if (
                                    (release != null &&
                                        !release.remote &&
                                        release.ticket.chatId.equals(chatId) &&
                                        release.ticket.boundary == boundary)
                                )
                                    return
                                if (!settings!!.blocksReadReceipt(chatId) || boundary <= 0) return
                                runtime.state.observe(chatId, boundary)
                                if (settings.keepsUnread(chatId)) {
                                    // Skip before native notification/read-point/cache mutations;
                                    // do
                                    // not fake a count.
                                    param.setResult(null)
                                }
                            } catch (error: Throwable) {
                                warn(error)
                            }
                        }
                    },
                )
                Hooks.hookMethod(
                    send,
                    object : HookCallback() {
                        override fun beforeHookedMethod(param: HookCall) {
                            if (!isAvailable) return
                            try {
                                val outgoing = param.args[1]
                                val chatId =
                                    if (outgoing == null) null
                                    else destination!!.get(outgoing) as String?
                                val handler = param.args[3]
                                if (handler == null || !settings!!.blocksReadReceipt(chatId)) return
                                val senderValue = senderOwner!!.get(handler)
                                val localMessageValue =
                                    if (senderValue == null) null
                                    else senderMessage!!.get(senderValue)
                                if (
                                    localMessageValue == null ||
                                        chatId != localChatField!!.get(localMessageValue)
                                )
                                    return
                                val localId = localIdField!!.get(localMessageValue) as Long?
                                if (localId == null) return
                                val ticket =
                                    runtime.tickets!!.first(
                                        chatId,
                                        localId,
                                        {
                                            runtime.state.begin(
                                                chatId,
                                                settings.readsOnReply(chatId),
                                                settings.keepsUnread(chatId),
                                            )
                                        },
                                    )
                                if (ticket != null && handler != null) {
                                    var managerValue = senderManager!!.get(senderValue)
                                    if (providerMode)
                                        managerValue =
                                            provideManager!!.invoke(
                                                managerProvider!!.get(managerValue)
                                            )
                                    if (!manager.isInstance(managerValue))
                                        throw IllegalStateException("Read manager mismatch")
                                    runtime.pending!!.put(
                                        handler,
                                        Pending(ticket, param.thisObject, managerValue, localId),
                                    )
                                }
                            } catch (error: Throwable) {
                                warn(error)
                            }
                        }

                        override fun afterHookedMethod(param: HookCall) {
                            if (param.hasThrowable()) runtime.pending!!.remove(param.args[3])
                        }
                    },
                )
                Hooks.hookMethod(
                    failure,
                    object : HookCallback() {
                        override fun beforeHookedMethod(param: HookCall) {
                            runtime.pending!!.remove(param.thisObject)
                        }
                    },
                )
                Hooks.hookMethod(
                    success,
                    object : HookCallback() {
                        override fun afterHookedMethod(param: HookCall) {
                            val pending = runtime.pending!!.remove(param.thisObject)
                            if (pending == null || param.hasThrowable()) return
                            try {
                                val response = param.args[0]
                                if (!message!!.isInstance(response)) return
                                val serverId = messageId!!.get(response) as String?
                                if (
                                    (serverId == null ||
                                        !serverId.matches(("[0-9]{1,19}").toRegex()) ||
                                        java.lang.Long.parseLong(serverId) <= 0)
                                )
                                    return
                                val chatId = destination!!.get(response) as String?
                                if (
                                    (ChatPrivacySettings.isSupportedChatId(chatId) &&
                                        !pending.ticket.chatId.equals(chatId))
                                )
                                    return
                                runtime.tickets!!.complete(pending.ticket.chatId, pending.localId)
                                runtime.worker!!.execute({ runtime.release(pending) })
                            } catch (error: Throwable) {
                                warn(error)
                            }
                        }
                    },
                )
                isAvailable = true
                ModuleEntry.log("Reply read/unread hooks installed for " + version)
            }
        } catch (error: Throwable) {
            warn(error)
        }
    }

    private class Runtime(
        val host: Context?,
        val settings: ChatPrivacySettings?,
        val read: Method?,
        val receipt: Method?,
        val sequence: Method?,
    ) {
        val state: ReplyReadState = ReplyReadState()
        val tickets: ReplyReadTickets?
        val pending: MutableMap<Any?, Pending?>? =
            Collections.synchronizedMap<Any?, Pending?>(WeakHashMap<Any?, Pending?>())
        val worker: ExecutorService? =
            Executors.newSingleThreadExecutor({ r ->
                val thread = Thread(r, "CleverLine-reply-read")
                thread.setDaemon(true)
                thread
            })

        init {
            this.tickets = ReplyReadTickets(host)
        }

        fun release(pending: Pending?) {
            if (!isAvailable) return
            val ticket = pending!!.ticket
            if (!settings!!.blocksReadReceipt(ticket.chatId)) return
            if (state.needsRemote(ticket) && settings.readsOnReply(ticket.chatId)) {
                try {
                    scope.set(Scope(ticket, true))
                    val seq = (sequence!!.invoke(null, host) as Int)
                    receipt!!.invoke(
                        pending.client,
                        seq,
                        ticket.chatId,
                        java.lang.Long.toString(ticket.boundary),
                    )
                    state.remoteSucceeded(ticket)
                } catch (error: Throwable) {
                    warn(error)
                } finally {
                    scope.remove()
                }
            }
            if (
                pending.manager != null &&
                    state.needsLocal(ticket) &&
                    settings.keepsUnread(ticket.chatId)
            ) {
                try {
                    scope.set(Scope(ticket, false))
                    // Native bounded read-point update; transport remains blocked in this
                    // local-only scope.
                    read!!.invoke(pending.manager, ticket.boundary, ticket.chatId, false)
                    state.localSucceeded(ticket)
                } catch (error: Throwable) {
                    warn(error)
                } finally {
                    scope.remove()
                }
            }
        }
    }

    private data class Pending(
        val ticket: ReplyReadState.Ticket,
        val client: Any?,
        val manager: Any?,
        val localId: Long,
    )

    private data class Scope(val ticket: ReplyReadState.Ticket, val remote: Boolean)

    private fun warn(error: Throwable?) {
        if (warningLogged) return
        warningLogged = true
        ModuleEntry.log("Reply read/unread skipped: " + error!!.javaClass.getSimpleName())
    }
}
