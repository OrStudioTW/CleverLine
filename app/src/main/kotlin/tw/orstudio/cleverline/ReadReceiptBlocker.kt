package tw.orstudio.cleverline

import android.content.Context
import java.lang.reflect.Method
import java.util.concurrent.Executors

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
        try {
            val known = ReadTransportResolver.known(host, verifiedVersion)
            if (known != null) {
                attach(known, verifiedVersion, settings)
                return
            }
            // Unknown builds remain unavailable until the semantic query succeeds.
            ModuleEntry.log("Read transport pending: scanning unknown build")
            val worker =
                Executors.newSingleThreadExecutor { task ->
                    Thread(task, "CleverLine-resolver").apply { isDaemon = true }
                }
            worker.execute {
                try {
                    attach(
                        ReadTransportResolver.discover(host, verifiedVersion),
                        verifiedVersion,
                        settings,
                    )
                } catch (error: Throwable) {
                    ModuleEntry.log("Read transport unavailable: ${error.javaClass.simpleName}")
                } finally {
                    worker.shutdown()
                }
            }
        } catch (error: Throwable) {
            ModuleEntry.log("Read transport unavailable: ${error.javaClass.simpleName}")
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
