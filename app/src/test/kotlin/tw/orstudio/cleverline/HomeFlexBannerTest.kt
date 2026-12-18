package tw.orstudio.cleverline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.json.JSONException
import org.json.JSONObject
import org.junit.Test

class HomeFlexBannerTest {
    private fun classify(payload: String) = HomeFlexBanner.inspect(payload).banner

    private fun single(uri: String): HomeFlexDecision = HomeFlexBanner.inspect(
        """{"contents":[{"type":"single","content":{"type":"image","aspectRatio":"883:282",
           "action":{"type":"uri","uri":"$uri",},},},],}"""
    )

    @Test
    fun shoppingTabBannerAcceptsNativeAndWrappedNavigation() {
        for (target in listOf(
            "line://nv/commercetw",
            "lineb://nv/commercetw/?source=home",
            "line://nv/commercetw/campaign?tab=1",
            "https://line.me/R/nv/commercetw?from=home",
            "https://line.me/S/nv/commercetw/",
            "https://line.naver.jp/R/nv/commercetw",
        )) {
            val decision = single(target)
            assertEquals(target, HomeFlexBanner.SHOPPING_CAMPAIGN, decision.banner)
            assertEquals("single", decision.detail)
            assertEquals(true, decision.trailingCommas)
            assertEquals(true, HomeFlexShortLinks.resolvesToCampaign("Test123") { target })
        }
    }

    @Test
    fun shoppingTabRequiresExactNavigationAndWideImage() {
        for (target in listOf(
            "line://nv/commercetwice", "line://nv/home?to=commercetw", "line://nv/settings",
            "line://shop/commercetw", "line://nv@other.example/commercetw", "line://nv:80/commercetw",
            "https://line.me.example.org/R/nv/commercetw", "https://other.example@line.me/R/nv/commercetw",
            "http://line.me/R/nv/commercetw", "https://line.me:443/R/nv/commercetw",
            "https://line.me/R/nv/commercetw%2Ffake", "https://line.me/R/nv/commercetw/../settings",
            "https://line.me/R/nv/wallet#commercetw", "https://line.me/R/ti/p/@commercetw",
        )) assertEquals(target, false, single(target).banner.isAdvertisement)
        assertEquals(HomeFlexBanner.OTHER, classifyImage("line://nv/commercetw", "1:1"))
        val rich = """{"contents":[{"type":"single","content":{"type":"box","contents":[
            {"type":"image","aspectRatio":"883:282","action":{"type":"uri","uri":"line://nv/commercetw"}},
            {"type":"text","text":"Notice"}]}}]}"""
        assertEquals(false, classify(rich).isAdvertisement)
    }

    @Test
    fun unknownLinkDiagnosticsOnlyReportFixedCategories() {
        assertEquals("navigation", HomeFlexBanner.destinationFamily("line://nv/settings?source=example"))
        assertEquals("short-link", HomeFlexBanner.destinationFamily("https://lin.ee/Example"))
        assertEquals("other-https", HomeFlexBanner.destinationFamily("https://example.org/path?data=example"))
        assertEquals("no-single-uri", HomeFlexBanner.destinationFamily(null))
        assertEquals("invalid", HomeFlexBanner.destinationFamily("%"))
    }

    @Test
    fun shoppingTabPromotionOnlyConfirmsItsOwnSlot() {
        val slots = HomeFlexPlacements("26.20.0/262000117")
        val promotion = single("line://nv/commercetw")
        val replacement = single("https://other.example/next")
        slots.matches("home-v3tab", "campaign", promotion, false)
        assertEquals(true, slots.matches("home-v3tab", "campaign", replacement, false))
        assertEquals(false, slots.matches("home-v3tab", "other", replacement, false))
        assertEquals(false, slots.matches("commerce-tw-tab", "campaign", replacement, false))
    }

    @Test
    fun shoppingAndStickerCampaignsSurviveCreativeChanges() {
        assertEquals(HomeFlexBanner.STICKER_CAMPAIGN, single("https://lin.ee/zmd0yFX").banner)
        for (path in listOf("/", "/new-campaign", "/different/path?campaign=123#shop")) {
            val target = "https://shopping.landpress.line.me$path"
            assertEquals(HomeFlexBanner.SHOPPING_CAMPAIGN, single(target).banner)
            assertEquals(true, HomeFlexShortLinks.resolvesToCampaign("Test123") { target })
        }
        assertEquals(HomeFlexBanner.OTHER, classifyImage("https://shopping.landpress.line.me/test", "1:1"))
        for (url in listOf(
            "https://shopping.landpress.line.me.other.example/",
            "https://shopping.landpress.line.me@other.example/",
            "https://other.example@shopping.landpress.line.me/",
            "https://shopping.landpress.line.me:443/",
            "https://line-pay-info.landpress.line.me/refund",
            "http://shopping.landpress.line.me/",
        )) assertEquals(false, single(url).banner.isAdvertisement)
    }

    @Test
    fun rotationRequiresConfirmedPageSlotAndSingleWideLink() {
        val slots = HomeFlexPlacements()
        val page = "home-v3tab"
        val promotion = single("https://shopping.landpress.line.me/one")
        val replacement = single("https://other.example/next")
        assertEquals(false, slots.matches(page, "slot", replacement, false))
        slots.matches(page, "slot", promotion, false)
        assertEquals(true, slots.matches(page, "slot", replacement, false))
        assertEquals(false, slots.matches(page, "other", replacement, false))
        assertEquals(false, slots.matches("global-home-page", "slot", replacement, false))
        assertEquals(false, slots.matches(page, "slot", single("line://app/ordinary"), false))
        slots.matches(page, "slot", promotion, false)
        val mixed = HomeFlexDecision(HomeFlexBanner.OTHER, "placement:mixed")
        assertEquals(false, slots.matches(page, "slot", mixed, false))
        assertEquals(false, slots.matches(page, "slot", replacement, false))
        for (slot in listOf(null, "", "home-content-server_home-safety-check-banner", "home-content-server_home-lan-banner")) {
            slots.matches(page, slot, promotion, false)
            assertEquals(false, slots.matches(page, slot, replacement, false))
        }
        slots.matches(page, "slot", single("https://lin.ee/Test123"), true)
        assertEquals(true, slots.matches(page, "slot", replacement, false))
    }

    @Test
    fun promotionSlotSurvivesRestartWithoutRetainingUrlsOrRenewingUnknownAds() {
        var saved = emptyMap<String, Long>()
        var clock = 1000L
        fun restart(source: String) = HomeFlexPlacements(source, saved, { clock }) { saved = it }
        val page = "home-v3tab"
        val promotion = single("https://lin.ee/zmd0yFX")
        val rotated = single("https://other.example/changed")
        restart("first").matches(page, "campaign-slot", promotion, false)
        assertEquals(true, saved.keys.single().matches(Regex("[0-9a-f]{64}")))
        clock += 24 * 60 * 60 * 1000L
        assertEquals(true, restart("first").matches(page, "campaign-slot", rotated, false))
        assertEquals(false, restart("second").matches(page, "campaign-slot", rotated, false))
        clock += 48 * 60 * 60 * 1000L
        assertEquals(false, restart("first").matches(page, "campaign-slot", rotated, false))
    }

    @Test
    fun resolvesUnknownShortCodeToStickerCampaignFromRedirectHeaders() {
        val payload = """{"contents":[{"type":"single","content":{"type":"image",
            "aspectRatio":"883:282","action":{"type":"uri","uri":"https://lin.ee/TestA123?tracking=1"},},},],}"""
        val decision = HomeFlexBanner.inspect(payload)
        assertEquals("single:unknown-destination", decision.detail)
        val code = requireNotNull(HomeFlexShortLinks.shortCode(requireNotNull(decision.candidateUri)))
        val requests = mutableListOf<String>()
        val resolved = HomeFlexShortLinks.resolvesToCampaign(code) { request ->
            requests.add(request.toString())
            when (request.path) {
                "/TestA123" -> "/TestB456?tracking=2"
                "/TestB456" -> "https://liff.line.me/1359301715-JKd7Y7j1/?utm_source=home#editorspick/13071/top"
                else -> null
            }
        }
        assertEquals(true, resolved)
        assertEquals(listOf("https://lin.ee/TestA123", "https://lin.ee/TestB456"), requests)
        assertEquals(true, HomeFlexShortLinks.resolvesToCampaign(code) {
            "https://store.line.me/stickershop/editorspick/13071/top"
        })
    }

    @Test
    fun preservesUnknownDestinationsAndBoundsShortLinkRequests() {
        listOf(
            "https://lin.ee.example.org/TestA123",
            "https://lin.ee@other.example/TestA123",
            "https://other.example@lin.ee/TestA123",
            "http://lin.ee/TestA123",
            "https://lin.ee:443/TestA123",
            "https://lin.ee/TestA123/account",
            "https://lin.ee/%54estA123",
        ).forEach { assertEquals(null, HomeFlexShortLinks.shortCode(it)) }

        listOf(
            null,
            "https://line.me/R/ti/p/@account",
            "https://liff.line.me/1359301715-JKd7Y7j1/",
            "https://liff.line.me/1234567890-AbcdEfgh/#editorspick/13071",
            "https://store.line.me/stickershop/product/13071",
            "https://example.org/stickershop/editorspick/13071",
            "/TestA123",
        ).forEach { target ->
            var requests = 0
            assertEquals(false, HomeFlexShortLinks.resolvesToCampaign("TestA123") {
                requests++
                target
            })
            assertEquals(1, requests)
        }

        var requests = 0
        assertEquals(false, HomeFlexShortLinks.resolvesToCampaign("TestA123") { "/Code${++requests}" })
        assertEquals(3, requests)
    }

    @Test
    fun acceptsTrailingCommasThatLineParsesAsPlacement() {
        val payload = """
            {"contents":[{"type":"single","content":{"type":"image",
              "action":{"type":"uri","uri":"line://shop/editorsPick?id=13071",},
            },},],}
        """.trimIndent()
        assertThrows(JSONException::class.java) { JSONObject(payload) }
        assertEquals(
            HomeFlexDecision(HomeFlexBanner.STICKER_CAMPAIGN, "single", trailingCommas = true),
            HomeFlexBanner.inspect(payload),
        )
    }

    @Test
    fun preservesCommasInsideStringsAndUnrelatedPlacements() {
        val other = """
            {"contents":[{"type":"single","content":{"type":"image",
              "altText":"Caption \", } and , ]",
              "action":{"type":"uri","uri":"https://example.org/",},
            },},],}
        """.trimIndent()
        assertEquals(
            HomeFlexDecision(HomeFlexBanner.OTHER, "single:unknown-destination", trailingCommas = true),
            HomeFlexBanner.inspect(other),
        )
        val nearMatch = """{"contents":[{"type":"single","content":{"type":"image",
            "action":{"type":"uri","uri":"https://lin.ee/tf7mbeP,]"},},},],}"""
        assertEquals(HomeFlexBanner.OTHER, classify(nearMatch))
        assertEquals(HomeFlexDecision(HomeFlexBanner.OTHER, "empty-payload"), HomeFlexBanner.inspect(" "))
        assertEquals(HomeFlexBanner.OTHER, classify("""{"contents":[,]}"""))
    }

    @Test
    fun recognisesStickerShopLiffWrappersAndRedirectState() {
        val app = "1359301715-JKd7Y7j1"
        val campaign = HomeFlexBanner.STICKER_CAMPAIGN
        val wideImage = HomeFlexBanner.WIDE_IMAGE
        assertEquals(campaign, classifyImage("line://app/$app#editorspick/13071/top"))
        assertEquals(campaign, classifyImage("https://line.me/R/app/$app/#/editorspick/13071/top"))
        assertEquals(campaign, classifyImage("https://liff.line.me/$app/?liff.state=%2F%23editorspick%2F13071%2Ftop"))
        assertEquals(wideImage, classifyImage("https://liff.line.me/$app/?liff.state=https%3A%2F%2Fexample.org%2F%23editorspick%2F13071"))
        assertEquals(wideImage, classifyImage("https://liff.line.me/$app/?liff.state=%2Fother%23editorspick%2F13071"))
        assertEquals(wideImage, classifyImage("https://liff.line.me/$app/?liff.state=%23editorspick%2F13071&liff.state=x"))
        assertEquals(wideImage, classifyImage("https://liff.line.me/$app/?liff.state=%23editorspick%2F13071#other"))
    }

    @Test
    fun distinguishesUriCandidatesFromExternalActions() {
        val payload = """{"contents":[{"type":"single","content":{"type":"image",
            "aspectRatio":"3:1","action":{"type":"uri","uri":"https://example.org/a"}}}]}"""
        assertEquals(
            HomeFlexDecision(HomeFlexBanner.WIDE_IMAGE, "single:unknown-destination", candidateUri = "https://example.org/a"),
            HomeFlexBanner.inspect(payload),
        )
        val external = payload.replace("\"uri\",\"uri\"", "\"external\",\"actionData\"")
        assertEquals(
            HomeFlexDecision(HomeFlexBanner.WIDE_IMAGE, "single:non-uri-action"),
            HomeFlexBanner.inspect(external),
        )
    }

    @Test
    fun matchesCampaignInHostListCarouselGroupAndPager() {
        val image = """{"type":"image","action":{"type":"uri",
            "uri":"line://shop/sticker/editorsPick?id=13071"}}"""
        val single = """{"type":"single","content":$image}"""
        val wrappers = listOf(
            """{"type":"list","contents":[$image]}""",
            """{"type":"carousel","itemCountOnScreen":1,"contents":[$image]}""",
            """{"type":"group","contents":[$single]}""",
            """{"type":"pager","contents":[[$single]]}""",
        )
        for (wrapper in wrappers) {
            assertEquals(HomeFlexBanner.STICKER_CAMPAIGN, classify("""{"contents":[$wrapper]}"""))
        }
        assertEquals(
            HomeFlexBanner.STICKER_CAMPAIGN,
            classify("""{"contents":[$single,$single]}"""),
        )
    }

    @Test
    fun keepsMixedPlacementsAndReportsWhy() {
        val campaign = """{"type":"image","action":{"type":"uri",
            "uri":"line://shop/editorsPick?id=13071"}}"""
        val normal = """{"type":"image","aspectRatio":"3:1"}"""
        val payload = """{"contents":[{"type":"list","contents":[$campaign,$normal]}]}"""
        assertEquals(HomeFlexDecision(HomeFlexBanner.OTHER, "placement:mixed"), HomeFlexBanner.inspect(payload))
        val ordinary = """{"contents":[{"type":"single","content":$normal}]}"""
        assertEquals(HomeFlexDecision(HomeFlexBanner.WIDE_IMAGE, "single:no-action"), HomeFlexBanner.inspect(ordinary))
        val wrapperAction = """{"contents":[{"type":"single","action":{"type":"uri",
            "uri":"line://shop/editorsPick?id=13071"},"content":$normal}]}"""
        assertEquals(HomeFlexBanner.WIDE_IMAGE, classify(wrapperAction))
    }

    @Test
    fun recognisesSingleImageInLineHomePlacementSchema() {
        val image = """{"type":"image","aspectRatio":"883:282","action":{"type":"uri",
            "uri":"line://shop/sticker/editorsPick?id=13071"}}"""
        val single = """{"type":"single","content":$image}"""
        assertEquals(HomeFlexBanner.STICKER_CAMPAIGN, classify("""{"contents":[$single]}"""))
        assertEquals(
            HomeFlexBanner.OTHER,
            classify("""{"contents":[{"type":"list","content":$image}]}"""),
        )
    }

    @Test
    fun recognisesNativeCampaignRoutesAndRejectsAmbiguousIds() {
        val campaign = HomeFlexBanner.STICKER_CAMPAIGN
        val wideImage = HomeFlexBanner.WIDE_IMAGE
        assertEquals(campaign, classifyImage("line://shop/editorsPick?utm_source=home&id=13071"))
        assertEquals(campaign, classifyImage("https://line.me/R/shop/sticker/editorsPick?id=13071"))
        assertEquals(campaign, classifyImage("https://line.naver.jp/S/shop/sticker/editorsPick?id=13071"))
        assertEquals(wideImage, classifyImage("line://shop/sticker/editorsPick"))
        assertEquals(wideImage, classifyImage("line://shop/sticker/editorsPick?id=13071&id=1"))
        assertEquals(wideImage, classifyImage("https://line.me/R/shop/sticker/editorsPick?id=overview"))
    }

    @Test
    fun acceptsOnlyStickerProductRoutes() {
        val promotion = HomeFlexBanner.STICKER_PROMOTION
        val wideImage = HomeFlexBanner.WIDE_IMAGE
        assertEquals(promotion, classifyImage("https://line.me/R/shop/sticker/detail/12345"))
        assertEquals(promotion, classifyImage("https://store.line.me/stickershop/product/12345/zh-Hant"))
        assertEquals(promotion, classifyImage("line://shop/sticker/detail/12345"))
        assertEquals(wideImage, classifyImage("https://line.me/R/shop/sticker/new"))
        assertEquals(wideImage, classifyImage("https://line.me.example.org/R/shop/sticker/detail/12345"))
        assertEquals(wideImage, classifyImage("https://store.line.me@other.example/stickershop/product/12345"))
        assertEquals(wideImage, classifyImage("https://store.line.me/stickershop/product/12345/extra/path"))
    }

    @Test
    fun recognisesVerifiedStoreCampaignEntrypoints() {
        val campaign = HomeFlexBanner.STICKER_CAMPAIGN
        assertEquals(campaign, classifyImage("https://lin.ee/tf7mbeP"))
        assertEquals(campaign, classifyImage("https://store.line.me/stickershop/editorspick/13071/top"))
        assertEquals(campaign, classifyImage("https://store.line.me/stickershop/editorspick/20000/zh-Hant"))
        assertEquals(
            campaign,
            classifyImage("https://liff.line.me/1359301715-JKd7Y7j1/?utm_source=campaign#editorspick/13071/top"),
        )
    }

    @Test
    fun keepsOtherShortLinksLiffAppsAndShopPages() {
        val wideImage = HomeFlexBanner.WIDE_IMAGE
        assertEquals(wideImage, classifyImage("https://lin.ee/another"))
        assertEquals(wideImage, classifyImage("https://liff.line.me/1359301715-Another/#editorspick/13071/top"))
        assertEquals(wideImage, classifyImage("https://liff.line.me/1359301715-JKd7Y7j1/#category-detail/line/premium/top"))
        assertEquals(wideImage, classifyImage("https://store.line.me/stickershop/editorspick"))
        assertEquals(wideImage, classifyImage("https://store.line.me.example.org/stickershop/editorspick/13071/top"))
    }

    @Test
    fun wideBannerRejectsNonFiniteAndOrdinaryImages() {
        val detail = "https://line.me/R/shop/sticker/detail/12345"
        assertEquals(HomeFlexBanner.STICKER_PROMOTION, classifyImage(detail))
        assertEquals(HomeFlexBanner.OTHER, classifyImage(detail, "1:1"))
        assertEquals(HomeFlexBanner.OTHER, classifyImage(detail, "3:0"))
        assertEquals(HomeFlexBanner.OTHER, classifyImage(detail, "Infinity:1"))
        assertEquals(HomeFlexBanner.OTHER, classify("invalid"))
    }

    @Test
    fun recognisesLabelInHeaderSpanAndKeepsUnlabelledRichCard() {
        val payload = """
            {"type":"bubble","hero":{"type":"image","aspectRatio":"883:282"},
            "header":{"type":"box","contents":[{"type":"text",
            "contents":[{"type":"span","text":"AD"}]}]}}
        """.trimIndent()
        assertEquals(HomeFlexBanner.LABELLED_BANNER, classify(payload))
        assertEquals(HomeFlexBanner.WIDE_IMAGE, classify(payload.replace("\"AD\"", "\"Announcement\"")))
    }

    @Test
    fun requiresOnlyOneImageAndNoRichContentForStickerPromotion() {
        val payload = """
            {"type":"bubble","action":{"type":"uri","uri":"https://line.me/R/shop/sticker/detail/12345"},
            "body":{"type":"box","contents":[{"type":"image","aspectRatio":"3:1"}]}}
        """.trimIndent()
        val rich = payload.replace("\"aspectRatio\":\"3:1\"}", "\"aspectRatio\":\"3:1\"},{\"type\":\"text\",\"text\":\"Announcement\"}")
        val twoImages = payload.replace("\"aspectRatio\":\"3:1\"}", "\"aspectRatio\":\"3:1\"},{\"type\":\"image\"}")
        assertEquals(HomeFlexBanner.STICKER_PROMOTION, classify(payload))
        assertEquals(HomeFlexBanner.WIDE_IMAGE, classify(rich))
        assertEquals(HomeFlexBanner.OTHER, classify(twoImages))
    }

    private fun classifyImage(uri: String, ratio: String = "883:282"): HomeFlexBanner =
        classify(
            """{"type":"bubble","hero":{"type":"image","aspectRatio":"$ratio",
                "action":{"type":"uri","uri":"$uri"}}}"""
        )
}
