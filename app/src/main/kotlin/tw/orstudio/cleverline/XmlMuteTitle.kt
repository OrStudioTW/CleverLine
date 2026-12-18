package tw.orstudio.cleverline

import android.content.res.ColorStateList
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import java.util.WeakHashMap

internal class XmlMuteTitle(private val settings: ChatPrivacySettings) {
    private class Slot(val chat: String, val tint: ColorStateList?, val description: CharSequence?) {
        var colored = false
    }

    private val slots = WeakHashMap<ImageView, Slot>()

    fun bind(root: ViewGroup, chat: String?, notificationOn: Boolean?) {
        val id = root.resources.getIdentifier("notification_off", "id", ModuleEntry.LINE_PACKAGE)
        if (id == 0) return
        val icon = root.findViewById<View>(id) as? ImageView ?: return
        val previous = slots.remove(icon)
        if (previous?.colored == true) {
            icon.imageTintList = previous.tint
            icon.contentDescription = previous.description
            if (notificationOn == true) icon.visibility = View.GONE
        }
        if (notificationOn != true || chat == null || icon.visibility != View.GONE) return
        val slot = Slot(chat, icon.imageTintList, icon.contentDescription)
        slots[icon] = slot
        refresh(icon, slot)
    }

    fun refreshAll() {
        slots.forEach { (icon, slot) -> refresh(icon, slot) }
    }

    private fun refresh(icon: ImageView, slot: Slot) {
        val colored = settings.mutesLocally(slot.chat) && LocalChatMute.isAvailable
        if (colored == slot.colored) return
        if (colored) {
            val green = icon.resources.getIdentifier("primaryFill", "color", ModuleEntry.LINE_PACKAGE)
            if (green == 0 || icon.visibility != View.GONE) return
            icon.imageTintList = ColorStateList.valueOf(icon.context.getColor(green))
            icon.contentDescription = "本機靜音"
            icon.visibility = View.VISIBLE
        } else {
            icon.imageTintList = slot.tint
            icon.contentDescription = slot.description
            icon.visibility = View.GONE
        }
        slot.colored = colored
    }
}
