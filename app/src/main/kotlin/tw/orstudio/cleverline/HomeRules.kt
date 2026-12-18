package tw.orstudio.cleverline

object HomeRules {

    fun forId(name: String): HomeFeature? =
        when (name) {
            "service_row_container",
            "home_tab_service_icon",
            "home_tab_service_carousel",
            "home_tab_service_title_background",
            "home_tab_service_title",
            "home_tab_service_see_more",
            "home_tab_service_see_more_badge" -> HomeFeature.REMOVE_SERVICE_ITEMS
            "home_tab_service_name" -> HomeFeature.HIDE_SERVICE_LABELS
            "home_tab_contents_recommendation_placement" -> HomeFeature.HIDE_RECOMMENDATIONS
            "bnb_commerce",
            "bnb_commerce_spacer",
            "bnb_commerce_tw",
            "bnb_commerce_tw_spacer" -> HomeFeature.HIDE_SHOPPING_BUSINESS
            "bnb_mini",
            "bnb_mini_spacer" -> HomeFeature.HIDE_MINI_APP
            "ad_banner_container",
            "smart_ch_ad_container" -> HomeFeature.HIDE_ADVERTISEMENTS
            else -> null
        }

    fun forLayout(name: String): HomeFeature? =
        when (name) {
            "home_tab_v3_carousel_services_row",
            "home_tab_v3_service_item_row",
            "home_tab_v3_services_title_row" -> HomeFeature.REMOVE_SERVICE_ITEMS
            "home_list_row_friend_profile_update_carousel",
            "home_list_row_friend_profile_update_carousel_item" -> HomeFeature.HIDE_PROFILE_UPDATES
            "home_tab_contents_recommendation_row" -> HomeFeature.HIDE_RECOMMENDATIONS
            "chat_tab_google_ad",
            "gcs_ad_section",
            "home_gcs_performance_ad_banner_row",
            "ladsdk_gcs_chat_friend_image_ad_view",
            "ladsdk_gcs_home_ad_dummy_layout",
            "ladsdk_gcs_home_carousel_ad_view",
            "ladsdk_gcs_home_carousel_slot_ad_view",
            "ladsdk_gcs_home_first_ad_view",
            "ladsdk_gcs_home_image_ad_view",
            "ladsdk_gcs_home_second_depth_carousel_ad_view",
            "ladsdk_gcs_home_second_depth_image_ad_view",
            "ladsdk_gcs_home_second_depth_video_ad_view",
            "ladsdk_gcs_home_video_ad_view",
            "ladsdk_home_bigbanner_image_ad_view",
            "ladsdk_home_bigbanner_video_ad_view",
            "ladsdk_home_carousel_slot_item",
            "ladsdk_home_carousel_view",
            "ladsdk_home_performance_ad_view",
            "ladsdk_home_yj_ad_image_view",
            "ladsdk_smartch_static_banner_view",
            "ladsdk_smartch_survey_view" -> HomeFeature.HIDE_ADVERTISEMENTS
            else -> null
        }

    fun isAdSurfaceLayout(name: String): Boolean =
        name == "home_gcs_layout" || name == "home_lite_tab_fragment" ||
            name == "chat_tab_banners" || name == "fragment_chat_list"

    internal fun homeAdPlacement(moduleId: Any?): String? = when (moduleId) {
        "home-content-server_home-performance-ad-middle" -> "performance-middle"
        "home-content-server_home-performance-ad-bottom" -> "performance-bottom"
        else -> null
    }

    internal fun isSmartChannelAdTag(tag: Any?): Boolean = when (tag) {
        "LadSmartChStaticBannerView", "LadSmartChBrandAdView", "LadSmartChVideoPremiumAdView",
        "LadSmartChMiddleSizeAutoView", "LadSmartChSurveyView", "LadSmartChImageAdVideoAdView" -> true
        else -> false
    }

    internal fun isSmartChannelPlaceholderTag(tag: Any?): Boolean =
        tag == "SmartChLoadingView" || tag == "SmartChErrorView"

    fun isAdSurfaceId(name: String): Boolean =
        name == "home_tab_recycler_view" || name == "chat_list_recycler_view"

    fun isRegionalAdLayout(name: String): Boolean =
        name == "minor_region_ad_ad_manager_banner_ad_view" ||
            name == "minor_region_ad_ad_manager_native_ad_view_height100"

    fun isRegionalAdId(name: String): Boolean = name == "minor_region_ad_banner_ad_background"

    internal fun isGoogleNativeAdView(name: String): Boolean =
        name == "com.google.android.gms.ads.nativead.NativeAdView"
}
