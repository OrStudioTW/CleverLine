package scripts

import com.android.tools.smali.dexlib2.DexFileFactory
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import java.io.File
import java.lang.reflect.Modifier

/** Offline check of the exact query contract used by ReadTransportResolver. */
object VerifyResolverDex {
    @JvmStatic
    fun main(args: Array<String>) {
        require(args.isNotEmpty())
        for (path in args) {
            val dex = DexFileFactory.loadDexContainer(File(path), Opcodes.getDefault())
            val classes =
                dex.dexEntryNames
                    .flatMap { dex.getEntry(it)!!.dexFile.classes }
                    .associateBy { it.type }
            val client = "Ljp/naver/line/android/thrift/client/impl/LegacyTalkServiceClientImpl;"
            val parameters = listOf("I", "Ljava/lang/String;", "Ljava/lang/String;")
            val candidates =
                classes.getValue(client).methods.filter {
                    it.returnType == "V" &&
                        it.parameterTypes == parameters &&
                        Modifier.isPublic(it.accessFlags) &&
                        !Modifier.isStatic(it.accessFlags)
                }
            check(candidates.size == 1) { "Candidate count=${candidates.size}" }
            val target = candidates.single()
            val constructors =
                references(target).filterIsInstance<MethodReference>().filter {
                    it.name == "<init>"
                }
            val helpers =
                constructors
                    .map { it.definingClass }
                    .distinct()
                    .filter { helper ->
                        classes.getValue(helper).methods.any { rpc ->
                            val refs = references(rpc)
                            refs.filterIsInstance<StringReference>().any {
                                it.string == "sendChatChecked"
                            } &&
                                refs.filterIsInstance<MethodReference>().any {
                                    it.definingClass.startsWith("Lorg/apache/thrift/") &&
                                        it.returnType == "V" &&
                                        it.parameterTypes.size == 2 &&
                                        it.parameterTypes[0] == "Ljava/lang/String;"
                                }
                        }
                    }
            check(helpers.size == 1) { "RPC helper count=${helpers.size}" }
            val constructor = constructors.filter { it.definingClass == helpers.single() }.single()
            check(constructor.parameterTypes == listOf(client) + parameters) {
                "Constructor=${constructor.parameterTypes}"
            }
            println(
                "PASS $path: candidates=${candidates.size}, helper=${helpers.single()}, method=${target.name}, constructor=${constructor.parameterTypes}"
            )
        }
    }

    private fun references(method: Method) =
        method.implementation
            ?.instructions
            ?.toList()
            .orEmpty()
            .filterIsInstance<ReferenceInstruction>()
            .map { it.reference }
}
