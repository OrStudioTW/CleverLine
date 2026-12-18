package tw.orstudio.cleverline

import java.net.URI
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection

internal class HomeFlexShortLinks(private val onCampaignFound: () -> Unit) {
    private data class CachedResult(val campaign: Boolean, val expiresAt: Long)

    private val cache = LinkedHashMap<String, CachedResult>(32, 0.75f, true)
    private val pending = mutableSetOf<String>()
    private val worker = ThreadPoolExecutor(
        1, 1, 15, TimeUnit.SECONDS, ArrayBlockingQueue(4),
        { task -> Thread(task, "CleverLine-home-short-link").apply { isDaemon = true } },
    ).apply { allowCoreThreadTimeOut(true) }

    @Synchronized
    fun isCampaign(code: String): Boolean {
        val cached = cache[code]
        if (cached != null && System.nanoTime() - cached.expiresAt < 0) return cached.campaign
        if (!pending.add(code)) return false
        try {
            worker.execute {
                val campaign = runCatching { resolvesToCampaign(code, ::requestRedirect) }.getOrDefault(false)
                synchronized(this) {
                    val lifetime = TimeUnit.MINUTES.toNanos(if (campaign) 30 else 1)
                    cache[code] = CachedResult(campaign, System.nanoTime() + lifetime)
                    if (cache.size > 32) cache.remove(cache.keys.first())
                    pending.remove(code)
                }
                if (campaign) onCampaignFound()
            }
        } catch (_: RejectedExecutionException) {
            pending.remove(code)
        }
        return false
    }

    companion object {
        private val codePattern = Regex("[A-Za-z0-9]{4,32}")
        private val redirects = setOf(301, 302, 303, 307, 308)

        fun shortCode(raw: String): String? {
            val uri = runCatching { URI(raw) }.getOrNull() ?: return null
            if (!uri.scheme.equals("https", true) || !uri.host.equals("lin.ee", true) ||
                uri.rawUserInfo != null || uri.port != -1
            ) return null
            return uri.rawPath?.removePrefix("/")?.removeSuffix("/")?.takeIf(codePattern::matches)
        }

        fun resolvesToCampaign(code: String, redirect: (URI) -> String?): Boolean {
            if (!codePattern.matches(code)) return false
            var currentCode = code
            val visited = mutableSetOf<String>()
            repeat(3) {
                if (!visited.add(currentCode)) return false
                val request = URI("https://lin.ee/$currentCode")
                val target = redirect(request)?.takeIf { it.length <= 4096 }
                    ?.let { runCatching { request.resolve(it) }.getOrNull() } ?: return false
                currentCode = shortCode(target.toString())
                    ?: return HomeFlexBanner.promotionDestination(target.toString())?.isCampaign == true
            }
            return false
        }

        private fun requestRedirect(uri: URI): String? {
            val connection = uri.toURL().openConnection() as HttpsURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                connection.requestMethod = "HEAD"
                connection.connectTimeout = 2000
                connection.readTimeout = 2000
                connection.setRequestProperty(
                    "User-Agent", "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 Mobile Safari/537.36",
                )
                return if (connection.responseCode in redirects) connection.getHeaderField("Location") else null
            } finally {
                connection.disconnect()
            }
        }
    }
}
