package tw.orstudio.cleverline

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class HostBuildTest {
    @get:Rule val temporary = TemporaryFolder()
    private val oldSource = "37bac0be410d339da8e839b8bd90d3ec3be9b060e613575b8f7c8a060044a0d8"
    private val newSource = "2d8dffdbe5c739b82f98fcc917f6e974a4dea83b584aaef12e23a4599a1a82ac"
    private val patchSource = "8e23f4f93464bb2de86c1eadad77155c06507db2e1f683b0b842f0e342e25d07"

    @Test
    fun previewBuildRequiresMatchingSourceAndVersion() {
        val source = "67671887424b499b4617fb741ece3cc2454ca06b9cb62c0d633686c840226771"
        assertEquals("26.20.0/262000117", HostBuild.matchSource("26.20.0/1", source))
        assertEquals("26.19.2/1", HostBuild.matchSource("26.19.2/1", source))
        assertEquals("26.20.0/1", HostBuild.matchSource("26.20.0/1", newSource))
    }

    @Test
    fun patchBuildKeepsItsIdentityAndUsesVerified17Adapter() {
        assertEquals("26.17.0", HostBuild.knownVersion("26.17.1/261710173"))
        assertEquals("26.17.1/261710173", HostBuild.matchSource("26.17.1/${Long.MAX_VALUE}", patchSource))
        assertNull(HostBuild.knownVersion("26.17.1/261710174"))
        assertNull(HostBuild.knownVersion("26.17.2/261720173"))
    }

    @Test
    fun patchSourceCannotBeUsedForAnotherVersionOrBaseline() {
        assertEquals("26.17.0/1", HostBuild.matchSource("26.17.0/1", patchSource))
        assertEquals("26.17.1/1", HostBuild.matchSource("26.17.1/1", newSource))
        assertEquals("26.17.2/1", HostBuild.matchSource("26.17.2/1", patchSource))
        assertEquals("26.17.1/0", HostBuild.matchSource("26.17.1/0", patchSource))
    }

    @Test
    fun spoofedMaxVersionCodeRecoversBothVerifiedSourceProfiles() {
        assertEquals(
            "26.7.0/260700162",
            HostBuild.matchSource("26.7.0/${Long.MAX_VALUE}", oldSource),
        )
        assertEquals(
            "26.17.0/261700167",
            HostBuild.matchSource("26.17.0/${Long.MAX_VALUE}", newSource),
        )
    }

    @Test
    fun unknownCodeRequiresSourceEvidenceAndMatchingVersionName() {
        val reported = "26.7.0/260700163"
        assertNull(HostBuild.knownVersion(reported))
        assertEquals(reported, HostBuild.matchSource(reported, "unknown"))
        assertEquals(reported, HostBuild.matchSource(reported, newSource))
        assertEquals("26.8.0/1", HostBuild.matchSource("26.8.0/1", oldSource))
        assertEquals("26.7.0", HostBuild.matchSource("26.7.0", oldSource))
    }

    @Test
    fun changedCodeManifestAndResourceTableChangeSourceFingerprint() {
        val entries =
            linkedMapOf(
                "AndroidManifest.xml" to "manifest",
                "classes.dex" to "code",
                "classes2.dex" to "more",
                "resources.arsc" to "resources",
            )
        val original = HostBuild.sourceFingerprint(apk(entries))
        entries.keys.forEach { name ->
            assertNotEquals(
                name,
                original,
                HostBuild.sourceFingerprint(apk(entries + (name to "changed"))),
            )
        }
        assertNotEquals(
            original,
            HostBuild.sourceFingerprint(apk(entries + ("classes3.dex" to "extra"))),
        )
    }

    @Test
    fun packagingOrderAndCompressionDoNotChangeSourceProfile() {
        val entries =
            linkedMapOf(
                "AndroidManifest.xml" to "manifest",
                "classes.dex" to "code",
                "resources.arsc" to "resources",
            )
        assertEquals(
            HostBuild.sourceFingerprint(apk(entries)),
            HostBuild.sourceFingerprint(
                apk(entries.entries.reversed().associate { it.toPair() }, 0)
            ),
        )
    }

    @Test
    fun configurationSplitsAreDistinguishedFromUnverifiedCodeSplits() {
        assertFalse(
            HostBuild.containsCode(
                apk(mapOf("AndroidManifest.xml" to "split", "resources.arsc" to "language"))
            )
        )
        assertTrue(HostBuild.containsCode(apk(mapOf("classes.dex" to "code"))))
        assertTrue(HostBuild.containsCode(apk(mapOf("classes2.dex" to "code"))))
    }

    @Test
    fun incompleteOrUnreadableSourcesStayUnsupported() {
        val reported = "26.7.0/${Long.MAX_VALUE}"
        assertEquals(reported, HostBuild.resolve(reported, temporary.newFile(), emptyList()))
        assertThrows(IllegalStateException::class.java) {
            HostBuild.sourceFingerprint(apk(mapOf("classes.dex" to "code")))
        }
    }

    private fun apk(entries: Map<String, String>, level: Int = 6): File =
        temporary.newFile().also { file ->
            ZipOutputStream(file.outputStream()).use { zip ->
                zip.setLevel(level)
                entries.forEach { (name, value) ->
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(value.toByteArray())
                    zip.closeEntry()
                }
            }
        }
}
