package tw.orstudio.cleverline

import org.junit.Assert.*
import org.junit.Test

class ConstraintAnchorTest {

    open class Obfuscated {

        @JvmField var arbitraryName: Int = 123

        @JvmField var other: Int = -1
    }

    class Inherited : Obfuscated() {

        @JvmField var extra: Int = 0
    }

    class StaticValue : Obfuscated() {
        companion object {

            @JvmField var constant: Int = 123
        }
    }

    class Duplicate : Obfuscated() {

        @JvmField var ambiguous: Int = 123
    }

    class Hidden {

        private val inaccessible: Int = 123

        @JvmField val fixed: Int = 123

        @JvmField var writable: Int = -1
    }

    @Test
    @Throws(Exception::class)
    fun findsUnknownFieldName() {
        assertEquals("arbitraryName", ConstraintAnchor.find(Obfuscated(), 123)!!.getName())
    }

    @Test
    @Throws(Exception::class)
    fun includesInheritedFields() {
        assertEquals("arbitraryName", ConstraintAnchor.find(Inherited(), 123)!!.getName())
    }

    @Test
    @Throws(Exception::class)
    fun ignoresStaticFields() {
        assertEquals("arbitraryName", ConstraintAnchor.find(StaticValue(), 123)!!.getName())
    }

    @Test
    @Throws(Exception::class)
    fun allowsChangingAndRestoringResolvedField() {
        val params = Obfuscated()
        val field = ConstraintAnchor.find(params, 123)
        field!!.setInt(params, 456)
        assertEquals(456, params.arbitraryName.toLong())
        field!!.setInt(params, 123)
        assertEquals(-1, params.other.toLong())
        assertEquals(123, params.arbitraryName.toLong())
    }

    @Test
    fun rejectsAmbiguity() {
        assertThrows<IllegalStateException>(
            IllegalStateException::class.java,
            { ConstraintAnchor.find(Duplicate(), 123) },
        )
    }

    @Test
    fun rejectsMissingAnchor() {
        assertThrows<IllegalStateException>(
            IllegalStateException::class.java,
            { ConstraintAnchor.find(Obfuscated(), 456) },
        )
    }

    @Test
    fun rejectsParentOrUnresolvedId() {
        assertThrows<IllegalArgumentException>(
            IllegalArgumentException::class.java,
            { ConstraintAnchor.find(Obfuscated(), 0) },
        )
        assertThrows<IllegalArgumentException>(
            IllegalArgumentException::class.java,
            { ConstraintAnchor.find(Obfuscated(), -1) },
        )
    }

    @Test
    fun ignoresPrivateAndFinalFields() {
        assertThrows<IllegalStateException>(
            IllegalStateException::class.java,
            { ConstraintAnchor.find(Hidden(), 123) },
        )
    }
}
