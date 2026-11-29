package tw.orstudio.cleverline

import android.content.Context
import java.lang.reflect.Method

/** Local, opt-in prototype for the two pinned message contracts. */
object PremiumMessageHooks {
    private const val WEEK_MILLIS = 7 * 24 * 60 * 60 * 1000

    private data class Profile(
        val config: String, val premiumTime: String,
        val selector: String, val availability: String, val action: String,
        val nativeAvailability: String, val nativeResult: String,
        val message: String, val messageState: String,
        val room: String, val roomType: String, val roomTypeMethod: String,
        val roomMeta: String,
        val entitlementApi: String, val entitlementOwner: String,
        val entitlementMethod: String, val benefit: String,
        val entitlementResult: String, val subscribedResult: String,
    )

    private val line17 = Profile(
        "dc5.u", "j", "xm1.e1\$b0", "xm1.e1\$b0", "ld1.c",
        "xm1.o2", "xm1.o2\$a", "ld1.a", "ld1.a\$a",
        "w81.a", "t81.e", "G", "jq8.o",
        "zf3.b", "bg3.m", "A", "sg3.c", "sg3.i", "sg3.i\$b",
    )
    private val line18 = Profile(
        "ld5.p", "p", "rn1.f1\$b0", "rn1.f1\$b0", "ge1.c",
        "rn1.n2", "rn1.n2\$a", "ge1.a", "ge1.a\$a",
        "s91.a", "p91.e", "D", "fq8.o",
        "hh3.b", "jh3.i", "j", "ai3.c", "ai3.j", "ai3.j\$b",
    )

    fun supports(version: String): Boolean =
        version == "26.17.0/261700167" || version == "26.18.2/261820153"

    fun install(context: Context, version: String) {
        val profile = when (version) {
            "26.17.0/261700167" -> line17
            "26.18.2/261820153" -> line18
            else -> return
        }
        val loader = context.classLoader
        val settings = PremiumMessageSettings(context)
        installUnsend(loader, settings, profile)
        installLocalMembership(loader, settings, profile)
    }

    private fun installLocalMembership(
        loader: ClassLoader, settings: PremiumMessageSettings, profile: Profile,
    ) {
        try {
            val owner = load(loader, profile.entitlementOwner)
            check(load(loader, profile.entitlementApi).isAssignableFrom(owner))
            val query = exactMethod(
                loader, profile.entitlementOwner, profile.entitlementMethod,
                Any::class.java, load(loader, profile.benefit),
                load(loader, "kotlin.coroutines.Continuation"),
            )
            val resultType = load(loader, profile.subscribedResult)
            check(load(loader, profile.entitlementResult).isAssignableFrom(resultType))
            val subscribed = resultType.getDeclaredField("a").apply { isAccessible = true }.get(null)
            check(exactMethod(loader, profile.subscribedResult, "a", Boolean::class.javaPrimitiveType!!)
                .invoke(subscribed) == true)
            val benefitType = load(loader, profile.benefit)
            val unsend = benefitType.getField("PREMIUM_UNSEND").get(null)
            Hooks.hookMethod(query, object : HookCallback() {
                override fun beforeHookedMethod(param: HookCall) {
                    if (!settings.enabled(PremiumMessageFeature.LOCAL_MEMBERSHIP)) return
                    if (param.args.firstOrNull() === unsend &&
                        settings.enabled(PremiumMessageFeature.UNSEND)) param.setResult(subscribed)
                }
            })
            ModuleEntry.log("Premium message prototype: scoped local membership installed")
        } catch (error: Throwable) {
            ModuleEntry.log("Local membership prototype unavailable: ${error.javaClass.simpleName}")
        }
    }

    private fun installUnsend(
        loader: ClassLoader, settings: PremiumMessageSettings, profile: Profile,
    ) {
        try {
            val config = exactMethod(
                loader, profile.config, profile.premiumTime, Int::class.javaPrimitiveType!!,
            )
            val actionArgs = arrayOf(
                load(loader, "android.content.Context"),
                load(loader, profile.room),
                load(loader, profile.message),
                Boolean::class.javaPrimitiveType!!,
            )
            val selector = exactMethod(
                loader, profile.selector, "a", load(loader, profile.action), *actionArgs,
            )
            val availability = exactMethod(
                loader, profile.availability, "b", Boolean::class.javaPrimitiveType!!,
                load(loader, profile.message),
            )
            val nativeAvailability = exactMethod(
                loader, profile.nativeAvailability, "a", load(loader, profile.nativeResult),
                Boolean::class.javaPrimitiveType!!, load(loader, profile.roomType),
                Boolean::class.javaPrimitiveType!!,
            )
            val available = exactMethod(
                loader, profile.nativeResult, "isAvailable", Boolean::class.javaPrimitiveType!!,
            )
            val action = load(loader, profile.action)
            val normal = action.getField("UNSEND_MESSAGE").get(null)
            val premium = action.getField("PREMIUM_UNSEND_MESSAGE").get(null)
            val data = load(loader, profile.message)
            val state = data.getDeclaredField("t").apply { isAccessible = true }
            val chat = data.getDeclaredField("q").apply { isAccessible = true }
            val premiumFlag = load(loader, profile.messageState)
                .getDeclaredField("d").apply { isAccessible = true }
            val chatType = exactMethod(
                loader, profile.room, profile.roomTypeMethod, load(loader, profile.roomType),
            )
            val chatMessage = exactMethod(
                loader, profile.room, "j0", load(loader, profile.roomMeta),
            )
            val special = exactMethod(
                loader, profile.roomMeta, "b0", Boolean::class.javaPrimitiveType!!,
            )

            Hooks.transaction {
                Hooks.hookMethod(config, object : HookCallback() {
                    override fun afterHookedMethod(param: HookCall) {
                        if (!param.hasThrowable() && settings.enabled(PremiumMessageFeature.UNSEND)) {
                            val original = param.getResult() as? Int ?: return
                            if (original < WEEK_MILLIS) param.setResult(WEEK_MILLIS)
                        }
                    }
                })
                Hooks.hookMethod(availability, object : HookCallback() {
                    override fun afterHookedMethod(param: HookCall) {
                        if (param.hasThrowable() || param.getResult() != false ||
                            !settings.enabled(PremiumMessageFeature.UNSEND)) return
                        val item = param.args.firstOrNull() ?: return
                        val flags = state.get(item) ?: return
                        if (premiumFlag.getBoolean(flags)) return
                        val room = chat.get(item) ?: return
                        val type = chatType.invoke(room) ?: return
                        val meta = chatMessage.invoke(room)
                        val isSpecial = meta != null && special.invoke(meta) == true
                        val eligibility = nativeAvailability.invoke(null, true, type, isSpecial)
                        if (available.invoke(eligibility) == true) param.setResult(true)
                    }
                })
                Hooks.hookMethod(selector, object : HookCallback() {
                    override fun afterHookedMethod(param: HookCall) {
                        if (!param.hasThrowable() && param.getResult() === normal &&
                            settings.enabled(PremiumMessageFeature.UNSEND)) {
                            param.setResult(premium)
                        }
                    }
                })
            }
            ModuleEntry.log("Premium message prototype: unsend hooks installed")
        } catch (error: Throwable) {
            ModuleEntry.log("Premium unsend prototype unavailable: ${error.javaClass.simpleName}")
        }
    }

    private fun load(loader: ClassLoader, name: String): Class<*> = Class.forName(name, false, loader)

    private fun exactMethod(
        loader: ClassLoader, owner: String, name: String, result: Class<*>,
        vararg parameters: Class<*>,
    ): Method = load(loader, owner).getDeclaredMethod(name, *parameters).apply {
        check(returnType == result) { "Unexpected LINE method contract" }
        isAccessible = true
    }
}
