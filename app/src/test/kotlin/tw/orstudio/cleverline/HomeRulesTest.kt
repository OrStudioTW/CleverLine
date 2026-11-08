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
        assertNull(HomeRules.forId(null))
        assertNull(HomeRules.forLayout(null))
        assertNull(HomeRules.forId("not_bnb_mini"))
        assertNull(HomeRules.forLayout("home_tab_contents_recommendation_row_extra"))
    }

    @Test
    fun sevenFeaturesHaveStableDistinctKeys() {
        assertEquals(7, HomeFeature.values()!!.size.toLong())
        val keys = HashSet<String?>()
        for (feature in HomeFeature.values()!!) {
            assertTrue(keys.add(feature!!.key))
            assertFalse(feature!!.title!!.isBlank())
            assertFalse(feature!!.description!!.isBlank())
        }
    }
}
