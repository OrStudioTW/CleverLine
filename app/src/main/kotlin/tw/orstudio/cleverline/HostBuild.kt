package tw.orstudio.cleverline

import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile

/** Structural adapters require a known build or a matching signed APK source profile. */
object HostBuild {
    // Values select structural adapters; keys retain the actual verified host identity.
    private val known = mapOf(
        "26.17.0/261700167" to "26.17.0",
        "26.17.1/261710173" to "26.17.0",
        "26.18.2/261820153" to "26.17.0",
        "26.7.0/260700162" to "26.7.0",
    )
    private val sourceProfiles =
        mapOf(
            "67671887424b499b4617fb741ece3cc2454ca06b9cb62c0d633686c840226771" to "26.20.0/262000117",
            "e76bd87c628b811b77f032dd34a94de793c3e0bfd538bcc759e6a1dcc234512c" to "26.19.2/261920183",
            "69c5e28c253e8e73786c4b054f14c64265cdb95f679b371bf43b554735d43515" to "26.18.2/261820153",
            "2d8dffdbe5c739b82f98fcc917f6e974a4dea83b584aaef12e23a4599a1a82ac" to
                "26.17.0/261700167",
            "37bac0be410d339da8e839b8bd90d3ec3be9b060e613575b8f7c8a060044a0d8" to "26.7.0/260700162",
            "8e23f4f93464bb2de86c1eadad77155c06507db2e1f683b0b842f0e342e25d07" to "26.17.1/261710173",
        )
    private val dexName = Regex("classes(?:[0-9]+)?\\.dex")

    private data class SourceMatch(val stamp: String, val identity: String)

    @Volatile private var cached: SourceMatch? = null

    fun knownVersion(identity: String?): String? = known[identity]

    internal fun matchesPinnedSource(identity: String, base: File): Boolean =
        sourceProfiles[sourceFingerprint(base)] == identity

    // Called only after LINE's signer has been verified. ZIP CRC/size profiles identify
    // compatibility; they are not a substitute for APK signature verification.
    fun resolve(reported: String, base: File, splits: List<String>): String {
        if (knownVersion(reported) != null) return reported
        if (sourceProfiles.values.none { reported.startsWith("${it.substringBefore('/')}/") }) return reported
        val splitFiles = splits.map(::File)
        val stamp =
            reported +
                (listOf(base) + splitFiles).joinToString("|") {
                    "${it.absolutePath}:${it.length()}:${it.lastModified()}"
                }
        cached
            ?.takeIf { it.stamp == stamp }
            ?.let {
                return it.identity
            }
        val resolved =
            try {
                // Configuration splits do not change the examined classes. A code split
                // can add or replace contracts and needs its own sample verification.
                if (splitFiles.any(::containsCode)) reported
                else matchSource(reported, sourceFingerprint(base))
            } catch (_: Exception) {
                reported
            }
        cached = SourceMatch(stamp, resolved)
        return resolved
    }

    internal fun matchSource(reported: String, fingerprint: String): String {
        if ((reported.substringAfter('/', "").toLongOrNull() ?: 0) <= 0) return reported
        val candidate = sourceProfiles[fingerprint] ?: return reported
        return if (reported.substringBefore('/') == candidate.substringBefore('/')) candidate else reported
    }

    internal fun containsCode(split: File): Boolean =
        ZipFile(split).use { zip -> zip.entries().asSequence().any { dexName.matches(it.name) } }

    internal fun sourceFingerprint(base: File): String =
        ZipFile(base).use { zip ->
            val entries =
                zip.entries()
                    .asSequence()
                    .filter {
                        it.name == "AndroidManifest.xml" ||
                            it.name == "resources.arsc" ||
                            dexName.matches(it.name)
                    }
                    .toList()
            check(entries.map { it.name }.toSet().size == entries.size) {
                "Duplicate source entries"
            }
            check(
                entries.any { it.name == "AndroidManifest.xml" } &&
                    entries.any { it.name == "resources.arsc" } &&
                    entries.any { it.name == "classes.dex" }
            )
            val catalog =
                entries
                    .sortedBy { it.name }
                    .joinToString("") { "${it.name}:${it.size}:${it.crc}\n" }
            MessageDigest.getInstance("SHA-256")
                .digest(catalog.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it.toInt() and 255) }
        }
}
