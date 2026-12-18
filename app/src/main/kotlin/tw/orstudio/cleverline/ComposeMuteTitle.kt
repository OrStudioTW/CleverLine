package tw.orstudio.cleverline

import android.content.Context
import android.os.Looper

internal object ComposeMuteTitle {
    const val TAG = "cleverline.local_mute"
    private data class Row(val chat: String, val notificationOn: Boolean?)

    fun decorate(original: List<*>, tag: (Any?) -> String?, icon: () -> Any): List<*> {
        if (original.any { tag(it) == "mute" || tag(it) == TAG }) return original
        val position = original.indexOfFirst { tag(it) == "draft" || tag(it) == "scheduled_message" }
        return original.toMutableList().apply { add(if (position < 0) size else position, icon()) }
    }

    fun install(
        host: Context, binding: HostContract, settings: ChatPrivacySettings,
        observe: (Any?) -> Unit, color: (Any?) -> Long,
    ) {
        val title = binding.method("title")
        val content = binding.method("titleContent")
        val chatId = binding.field("chatId")
        val native = requireNotNull(binding.field("nativeMute").get(null))
        val image = binding.field("titleImage")
        val tag = binding.field("titleTag")
        val resource = host.resources.getIdentifier("chatlist_text_badge_mute", "drawable", ModuleEntry.LINE_PACKAGE)
        check(resource != 0 && image.getInt(native) == resource && tag.get(native) == "mute")
        check(title.parameterTypes.size == 8 && title.parameterTypes[0] == chatId.declaringClass)
        val composerIndex = content.parameterTypes.size - 2
        val iconsIndex = composerIndex - 4
        check(content.parameterTypes.size in 10..11 && content.parameterTypes[iconsIndex] == List::class.java &&
            content.parameterTypes[composerIndex] == title.parameterTypes[5])
        val constructor = native.javaClass.getConstructor(
            Int::class.javaPrimitiveType, Set::class.java, Long::class.javaPrimitiveType,
            Boolean::class.javaPrimitiveType, Float::class.javaPrimitiveType, Float::class.javaPrimitiveType,
            String::class.java,
        )
        val current = ThreadLocal<Row?>()
        Hooks.transaction {
            Hooks.hookMethod(title, object : HookCallback() {
                override fun beforeHookedMethod(param: HookCall) {
                    param.setObjectExtra(TAG, current.get())
                    current.remove()
                    if (Looper.myLooper() != Looper.getMainLooper()) return
                    val model = param.args[0] ?: return
                    val chat = chatId.get(model) as? String ?: return
                    if (!ChatPrivacySettings.isSupportedChatId(chat)) return
                    current.set(Row(chat, NativeMuteState.read(binding, model, chat)))
                    param.args[6] = (param.args[6] as Int and 14.inv()) or 4
                }

                override fun afterHookedMethod(param: HookCall) {
                    param.restoreExtra(TAG, current)
                }
            })
            Hooks.hookMethod(content, object : HookCallback() {
                override fun beforeHookedMethod(param: HookCall) {
                    val row = current.get() ?: return
                    val composer = param.args[composerIndex]
                    observe(composer)
                    if (!NativeMuteState.colored(row.notificationOn, settings.mutesLocally(row.chat), LocalChatMute.isAvailable)) return
                    val icons = param.args[iconsIndex] as? List<*> ?: return
                    param.args[iconsIndex] = decorate(icons, { tag.get(it) as? String }) {
                        constructor.newInstance(resource, emptySet<Any>(), color(composer), false, 0f, 2f, TAG)
                    }
                }
            })
        }
    }
}
