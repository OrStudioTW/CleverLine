package tw.orstudio.cleverline

import org.junit.Assert.*
import org.junit.Test

class ReadTransportResolverTest {
    class Single {
        fun renamed(sequence: Int, chat: String, message: String) {}

        fun unrelated(sequence: Int, chat: String) {}
    }

    class Ambiguous {
        fun first(sequence: Int, chat: String, message: String) {}

        fun second(sequence: Int, chat: String, message: String) {}
    }

    class Wrong {
        fun result(sequence: Int, chat: String, message: String): Int = sequence

        private fun hidden(sequence: Int, chat: String, message: String) {}

        companion object {
            @JvmStatic fun staticCall(sequence: Int, chat: String, message: String) {}
        }
    }

    @Test
    fun nameChangesDoNotAffectUniqueSignature() {
        assertEquals("renamed", ReadTransportResolver.uniqueMethod(Single::class.java).name)
    }

    @Test
    fun ambiguousAndInvalidContractsAreRejected() {
        assertThrows(IllegalStateException::class.java) {
            ReadTransportResolver.uniqueMethod(Ambiguous::class.java)
        }
        assertThrows(IllegalStateException::class.java) {
            ReadTransportResolver.uniqueMethod(Wrong::class.java)
        }
    }

    @Test
    fun fullBuildIsRequiredForStructuralAdapters() {
        assertEquals("26.17.0", HostBuild.knownVersion("26.17.0/261700167"))
        assertEquals("26.7.0", HostBuild.knownVersion("26.7.0/260700162"))
        assertNull(HostBuild.knownVersion("26.17.0/261700168"))
        assertNull(HostBuild.knownVersion("26.17.0"))
    }

    @Test
    fun cacheIsIsolatedByBuildSignerAndAllSources() {
        val original =
            ReadTransportResolver.sourceToken("build:signer", listOf("base:1:2", "split:3:4"))
        assertNotEquals(
            original,
            ReadTransportResolver.sourceToken("other:signer", listOf("base:1:2", "split:3:4")),
        )
        assertNotEquals(
            original,
            ReadTransportResolver.sourceToken("build:other", listOf("base:1:2", "split:3:4")),
        )
        assertNotEquals(
            original,
            ReadTransportResolver.sourceToken("build:signer", listOf("base:1:2")),
        )
        assertNotEquals(
            original,
            ReadTransportResolver.sourceToken("build:signer", listOf("base:1:2", "split:3:5")),
        )
    }
}
