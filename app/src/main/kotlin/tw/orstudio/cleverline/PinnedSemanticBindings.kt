package tw.orstudio.cleverline

import android.content.Context
import java.io.File
import java.util.zip.ZipFile
import tw.orstudio.cleverline.resolver.BindingCodec

/** Preverified semantic descriptions for an exact signed LINE source profile. */
internal object PinnedSemanticBindings {
    private val profiles = mapOf(
        "26.7.0/260700162" to linkedMapOf(
            "homeFlexAd" to "14f89e840ecff1e434b01a5fb454a1f7c636cc2bc1cb85eb4684bc283a8d8080",
            "popup" to "306d5161fd63961ac11cfef09a2d74f1e5c6ac19b91041f6f2dcf4862fa14ba0",
            "recallTrace" to "8ecfc9c7c33a5b0bb8ff08ad16145bbbba10d0e66ea78319476cb4b276c411ac",
            "recall" to "086c61ec340e3ff1d1b72ad233e4d3a51cc5baae271ca50afb589c02a53c46cd",
            "read" to "3015a78c3e6cf830e11cb6e117a91c8133e1bb7c05b5d13ed522d55f4c559c51",
            "labs" to "d1627fb76acf86b84ad3b55a3fef21b6b6b93c296e36170e11ef5cb6dfff34fb",
            "menu" to "1d20712ba775eb44400c76af23bdeea021900f549db893f3198040924fe8084e",
            "homeAdViews" to "7cf1d3580aedcd2d7c551a462e653a1f6f9765078c5bba10def79dd02d87b69c",
        ),
        "26.17.0/261700167" to linkedMapOf(
            "homeFlexAd" to "7a56a69ded41b0f26ca7bca7b74e1c47360c54b817f113174137904fd5fcc212",
            "popup" to "e9a07d88aa3e8735b1b35b438cb13847f632d12371b66ec39376fb7c179d3561",
            "recallTrace" to "df9d3e31993a02c3737bc71751c54739dc9955814bbc849092338bd087c23360",
            "recall" to "562d0391c00f30036756488edf85947411abfc0cfbc2a97667050f40d8cd7bb6",
            "read" to "ec966029c6928775f04eaca9aabb936e764298f7b65655976ae0e741dd87d83e",
            "labs" to "d1627fb76acf86b84ad3b55a3fef21b6b6b93c296e36170e11ef5cb6dfff34fb",
            "menu" to "b2f745af17204e0825575f08b5fb5a422eefffb1522c4d6052a09c918036865d",
            "homeAdViews" to "7cf1d3580aedcd2d7c551a462e653a1f6f9765078c5bba10def79dd02d87b69c",
        ),
        "26.17.1/261710173" to linkedMapOf(
            "homeFlexAd" to "7a56a69ded41b0f26ca7bca7b74e1c47360c54b817f113174137904fd5fcc212",
            "popup" to "e9a07d88aa3e8735b1b35b438cb13847f632d12371b66ec39376fb7c179d3561",
            "recallTrace" to "df9d3e31993a02c3737bc71751c54739dc9955814bbc849092338bd087c23360",
            "recall" to "562d0391c00f30036756488edf85947411abfc0cfbc2a97667050f40d8cd7bb6",
            "read" to "ec966029c6928775f04eaca9aabb936e764298f7b65655976ae0e741dd87d83e",
            "labs" to "d1627fb76acf86b84ad3b55a3fef21b6b6b93c296e36170e11ef5cb6dfff34fb",
            "menu" to "b2f745af17204e0825575f08b5fb5a422eefffb1522c4d6052a09c918036865d",
            "homeAdViews" to "7cf1d3580aedcd2d7c551a462e653a1f6f9765078c5bba10def79dd02d87b69c",
        ),
        "26.18.2/261820153" to linkedMapOf(
            "recallTrace" to "210c7f893dcfb964ded4cab363058dcb85ecefbc6a10bedc2b102688295b5450",
            "labs" to "d1627fb76acf86b84ad3b55a3fef21b6b6b93c296e36170e11ef5cb6dfff34fb",
            "homeAdViews" to "7cf1d3580aedcd2d7c551a462e653a1f6f9765078c5bba10def79dd02d87b69c",
            "homeFlexAd" to "5c9830c012427c3126a25aee8be51e5d7d33b7871dafaa97d0ec323c76204096",
            "read" to "179e8d1bcdd8d5267cc88f098fa2e8e3dcd5a0ff436eaf2eaf860e7cca79725d",
            "compose" to "6230fd49942d33cc9b6d796044bebeb4da83b1dcdb2edda8378c99db0b876708",
            "xml" to "de919ccd340e1615f095acba0119d18e5c617c42f6402a3c177f2df1433d2e8b",
            "recall" to "0053345dd848db1758c07c7e666075949f6ae69d61218ce0fee40acc681de6a0",
            "reply" to "8ee353006c9e2d32a5d376df3912159dff8529dd1bde7f4fdd4d20b035d0f41c",
            "marker" to "1da60d82ee3138ff11ebcd01d53b63d885e59887f3796a1ab6ee6f9a6ba724dd",
            "menu" to "f101a7fa09e02d9908edd5e142b308d1b97d5dc9cd386e1b24bc81e5d922a12b",
            "popup" to "dc84a29705abff165771c96fccdbdc2ce03f5a1e352962d9f7d397dab898530d",
            "lyp" to "781c67de64318d8a640924494d3391566d6429859858b2d29537cfb858ac42da",
        ),
        "26.19.2/261920183" to linkedMapOf(
            "recallTrace" to "484bc56239c70e40b7af26f8e56f918fbe04b8c7c31d81d3a54e238dfd387fc8",
            "labs" to "d1627fb76acf86b84ad3b55a3fef21b6b6b93c296e36170e11ef5cb6dfff34fb",
            "homeAdViews" to "7cf1d3580aedcd2d7c551a462e653a1f6f9765078c5bba10def79dd02d87b69c",
            "homeFlexAd" to "c3ef11f00165bb1fd4ca4f5e3af212c58c78397b36cfcfcba40daf4f81105500",
            "read" to "2147712665e78c36780237cc2ac409b2f8eca1d02ef3d018b7e51172414fd371",
            "compose" to "287d8e897400390817466821c3fa7f760acede7ea31328ab831a93a6e2008f87",
            "xml" to "b28e1fb1a5394eceb1ec47f1cae3ece7c15700da15f47fd8c6033dd309402f42",
            "recall" to "baa3668a06bece3fe6625105f6cdd0edec1166db2c44cdd1bf796fa3dcba6698",
            "reply" to "5f85f9b9249f9f97ccaad74ff3f176f2d3458ce570865da36fb3849df42ebaa0",
            "marker" to "de1b444d40e62090c64251cef2e70dc893b18bc89b0c386b7d94219e3700333f",
            "menu" to "3160e0f327acf669ba0b62903d548b6ca00cba189195ff75a71d35bd7ba254cd",
            "popup" to "c297c6ca5e6c2f6f97ffc4261a56dd974f4976dcada3adc20cf1dfa8d9219256",
            "lyp" to "3e381aa0d584dd9afdddf4d0bc07de443fbf5ffcdfc29a89f87b19a6a1a2ec63",
        ),
        "26.20.0/262000117" to linkedMapOf(
            "compose" to "c310a27ccfffa5e867d8681fc82fbcba3de09c4ccc32ddcc106dfcde3d77c1e6",
            "homeAdViews" to "7cf1d3580aedcd2d7c551a462e653a1f6f9765078c5bba10def79dd02d87b69c",
            "homeFlexAd" to "c0d09437575cefb68be5062b32206ed08a6c0fe64e1c429b9c991281dc67bd09",
            "labs" to "d1627fb76acf86b84ad3b55a3fef21b6b6b93c296e36170e11ef5cb6dfff34fb",
            "lyp" to "e8b2ea8d435ecd6889c772df25cf767dccc68e802eb236d93dcdc5a186250d27",
            "marker" to "b90ae6a1b7e9fb4d1cde648fe4eb53ede21d74d63661cb8202a8be386fbf1856",
            "menu" to "8e4e2a032084d90f4cd13bb7668e359e9b3de95ca4ee5725913b63852bb6bf14",
            "popup" to "35466288598e10aee6bfdfd9ac6342ca13561b8aba33bfe93907eda7b7060876",
            "read" to "84be3d4096207c7ffd561288d8af842cb1fab425c17fa2cbc88528206cdf9812",
            "recall" to "b3763bde3150f3ffd4d45d2c44f4afd0b005408841e2620f63be6f495d998462",
            "recallTrace" to "28a848e36d950cc70f894aa43d153088820f98afd3281e2db919658f30ffa464",
            "reply" to "ad7548d53775e701c341212ccf67fb711356c862d913193beb245aed1d35b86e",
            "xml" to "8c7b11c410dcd6b8ecd927c964f2ca4932cfd70ec5c3ce81fc1948e14bd12beb",
        ),
    )

    fun load(host: Context, identity: String, missing: Collection<String>): Map<String, HostContract> {
        val digests = profiles[identity] ?: return emptyMap()
        val roles = missing.filter(digests::containsKey)
        if (roles.isEmpty()) return emptyMap()
        val assetDirectory = "assets/semantic/line-${identity.substringBefore('/')}"
        val splits = host.applicationInfo.splitSourceDirs.orEmpty().map(::File)
        if (splits.any(HostBuild::containsCode) ||
            !HostBuild.matchesPinnedSource(identity, File(host.applicationInfo.sourceDir))) {
            ModuleEntry.log("Pinned semantic source mismatch; using runtime resolution")
            return emptyMap()
        }
        // The host Context belongs to LINE: host.assets always opens LINE's APK.
        // libxposed supplies the installed MODULE source, whose assets hold these files.
        val module = File(requireNotNull(ModuleEntry.moduleApkPath) { "Module APK unavailable" })
        return ZipFile(module).use { apk ->
            buildMap {
                for (role in roles) {
                    runCatching {
                        val entry = requireNotNull(apk.getEntry("$assetDirectory/$role.txt"))
                        val source = apk.getInputStream(entry).bufferedReader().use { it.readText() }
                        check(BindingCodec.digest(source) == digests.getValue(role)) { "Pinned binding changed" }
                        HostContract(BindingCodec.decode(source, role), host.classLoader)
                    }.onSuccess { put(role, it) }
                        .onFailure { ModuleEntry.log("Pinned $role unavailable: ${it.javaClass.simpleName}") }
                }
            }
        }
    }
}
