package tw.orstudio.cleverline

import android.content.Context
import android.content.pm.PackageManager
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

object LineIdentity {
    private val reportedOverrides = ConcurrentHashMap.newKeySet<String>()
    private val signers =
        setOf(
            "e6e8036e01234e919fbe9cf9ea5d210435cfc0542328641aa70a018f52f63cf8",
            "e682fe0bcd60907dfed515e0b8a4de03aa1c281d111a07833986602b6098afd2",
        )

    fun verify(context: Context?): String {
        requireNotNull(context)
        check(context.packageName == ModuleEntry.LINE_PACKAGE) { "Unexpected host" }
        val info =
            context.packageManager.getPackageInfo(
                ModuleEntry.LINE_PACKAGE,
                PackageManager.GET_SIGNING_CERTIFICATES,
            )
        check(fingerprint(context) in signers) { "Unrecognized LINE signer" }
        val reported = "${info.versionName}/${info.longVersionCode}"
        val source = context.applicationInfo
        val resolved =
            HostBuild.resolve(
                reported,
                File(source.sourceDir),
                source.splitSourceDirs?.toList().orEmpty(),
            )
        if (reportedOverrides.add("$reported->$resolved")) {
            if (resolved != reported) {
                ModuleEntry.log("Host APK source profile verified: $resolved (reported $reported)")
            } else if (HostBuild.knownVersion(resolved) == null) {
                ModuleEntry.log("Host APK source profile unavailable: $reported")
            }
        }
        return resolved
    }

    fun fingerprint(context: Context): String {
        val info =
            context.packageManager.getPackageInfo(
                ModuleEntry.LINE_PACKAGE,
                PackageManager.GET_SIGNING_CERTIFICATES,
            )
        val current = info.signingInfo?.apkContentsSigners
        check(current?.size == 1) { "Unexpected signer count" }
        return MessageDigest.getInstance("SHA-256")
            .digest(current.single().toByteArray())
            .joinToString("") { "%02x".format(it.toInt() and 255) }
    }
}
