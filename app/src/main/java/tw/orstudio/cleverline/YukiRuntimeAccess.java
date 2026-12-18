package tw.orstudio.cleverline;

import android.annotation.SuppressLint;
import com.highcapable.yukihookapi.runtime.YukiHookBridge;
import com.highcapable.yukihookapi.runtime.bridge.HookRegistrationBridge;

@SuppressLint({"RestrictedApi", "YukiHookInternalApi"})
final class YukiRuntimeAccess {
    private YukiRuntimeAccess() {}

    static HookRegistrationBridge registration() {
        return YukiHookBridge.INSTANCE.getHookRegistration();
    }
}
