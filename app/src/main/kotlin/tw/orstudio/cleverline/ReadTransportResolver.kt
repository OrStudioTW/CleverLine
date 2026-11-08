package tw.orstudio.cleverline

import android.content.Context
import java.io.File
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.security.MessageDigest
import java.util.zip.ZipFile
import org.luckypray.dexkit.DexKitBridge

/** Shared read-transport contract. No message or account data is cached. */
object ReadTransportResolver {
    private const val CLIENT =
        "jp.naver.line.android.thrift.client.impl.LegacyTalkServiceClientImpl"
    private const val INTERFACE = "jp.naver.line.android.thrift.client.TalkServiceClient"
    private const val RULE = 1
    private val dexEntry = Regex("classes[0-9]*\\.dex")
    private val digestPattern = Regex("[0-9a-f]{64}")

    internal fun uniqueMethod(owner: Class<*>): Method {
        val candidates =
            owner.declaredMethods.filter {
                it.returnType == Void.TYPE &&
                    Modifier.isPublic(it.modifiers) &&
                    !Modifier.isStatic(it.modifiers) &&
                    it.parameterTypes.contentEquals(
                        arrayOf(
                            Int::class.javaPrimitiveType,
                            String::class.java,
                            String::class.java,
                        )
                    )
            }
        return candidates.singleOrNull()
            ?: error("Read transport candidate count=${candidates.size}")
    }

    private fun checked(loader: ClassLoader): Method {
        val owner = loader.loadClass(CLIENT)
        val service = loader.loadClass(INTERFACE)
        check(service.isAssignableFrom(owner)) { "Read transport interface mismatch" }
        val method = uniqueMethod(owner)
        check(service.getMethod(method.name, *method.parameterTypes).returnType == Void.TYPE)
        val implementation =
            loader.loadClass("jp.naver.line.android.thrift.client.impl.TalkServiceClientImpl")
        check(implementation.superclass == owner)
        check(
            implementation.declaredMethods.none {
                it.name == method.name && it.parameterTypes.contentEquals(method.parameterTypes)
            }
        )
        return method
    }

    fun known(host: Context, identity: String): Method? =
        if (HostBuild.knownVersion(identity) != null) checked(host.classLoader) else null

    /** Called on a worker: initialize native code, validate semantics and close the bridge once. */
    fun discover(host: Context, identity: String): Method {
        val method = checked(host.classLoader)
        val sources =
            (listOf(host.applicationInfo.sourceDir) +
                    host.applicationInfo.splitSourceDirs.orEmpty())
                .sorted()
        val preferences =
            host.getSharedPreferences("tw.orstudio.cleverline.resolver", Context.MODE_PRIVATE)
        check(LineIdentity.verify(host) == identity) { "Host changed during resolution" }
        val token =
            sourceToken(
                identity + ":" + LineIdentity.fingerprint(host),
                sources.map {
                    File(it).let { file ->
                        "${file.canonicalPath}:${file.length()}:${file.lastModified()}"
                    }
                },
            )
        val descriptor = "$CLIENT#${method.name}(int,String,String)void"
        if (
            runCatching {
                    preferences.getString("source", null) == token &&
                        preferences.getString("method", null) == descriptor &&
                        preferences.getString("dex", null)?.matches(digestPattern) == true
                }
                .getOrDefault(false)
        )
            return method

        // Hash actual DEX inputs only on a cache miss; split APKs participate in identity.
        val dexHash = MessageDigest.getInstance("SHA-256")
        for (source in sources) ZipFile(source).use { zip ->
            zip.entries()
                .asSequence()
                .filter { dexEntry.matches(it.name) }
                .sortedBy { it.name }
                .forEach { entry ->
                    dexHash.update(source.toByteArray())
                    dexHash.update(entry.name.toByteArray())
                    zip.getInputStream(entry).use { input ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val length = input.read(buffer)
                            if (length < 0) break
                            dexHash.update(buffer, 0, length)
                        }
                    }
                }
        }
        System.loadLibrary("dexkit")
        DexKitBridge.create(host.classLoader, false).use { bridge ->
            val target = bridge.getMethodData(method) ?: error("Read method absent from loaded DEX")
            val helpers =
                target.invokes
                    .filter { it.isConstructor }
                    .mapNotNull { it.declaredClass }
                    .distinctBy { it.name }
            val matching =
                helpers.filter { helper ->
                    helper.methods.any { rpc ->
                        "sendChatChecked" in rpc.usingStrings &&
                            rpc.invokes.any {
                                it.className.startsWith("org.apache.thrift.") &&
                                    it.returnTypeName == "void" &&
                                    it.paramTypeNames.size == 2 &&
                                    it.paramTypeNames[0] == "java.lang.String"
                            }
                    }
                }
            check(matching.size == 1) { "Read RPC helper candidate count=${matching.size}" }
            val constructor =
                target.invokes
                    .filter { it.isConstructor && it.className == matching.single().name }
                    .single()
            check(
                constructor.paramTypeNames ==
                    listOf(CLIENT, "int", "java.lang.String", "java.lang.String")
            ) {
                "Read RPC constructor contract changed"
            }
        }
        check(
            preferences
                .edit()
                .putString("source", token)
                .putString("method", descriptor)
                .putString("dex", dexHash.digest().toHex())
                .commit()
        ) {
            "Read resolver cache write failed"
        }
        return method
    }

    internal fun sourceToken(identity: String, sources: List<String>): String =
        MessageDigest.getInstance("SHA-256")
            .digest(
                ("$RULE\n${ModuleEntry.LINE_PACKAGE}\n$identity\n" + sources.joinToString("\n"))
                    .toByteArray()
            )
            .toHex()

    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it.toInt() and 255) }
}
