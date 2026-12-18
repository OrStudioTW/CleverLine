package tw.orstudio.cleverline

import java.util.HashSet
import org.junit.Assert.*
import org.junit.Test

class HomeRulesTest {

    @Test
    fun commerceIncludesTaiwanAndItsSpacer() {
        assertEquals(HomeFeature.HIDE_SHOPPING_BUSINESS, HomeRules.forId("bnb_commerce_tw"))
        assertEquals(HomeFeature.HIDE_SHOPPING_BUSINESS, HomeRules.forId("bnb_commerce_tw_spacer"))
    }

    @Test
    fun miniAndCommerceHaveIndependentSwitches() {
        assertEquals(HomeFeature.HIDE_MINI_APP, HomeRules.forId("bnb_mini"))
        assertEquals(HomeFeature.HIDE_MINI_APP, HomeRules.forId("bnb_mini_spacer"))
        assertNotEquals(HomeRules.forId("bnb_mini"), HomeRules.forId("bnb_commerce"))
    }

    @Test
    fun serviceLabelsDoNotSelectIcons() {
        assertEquals(HomeFeature.HIDE_SERVICE_LABELS, HomeRules.forId("home_tab_service_name"))
        assertEquals(HomeFeature.REMOVE_SERVICE_ITEMS, HomeRules.forId("home_tab_service_icon"))
        assertNotEquals(
            HomeRules.forId("home_tab_service_name"),
            HomeRules.forId("home_tab_service_icon"),
        )
    }

    @Test
    fun profileUpdateIsDifferentFromProfileAndFriends() {
        assertEquals(
            HomeFeature.HIDE_PROFILE_UPDATES,
            HomeRules.forLayout("home_list_row_friend_profile_update_carousel"),
        )
        assertNull(HomeRules.forId("profile_name"))
        assertNull(HomeRules.forId("friend_list"))
    }

    @Test
    fun recommendationsOnlyMatchHomeSlots() {
        assertEquals(
            HomeFeature.HIDE_RECOMMENDATIONS,
            HomeRules.forLayout("home_tab_contents_recommendation_row"),
        )
        assertNull(HomeRules.forLayout("shop_suggestion_recommended_sticker_title_layout"))
        assertNull(HomeRules.forLayout("callhistory_welcome_recommend_contact_item"))
    }

    @Test
    fun premiumSubscriptionAndChatStayUntouched() {
        assertNull(HomeRules.forLayout("lyp_premium_subscribe_fragment"))
        assertNull(HomeRules.forId("lyp_premium_action_btn"))
        assertNull(HomeRules.forId("chat_ui_premium_service_floating_chip_view"))
    }

    @Test
    fun unknownAndSubstringNamesDoNotHideAnything() {
        assertNull(HomeRules.forId("not_bnb_mini"))
        assertNull(HomeRules.forLayout("home_tab_contents_recommendation_row_extra"))
    }

    @Test
    fun adsMatchDedicatedSlotsAndKeepSharedContainers() {
        val ads = HomeFeature.HIDE_ADVERTISEMENTS
        assertEquals(ads, HomeRules.forLayout("home_gcs_performance_ad_banner_row"))
        assertEquals(ads, HomeRules.forLayout("ladsdk_gcs_chat_friend_image_ad_view"))
        assertEquals(ads, HomeRules.forLayout("chat_tab_google_ad"))
        assertEquals(ads, HomeRules.forLayout("ladsdk_home_carousel_view"))
        assertEquals(ads, HomeRules.forLayout("ladsdk_smartch_static_banner_view"))
        assertEquals(ads, HomeRules.forId("ad_banner_container"))
        assertEquals(ads, HomeRules.forId("smart_ch_ad_container"))
        assertNull(HomeRules.forId("smart_ch_contents_view"))
        assertNull(HomeRules.forId("google_ad_root"))
        assertNull(HomeRules.forLayout("smart_ch_static_banner"))
        assertNull(HomeRules.forLayout("chat_ui_ad_container"))
        assertNull(HomeRules.forLayout("home_tab_top_banner_row"))
        assertNull(HomeRules.forLayout("home_tab_safetycheck_banner"))
    }

    @Test
    fun exactAdPlacementsAndSmartChannelTagsKeepOrdinaryContent() {
        assertEquals("performance-middle", HomeRules.homeAdPlacement("home-content-server_home-performance-ad-middle"))
        assertEquals("performance-bottom", HomeRules.homeAdPlacement("home-content-server_home-performance-ad-bottom"))
        assertNull(HomeRules.homeAdPlacement("home-content-server_home-lan-banner"))
        assertNull(HomeRules.homeAdPlacement("home-content-server_home-performance-ad-middle-preview"))
        assertTrue(HomeRules.isSmartChannelAdTag("LadSmartChStaticBannerView"))
        assertTrue(HomeRules.isSmartChannelAdTag("LadSmartChSurveyView"))
        assertFalse(HomeRules.isSmartChannelAdTag("smartch:SmartChContentView"))
        assertFalse(HomeRules.isSmartChannelAdTag(null))
    }

    @Test
    fun smartChannelLoadingAndErrorAreSeparateFromRegularContent() {
        assertTrue(HomeRules.isSmartChannelPlaceholderTag("SmartChLoadingView"))
        assertTrue(HomeRules.isSmartChannelPlaceholderTag("SmartChErrorView"))
        assertFalse(HomeRules.isSmartChannelPlaceholderTag("smartch:SmartChContentView"))
        assertFalse(HomeRules.isSmartChannelPlaceholderTag("smartch:SmartChStaticBannerView"))
        assertFalse(HomeRules.isSmartChannelPlaceholderTag("smartch:SmartChRichContentView"))
        assertFalse(HomeRules.isSmartChannelPlaceholderTag("SmartChLoadingViewPreview"))
        assertFalse(HomeRules.isSmartChannelPlaceholderTag(null))
    }

    @Test
    fun runtimeAdViewFallbackUsesKnownSurfacesAndSdkTypes() {
        assertTrue(HomeRules.isRegionalAdLayout("minor_region_ad_ad_manager_banner_ad_view"))
        assertTrue(HomeRules.isRegionalAdLayout("minor_region_ad_ad_manager_native_ad_view_height100"))
        assertTrue(HomeRules.isRegionalAdId("minor_region_ad_banner_ad_background"))
        assertFalse(HomeRules.isRegionalAdLayout("minor_region_ad_alternate_contents_view_height100"))
        assertNull(HomeRules.forLayout("minor_region_ad_ad_manager_banner_ad_view"))
        assertNull(HomeRules.forId("minor_region_ad_banner_ad_background"))
        assertTrue(HomeRules.isAdSurfaceLayout("home_gcs_layout"))
        assertTrue(HomeRules.isAdSurfaceLayout("home_lite_tab_fragment"))
        assertTrue(HomeRules.isAdSurfaceLayout("chat_tab_banners"))
        assertTrue(HomeRules.isAdSurfaceId("home_tab_recycler_view"))
        assertTrue(HomeRules.isAdSurfaceId("chat_list_recycler_view"))
        assertFalse(HomeRules.isAdSurfaceId("chat_message_list"))
        assertFalse(HomeRules.isAdSurfaceId("banner_container_root"))
        assertTrue(HomeRules.isGoogleNativeAdView("com.google.android.gms.ads.nativead.NativeAdView"))
        assertFalse(HomeRules.isGoogleNativeAdView("android.widget.ImageView"))
    }

    @Test
    fun featuresHaveStableDistinctKeys() {
        assertEquals(8, HomeFeature.entries.size)
        val keys = HashSet<String>()
        for (feature in HomeFeature.entries) {
            assertTrue(keys.add(feature.key))
            assertFalse(feature.title.isBlank())
            assertFalse(feature.description.isBlank())
        }
    }
}
