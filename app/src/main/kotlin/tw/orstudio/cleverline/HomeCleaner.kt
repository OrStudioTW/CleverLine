package tw.orstudio.cleverline

import android.app.Application
import android.content.Context
import android.content.res.Resources
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import java.util.WeakHashMap
import org.xmlpull.v1.XmlPullParser

object HomeCleaner {
    private val layoutTargets = WeakHashMap<View, HomeFeature>()
    private val adSurfaceRoots = WeakHashMap<View, Boolean>()
    private val regionalAdRoots = WeakHashMap<View, Boolean>()
    private val hidden = WeakHashMap<View, HiddenState>()
    private val smartChannelMinimumHeights = WeakHashMap<ViewGroup, Int>()
    private val smartChannels = WeakHashMap<ViewGroup, Boolean>()
    private val roots = WeakHashMap<View, Boolean>()
    private val idRules = mutableMapOf<Int, IdRule>()
    private val adClasses = mutableMapOf<Class<*>, Boolean>()
    private var nativeAdBases = emptyList<Class<*>>()
    private var internalChange = false
    private var settings: CleverLineSettings? = null
    private var identityRejected = false
    private var mainTabId = 0
    private var smartChannelType: Class<out ViewGroup>? = null

    private class IdRule(
        val feature: HomeFeature?,
        val startsAdSurface: Boolean = false,
        val isRegionalAd: Boolean = false,
    )

    private val noIdRule = IdRule(null)

    fun install() {
        try {
            Hooks.transaction {
                Hooks.findAndHookMethod(
                    Application::class.java,
                    "attach",
                    Context::class.java,
                    object : HookCallback() {
                        override fun afterHookedMethod(param: HookCall) {
                            initialize(param.args[0] as Context)
                        }
                    },
                )
                Hooks.findAndHookMethod(
                    LayoutInflater::class.java,
                    "inflate",
                    Int::class.javaPrimitiveType,
                    ViewGroup::class.java,
                    Boolean::class.javaPrimitiveType,
                    object : HookCallback() {
                        override fun beforeHookedMethod(param: HookCall) {
                            if (param.args[2] != true) return
                            val parent = param.args[1] as? ViewGroup ?: return
                            param.setObjectExtra("cleverlineChildCount", parent.childCount)
                        }

                        override fun afterHookedMethod(param: HookCall) {
                            if (
                                (param.hasThrowable() ||
                                    settings == null ||
                                    Looper.myLooper() != Looper.getMainLooper())
                            )
                                return
                            try {
                                val context = (param.thisObject as LayoutInflater).context
                                if (context.packageName != ModuleEntry.LINE_PACKAGE) return
                                val id = param.args[0] as Int
                                if (context.resources.getResourcePackageName(id) != ModuleEntry.LINE_PACKAGE) return
                                val name = context.resources.getResourceEntryName(id)
                                val feature = HomeRules.forLayout(name)
                                val startsAdSurface = HomeRules.isAdSurfaceLayout(name)
                                val regionalAd = HomeRules.isRegionalAdLayout(name)
                                val parent = param.args[1] as ViewGroup?
                                val smartChannel = name == "ad_smartch_base_view"
                                if (feature == null && !startsAdSurface && !regionalAd && !smartChannel) return
                                if (param.args[2] == true && parent != null) {
                                    val start = param.getObjectExtra("cleverlineChildCount") as Int
                                    for (index in start until parent.childCount) {
                                        val child = parent.getChildAt(index)
                                        if (smartChannel) registerSmartChannel(child, parent)
                                        else mark(child, feature, startsAdSurface, regionalAd)
                                    }
                                } else {
                                    (param.getResult() as? View)?.let {
                                        if (smartChannel) registerSmartChannel(it, parent)
                                        else mark(it, feature, startsAdSurface, regionalAd)
                                    }
                                }
                            } catch (error: Throwable) {
                                ModuleEntry.log(
                                    "Home layout skipped: " + error.javaClass.getSimpleName()
                                )
                            }
                        }
                    },
                )
                Hooks.findAndHookMethod(
                    View::class.java,
                    "onAttachedToWindow",
                    object : HookCallback() {
                        override fun afterHookedMethod(param: HookCall) {
                            if (settings != null && Looper.myLooper() == Looper.getMainLooper()) {
                                val view = param.thisObject as View
                                updateSafely(view)
                                if (view.context.packageName == ModuleEntry.LINE_PACKAGE &&
                                    ((mainTabId != 0 && view.id == mainTabId) || startsAdSurface(view))) {
                                    observeRoot(view.rootView)
                                }
                                if (view is ViewGroup && isSmartChannel(view)) {
                                    updateSmartChannelHeight(view, hasAdSurfaceAncestor(view))
                                }
                            }
                        }
                    },
                )
                Hooks.findAndHookMethod(
                    View::class.java,
                    "setLayoutParams",
                    ViewGroup.LayoutParams::class.java,
                    object : HookCallback() {
                        override fun beforeHookedMethod(param: HookCall) {
                            if (
                                (settings == null ||
                                    internalChange ||
                                    Looper.myLooper() != Looper.getMainLooper())
                            )
                                return
                            try {
                                val view = param.thisObject as View
                                val size = param.args[0] as? ViewGroup.LayoutParams ?: return
                                if (!active(view)) {
                                    val state = hidden[view] ?: return
                                    state.recordRequestedSize(size.width, size.height)
                                    updateSafely(view)
                                    return
                                }
                                val state = hiddenState(view)
                                // Capture LINE's intended dimensions before the setter requests
                                // layout; collapsed values must never become the restore baseline.
                                state.recordRequestedSize(size.width, size.height)
                                size.width = 0
                                size.height = 0
                            } catch (error: Throwable) {
                                ModuleEntry.log(
                                    "Home size guard skipped: " + error.javaClass.getSimpleName()
                                )
                            }
                        }
                    },
                )
                Hooks.findAndHookMethod(
                    View::class.java,
                    "setVisibility",
                    Int::class.javaPrimitiveType,
                    object : HookCallback() {
                        override fun beforeHookedMethod(param: HookCall) {
                            if (
                                (settings == null ||
                                    internalChange ||
                                    Looper.myLooper() != Looper.getMainLooper())
                            )
                                return
                            try {
                                val view = param.thisObject as View
                                if (active(view)) {
                                    hiddenState(view).visibility = param.args[0] as Int
                                    param.args[0] = View.GONE
                                } else if (hidden.containsKey(view)) {
                                    updateSafely(view)
                                }
                            } catch (error: Throwable) {
                                ModuleEntry.log(
                                    "Home visibility guard skipped: " +
                                        error.javaClass.getSimpleName()
                                )
                            }
                        }
                    },
                )
                ModuleEntry.log("Home view hooks registered; feature switches default to off")
            }
        } catch (error: Throwable) {
            ModuleEntry.log("Home hooks unavailable: " + error.javaClass.getSimpleName())
        }
    }

    private fun initialize(host: Context) {
        if (settings != null || identityRejected) return
        try {
            val verifiedVersion = LineIdentity.verify(host)
            val hostSettings = CleverLineSettings(host.applicationContext ?: host)
            mainTabId = host.resources.getIdentifier("bnb_chat", "id", ModuleEntry.LINE_PACKAGE)
            smartChannelType = runCatching {
                val layout = host.resources.getIdentifier("ad_smartch_base_view", "layout", ModuleEntry.LINE_PACKAGE)
                host.resources.getLayout(layout).use { xml ->
                    var event = xml.eventType
                    while (event != XmlPullParser.START_TAG && event != XmlPullParser.END_DOCUMENT) event = xml.next()
                    check(event == XmlPullParser.START_TAG)
                    val name = requireNotNull(if (xml.name == "view") xml.getAttributeValue(null, "class") else xml.name)
                    if (!name.contains('.') || name.startsWith("android.") || name.startsWith("androidx.")) null
                    else host.classLoader.loadClass(name).asSubclass(ViewGroup::class.java)
                }
            }.onFailure {
                ModuleEntry.log("Smart Channel layout class unavailable: ${it.javaClass.simpleName}")
            }.getOrNull()
            settings = hostSettings
            SemanticRuntime.onReady("homeAdViews", "home-ad-views") { contract ->
                val bases = listOf(contract.type("legacy"), contract.type("modern"))
                check(bases.all { ViewGroup::class.java.isAssignableFrom(it) })
                Handler(Looper.getMainLooper()).post {
                    nativeAdBases = bases
                    adClasses.clear()
                    refresh()
                }
            }
            LypCleaner.install(verifiedVersion, hostSettings)
            HomeFlexAdCleaner.install(host, verifiedVersion, hostSettings)
        } catch (error: Throwable) {
            identityRejected = true
            ModuleEntry.log("Home host verification failed: " + error.javaClass.getSimpleName())
        }
    }

    private fun observeRoot(root: View) {
        if (roots.put(root, true) == null) {
            root.viewTreeObserver.addOnPreDrawListener { !sweep(root) }
            root.post { sweep(root) }
        }
    }

    private fun registerSmartChannel(view: View, parent: ViewGroup?) {
        if (view !is ViewGroup) return
        smartChannels[view] = true
        updateSmartChannelHeight(view, parent != null && (startsAdSurface(parent) || hasAdSurfaceAncestor(parent)))
    }

    private fun isSmartChannel(view: ViewGroup): Boolean =
        smartChannels.containsKey(view) || smartChannelType?.isInstance(view) == true

    private fun mark(view: View, feature: HomeFeature?, startsAdSurface: Boolean, regionalAd: Boolean) {
        if (startsAdSurface) adSurfaceRoots[view] = true
        if (regionalAd) regionalAdRoots[view] = true
        if (feature != null) layoutTargets[view] = feature
        if (feature != null || regionalAd) updateSafely(view)
    }

    fun refresh() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            Handler(Looper.getMainLooper()).post { refresh() }
            return
        }
        LypCleaner.refresh()
        HomeFlexAdCleaner.refresh()
        hidden.keys.toList().forEach { updateSafely(it) }
        layoutTargets.keys.toList().forEach { updateSafely(it) }
        smartChannelMinimumHeights.keys.toList().forEach { updateSmartChannelHeight(it, hasAdSurfaceAncestor(it)) }
        roots.keys.toList().forEach { sweep(it) }
    }

    private fun idRule(view: View): IdRule {
        val id = view.id
        if (id <= 0 || view.context.packageName != ModuleEntry.LINE_PACKAGE) return noIdRule
        return idRules.getOrPut(id) {
            val resources = view.resources
            try {
                if (resources.getResourcePackageName(id) != ModuleEntry.LINE_PACKAGE) return@getOrPut noIdRule
                val name = resources.getResourceEntryName(id)
                IdRule(HomeRules.forId(name), HomeRules.isAdSurfaceId(name), HomeRules.isRegionalAdId(name))
            } catch (_: Resources.NotFoundException) {
                return noIdRule
            }
        }
    }

    private fun startsAdSurface(view: View): Boolean =
        adSurfaceRoots.containsKey(view) || idRule(view).startsAdSurface

    private fun hasAdSurfaceAncestor(view: View): Boolean {
        var ancestor = view.parent as? View
        while (ancestor != null) {
            if (startsAdSurface(ancestor)) return true
            ancestor = ancestor.parent as? View
        }
        return false
    }

    private fun active(view: View, withinAdSurface: Boolean? = null): Boolean {
        val hostSettings = settings ?: return false
        if (!hostSettings.isEnabled) return false
        val id = idRule(view)
        val feature = layoutTargets[view] ?: id.feature
        if (feature != null) return hostSettings.isActive(feature)
        if (withinAdSurface == false || !hostSettings.isActive(HomeFeature.HIDE_ADVERTISEMENTS)) return false
        val adView = isSmartChannelAdChild(view) || id.isRegionalAd || regionalAdRoots.containsKey(view) ||
            adClasses.getOrPut(view.javaClass) {
                nativeAdBases.any { it.isInstance(view) } ||
                    generateSequence<Class<*>>(view.javaClass) { it.superclass }
                        .any { HomeRules.isGoogleNativeAdView(it.name) }
            }
        return adView && (withinAdSurface ?: hasAdSurfaceAncestor(view))
    }

    private fun sweep(root: View, withinAdSurface: Boolean = false): Boolean {
        var changed = updateSafely(root, withinAdSurface)
        val childrenWithinAdSurface = withinAdSurface || startsAdSurface(root)
        if (root is ViewGroup && isSmartChannel(root)) {
            changed = updateSmartChannelHeight(root, childrenWithinAdSurface) || changed
        }
        if (root.visibility != View.VISIBLE) return changed
        if (root is ViewGroup) {
            for (index in 0 until root.childCount) {
                changed = sweep(root.getChildAt(index), childrenWithinAdSurface) || changed
            }
        }
        return changed
    }

    private fun isSmartChannelAdChild(view: View): Boolean {
        val parent = view.parent as? ViewGroup ?: return false
        return isSmartChannel(parent) && isSmartChannelNonContent(view)
    }

    private fun isSmartChannelNonContent(view: View): Boolean =
        HomeRules.isSmartChannelAdTag(view.tag) || HomeRules.isSmartChannelPlaceholderTag(view.tag) ||
            containsAdSlot(view)

    private fun containsAdSlot(view: View): Boolean {
        if ((layoutTargets[view] ?: idRule(view).feature) == HomeFeature.HIDE_ADVERTISEMENTS) return true
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                if (containsAdSlot(view.getChildAt(index))) return true
            }
        }
        return false
    }

    private fun updateSmartChannelHeight(root: ViewGroup, withinAdSurface: Boolean): Boolean {
        if (withinAdSurface && settings?.isActive(HomeFeature.HIDE_ADVERTISEMENTS) == true &&
            (0 until root.childCount).none { index ->
                val child = root.getChildAt(index)
                (hidden[child]?.visibility ?: child.visibility) != View.GONE && !isSmartChannelNonContent(child)
            }
        ) {
            if (root.minimumHeight == 0) return false
            val firstCollapse = smartChannelMinimumHeights.putIfAbsent(root, root.minimumHeight) == null
            root.minimumHeight = 0
            if (firstCollapse) ModuleEntry.log("Chat Smart Channel minimum collapsed before content")
            return true
        }
        val original = smartChannelMinimumHeights.remove(root) ?: return false
        if (root.minimumHeight == original) return false
        root.minimumHeight = original
        return true
    }

    private fun updateSafely(view: View, withinAdSurface: Boolean? = null): Boolean {
        try {
            return update(view, withinAdSurface)
        } catch (error: Throwable) {
            ModuleEntry.log("Home view skipped: " + error.javaClass.getSimpleName())
            return false
        }
    }

    private fun update(view: View, withinAdSurface: Boolean?): Boolean {
        if (settings == null || internalChange) return false
        if (!active(view, withinAdSurface)) {
            val state = hidden[view] ?: return false
            internalChange = true
            try {
                val params = view.layoutParams
                if (params != null && state.hasSize) {
                    params.width = state.width
                    params.height = state.height
                    view.layoutParams = params
                }
                view.visibility = state.visibility
                hidden.remove(view)
            } finally {
                internalChange = false
            }
            return true
        }
        val state = hiddenState(view)
        var changed = false
        internalChange = true
        try {
            val params = view.layoutParams
            if (params != null) {
                state.recordObservedSize(params.width, params.height)
                if (params.width != 0 || params.height != 0) {
                    params.width = 0
                    params.height = 0
                    view.layoutParams = params
                    changed = true
                }
            }
            if (view.visibility != View.GONE) {
                view.visibility = View.GONE
                changed = true
            }
        } finally {
            internalChange = false
        }
        return changed
    }

    private fun hiddenState(view: View): HiddenState =
        hidden.getOrPut(view) { HiddenState(view.visibility) }

    class HiddenState(var visibility: Int) {
        var width: Int = 0
        var height: Int = 0
        var hasSize: Boolean = false

        fun recordRequestedSize(width: Int, height: Int) {
            this.width = width
            this.height = height
            hasSize = true
        }

        fun recordObservedSize(width: Int, height: Int) {
            if (!hasSize) {
                recordRequestedSize(width, height)
            } else {
                // Native code sometimes mutates an existing LayoutParams directly.
                // Zeroes here may be ours; only the setter can prove a requested zero.
                if (width != 0) this.width = width
                if (height != 0) this.height = height
            }
        }
    }
}
