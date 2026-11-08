package tw.orstudio.cleverline

import android.content.Context
import android.content.SharedPreferences

class CleverLineSettings(preferences: SharedPreferences?) {
    private val preferences = requireNotNull(preferences)

    constructor(
        host: Context?
    ) : this(
        requireNotNull(host)
            .getSharedPreferences("tw.orstudio.cleverline.settings", Context.MODE_PRIVATE)
    )

    var isEnabled: Boolean
        get() = preferences.getBoolean("module_enabled", false)
        set(value) {
            preferences.edit().putBoolean("module_enabled", value).apply()
        }

    fun isFeatureEnabled(feature: HomeFeature?) =
        feature != null && preferences.getBoolean(feature.key, false)

    fun setFeatureEnabled(feature: HomeFeature?, enabled: Boolean) {
        if (feature != null && isFeatureEditable(feature))
            preferences.edit().putBoolean(feature.key, enabled).apply()
    }

    fun isFeatureEditable(feature: HomeFeature?) =
        feature != null &&
            (feature != HomeFeature.HIDE_SERVICE_LABELS ||
                !isFeatureEnabled(HomeFeature.REMOVE_SERVICE_ITEMS))

    fun isActive(feature: HomeFeature?) =
        isEnabled && isFeatureEditable(feature) && isFeatureEnabled(feature)
}
