package tw.orstudio.cleverline

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import java.lang.reflect.Modifier

object UnsendBlocker {
    @Volatile
    var isAvailable: Boolean = false
        private set

    @Volatile private var invocationWarningLogged: Boolean = false
    @Volatile private var markerWarningLogged: Boolean = false

    fun install(
        host: Context?,
        verifiedVersion: String?,
        settings: ChatPrivacySettings?,
        recalls: RecallStore?,
        archive: RecallArchive?,
        contract: HostContract? = null,
    ) {
        if (host == null || verifiedVersion == null || settings == null) {
            isAvailable = false
            return
        }

        if (isAvailable) return
        if (contract == null) {
            SemanticRuntime.onReady("recall", "recall") { install(host, verifiedVersion, settings, recalls, archive, it) }
            return
        }

        try {
            verifyAndInstallHooks(contract, settings, recalls, archive)
            isAvailable = true
            log("UnsendBlocker installed successfully for " + verifiedVersion)
        } catch (error: Throwable) {
            isAvailable = false
            log("UnsendBlocker hook failed: " + error.javaClass.getSimpleName())
        }
    }

    @Throws(Exception::class)
    private fun verifyAndInstallHooks(
        contract: HostContract,
        settings: ChatPrivacySettings,
        recalls: RecallStore?,
        archive: RecallArchive?,
    ) {
        // --- 1. Comprehensive contract validation before registering ANY hook ---
        val handlerClass = contract.type("handler")
        val baseClass = contract.type("base")
        check(baseClass.isAssignableFrom(handlerClass))
        val handlerMethod = contract.method("handle")
        check(handlerMethod.declaringClass == handlerClass && Modifier.isPublic(handlerMethod.modifiers) &&
            !Modifier.isStatic(handlerMethod.modifiers) && handlerMethod.returnType == Any::class.java)
        val operationClass = contract.type("operation")
        check(handlerMethod.parameterTypes.size == 3 && handlerMethod.parameterTypes[1] == operationClass)
        val successClass = contract.type("success")
        val successCtor = successClass.getDeclaredConstructor(Boolean::class.javaPrimitiveType).apply { isAccessible = true }
        val opTypeClass = contract.type("opType")
        check(opTypeClass.isEnum)
        val expectedOpType = requireNotNull(opTypeClass.enumConstants).single {
            (it as Enum<*>).name == "NOTIFIED_DESTROY_MESSAGE"
        }
        val opTypeField = contract.field("opType")
        val chatIdField = contract.field("chatId")
        val serverIdField = contract.field("serverId")
        check(opTypeField.type == opTypeClass && chatIdField.type == String::class.java && serverIdField.type == String::class.java)
        val talkClass = contract.type("talk")
        val handlerTalkField = contract.field("handlerTalk")
        val talkDbField = contract.field("database")
        val talkMidField = contract.field("midProvider")
        check(handlerTalkField.type == talkClass && talkDbField.type == SQLiteDatabase::class.java)
        val getMidMethod = contract.method("getMid")
        check(getMidMethod.returnType == String::class.java && getMidMethod.parameterTypes.isEmpty())

        // --- 2. Register single hook on receive operation handler after all validations pass ---
        Hooks.hookMethod(
            handlerMethod,
            object : HookCallback() {
                override fun beforeHookedMethod(param: HookCall) {
                    var detail = "module=${BuildConfig.VERSION_NAME} source=NOTIFIED_DESTROY_MESSAGE"
                    fun skipped(reason: String) = log("Recall skipped: $reason $detail")
                    try {
                        val operation = param.args.getOrNull(1) ?: return
                        if (opTypeField.get(operation) !== expectedOpType) return
                        if (!settings.isEnabled) return skipped("master-disabled")
                        val serverMessageId = (serverIdField.get(operation) as? String)?.trim()
                        if (serverMessageId.isNullOrEmpty()) return skipped("missing-server-id")
                        val opChatId = (chatIdField.get(operation) as? String)?.trim()
                        val talkProcessor = handlerTalkField.get(param.thisObject) ?: return skipped("no-talk")
                        val midProvider = talkMidField.get(talkProcessor) ?: return skipped("no-provider")
                        val currentMid = getMidMethod.invoke(midProvider) as? String
                        val source = RecallDiagnostics.Source.NOTIFIED_DESTROY_MESSAGE
                        if (ChatPrivacySettings.isSupportedChatId(opChatId) && opChatId != currentMid) {
                            val choice = settings.unsendChoice(opChatId)
                            detail = RecallDiagnostics.context(source, opChatId, choice) + " lookup=operation"
                            if (choice != true) return skipped("chat-disabled")
                        }

                        val db = talkDbField.get(talkProcessor) as? SQLiteDatabase
                        if (db == null || !db.isOpen) return skipped("database-unavailable")
                        val (targetChatId, state, types) = lookup(db, serverMessageId).use { cursor ->
                            if (!cursor.moveToFirst()) {
                                if (opChatId != null && opChatId != currentMid && settings.preventsUnsend(opChatId)) {
                                    trace(opChatId, serverMessageId, RecallState(null, null))
                                }
                                return skipped("row-missing")
                            }
                            val target = UnsendPolicy.incomingChat(
                                opChatId, cursor.getString(0), cursor.getString(1), currentMid,
                            ) ?: return skipped("ownership-or-chat")
                            val message = if (cursor.columnCount == 5) cursor.getString(2) else null
                            val attachment = if (cursor.columnCount == 5) cursor.getString(3) else null
                            val present = if (cursor.columnCount == 5) cursor.getInt(4) != 0 else null
                            if (cursor.moveToNext()) return skipped("ambiguous-row")
                            Triple(target, RecallState(message?.toIntOrNull(), present), RecallDiagnostics.types(message, attachment))
                        }
                        val targetChoice = settings.unsendChoice(targetChatId)
                        detail = RecallDiagnostics.context(source, targetChatId, targetChoice) + " lookup=row"
                        if (!settings.isEnabled || targetChoice != true) return skipped("target-disabled")
                        param.setResult(successCtor.newInstance(false))
                        trace(targetChatId, serverMessageId, state)
                        try {
                            if (recalls?.mark(targetChatId, serverMessageId) == true) {
                                RecallMarker.onRecalled(targetChatId, serverMessageId)
                            } else log("Recall annotation unavailable")
                        } catch (markerError: Throwable) {
                            if (!markerWarningLogged) {
                                markerWarningLogged = true
                                log("Recall annotation skipped: " + markerError.javaClass.simpleName)
                            }
                        }
                        try {
                            val result = archive?.capture(db, targetChatId, serverMessageId)
                            log("Recall blocked: archive=${result ?: "disabled"} $detail $types")
                        } catch (archiveError: Throwable) {
                            log("Recall blocked: archive-error=${archiveError.javaClass.simpleName} $detail")
                        }
                    } catch (error: Throwable) {
                        // Keep the original handler on an unexpected event failure.
                        if (!invocationWarningLogged) {
                            invocationWarningLogged = true
                            log(
                                "UnsendBlocker invocation skipped: " +
                                    error.javaClass.getSimpleName() + " " + detail
                            )
                        }
                    }
                }
            },
        )
    }

    private fun trace(chat: String, server: String, state: RecallState) {
        runCatching {
            RecallTrace.observe(chat, server, RecallTimeline.Stage.RECALL, state)
        }
    }

    private fun lookup(db: SQLiteDatabase, server: String): Cursor {
        val where = " FROM chat_history WHERE server_id = ? LIMIT 2"
        return try {
            db.rawQuery("SELECT chat_id, from_mid, type, attachement_type, " +
                "CASE WHEN content IS NULL OR content = '' THEN 0 ELSE 1 END$where", arrayOf(server))
        } catch (error: SQLiteException) {
            db.rawQuery("SELECT chat_id, from_mid$where", arrayOf(server))
        }
    }

    private fun log(message: String?) {
        Hooks.log("[CleverLine] " + message!!)
    }
}
