package tw.orstudio.cleverline

object HomeRules {

    fun forId(name: String?): HomeFeature? {
        if (name == null) return null
        return when (name) {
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
            else -> null
        }
    }

    fun forLayout(name: String?): HomeFeature? {
        if (name == null) return null
        return when (name) {
            "home_tab_v3_carousel_services_row",
            "home_tab_v3_service_item_row",
            "home_tab_v3_services_title_row" -> HomeFeature.REMOVE_SERVICE_ITEMS
            "home_list_row_friend_profile_update_carousel",
            "home_list_row_friend_profile_update_carousel_item" -> HomeFeature.HIDE_PROFILE_UPDATES
            "home_tab_contents_recommendation_row" -> HomeFeature.HIDE_RECOMMENDATIONS
            else -> null
        }
    }
}
