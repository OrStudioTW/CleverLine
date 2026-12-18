package tw.orstudio.cleverline

import java.net.URI
import java.net.URLDecoder
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal data class HomeFlexDecision(
    val banner: HomeFlexBanner,
    val detail: String,
    val trailingCommas: Boolean = false,
    val candidateUri: String? = null,
)

internal class HomeFlexPlacements(
    private val source: String = "",
    saved: Map<String, *> = emptyMap<String, Long>(),
    private val now: () -> Long = System::currentTimeMillis,
    private val persist: (Map<String, Long>) -> Unit = {},
) {
    private val confirmed = saved.entries.mapNotNull { (key, value) ->
        (value as? Long)?.takeIf { valid(it) }?.let { key to it }
    }.sortedBy { it.second }.takeLast(16).toMap(linkedMapOf())

    private fun valid(timestamp: Long) = now() - timestamp in 0L until 72 * 60 * 60 * 1000L

    @Synchronized
    fun matches(page: String, module: Any?, decision: HomeFlexDecision, resolved: Boolean): Boolean {
        val id = (module as? String)?.takeIf { it.isNotBlank() && it.length <= 256 } ?: return false
        if (id in protectedModules) return false
        val slot = PrivacyKeys.hash("$source\n$page\n$id")
        val previous = confirmed[slot]
        if ((decision.detail == "single" && decision.banner.isAdvertisement) ||
            (resolved && decision.detail == "single:unknown-destination")) {
            val timestamp = now()
            if (previous == null || timestamp - previous !in 0L until 60 * 60 * 1000L) {
                confirmed.remove(slot)
                confirmed[slot] = timestamp
                if (confirmed.size > 16) confirmed.remove(confirmed.keys.first())
                persist(confirmed.toMap())
            }
            return false
        }
        if (previous == null) return false
        val uri = decision.candidateUri?.let { runCatching { URI(it) }.getOrNull() }
        if (!valid(previous) || decision.banner != HomeFlexBanner.WIDE_IMAGE ||
            decision.detail != "single:unknown-destination" || uri == null ||
            !uri.scheme.equals("https", true) || uri.host == null || uri.port != -1 || uri.rawUserInfo != null
        ) {
            confirmed.remove(slot)
            persist(confirmed.toMap())
            return false
        }
        return true
    }

    private val protectedModules = setOf(
        "home-content-server_home-lan-banner", "home-content-server_home-safety-check-banner",
        "home-content-server_home-notification-hub", "home-content-server_home-social-graph",
        "home-content-server_home-service-list", "home-content-server_home-recently-profile-update",
        "home-content-limited-network-mode-banner",
    )
}

internal enum class HomeFlexBanner(val isAdvertisement: Boolean) {
    LABELLED_BANNER(true),
    STICKER_PROMOTION(true),
    STICKER_CAMPAIGN(true),
    SHOPPING_CAMPAIGN(true),
    WIDE_IMAGE(false),
    OTHER(false);

    companion object {
        private val stickerDetail = Regex("/R/shop/sticker/detail/[0-9]+/?")
        private val storeProduct = Regex("/stickershop/product/[0-9]+(?:/[a-zA-Z-]+)?/?")
        private val nativeDetail = Regex("/sticker/detail/[0-9]+/?")
        private val campaignRoute = Regex("editorspick/[0-9]+(?:/[a-zA-Z-]+)?/?")
        private val nativeCampaignRoute = Regex("/(?:sticker/)?editorsPick/?")
        private val wrappedCampaignRoute = Regex("/[RS]/shop/(?:sticker/)?editorsPick/?")
        private val shoppingTabRoute = Regex("/commercetw(?:/[A-Za-z0-9_-]+)*/?")
        private val lineHosts = setOf("line.me", "line.naver.jp")
        private val campaignId = Regex("[0-9]+")
        private const val STICKER_SHOP_LIFF_PATH = "/1359301715-JKd7Y7j1"
        private val imageCardTypes = setOf("box", "image", "filler", "spacer")
        private val componentLists = setOf("list", "carousel", "flow", "grid")
        private const val MAX_DEPTH = 20

        fun inspect(payload: String): HomeFlexDecision {
            if (payload.length > 65_536) return HomeFlexDecision(OTHER, "oversize")
            if (payload.isBlank()) return HomeFlexDecision(OTHER, "empty-payload")
            val normalized = withoutTrailingCommas(payload)
            val root = try {
                JSONObject(normalized)
            } catch (_: JSONException) {
                return HomeFlexDecision(OTHER, "invalid-json", normalized != payload)
            }
            return inspectRoot(root).copy(trailingCommas = normalized != payload)
        }

        private fun inspectRoot(root: JSONObject): HomeFlexDecision {
            return if (root.optString("type") == "bubble") {
                val mainBlocks = listOfNotNull(root.optJSONObject("hero"), root.optJSONObject("body"))
                val extraBlocks = listOfNotNull(root.optJSONObject("header"), root.optJSONObject("footer"))
                classifyCard(mainBlocks, extraBlocks, root, "bubble")
            } else {
                val decisions = containers(root.optJSONArray("contents"), 0)
                    ?: return HomeFlexDecision(OTHER, "unsupported-placement")
                decisions.singleOrNull() ?: when {
                    decisions.all { it.banner.isAdvertisement } && decisions.any { it.banner.isCampaign } ->
                        HomeFlexDecision(decisions.first { it.banner.isCampaign }.banner, "placement:campaign-only")
                    else -> HomeFlexDecision(OTHER, "placement:mixed")
                }
            }
        }

        private fun withoutTrailingCommas(payload: String): String {
            var quote: Char? = null
            var escaped = false
            var previousToken: Char? = null
            var copiedUntil = 0
            var output: StringBuilder? = null
            for ((index, char) in payload.withIndex()) {
                if (quote != null) {
                    when {
                        escaped -> escaped = false
                        char == '\\' -> escaped = true
                        char == quote -> quote = null
                    }
                    continue
                }
                if (char in jsonWhitespace) continue
                if (char == '"' || char == '\'') quote = char
                if (char == ',' && previousToken != null && previousToken !in ",[{:") {
                    var next = index + 1
                    while (next < payload.length && payload[next] in jsonWhitespace) next++
                    if (next < payload.length && (payload[next] == '}' || payload[next] == ']')) {
                        val builder = output ?: StringBuilder(payload.length).also { output = it }
                        builder.append(payload, copiedUntil, index)
                        copiedUntil = index + 1
                    }
                }
                previousToken = char
            }
            return output?.append(payload, copiedUntil, payload.length)?.toString() ?: payload
        }

        private const val jsonWhitespace = " \t\r\n"

        private fun containers(contents: JSONArray?, depth: Int): List<HomeFlexDecision>? {
            if (depth > MAX_DEPTH || contents == null || contents.length() == 0) return null
            return buildList {
                for (index in 0 until contents.length()) {
                    val wrapper = contents.optJSONObject(index) ?: return null
                    val type = wrapper.optString("type")
                    when {
                        type == "single" -> {
                            val component = wrapper.optJSONObject("content") ?: return null
                            add(classifyCard(listOf(component), emptyList(), null, "single"))
                        }
                        type in componentLists -> {
                            val items = wrapper.optJSONArray("contents") ?: return null
                            if (items.length() == 0) return null
                            for (item in 0 until items.length()) {
                                val component = items.optJSONObject(item) ?: return null
                                add(classifyCard(listOf(component), emptyList(), null, type))
                            }
                        }
                        type == "group" -> addAll(containers(wrapper.optJSONArray("contents"), depth + 1) ?: return null)
                        type == "pager" -> {
                            val pages = wrapper.optJSONArray("contents") ?: return null
                            if (pages.length() == 0) return null
                            for (page in 0 until pages.length()) {
                                addAll(containers(pages.optJSONArray(page), depth + 1) ?: return null)
                            }
                        }
                        else -> return null
                    }
                }
            }
        }

        private fun classifyCard(
            mainBlocks: List<JSONObject>,
            extraBlocks: List<JSONObject>,
            actionContainer: JSONObject?,
            format: String,
        ): HomeFlexDecision {
            val mainNodes = components(mainBlocks)
                ?: return HomeFlexDecision(OTHER, "$format:invalid-components")
            val extraNodes = components(extraBlocks)
                ?: return HomeFlexDecision(OTHER, "$format:invalid-components")
            val image = mainNodes.singleOrNull { it.optString("type") == "image" }
                ?: return HomeFlexDecision(OTHER, "$format:image-count")
            val ratio = image.optString("aspectRatio").split(':', limit = 2)
            val width = ratio.getOrNull(0)?.toDoubleOrNull()
            val height = ratio.getOrNull(1)?.toDoubleOrNull()
            val wide = width != null && height != null && isWideBanner(width, height)

            val labelled = mainNodes.any(::hasAdLabel) || extraNodes.any(::hasAdLabel)
            if (wide && labelled) {
                return HomeFlexDecision(LABELLED_BANNER, format)
            }
            val singleImageCard = extraBlocks.isEmpty() &&
                mainNodes.all { it.optString("type") in imageCardTypes || hasAdLabel(it) }
            if (singleImageCard) {
                val actions = (mainNodes + listOfNotNull(actionContainer)).mapNotNull { it.optJSONObject("action") }
                val destinations = actions.map { action ->
                    if (action.optString("type") == "uri") promotionDestination(action.optString("uri")) else null
                }
                if (destinations.isNotEmpty() && destinations.none { it == null }) {
                    if (destinations.all { it == STICKER_CAMPAIGN }) {
                        return HomeFlexDecision(STICKER_CAMPAIGN, format)
                    }
                    if (wide && SHOPPING_CAMPAIGN in destinations) {
                        return HomeFlexDecision(SHOPPING_CAMPAIGN, format)
                    }
                    if (wide) return HomeFlexDecision(STICKER_PROMOTION, format)
                }
                val candidate = actions.singleOrNull()?.takeIf { it.optString("type") == "uri" }
                    ?.optString("uri")?.takeIf { it.isNotBlank() && it.length <= 4096 }
                val reason = when {
                    actions.isEmpty() -> "no-action"
                    actions.any { it.optString("type") != "uri" } -> "non-uri-action"
                    destinations.any { it == null } -> "unknown-destination"
                    else -> "ratio"
                }
                return HomeFlexDecision(
                    if (wide) WIDE_IMAGE else OTHER,
                    "$format:$reason",
                    candidateUri = candidate.takeIf { wide },
                )
            }
            return HomeFlexDecision(if (wide) WIDE_IMAGE else OTHER, "$format:other-content")
        }

        private fun isWideBanner(width: Double, height: Double): Boolean =
            width.isFinite() && height.isFinite() && height > 0 && width / height in 2.5..4.0

        private fun isShoppingTab(uri: URI, path: String): Boolean {
            val route = when (uri.scheme?.lowercase()) {
                "line", "lineb" -> if (uri.host.equals("nv", true)) path else return false
                "https" -> {
                    if (uri.host?.lowercase() !in lineHosts) return false
                    if (!path.startsWith("/R/nv/") && !path.startsWith("/S/nv/")) return false
                    path.substringAfter("/nv")
                }
                else -> return false
            }
            return shoppingTabRoute.matches(route)
        }

        internal fun destinationFamily(raw: String?): String {
            if (raw == null) return "no-single-uri"
            val uri = runCatching { URI(raw) }.getOrNull() ?: return "invalid"
            if (uri.rawUserInfo != null || uri.port != -1) return "other"
            val host = uri.host?.lowercase()
            return when (uri.scheme?.lowercase()) {
                "line", "lineb" -> if (host == "nv") "navigation" else "native"
                "https" -> when (host) {
                    in lineHosts -> "line-link"
                    "lin.ee" -> "short-link"
                    "liff.line.me" -> "liff"
                    else -> "other-https"
                }
                else -> "other"
            }
        }

        internal fun promotionDestination(raw: String): HomeFlexBanner? {
            val uri = runCatching { URI(raw) }.getOrNull() ?: return null
            if (uri.rawUserInfo != null || uri.port != -1) return null
            val path = uri.rawPath ?: return null
            if (isShoppingTab(uri, path) ||
                (uri.scheme.equals("https", true) && uri.host.equals("shopping.landpress.line.me", true))) {
                return SHOPPING_CAMPAIGN
            }
            val isProduct = when (uri.scheme?.lowercase()) {
                "https" -> when (uri.host?.lowercase()) {
                    "line.me" -> stickerDetail.matches(path)
                    "store.line.me" -> storeProduct.matches(path)
                    else -> false
                }
                "line" -> uri.host.equals("shop", ignoreCase = true) && nativeDetail.matches(path)
                else -> false
            }
            if (isProduct) return STICKER_PROMOTION

            val host = uri.host?.lowercase()
            val isCampaign = when (uri.scheme?.lowercase()) {
                "https" -> when (host) {
                    "lin.ee" -> path == "/tf7mbeP" || path == "/zmd0yFX"
                    "line.me", "line.naver.jp" ->
                        wrappedCampaignRoute.matches(path) && hasCampaignId(uri) ||
                            path.removeSuffix("/") == "/R/app$STICKER_SHOP_LIFF_PATH" && hasLiffCampaign(uri)
                    "store.line.me" ->
                        path.startsWith("/stickershop/") && campaignRoute.matches(path.removePrefix("/stickershop/"))
                    "liff.line.me" ->
                        path.removeSuffix("/") == STICKER_SHOP_LIFF_PATH && hasLiffCampaign(uri)
                    else -> false
                }
                "line" -> when (host) {
                    "shop" -> nativeCampaignRoute.matches(path) && hasCampaignId(uri)
                    "app" -> path.removeSuffix("/") == STICKER_SHOP_LIFF_PATH && hasLiffCampaign(uri)
                    else -> false
                }
                else -> false
            }
            return if (isCampaign) STICKER_CAMPAIGN else null
        }

        private fun hasCampaignId(uri: URI): Boolean {
            val ids = uri.rawQuery?.split('&')?.filter { it.substringBefore('=') == "id" } ?: return false
            return ids.singleOrNull()?.substringAfter('=', "")?.let(campaignId::matches) == true
        }

        private fun hasLiffCampaign(uri: URI): Boolean {
            val states = uri.rawQuery.orEmpty().split('&').filter { it.substringBefore('=') == "liff.state" }
            if (states.isEmpty()) return uri.fragment?.removePrefix("/")?.let(campaignRoute::matches) == true
            if (states.size != 1 || uri.rawFragment != null) return false
            val state = runCatching { URLDecoder.decode(states.single().substringAfter('=', ""), "UTF-8") }
                .getOrNull()?.let { runCatching { URI(it) }.getOrNull() } ?: return false
            return !state.isAbsolute && state.rawAuthority == null && state.path in setOf("", "/") &&
                state.fragment?.removePrefix("/")?.let(campaignRoute::matches) == true
        }

        private fun hasAdLabel(node: JSONObject): Boolean =
            node.optString("type") in setOf("text", "span") &&
                node.optString("text").trim().equals("AD", ignoreCase = true)

        private fun components(roots: List<JSONObject>): List<JSONObject>? = buildList {
            fun visit(node: JSONObject, depth: Int): Boolean {
                if (depth > MAX_DEPTH) return false
                add(node)
                if (!node.has("contents")) return true
                val children = node.optJSONArray("contents") ?: return false
                for (index in 0 until children.length()) {
                    val child = children.optJSONObject(index) ?: return false
                    if (!visit(child, depth + 1)) return false
                }
                return true
            }
            if (roots.any { !visit(it, 0) }) return null
        }
    }

    val isCampaign: Boolean get() = this == STICKER_CAMPAIGN || this == SHOPPING_CAMPAIGN
}
