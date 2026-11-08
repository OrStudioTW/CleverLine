package tw.orstudio.cleverline

import android.content.SharedPreferences
import java.lang.reflect.Proxy
import java.util.HashMap
import org.junit.Assert.*
import org.junit.Test

class CleverLineSettingsTest {

    @Test
    fun lockingPreservesSavedLabelsAndUnlockRestoresTheirEffect() {
        val preferences = booleanPreferences()
        val settings = CleverLineSettings(preferences)
        settings.isEnabled = true
        settings.setFeatureEnabled(HomeFeature.HIDE_SERVICE_LABELS, true)
        assertTrue(settings.isActive(HomeFeature.HIDE_SERVICE_LABELS))
        settings.setFeatureEnabled(HomeFeature.REMOVE_SERVICE_ITEMS, true)
        assertFalse(settings.isFeatureEditable(HomeFeature.HIDE_SERVICE_LABELS))
        assertFalse(settings.isActive(HomeFeature.HIDE_SERVICE_LABELS))
        assertTrue(settings.isActive(HomeFeature.REMOVE_SERVICE_ITEMS))
        settings.setFeatureEnabled(HomeFeature.HIDE_SERVICE_LABELS, false)
        assertTrue(settings.isFeatureEnabled(HomeFeature.HIDE_SERVICE_LABELS))
        val reopened = CleverLineSettings(preferences)
        assertFalse(reopened.isFeatureEditable(HomeFeature.HIDE_SERVICE_LABELS))
        reopened.setFeatureEnabled(HomeFeature.REMOVE_SERVICE_ITEMS, false)
        assertTrue(reopened.isFeatureEditable(HomeFeature.HIDE_SERVICE_LABELS))
        assertTrue(reopened.isActive(HomeFeature.HIDE_SERVICE_LABELS))
    }

    @Test
    fun originallyUncheckedLabelsStayUncheckedAfterUnlock() {
        val settings = CleverLineSettings(booleanPreferences())
        settings.isEnabled = true
        settings.setFeatureEnabled(HomeFeature.REMOVE_SERVICE_ITEMS, true)
        settings.setFeatureEnabled(HomeFeature.HIDE_SERVICE_LABELS, true)
        assertFalse(settings.isFeatureEnabled(HomeFeature.HIDE_SERVICE_LABELS))
        settings.setFeatureEnabled(HomeFeature.REMOVE_SERVICE_ITEMS, false)
        assertTrue(settings.isFeatureEditable(HomeFeature.HIDE_SERVICE_LABELS))
        assertFalse(settings.isActive(HomeFeature.HIDE_SERVICE_LABELS))
    }

    @Test
    fun lockDependsOnServiceListOptionEvenWithMasterOff() {
        val settings = CleverLineSettings(booleanPreferences())
        settings.setFeatureEnabled(HomeFeature.REMOVE_SERVICE_ITEMS, true)
        assertFalse(settings.isEnabled)
        assertFalse(settings.isFeatureEditable(HomeFeature.HIDE_SERVICE_LABELS))
        for (feature in HomeFeature.values()!!) {
            assertFalse(settings.isActive(feature))
            if (feature != HomeFeature.HIDE_SERVICE_LABELS) {
                assertTrue(settings.isFeatureEditable(feature))
            }
        }
        settings.setFeatureEnabled(HomeFeature.HIDE_RECOMMENDATIONS, true)
        assertTrue(settings.isFeatureEnabled(HomeFeature.HIDE_RECOMMENDATIONS))
    }

    private fun booleanPreferences(): SharedPreferences? {
        val values = HashMap<String?, Boolean?>()
        val editor =
            Proxy.newProxyInstance(
                SharedPreferences.Editor::class.java!!.getClassLoader(),
                arrayOf<Class<*>?>(SharedPreferences.Editor::class.java),
                { proxy, method, args ->
                    if (method!!.getName() == "putBoolean") {
                        values.put(args!![0] as String, args!![1] as Boolean)
                        return@newProxyInstance proxy
                    }
                    if (method!!.getName() == "apply") return@newProxyInstance null
                    throw UnsupportedOperationException(method!!.getName())
                },
            ) as SharedPreferences.Editor?
        return Proxy.newProxyInstance(
            SharedPreferences::class.java!!.getClassLoader(),
            arrayOf<Class<*>?>(SharedPreferences::class.java),
            { proxy, method, args ->
                if (method!!.getName() == "getBoolean") {
                    return@newProxyInstance (values as java.util.Map<String?, Boolean?>?)!!
                        .getOrDefault(args!![0] as String, args!![1] as Boolean)
                }
                if (method!!.getName() == "edit") return@newProxyInstance editor
                throw UnsupportedOperationException(method!!.getName())
            },
        ) as SharedPreferences?
    }
}
