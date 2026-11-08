package tw.orstudio.cleverline

import android.content.Context
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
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

    fun install(host: Context?, verifiedVersion: String?, settings: ChatPrivacySettings?) {
        if (!ReadReceiptBlocker.isAvailable) return
        try {
            Hooks.transaction {
                val version = HostBuild.knownVersion(verifiedVersion) ?: return
                val latest = version == "26.17.0"
                if (!latest && version != "26.7.0") return
                val loader = host!!.getClassLoader()
                val client =
                    loader!!.loadClass(
                        "jp.naver.line.android.thrift.client.impl.LegacyTalkServiceClientImpl"
                    )
                val manager = loader.loadClass(if (latest) "pi3.e" else "cu2.e")
                val message = loader.loadClass(if (latest) "lu8.pd" else "si8.ld")
                val callback = loader.loadClass(if (latest) "ls8.f4" else "vg8.r4")
                val read =
                    checked(
                        manager!!.getDeclaredMethod(
                            "d",
                            Long::class.javaPrimitiveType,
                            String::class.java,
                            Boolean::class.javaPrimitiveType,
                        ),
                        Void.TYPE,
                        false,
                    )
                val send =
                    checked(
                        client!!.getDeclaredMethod(
                            if (latest) "Q" else "L",
                            Int::class.javaPrimitiveType,
                            message,
                            Map::class.java,
                            callback,
                        ),
                        Void.TYPE,
                        false,
                    )
                val success =
                    checked(callback!!.getDeclaredMethod("b", Any::class.java), Void.TYPE, false)
                val failure =
                    checked(
                        callback.getDeclaredMethod("a", Throwable::class.java),
                        Void.TYPE,
                        false,
                    )
                val receipt = requireNotNull(ReadReceiptBlocker.transport)
                val sequence =
                    checked(
                        loader
                            .loadClass(if (latest) "ys8.m0" else "gh8.v0")!!
                            .getDeclaredMethod("a", Context::class.java),
                        Int::class.javaPrimitiveType,
                        true,
                    )
                val destination = field(message, "b", String::class.java)
                val messageId = field(message, "d", String::class.java)
                val sender = loader.loadClass(if (latest) "ls8.y3" else "vg8.k4")
                val localMessage = loader.loadClass(if (latest) "jq8.i" else "ue8.h")
                val senderOwner = field(callback, "a", sender)
                val senderMessage = field(sender, "j", localMessage)
                val bridge = if (latest) loader.loadClass("ks8.e1") else manager
                val senderManager = field(sender, "l", bridge)
                val provider = if (latest) loader.loadClass("ev8.a") else null
                val managerProvider = if (latest) field(bridge, "d", provider) else null
                val provideManager =
                    if (latest) checked(provider!!.getMethod("invoke"), Any::class.java, false)
                    else null
                val localIdField = field(localMessage, "a", Long::class.javaObjectType)
                val localChatField = field(localMessage, "b", String::class.java)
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
                                    if (latest)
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

    @Throws(Exception::class)
    private fun field(owner: Class<*>?, name: String?, type: Class<*>?): Field? {
        val field = owner!!.getDeclaredField(name)
        if (field.getType() != type || Modifier.isStatic(field.getModifiers())) {
            throw IllegalStateException("Reply field mismatch")
        }
        field.setAccessible(true)
        return field
    }

    private fun checked(method: Method?, result: Class<*>?, isStatic: Boolean): Method? {
        if (
            (method!!.getReturnType() != result ||
                !Modifier.isPublic(method.getModifiers()) ||
                Modifier.isStatic(method.getModifiers()) != isStatic)
        ) {
            throw IllegalStateException("Reply method mismatch")
        }
        method.setAccessible(true)
        return method
    }

    private fun warn(error: Throwable?) {
        if (warningLogged) return
        warningLogged = true
        ModuleEntry.log("Reply read/unread skipped: " + error!!.javaClass.getSimpleName())
    }
}
