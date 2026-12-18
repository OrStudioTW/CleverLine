package tw.orstudio.cleverline

import android.app.Notification
import android.app.NotificationManager
import android.os.SystemClock

internal class MessageNoticePolicy {
    private var pending: String? = null
    private var postedAt = 0L
    private var mixedUntil = -1L

    fun owner(shortcut: String?, extra: String?, square: Boolean): String? {
        if (square || !ChatPrivacySettings.isSupportedChatId(shortcut)) return null
        return shortcut.takeIf { extra == null || extra == shortcut }
    }

    @Synchronized
    fun suppress(
        chat: String?, summary: Boolean, recognized: Boolean, muted: Boolean, now: Long,
        isolated: () -> Boolean,
    ): Boolean {
        val previous = pending
        pending = null
        if (!recognized || !muted || !ChatPrivacySettings.isSupportedChatId(chat)) {
            if (!summary) mixedUntil = now + 1500
            return false
        }
        val key = PrivacyKeys.hash(requireNotNull(chat))
        if (summary) return previous == key && now > mixedUntil && now - postedAt in 0..1500 && isolated()
        pending = key
        postedAt = now
        return true
    }
}

internal object LocalChatMute {
    private const val CHANNEL = "${ModuleEntry.LINE_PACKAGE}.notification.NewMessages"
    private const val GROUP = "NOTIFICATION_GROUP_MESSAGE"
    private val policy = MessageNoticePolicy()
    @Volatile var isAvailable = false
        private set

    private fun owner(notice: Notification) = policy.owner(
        notice.shortcutId, notice.extras.getString("line.chat.id"),
        notice.extras.getBoolean("line.square.notification", false),
    )

    fun install(settings: ChatPrivacySettings) {
        if (isAvailable) return
        runCatching {
            val callback = object : HookCallback() {
                override fun beforeHookedMethod(param: HookCall) {
                    if (!isAvailable) return
                    val manager = param.thisObject as? NotificationManager ?: return
                    val notice = param.args.lastOrNull() as? Notification ?: return
                    if (notice.channelId != CHANNEL && notice.group != GROUP) return
                    val summary = notice.flags and Notification.FLAG_GROUP_SUMMARY != 0
                    val chat = owner(notice)
                    val recognized = notice.channelId == CHANNEL && notice.category == Notification.CATEGORY_MESSAGE &&
                        notice.group == GROUP && notice.flags and Notification.FLAG_FOREGROUND_SERVICE == 0 &&
                        (!summary || (notice.extras.getString(Notification.EXTRA_TEMPLATE) == Notification.BigTextStyle::class.java.name &&
                            !notice.extras.containsKey(Notification.EXTRA_TEXT_LINES)))
                    val muted = settings.mutesLocally(chat)
                    val suppressed = policy.suppress(chat, summary, recognized, muted, SystemClock.elapsedRealtime()) {
                        manager.activeNotifications.none { active ->
                            val other = active.notification
                            other.group == GROUP && (other.channelId != CHANNEL || owner(other) != chat)
                        }
                    }
                    if (suppressed) param.setResult(null)
                    if (muted) ModuleEntry.log("Local mute summary=$summary suppressed=$suppressed")
                }
            }
            Hooks.transaction {
                val manager = NotificationManager::class.java
                val id = Int::class.javaPrimitiveType!!
                Hooks.hookMethod(manager.getDeclaredMethod("notify", id, Notification::class.java), callback)
                Hooks.hookMethod(manager.getDeclaredMethod("notify", String::class.java, id, Notification::class.java), callback)
            }
            isAvailable = true
            ModuleEntry.log("Local mute ready")
        }.onFailure { ModuleEntry.log("Local mute unavailable: ${it.javaClass.simpleName}") }
    }
}
