package tw.orstudio.cleverline

import android.content.Context
import java.lang.reflect.Method

/** Intercept the transport boundary while preserving LINE's local read state. */
object ReadReceiptBlocker {
    @Volatile
    var isAvailable = false
        private set

    @Volatile
    var activeVersion: String? = null
        private set

    @Volatile
    var transport: Method? = null
        private set

    @Volatile private var invocationWarningLogged = false

    fun install(host: Context?, verifiedVersion: String?, settings: ChatPrivacySettings?) {
        if (host == null || verifiedVersion == null || settings == null) return
        // Preserve the already verified synchronous path on pinned hosts. Unknown builds
        // and cache misses still need the shared semantic session before protection is ready.
        runCatching { ReadTransportResolver.known(host, verifiedVersion) }.getOrNull()?.let {
            if (!isAvailable) attach(it, verifiedVersion, settings)
        }
        SemanticRuntime.onReady("read", "read-transport") { contract ->
            try {
                if (!isAvailable) attach(contract.method("transport"), verifiedVersion, settings)
            } catch (error: Throwable) {
                ModuleEntry.log("Read transport unavailable: ${error.javaClass.simpleName}")
            }
        }
    }

    private fun attach(method: Method, identity: String, settings: ChatPrivacySettings) {
        Hooks.hookMethod(
            method,
            object : HookCallback() {
                override fun beforeHookedMethod(param: HookCall) {
                    try {
                        val chatId = param.args.getOrNull(1) as? String ?: return
                        val boundary = param.args.getOrNull(2) as? String
                        if (
                            settings.blocksReadReceipt(chatId) &&
                                !ReplyReadHooks.allowsReceipt(chatId, boundary)
                        )
                            param.setResult(null)
                    } catch (error: Throwable) {
                        if (!invocationWarningLogged) {
                            invocationWarningLogged = true
                            ModuleEntry.log(
                                "Read receipt invocation unavailable: ${error.javaClass.simpleName}"
                            )
                        }
                    }
                }
            },
        )
        transport = method
        activeVersion = identity
        isAvailable = true
        ModuleEntry.log("Read transport installed")
    }
}
