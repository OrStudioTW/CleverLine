package tw.orstudio.cleverline

import java.lang.reflect.Constructor

object ComposeBadgeFactory {

    @Throws(ReflectiveOperationException::class)
    fun create(
        badge: Constructor<*>?,
        pair: Constructor<*>?,
        icon: Int,
        background: Long,
        tag: String?,
    ): Any? {
        val iconPair = pair!!.newInstance(icon, emptySet<Any>())
        return badge!!.newInstance(listOf(iconPair), null, null, null, background, null, tag, 0)
    }
}
