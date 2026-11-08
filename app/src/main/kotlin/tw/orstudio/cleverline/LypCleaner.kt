package tw.orstudio.cleverline

import java.lang.reflect.Modifier

object LypCleaner {
    private val MODULE_ID: String = "lyp-rec_home-tab-lyp-recommendation"
    private var preferenceFlow: Any? = null
    private var settings: CleverLineSettings? = null
    private var failed: Boolean = false

    fun install(loader: ClassLoader?, verifiedVersion: String?, hostSettings: CleverLineSettings?) {
        if ("26.17.0/261700167" != verifiedVersion) {
            ModuleEntry.log("LYP Compose profile unavailable for this LINE version")
            return
        }
        try {
            Hooks.transaction {
                val model = Hooks.findClass("ri2.g", loader)
                val composer = Hooks.findClass("j3.q", loader)
                val renderer =
                    Hooks.findClass("com.linecorp.line.home.ui.impl.lyprecommendation.b", loader)
                val render =
                    renderer.getDeclaredMethod(
                        "a",
                        String::class.java,
                        Hooks.findClass("eh2.a1", loader),
                        Hooks.findClass("bj2.s", loader),
                        composer,
                    )
                if (render.getReturnType() != model)
                    throw IllegalStateException("LYP return type changed")
                // JADX displays this raw DEX field 'e' as f316867e. Do not use its display alias.
                val emptyModel = model.getField("e").get(null)
                if (
                    (!model.isInstance(emptyModel) ||
                        model.getField("a").get(emptyModel) != null ||
                        model.getField("b").get(emptyModel) != null ||
                        model.getField("c").get(emptyModel) == null)
                ) {
                    throw IllegalStateException("LYP empty model changed")
                }
                val flowFactory = Hooks.findClass("ly8.d3", loader)
                val stateFlow = Hooks.findClass("ly8.b3", loader)
                val makeFlow = flowFactory.getDeclaredMethod("a", Any::class.java)
                val collect =
                    Hooks.findClass("ap4.c", loader)
                        .getDeclaredMethod("c", stateFlow, composer, Int::class.javaPrimitiveType)
                if (
                    (!Modifier.isStatic(makeFlow.getModifiers()) ||
                        !Modifier.isStatic(collect.getModifiers()) ||
                        "j3.l2" != collect.getReturnType().getName())
                ) {
                    throw IllegalStateException("LYP state observation changed")
                }
                val flow =
                    makeFlow.invoke(null, hostSettings!!.isActive(HomeFeature.HIDE_LYP_PREMIUM))
                if (!stateFlow.isInstance(flow))
                    throw IllegalStateException("LYP state flow changed")
                flow!!.javaClass.getMethod("setValue", Any::class.java)
                collect.getReturnType().getMethod("getValue")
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
        if (preferenceFlow == null || settings == null || failed) return
        try {
            val active = settings!!.isActive(HomeFeature.HIDE_LYP_PREMIUM)
            if (
                java.lang.Boolean.valueOf(active) != Hooks.callMethod(preferenceFlow!!, "getValue")
            ) {
                Hooks.callMethod(preferenceFlow!!, "setValue", active)
            }
        } catch (error: Throwable) {
            failed = true
            ModuleEntry.log("LYP refresh disabled: " + error.javaClass.getSimpleName())
        }
    }
}
