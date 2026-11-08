package tw.orstudio.cleverline

import java.util.AbstractList
import java.util.ArrayList
import java.util.function.Predicate

class ComposeBadgeList(
    val chatId: String?,
    original: List<*>?,
    isOwned: Predicate<Any?>?,
    read: Any?,
    recall: Any?,
) : AbstractList<Any?>() {
    private val items: List<Any?>?

    init {
        if (!ChatPrivacySettings.isSupportedChatId(chatId))
            throw IllegalArgumentException("Unsupported chat")
        val copy = ArrayList<Any?>()
        for (value in original!!) if (!isOwned!!.test(value)) copy.add(value)
        copy.add(read)
        copy.add(recall)
        items = copy.toList()
    }

    public override fun get(index: Int): Any? {
        return items!!.get(index)
    }

    override val size: Int
        get() = items!!.size
}
