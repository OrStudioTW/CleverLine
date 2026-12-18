package tw.orstudio.cleverline

import android.view.View
import com.highcapable.yukihookapi.YukiHook
import com.highcapable.yukihookapi.annotation.xposed.YukiHookLibXposedEntry
import com.highcapable.yukihookapi.hook.log.YLog
import com.highcapable.yukihookapi.hook.xposed.YukiHookXposedModule

@YukiHookLibXposedEntry(
    entryClassName = "CleverLineXposedInit",
    minApiVersion = 101,
    targetApiVersion = 102,
    scope = [ModuleEntry.LINE_PACKAGE],
    staticScope = true,
)
class ModuleEntry : YukiHookXposedModule {
    private var installed = false

    override fun onInit() {
        YukiHook.configure {
            dataChannel = false
        }
    }

    override fun onHook() = YukiHook.encase {
        loadApp(LINE_PACKAGE) {
            if (processName != LINE_PACKAGE || !isFirstApplication || installed) return@loadApp
            if (hostClassLoader == null) return@loadApp
            try {
                Hooks.backend = YukiHookBackend(YukiRuntimeAccess.registration())
            } catch (error: Throwable) {
                YLog.error("CleverLine cannot attach to the Yuki Hook runtime", error,
                    tag = "CleverLine", env = YLog.EnvType.XPOSED)
                return@loadApp
            }
            moduleApkPath = module.sourceDir.takeIf { it.isNotBlank() }
            installed = true
            HomeCleaner.install()
            installLabs()
            ChatPrivacyModule.install()
        }
    }

    private fun installLabs() {
        SemanticRuntime.onReady("labs", "labs-settings") { binding ->
            Hooks.hookMethod(
                binding.method("created"),
                object : HookCallback() {
                    override fun afterHookedMethod(param: HookCall) {
                        if (!param.hasThrowable()) LabsSettings.attach(param.args[0] as? View)
                    }
                },
            )
        }
    }

    companion object {
        @Volatile internal var moduleApkPath: String? = null
        const val LINE_PACKAGE = "jp.naver.line.android"

        fun log(message: String) = Hooks.log(message)
    }
}
