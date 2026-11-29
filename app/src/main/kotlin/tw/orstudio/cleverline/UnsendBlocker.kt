package tw.orstudio.cleverline

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.lang.reflect.Modifier

object UnsendBlocker {
    @Volatile
    var isAvailable: Boolean = false
        private set

    @Volatile private var invocationWarningLogged: Boolean = false
    @Volatile private var markerWarningLogged: Boolean = false
    @Volatile
    var activeVersion: String? = null
        private set

    fun install(
        host: Context?,
        verifiedVersion: String?,
        settings: ChatPrivacySettings?,
        recalls: RecallStore?,
        contract: HostContract? = null,
    ) {
        if (host == null || verifiedVersion == null || settings == null) {
            isAvailable = false
            return
        }

        if (isAvailable) return
        if (contract == null) {
            SemanticRuntime.onReady("recall", "recall") { install(host, verifiedVersion, settings, recalls, it) }
            return
        }

        try {
            verifyAndInstallHooks(contract, settings, recalls)
            isAvailable = true
            activeVersion = verifiedVersion
            log("UnsendBlocker installed successfully for " + verifiedVersion)
        } catch (error: Throwable) {
            isAvailable = false
            activeVersion = null
            log("UnsendBlocker hook failed: " + error.javaClass.getSimpleName())
        }
    }

    @Throws(Exception::class)
    private fun verifyAndInstallHooks(
        contract: HostContract,
        settings: ChatPrivacySettings?,
        recalls: RecallStore?,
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
        val expectedOpType = opTypeClass.enumConstants.single { (it as Enum<*>).name == "NOTIFIED_DESTROY_MESSAGE" }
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
                    try {
                        val args = param.args
                        if (args == null || args.size < 2) return
                        val operation = args[1]
                        if (operation == null) return

                        // Verify opType is NOTIFIED_DESTROY_MESSAGE
                        val typeObj = opTypeField.get(operation)
                        if (typeObj !== expectedOpType) {
                            return
                        }

                        // Extract server message ID
                        val serverIdObj = serverIdField.get(operation)
                        val serverMessageId =
                            if (serverIdObj != null) (serverIdObj).toString().trim({ it <= ' ' })
                            else null
                        if (serverMessageId == null || serverMessageId.isEmpty()) {
                            return
                        }

                        // Early exit gate: master toggle must be enabled
                        if (settings == null || !settings.isEnabled) {
                            return
                        }

                        // Early exit gate: if operation chat MID is valid and unsend is not
                        // blocked, skip DB query
                        val opChatIdObj = chatIdField.get(operation)
                        val opChatId =
                            if (opChatIdObj != null) (opChatIdObj).toString().trim({ it <= ' ' })
                            else null
                        if (
                            ChatPrivacySettings.isSupportedChatId(opChatId) &&
                                !settings.isUnsendBlocked(opChatId)
                        ) {
                            return
                        }

                        // Access talk processor and database
                        val talkProcessor = handlerTalkField.get(param.thisObject)
                        if (talkProcessor == null) return

                        val dbObj = talkDbField.get(talkProcessor)
                        if (!(dbObj is SQLiteDatabase)) return
                        val db = dbObj as SQLiteDatabase?
                        if (!db!!.isOpen()) return

                        // Query chat_history for chat_id and from_mid
                        var rowFound = false
                        var dbChatId: String? = null
                        var fromMid: String? = null
                        db.rawQuery(
                                "SELECT chat_id, from_mid FROM chat_history WHERE server_id = ? LIMIT 1",
                                arrayOf<String?>(serverMessageId),
                            )
                            .use({ cursor ->
                                if (cursor != null && cursor.moveToFirst()) {
                                    rowFound = true
                                    dbChatId = cursor.getString(0)
                                    fromMid = cursor.getString(1)
                                }
                            })

                        // Only suppress already received row: require DB lookup row found
                        if (!rowFound) {
                            return // Row missing -> fail open to normal recall
                        }

                        // Resolve current user MID from talk processor
                        val midProvider = talkMidField.get(talkProcessor)
                        if (midProvider == null) return
                        val midResult = getMidMethod.invoke(midProvider)
                        val currentMid = if (midResult is String) midResult as String? else null

                        // Determine target chat ID and enforce ownership via UnsendPolicy
                        val targetChatId =
                            UnsendPolicy.incomingChat(opChatId, dbChatId, fromMid, currentMid)
                        if (targetChatId == null) {
                            return // Fail open: user's own message / unknown ownership / mismatch
                            // -> normal recall
                        }

                        // Check if unsend prevention is active for this chat
                        if (settings.preventsUnsend(targetChatId)) {
                            // Suppress recall: return Success(shouldNotifyListener = false).
                            // This instructs the sync pipeline that the operation succeeded,
                            // advances the global revision cursor (Operation.a), preserves
                            // subsequent
                            // batch operations, suppresses local DB deletion, and bypasses UI
                            // listener dispatch.
                            val successResult = successCtor.newInstance(java.lang.Boolean.FALSE)
                            param.setResult(successResult)
                            // Annotation is secondary: failure must never release an already
                            // blocked recall.
                            try {
                                if (recalls!!.mark(targetChatId, serverMessageId)) {
                                    RecallMarker.onRecalled(targetChatId, serverMessageId)
                                }
                            } catch (markerError: Throwable) {
                                if (!markerWarningLogged) {
                                    markerWarningLogged = true
                                    log(
                                        "Recall annotation skipped: " +
                                            markerError.javaClass.getSimpleName()
                                    )
                                }
                            }
                        }
                    } catch (error: Throwable) {
                        // Keep the original handler on an unexpected event failure.
                        if (!invocationWarningLogged) {
                            invocationWarningLogged = true
                            log(
                                "UnsendBlocker invocation skipped: " +
                                    error.javaClass.getSimpleName()
                            )
                        }
                    }
                }
            },
        )
    }

    private fun log(message: String?) {
        Hooks.log("[CleverLine] " + message!!)
    }
}
