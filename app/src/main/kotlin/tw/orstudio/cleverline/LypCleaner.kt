package tw.orstudio.cleverline

import java.lang.reflect.Modifier

object LypCleaner {
    private const val MODULE_ID = "lyp-rec_home-tab-lyp-recommendation"
    @Volatile private var preferenceFlow: Any? = null
    @Volatile private var settings: CleverLineSettings? = null
    @Volatile private var failed: Boolean = false

    fun install(verifiedVersion: String, hostSettings: CleverLineSettings) {
        SemanticRuntime.onReady("lyp", "lyp") { contract ->
            register(verifiedVersion, hostSettings, contract)
        }
    }

    private fun register(verifiedVersion: String, hostSettings: CleverLineSettings, contract: HostContract) {
        if (preferenceFlow != null) return
        try {
            Hooks.transaction {
                val model = contract.type("model")
                val render = contract.method("render")
                val properties = (0..2).map { contract.field("emptyProperty$it") }
                val emptyModel = model.declaredFields.filter {
                    Modifier.isStatic(it.modifiers) && it.type == model
                }.map { it.isAccessible = true; it.get(null) }.filter { value ->
                    model.isInstance(value) && properties[0].get(value) == null &&
                        properties[1].get(value) == null && properties[2].get(value) != null
                }.single()
                val stateFlow = contract.type("flow")
                val makeFlow = contract.method("makeFlow")
                val collect = contract.method("collect")
                val flow =
                    makeFlow.invoke(null, hostSettings.isActive(HomeFeature.HIDE_LYP_PREMIUM))
                if (!stateFlow.isInstance(flow))
                    throw IllegalStateException("LYP state flow changed")
                requireNotNull(flow).javaClass.getMethod("setValue", Any::class.java)
                collect.returnType.getMethod("getValue")
                Hooks.hookMethod(
                    render,
                    object : HookCallback() {
                        override fun afterHookedMethod(param: HookCall) {
                            if (
                                (failed ||
                                    param.hasThrowable() ||
                                    MODULE_ID != param.args[0] ||
                                    !model.isInstance(param.getResult()))
                            )
                                return
                            try {
                                // Subscribe on BOTH switch states. Ordinary SharedPreferences reads
                                // alone do not cause Compose to redraw when a setting changes.
                                val observed = collect.invoke(null, flow, param.args[3], 0)
                                if (
                                    java.lang.Boolean.TRUE == Hooks.callMethod(observed, "getValue")
                                ) {
                                    param.setResult(emptyModel)
                                }
                            } catch (error: Throwable) {
                                failed = true
                                ModuleEntry.log(
                                    "LYP UI profile disabled: " + error.javaClass.getSimpleName()
                                )
                            }
                        }
                    },
                )
                settings = hostSettings
                preferenceFlow = flow
                ModuleEntry.log("LYP UI profile registered for LINE " + verifiedVersion)
            }
        } catch (error: Throwable) {
            ModuleEntry.log("LYP UI profile unavailable: " + error.javaClass.getSimpleName())
        }
    }

    fun refresh() {
        if (failed) return
        val flow = preferenceFlow ?: return
        val hostSettings = settings ?: return
        try {
            val active = hostSettings.isActive(HomeFeature.HIDE_LYP_PREMIUM)
            if (active != Hooks.callMethod(flow, "getValue")) {
                Hooks.callMethod(flow, "setValue", active)
            }
        } catch (error: Throwable) {
            failed = true
            ModuleEntry.log("LYP refresh disabled: " + error.javaClass.getSimpleName())
        }
    }
}
