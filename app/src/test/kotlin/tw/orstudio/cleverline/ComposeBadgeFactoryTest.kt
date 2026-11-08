package tw.orstudio.cleverline

import org.junit.Assert.*
import org.junit.Test

class ComposeBadgeFactoryTest {

    @Test
    @Throws(Exception::class)
    fun iconThemeKeysAreNonNullAndAllowNativeFallback() {
        val badge = create(7, 0x123400000000L, "cleverline.avoid_read.on")
        val icon = badge!!.icons!!.get(0)
        assertEquals(7, icon!!.first)
        assertNotNull(icon!!.second)
        assertTrue((icon!!.second as Set<*>).isEmpty())
        assertNull(themePainter(icon!!.second as Set<*>?))
        assertEquals(0x123400000000L, badge!!.background)
    }

    @Test
    fun nullPairPayloadReproducesReportedRendererPreconditionFailure() {
        // Kotlin Pair itself accepts null; LINE's downstream theme resolver does not.
        val oldPayload = Pair(7, null)
        assertThrows<NullPointerException>(
            NullPointerException::class.java,
            { themePainter(oldPayload.second as Set<*>?) },
        )
    }

    @Test
    @Throws(Exception::class)
    fun bothStatusKindsAndColorsUseTheSameSafePayload() {
        for (kind in listOf("avoid_read", "prevent_unsend")!!) {
            for (enabled in listOf(true, false)!!) {
                val tag = "cleverline." + kind + (if (enabled) ".on" else ".off")
                val badge = create(9, if (enabled) 1L else 2L, tag)
                assertEquals(tag, badge!!.tag)
                assertEquals(if (enabled) 1L else 2L, badge!!.background)
                assertNull(themePainter(badge!!.icons!!.get(0)!!.second as Set<*>?))
                assertNull(badge!!.count)
                assertNull(badge!!.arrow)
                assertEquals(0, badge!!.defaults.toLong())
            }
        }
    }

    @Throws(Exception::class)
    private fun create(icon: Int, color: Long, tag: String?): Badge? {
        return ComposeBadgeFactory.create(
            Badge::class
                .java!!
                .getConstructor(
                    List::class.java,
                    Pair::class.java,
                    Int::class.javaObjectType,
                    Set::class.java,
                    Long::class.javaPrimitiveType,
                    Set::class.java,
                    String::class.java,
                    Int::class.javaPrimitiveType,
                ),
            Pair::class.java!!.getConstructor(Any::class.java, Any::class.java),
            icon,
            color,
            tag,
        ) as Badge?
    }

    private fun themePainter(keys: Set<*>?): Any? {
        // Verified original theme.i.g first dereferences the set; an empty set has no override.
        keys!!.javaClass
        return if (keys!!.isEmpty()) null else keys!!.iterator()!!.next()
    }

    class Pair(val first: Any?, val second: Any?)

    class Badge(
        val icons: List<Pair?>?,
        val arrow: Pair?,
        val count: Int?,
        countKeys: Set<*>?,
        val background: Long,
        backgroundKeys: Set<*>?,
        val tag: String?,
        val defaults: Int,
    )
}
