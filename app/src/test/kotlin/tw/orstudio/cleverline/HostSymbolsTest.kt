package tw.orstudio.cleverline

import org.junit.Assert.*
import org.junit.Test

class HostSymbolsTest {
    private val identity = "26.18.2/261820153"

    @Test
    fun aliasesRequireTheExactVerifiedBuild() {
        assertEquals("26.17.0", HostBuild.knownVersion(identity))
        assertEquals("is8.a1", HostSymbols.className(identity, "ls8.z0"))
        for (other in listOf(null, "26.17.0/261700167", "26.18.2/261820154", "26.19.0/261900000")) {
            assertEquals("ls8.z0", HostSymbols.className(other, "ls8.z0"))
        }
    }

    @Test
    fun aliasesAreAppliedOnceAndKeepNestedTypeIdentity() {
        // These adjacent names would silently select the wrong type if translated twice.
        assertEquals("x5.i", HostSymbols.className(identity, "x5.h"))
        assertEquals("x5.j", HostSymbols.className(identity, "x5.i"))
        assertEquals("wj8.f\$c", HostSymbols.className(identity, "ak8.f\$c"))
        assertEquals("java.lang.String", HostSymbols.className(identity, "java.lang.String"))
    }

    @Test
    fun aliasLoaderUsesTheHostClassesWithoutDefiningCopies() {
        val requested = mutableListOf<String>()
        val host = object : ClassLoader() {
            override fun loadClass(name: String): Class<*> {
                requested.add(name)
                return String::class.java
            }
        }
        assertSame(String::class.java, HostSymbols.loader(host, "26.7.0/260700162").loadClass("x5.h"))
        assertSame(String::class.java, HostSymbols.loader(host, identity).loadClass("x5.h"))
        assertEquals(listOf("x5.h", "x5.i"), requested)
        assertThrows(IllegalArgumentException::class.java) { HostSymbols.loader(null, identity) }
    }

    @Test
    fun overriddenVersionCodeNeedsTheNewSourceAndMatchingVersionName() {
        val fingerprint = "69c5e28c253e8e73786c4b054f14c64265cdb95f679b371bf43b554735d43515"
        assertEquals(identity, HostBuild.matchSource("26.18.2/${Long.MAX_VALUE}", fingerprint))
        assertEquals("26.19.0/1", HostBuild.matchSource("26.19.0/1", fingerprint))
        assertEquals("26.18.2/1", HostBuild.matchSource("26.18.2/1", "changed"))
        assertNull(HostBuild.knownVersion("26.18.2/261820154"))
    }

    @Test
    fun pinned26192SourceDoesNotEnableLegacyStructuralAdapters() {
        val semanticIdentity = "26.19.2/261920183"
        val fingerprint = "e76bd87c628b811b77f032dd34a94de793c3e0bfd538bcc759e6a1dcc234512c"
        val overriddenIdentity = "26.19.2/${Long.MAX_VALUE}"
        assertEquals(semanticIdentity, HostBuild.matchSource(overriddenIdentity, fingerprint))
        assertEquals(overriddenIdentity, HostBuild.matchSource(overriddenIdentity, "changed"))
        assertEquals("26.19.3/1", HostBuild.matchSource("26.19.3/1", fingerprint))
        assertNull(HostBuild.knownVersion(semanticIdentity))
    }
}
