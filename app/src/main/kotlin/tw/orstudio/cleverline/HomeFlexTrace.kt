package tw.orstudio.cleverline

import android.content.Context
import android.net.Uri
import java.io.File
import java.lang.reflect.Field

internal class HomeFlexTrace private constructor(
    private val loading: Any,
    private val content: Field,
) {
    private val candidates = linkedMapOf<String, Int>()
    private var nextId = 0

    fun result(value: Any?): String = when {
        value === loading -> "loading"
        value != null && content.get(value) != null -> "content"
        else -> "other"
    }

    @Synchronized
    fun observe(uri: String, result: String): Int? {
        if (result != "content") return null
        return candidates.getOrPut(uri) {
            if (candidates.size >= 32) candidates.remove(candidates.keys.first())
            ++nextId
        }
    }

    @Synchronized
    private fun candidate(uri: Uri): Int? = candidates[uri.toString()]

    private fun destinationFamily(uri: Uri): String = when (uri.host?.lowercase()) {
        "lin.ee" -> "line-short"
        "shopping.landpress.line.me" -> "shopping-campaign"
        "liff.line.me" -> "liff"
        "store.line.me" -> "line-store"
        "line.me", "line.naver.jp" -> "line-link"
        "app" -> if (uri.scheme == "line") "line-app" else "other"
        "shop" -> if (uri.scheme == "line") "line-shop" else "other"
        else -> "other"
    }

    companion object {
        fun install(
            host: Context,
            verifiedVersion: String,
            settings: CleverLineSettings,
            resultType: Class<*>,
        ): HomeFlexTrace? {
            if (verifiedVersion != "26.19.2/261920183") return null
            return runCatching {
                val source = host.applicationInfo
                if (source.splitSourceDirs.orEmpty().map(::File).any(HostBuild::containsCode) ||
                    !HostBuild.matchesPinnedSource(verifiedVersion, File(source.sourceDir)) ||
                    resultType.name != "sk2.h"
                ) return null
                val loading = requireNotNull(resultType.getDeclaredField("e").apply { isAccessible = true }.get(null))
                val content = resultType.getDeclaredField("c").apply { isAccessible = true }
                val trace = HomeFlexTrace(loading, content)
                val loader = host.classLoader
                val actionType = Hooks.findClass("kj2.d", loader)
                val uriField = actionType.getDeclaredField("a").apply { isAccessible = true }
                check(uriField.type == Uri::class.java)
                Hooks.findAndHookMethod(
                    "lj2.b", loader, "a",
                    Hooks.findClass("qe2.a", loader), Hooks.findClass("qe2.b", loader),
                    object : HookCallback() {
                        override fun beforeHookedMethod(param: HookCall) {
                            if (!settings.isActive(HomeFeature.HIDE_ADVERTISEMENTS)) return
                            val action = param.args[0] ?: return
                            if (!actionType.isInstance(action)) return
                            val uri = uriField.get(action) as? Uri ?: return
                            val candidate = trace.candidate(uri) ?: return
                            val shortCode = HomeFlexShortLinks.shortCode(uri.toString())
                            ModuleEntry.log("Home GCS Flex click: candidate=$candidate route=uri " +
                                "destination=${trace.destinationFamily(uri)}" +
                                (shortCode?.let { " shortCode=$it" } ?: ""))
                        }
                    },
                )
                trace
            }.onFailure {
                ModuleEntry.log("Home GCS Flex click trace unavailable: ${it.javaClass.simpleName}")
            }.getOrNull()
        }
    }
}
