package tw.orstudio.cleverline

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.HashMap

object UnsendBlocker {
    @Volatile
    var isAvailable: Boolean = false
        private set

    @Volatile private var invocationWarningLogged: Boolean = false
    @Volatile private var markerWarningLogged: Boolean = false
    @Volatile
    var activeVersion: String? = null
        private set

    private val PROFILES: Map<String?, VersionProfile?>?

    class VersionProfile(
        val versionName: String?,
        val versionCode: Long,
        // Inbound recall operation handler (NOTIFIED_DESTROY_MESSAGE)
        val handlerClass: String?,
        val baseClass: String?,
        val handlerParam0Class: String?,
        val operationClass: String?,
        val continuationClass: String?,
        val handlerMethod: String?,
        val successClass: String?,
        val opTypeClass: String?,
        // Operation object field mappings
        val opTypeField: String? // OpType enum (e.g. NOTIFIED_DESTROY_MESSAGE)
        ,
        val chatIdField: String? // param1 (chat MID)
        ,
        val serverIdField: String? // param2 (server message ID)
        ,
        // Handler internal references
        val handlerTalkField: String? // talk processor (mm8.e0 on 26.17, xa8.k0 on 26.7)
        ,
        val talkClass: String?,
        val talkDbField: String? // SQLiteDatabase (c)
        ,
        val talkMidField: String? // MID provider (B: ca0.d0 on 26.17, D: g30.f0 on 26.7)
        ,
        val midInterfaceClass: String?, // ca0.d0 on 26.17, g30.f0 on 26.7
    )

    init {
        val map = HashMap<String?, VersionProfile?>()

        // Baseline: LINE 26.17.0 / 261700167
        // Handler: ls8.z0 extends ks8.a, method b(ks8.t0, lu8.ee, Continuation) -> Object
        // (ks8.a$a$c)
        // Operation: lu8.ee (c: lu8.de opType, g: param1/chatId, h: param2/serverId)
        // Talk processor: mm8.e0 (c: SQLiteDatabase, B: ca0.d0 with getMid() -> String)
        map.put(
            "26.17.0",
            VersionProfile(
                "26.17.0",
                261700167L,
                "ls8.z0",
                "ks8.a",
                "ks8.t0",
                "lu8.ee",
                "kotlin.coroutines.Continuation",
                "b",
                "ks8.a\$a\$c",
                "lu8.de",
                "c",
                "g",
                "h",
                "c",
                "mm8.e0",
                "c",
                "B",
                "ca0.d0",
            ),
        )

        // Baseline: LINE 26.7.0 / 260700162
        // Handler: vg8.z0 extends ug8.a, method b(ug8.q0, si8.zd, Continuation) -> Object
        // (ug8.a$a$c)
        // Operation: si8.zd (c: si8.yd opType, g: param1/chatId, h: param2/serverId)
        // Talk processor: xa8.k0 (c: SQLiteDatabase, D: g30.f0 with getMid() -> String)
        map.put(
            "26.7.0",
            VersionProfile(
                "26.7.0",
                260700162L,
                "vg8.z0",
                "ug8.a",
                "ug8.q0",
                "si8.zd",
                "kotlin.coroutines.Continuation",
                "b",
                "ug8.a\$a\$c",
                "si8.yd",
                "c",
                "g",
                "h",
                "c",
                "xa8.k0",
                "c",
                "D",
                "g30.f0",
            ),
        )

        PROFILES = Collections.unmodifiableMap<String?, VersionProfile?>(map)
    }

    fun install(
        host: Context?,
        verifiedVersion: String?,
        settings: ChatPrivacySettings?,
        recalls: RecallStore?,
    ) {
        if (host == null || verifiedVersion == null || settings == null) {
            isAvailable = false
            return
        }

        val profile = resolveProfile(verifiedVersion)
        if (profile == null) {
            isAvailable = false
            log("UnsendBlocker: unsupported LINE version " + verifiedVersion)
            return
        }

        try {
            val loader = host.getClassLoader()
            verifyAndInstallHooks(loader, profile, settings, recalls)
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
        loader: ClassLoader?,
        profile: VersionProfile?,
        settings: ChatPrivacySettings?,
        recalls: RecallStore?,
    ) {
        // --- 1. Comprehensive contract validation before registering ANY hook ---
        val handlerClass = loader!!.loadClass(profile!!.handlerClass)
        val baseClass = loader.loadClass(profile.baseClass)
        if (!baseClass!!.isAssignableFrom(handlerClass)) {
            throw IllegalStateException("Handler does not extend base receive operation")
        }

        val param0Class = loader.loadClass(profile.handlerParam0Class)
        val operationClass = loader.loadClass(profile.operationClass)
        val continuationClass = loader.loadClass(profile.continuationClass)

        val handlerMethod =
            handlerClass!!.getDeclaredMethod(
                profile.handlerMethod,
                param0Class,
                operationClass,
                continuationClass,
            )
        val handlerMods = handlerMethod.getModifiers()
        if (!Modifier.isPublic(handlerMods) || Modifier.isStatic(handlerMods)) {
            throw IllegalStateException(
                "Handler method signature mismatch: expected public non-static"
            )
        }
        if (handlerMethod.getReturnType() != Any::class.java) {
            throw IllegalStateException("Handler method return type mismatch: expected Object")
        }

        val successClass = loader.loadClass(profile.successClass)
        val successCtor = successClass!!.getDeclaredConstructor(Boolean::class.javaPrimitiveType)
        successCtor!!.setAccessible(true)

        val opTypeClass = loader.loadClass(profile.opTypeClass)
        if (!opTypeClass!!.isEnum()) {
            throw IllegalStateException("OpType is not an enum class")
        }
        val expectedOpType =
            opTypeClass.enumConstants.single { (it as Enum<*>).name == "NOTIFIED_DESTROY_MESSAGE" }
        if (expectedOpType == null) {
            throw IllegalStateException("NOTIFIED_DESTROY_MESSAGE enum constant missing")
        }

        val opTypeField = operationClass!!.getDeclaredField(profile.opTypeField)
        if (!opTypeClass.isAssignableFrom(opTypeField.getType())) {
            throw IllegalStateException("OpType field type mismatch")
        }
        opTypeField.setAccessible(true)

        val chatIdField = operationClass.getDeclaredField(profile.chatIdField)
        if (chatIdField.getType() != String::class.java) {
            throw IllegalStateException("Chat ID field type mismatch")
        }
        chatIdField.setAccessible(true)

        val serverIdField = operationClass.getDeclaredField(profile.serverIdField)
        if (serverIdField.getType() != String::class.java) {
            throw IllegalStateException("Server ID field type mismatch")
        }
        serverIdField.setAccessible(true)

        val talkClass = loader.loadClass(profile.talkClass)
        val handlerTalkField = handlerClass.getDeclaredField(profile.handlerTalkField)
        if (!talkClass!!.isAssignableFrom(handlerTalkField.getType())) {
            throw IllegalStateException("Handler talk processor field type mismatch")
        }
        handlerTalkField.setAccessible(true)

        val talkDbField = talkClass.getDeclaredField(profile.talkDbField)
        if (talkDbField.getType() != SQLiteDatabase::class.java) {
            throw IllegalStateException("Talk SQLiteDatabase field type mismatch")
        }
        talkDbField.setAccessible(true)

        val midInterfaceClass = loader.loadClass(profile.midInterfaceClass)
        val talkMidField = talkClass.getDeclaredField(profile.talkMidField)
        if (!midInterfaceClass!!.isAssignableFrom(talkMidField.getType())) {
            throw IllegalStateException("Talk MID provider field type mismatch")
        }
        talkMidField.setAccessible(true)

        val getMidMethod = midInterfaceClass.getDeclaredMethod("getMid")
        if (
            (Modifier.isStatic(getMidMethod.getModifiers()) ||
                getMidMethod.getParameterCount() != 0 ||
                getMidMethod.getReturnType() != String::class.java)
        ) {
            throw IllegalStateException("getMid method contract mismatch")
        }
        getMidMethod.setAccessible(true)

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

    private fun resolveProfile(verifiedVersion: String?): VersionProfile? {
        val slashIndex = verifiedVersion!!.indexOf('/')
        val versionName =
            if (slashIndex >= 0) verifiedVersion.substring(0, slashIndex).trim({ it <= ' ' })
            else verifiedVersion.trim({ it <= ' ' })
        return if (HostBuild.knownVersion(verifiedVersion) != null) PROFILES!!.get(versionName)
        else null
    }

    private fun log(message: String?) {
        Hooks.log("[CleverLine] " + message!!)
    }
}
