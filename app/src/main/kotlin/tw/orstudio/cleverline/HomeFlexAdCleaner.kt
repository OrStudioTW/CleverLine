package tw.orstudio.cleverline

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

internal object HomeFlexAdCleaner {
    private data class AdState(val enabled: Boolean, val revision: Int)

    private val homePageIds = setOf("home-v3tab", "home-tab-page-v2", "global-home-page")
    @Volatile private var refreshFlow: (() -> Unit)? = null

    fun install(host: Context, verifiedVersion: String, settings: CleverLineSettings) {
        SemanticRuntime.onReady("homeFlexAd", "homeFlexAd") { contract ->
            val feature = HomeFeature.HIDE_ADVERTISEMENTS
            val flex = contract.type("flex")
            val nativeAd = contract.type("nativeAd")
            val performanceAd = contract.type("performanceAd")
            val json = contract.field("json")
            val empty = requireNotNull(contract.field("empty").get(null))
            val page = if ("page" in contract.description.methods) contract.method("page") else null
            val pageField = if (page == null) contract.field("page") else null
            val primary = contract.method("primary")
            val collect = contract.method("collect")
            val value = contract.method("value")
            val revision = AtomicInteger()
            val flow = requireNotNull(contract.method("makeFlow").invoke(null, AdState(settings.isActive(feature), 0)))
            val setValue = flow.javaClass.getMethod("setValue", Any::class.java)
            val decisions = WeakHashMap<Any, HomeFlexDecision>()
            val preferences = host.getSharedPreferences("tw.orstudio.cleverline.home-placements", Context.MODE_PRIVATE)
            val placements = HomeFlexPlacements(verifiedVersion, preferences.all) { entries ->
                val editor = preferences.edit().clear()
                entries.forEach { (key, timestamp) -> editor.putLong(key, timestamp) }
                editor.apply()
            }
            val trace = HomeFlexTrace.install(host, verifiedVersion, settings, contract.method("render").returnType)
            val main = Handler(Looper.getMainLooper())
            val shortLinks = HomeFlexShortLinks { main.post { refresh() } }
            fun callback(route: String): HookCallback = object : HookCallback() {
                private val reported = mutableSetOf<String>()
                private val failed = AtomicBoolean()

                override fun afterHookedMethod(param: HookCall) {
                    if (failed.get() || param.hasThrowable()) return
                    val model = param.args[1] ?: return
                    runCatching {
                        val placement = HomeRules.homeAdPlacement(param.args[0])
                        val kind = when {
                            nativeAd.isInstance(model) -> "AdModel"
                            performanceAd.isInstance(model) -> "HomePerformanceAd"
                            flex.isInstance(model) -> "Flex"
                            placement != null -> "Other"
                            else -> return
                        }
                        val surface = (page?.invoke(param.args[2]) ?: pageField?.get(param.args[2])) ?: return
                        val pageId = primary.invoke(surface) as? String ?: return
                        if (pageId !in homePageIds) return
                        val decision = if (placement == null && kind == "Flex") {
                            synchronized(decisions) {
                                decisions.getOrPut(model) { HomeFlexBanner.inspect(json.get(model) as? String ?: "") }
                            }
                        } else null
                        val shortCode = decision?.takeIf { it.detail == "single:unknown-destination" }
                            ?.candidateUri?.let(HomeFlexShortLinks::shortCode)
                        if (decision?.banner?.isAdvertisement == false && decision.candidateUri == null) {
                            placements.matches(pageId, param.args[0], decision, false)
                            if (settings.isActive(feature)) reportPreserved(pageId, decision, param, null)
                            return
                        }
                        val observed = collect.invoke(null, flow, param.args[3], 0)
                        if ((value.invoke(observed) as? AdState)?.enabled != true) return
                        val resolved = shortCode != null && shortLinks.isCampaign(shortCode)
                        val rotated = decision != null && placements.matches(pageId, param.args[0], decision, resolved)
                        if (decision != null && !decision.banner.isAdvertisement && !resolved && !rotated) {
                            reportPreserved(pageId, decision, param, shortCode)
                            return
                        }
                        param.setResult(empty)
                        report("Home GCS ad suppressed: page=$pageId route=$route model=$kind " +
                            "placement=${placement ?: "other"} shape=${decision?.banner?.name ?: "not-inspected"} " +
                            "detail=${decision?.detail ?: "not-inspected"} trailingCommas=${decision?.trailingCommas ?: false}" +
                            when {
                                resolved -> " destination=promotion-redirect"
                                rotated -> " destination=rotated-placement"
                                else -> ""
                            })
                    }.onFailure {
                        if (failed.compareAndSet(false, true)) {
                            ModuleEntry.log("Home GCS $route ad binding disabled: ${it.javaClass.simpleName}")
                        }
                    }
                }

                private fun reportPreserved(pageId: String, decision: HomeFlexDecision, param: HookCall, shortCode: String?) {
                    val result = if (param.getResult() === empty) "empty" else trace?.result(param.getResult()) ?: "other"
                    val candidate = decision.candidateUri?.let { trace?.observe(it, result) }
                    val family = if (decision.detail == "single:unknown-destination")
                        " destination=${HomeFlexBanner.destinationFamily(decision.candidateUri)}" else ""
                    report("Home GCS Flex preserved: page=$pageId shape=${decision.banner.name} " +
                        "detail=${decision.detail} result=$result trailingCommas=${decision.trailingCommas}$family" +
                        (candidate?.let { " candidate=$it" } ?: "") +
                        (shortCode?.takeIf { candidate != null }?.let { " shortCode=$it" } ?: ""))
                }

                private fun report(message: String) {
                    if (synchronized(reported) { reported.add(message) }) ModuleEntry.log(message)
                }
            }
            Hooks.transaction {
                Hooks.hookMethod(contract.method("nativeRender"), callback("native"))
                Hooks.hookMethod(contract.method("render"), callback("flex"))
            }
            refreshFlow = { setValue.invoke(flow, AdState(settings.isActive(feature), revision.incrementAndGet())) }
            refresh()
            ModuleEntry.log("Home GCS native and Flex ad hooks registered; module=${BuildConfig.VERSION_NAME}")
        }
    }

    fun refresh() {
        runCatching { refreshFlow?.invoke() }.onFailure {
            ModuleEntry.log("Home GCS ad refresh skipped: ${it.javaClass.simpleName}")
        }
    }
}
