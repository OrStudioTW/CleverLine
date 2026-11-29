package tw.orstudio.cleverline

import android.app.Application
import android.content.Context

object ChatPrivacyModule {
    private var initialized: Boolean = false

    fun install(loader: ClassLoader?) {
        try {
            ChatPrivacyControls.install(loader)
        } catch (error: Throwable) {
            ModuleEntry.log("Chat privacy controls unavailable: " + error.javaClass.getSimpleName())
        }

        try {
            Hooks.findAndHookMethod(
                Application::class.java,
                "attach",
                Context::class.java,
                object : HookCallback() {
                    override fun afterHookedMethod(param: HookCall) {
                        if (initialized || param.hasThrowable()) return
                        initialized = true
                        try {
                            val context = param.args[0] as Context?
                            val version = LineIdentity.verify(context)
                            try {
                                PremiumMessageHooks.install(requireNotNull(context), version)
                            } catch (error: Throwable) {
                                ModuleEntry.log(
                                    "Premium message prototype unavailable: " +
                                        error.javaClass.getSimpleName()
                                )
                            }
                            val settings = ChatPrivacySettings(context)
                            val recalls = RecallStore(context)
                            ReadReceiptBlocker.install(context, version, settings)
                            ReplyReadHooks.install(context, version, settings)
                            UnsendBlocker.install(context, version, settings, recalls)
                            RecallMarker.install(context, version, recalls, settings)
                            ComposePrivacyBadges.install(context, version, settings)
                            ChatListPrivacyBadges.install(context, version, settings)
                            ChatListPrivacyMenu.install(context, version)
                            SemanticRuntime.start(requireNotNull(context), version)
                        } catch (error: Throwable) {
                            ModuleEntry.log(
                                "Chat privacy unavailable: " + error.javaClass.getSimpleName()
                            )
                        }
                    }
                },
            )
        } catch (error: Throwable) {
            ModuleEntry.log(
                "Chat privacy bootstrap unavailable: " + error.javaClass.getSimpleName()
            )
        }
    }
}
