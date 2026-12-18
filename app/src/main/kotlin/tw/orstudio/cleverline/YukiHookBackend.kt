package tw.orstudio.cleverline

import android.annotation.SuppressLint
import com.highcapable.yukihookapi.hook.log.YLog
import com.highcapable.yukihookapi.runtime.bridge.HookRegistrationBridge
import com.highcapable.yukihookapi.runtime.bridge.hooker.ChainHookerBridge
import com.highcapable.yukihookapi.runtime.bridge.hooker.HookPoint
import java.lang.reflect.Method

@SuppressLint("RestrictedApi", "YukiHookInternalApi")
internal class YukiHookBackend(
    private val registration: HookRegistrationBridge,
) {
    fun register(method: Method, callback: HookCallback): HookHandle {
        val handle = registration.hook(
            target = HookPoint.Executable(method),
            priority = registration.defaultPriority,
            hooker = ChainHookerBridge { chain ->
                Hooks.dispatch(chain.instance, chain.args.toTypedArray(), callback, chain::proceed)
            },
        )
        return HookHandle(handle::remove)
    }

    fun log(message: String) {
        YLog.info(message, tag = "CleverLine", env = YLog.EnvType.XPOSED)
    }
}
