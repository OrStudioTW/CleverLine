package tw.orstudio.cleverline

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.res.Resources
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import java.util.ArrayList
import java.util.HashMap
import java.util.WeakHashMap

object HomeCleaner {
    private val MAIN_ACTIVITY: String = "jp.naver.line.android.activity.main.MainActivity"
    private val layoutTargets: WeakHashMap<View?, HomeFeature?> = WeakHashMap<View?, HomeFeature?>()
    private val hidden: WeakHashMap<View?, HiddenState?> = WeakHashMap<View?, HiddenState?>()
    private val roots: WeakHashMap<View?, Boolean?> = WeakHashMap<View?, Boolean?>()
    private val idTargets: MutableMap<Int?, HomeFeature?> = HashMap<Int?, HomeFeature?>()
    private val internalChange: ThreadLocal<Boolean?>? =
        ThreadLocal.withInitial<Boolean?>({ false })
    private var settings: CleverLineSettings? = null
    private var identityRejected: Boolean = false

    fun install(loader: ClassLoader?) {
        try {
            Hooks.transaction {
                Hooks.findAndHookMethod(
                    Application::class.java,
                    "attach",
                    Context::class.java,
                    object : HookCallback() {
                        override fun afterHookedMethod(param: HookCall) {
                            initialize(param.args[0] as Context?)
                        }
                    },
                )
                Hooks.findAndHookMethod(
                    MAIN_ACTIVITY,
                    loader,
                    "onResume",
                    object : HookCallback() {
                        override fun afterHookedMethod(param: HookCall) {
                            if (param.hasThrowable()) return
                            val activity = param.thisObject as Activity?
                            initialize(activity)
                            if (settings == null) return
                            val root = activity!!.getWindow()!!.getDecorView()
                            if (!roots.containsKey(root)) {
                                roots.put(root, true)
                                root
                                    .getViewTreeObserver()!!
                                    .addOnPreDrawListener({
                                        // Enforce new/rebound targets before a frame is presented,
                                        // rather than collapse them after every completed layout.
                                        !sweep(root)
                                    })
                            }
                            root.post({ sweep(root) })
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
                            val parent = param.args[1] as ViewGroup?
                            param.setObjectExtra(
                                "cleverlineChildCount",
                                if (parent == null) 0 else parent.getChildCount(),
                            )
                        }

                        override fun afterHookedMethod(param: HookCall) {
                            if (
                                (param.hasThrowable() ||
                                    settings == null ||
                                    Looper.myLooper() != Looper.getMainLooper())
                            )
                                return
                            try {
                                val inflater = param.thisObject as LayoutInflater
                                if (
                                    ModuleEntry.LINE_PACKAGE !=
                                        inflater.getContext()!!.getPackageName()
                                )
                                    return
                                val name =
                                    inflater
                                        .getContext()!!
                                        .getResources()!!
                                        .getResourceEntryName(param.args[0] as Int)
                                val feature = HomeRules.forLayout(name)
                                if (feature == null) return
                                val parent = param.args[1] as ViewGroup?
                                if (param.args[2] as Boolean && parent != null) {
                                    val start = param.getObjectExtra("cleverlineChildCount") as Int
                                    for (i in start until parent.getChildCount()) mark(
                                        parent.getChildAt(i),
                                        feature,
                                    )
                                } else if (param.getResult() is View) {
                                    mark(param.getResult() as View?, feature)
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
                                updateSafely(param.thisObject as View?)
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
                                    internalChange!!.get()!! ||
                                    Looper.myLooper() != Looper.getMainLooper())
                            )
                                return
                            try {
                                val view = param.thisObject as View?
                                val size = param.args[0] as? ViewGroup.LayoutParams ?: return
                                if (!active(view)) return
                                val state = hiddenState(view)
                                // Capture LINE's intended dimensions before the setter requests
                                // layout; collapsed values must never become the restore baseline.
                                state!!.recordRequestedSize(size.width, size.height)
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
                                    internalChange!!.get()!! ||
                                    Looper.myLooper() != Looper.getMainLooper())
                            )
                                return
                            try {
                                val view = param.thisObject as View?
                                if (active(view)) {
                                    hiddenState(view)!!.visibility = param.args[0] as Int
                                    param.args[0] = View.GONE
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

    private fun initialize(host: Context?) {
        if (settings != null || identityRejected) return
        try {
            val verifiedVersion = LineIdentity.verify(host)
            val app = host!!.getApplicationContext()
            settings = CleverLineSettings(if (app == null) host else app)
            LypCleaner.install(host.getClassLoader(), verifiedVersion, settings)
        } catch (error: Throwable) {
            identityRejected = true
            ModuleEntry.log("Home host verification failed: " + error.javaClass.getSimpleName())
        }
    }

    fun mark(view: View?, feature: HomeFeature?) {
        layoutTargets.put(view, feature)
        updateSafely(view)
    }

    fun refresh() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            Handler(Looper.getMainLooper()).post(Runnable({ refresh() }))
            return
        }
        LypCleaner.refresh()
        for (view in ArrayList<View?>(hidden.keys)) if (view != null) updateSafely(view)
        for (view in ArrayList<View?>(layoutTargets.keys)) if (view != null) updateSafely(view)
        for (root in ArrayList<View?>(roots.keys)) if (root != null) sweep(root)
    }

    private fun feature(view: View?): HomeFeature? {
        val layoutFeature = layoutTargets.get(view)
        if (layoutFeature != null) return layoutFeature
        val id = view!!.getId()
        if (id <= 0 || ModuleEntry.LINE_PACKAGE != view.getContext()!!.getPackageName()) return null
        if (idTargets.containsKey(id)) return idTargets.get(id)
        try {
            val resources = view.getResources()
            if (ModuleEntry.LINE_PACKAGE != resources!!.getResourcePackageName(id)) return null
            val result = HomeRules.forId(resources.getResourceEntryName(id))
            idTargets.put(id, result)
            return result
        } catch (ignored: Resources.NotFoundException) {
            return null
        }
    }

    private fun active(view: View?): Boolean {
        val feature = feature(view)
        return settings != null && feature != null && settings!!.isActive(feature)
    }

    private fun sweep(root: View?): Boolean {
        var changed = updateSafely(root)
        if (root!!.getVisibility() != View.VISIBLE) return changed
        if (root is ViewGroup) {
            for (i in 0 until root.getChildCount()) changed = changed or sweep(root.getChildAt(i))
        }
        return changed
    }

    private fun updateSafely(view: View?): Boolean {
        try {
            return update(view)
        } catch (error: Throwable) {
            ModuleEntry.log("Home view skipped: " + error.javaClass.getSimpleName())
            return false
        }
    }

    private fun update(view: View?): Boolean {
        if (settings == null || internalChange!!.get()!!) return false
        var state = hidden.get(view)
        if (!active(view)) {
            if (state != null) {
                internalChange.set(true)
                try {
                    val params = view!!.getLayoutParams()
                    if (params != null && state.hasSize) {
                        params.width = state.width
                        params.height = state.height
                        view.setLayoutParams(params)
                    }
                    view.setVisibility(state.visibility)
                    hidden.remove(view)
                } finally {
                    internalChange.set(false)
                }
            }
            return state != null
        }
        state = hiddenState(view)
        var changed = false
        internalChange.set(true)
        try {
            val params = view!!.getLayoutParams()
            if (params != null) {
                state!!.recordObservedSize(params.width, params.height)
                if (params.width != 0 || params.height != 0) {
                    params.width = 0
                    params.height = 0
                    view.setLayoutParams(params)
                    changed = true
                }
            }
            if (view.getVisibility() != View.GONE) {
                view.setVisibility(View.GONE)
                changed = true
            }
        } finally {
            internalChange.set(false)
        }
        return changed
    }

    private fun hiddenState(view: View?): HiddenState? {
        var state = hidden.get(view)
        if (state == null) {
            state = HiddenState(view!!.getVisibility())
            hidden.put(view, state)
        }
        return state
    }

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
