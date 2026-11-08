package tw.orstudio.cleverline

import android.os.Bundle
import android.view.View
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam

/** API 102 entry: only the scoped LINE main process is initialized. */
class ModuleEntry : XposedModule() {
    private var mainProcess = false
    private var installed = false

    override fun onModuleLoaded(param: ModuleLoadedParam) {
        mainProcess = !param.isSystemServer && param.processName == LINE_PACKAGE
        if (!mainProcess) {
            detach()
            return
        }
        Hooks.framework = this
    }

    override fun onPackageReady(param: PackageReadyParam) {
        if (!mainProcess || installed || param.packageName != LINE_PACKAGE || !param.isFirstPackage)
            return
        installed = true
        val loader = param.classLoader
        HomeCleaner.install(loader)
        ChatPrivacyModule.install(loader)
        try {
            Hooks.findAndHookMethod(
                LABS_FRAGMENT,
                loader,
                "onViewCreated",
                View::class.java,
                Bundle::class.java,
                object : HookCallback() {
                    override fun afterHookedMethod(param: HookCall) {
                        if (param.hasThrowable()) return
                        try {
                            LabsSettings.attach(param.args[0] as View)
                        } catch (error: Throwable) {
                            log("Labs skipped: ${error.javaClass.simpleName}")
                        }
                    }
                },
            )
            log("API 102 Labs hook registered; waiting for the page")
        } catch (error: Throwable) {
            log("Labs hook unavailable: ${error.javaClass.simpleName}")
        }
    }

    companion object {
        const val LINE_PACKAGE = "jp.naver.line.android"
        const val LABS_FRAGMENT = "com.linecorp.line.settings.lab.LineUserLabSettingsFragment"

        fun log(message: String) = Hooks.log(message)
    }
}
