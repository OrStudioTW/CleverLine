package scripts

import com.android.tools.smali.dexlib2.DexFileFactory
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import java.io.File
import java.lang.reflect.Modifier
import java.util.*

object VerifyReadReceiptDex {

    private var totalAssertions: Int = 0

    @Throws(Exception::class)
    @JvmStatic
    fun main(args: Array<String>) {
        if (args.size < 1) {
            System.err!!.println("Usage: java VerifyReadReceiptDex <apk1> [apk2] [reference.apk]")
            System.exit(1)
        }
        for (apkPath in args) {
            val f = File(apkPath)
            if (!f.exists()) {
                throw IllegalArgumentException("Missing sample: " + apkPath!!)
            }
            println("Inspecting: " + apkPath!!)
            val classes = loadClasses(apkPath)
            if (classes!!.containsKey("Lio/github/hiro/LEINs/hooks/PreventMarkAsRead;")) {
                verifyReferenceApk(classes)
            } else if (
                classes!!.containsKey("Ljp/naver/line/android/thrift/client/TalkServiceClient;")
            ) {
                verifyLineApk(classes, apkPath)
            } else {
                throw IllegalArgumentException("Unrecognized sample: " + apkPath!!)
            }
        }
        require(totalAssertions > 0, "At least one sample verified")
        println(
            "PASS: " + totalAssertions + " total read receipt DEX assertions verified successfully"
        )
    }

    private fun verifyLineApk(classes: Map<String?, ClassDef?>?, path: String?) {
        val tsc = classes!!.get("Ljp/naver/line/android/thrift/client/TalkServiceClient;")
        require(tsc != null, "TalkServiceClient interface exists")
        val legacyClient =
            classes!!.get("Ljp/naver/line/android/thrift/client/impl/LegacyTalkServiceClientImpl;")
        require(legacyClient != null, "LegacyTalkServiceClientImpl exists")
        require(
            legacyClient!!
                .getInterfaces()!!
                .contains("Ljp/naver/line/android/thrift/client/TalkServiceClient;"),
            "LegacyTalkServiceClientImpl implements TalkServiceClient",
        )
        // Determine version variant: 26.17.0 has W0; 26.7.0 has q1

        var expectedMethod: String? = null
        if (hasMethod(legacyClient, "W0", "[I, Ljava/lang/String;, Ljava/lang/String;]", "V")) {
            expectedMethod = "W0"
            println("  Identified LINE 26.17.x baseline (target method: W0)")
        } else if (
            hasMethod(legacyClient, "q1", "[I, Ljava/lang/String;, Ljava/lang/String;]", "V")
        ) {
            expectedMethod = "q1"
            println("  Identified LINE 26.7.x baseline (target method: q1)")
        } else {
            throw AssertionError(
                "Neither W0 nor q1 found on LegacyTalkServiceClientImpl in " + path!!
            )
        }
        require(
            hasMethod(tsc, expectedMethod, "[I, Ljava/lang/String;, Ljava/lang/String;]", "V"),
            "TalkServiceClient declares " + expectedMethod + "(int, String, String) -> void",
        )
        // Verify method uniqueness and modifiers

        var targetMethod: Method? = null
        var matchingCount = 0
        for (m in legacyClient!!.getMethods()!!) {
            if (
                m!!.getParameterTypes()!!.toString() ==
                    "[I, Ljava/lang/String;, Ljava/lang/String;]" && m!!.getReturnType() == "V"
            ) {
                matchingCount++
                if (m!!.getName() == expectedMethod) {
                    targetMethod = m
                }
            }
        }
        require(targetMethod != null, "LegacyTalkServiceClientImpl." + expectedMethod + " exists")
        require(
            matchingCount == 1,
            expectedMethod!! + " is uniquely identified by (int, String, String) -> void",
        )
        require(
            (targetMethod!!.getAccessFlags() and Modifier.PUBLIC) != 0,
            expectedMethod!! + " is public",
        )
        require(
            (targetMethod!!.getAccessFlags() and Modifier.STATIC) == 0,
            expectedMethod!! + " is non-static",
        )
        require(targetMethod!!.getReturnType() == "V", expectedMethod!! + " return type is void")
        // Subclass TalkServiceClientImpl inherits without override

        val implClient =
            classes!!.get("Ljp/naver/line/android/thrift/client/impl/TalkServiceClientImpl;")
        require(implClient != null, "TalkServiceClientImpl exists")
        require(
            implClient!!.getSuperclass() ==
                "Ljp/naver/line/android/thrift/client/impl/LegacyTalkServiceClientImpl;",
            "TalkServiceClientImpl extends LegacyTalkServiceClientImpl",
        )
        var overrides = false
        for (m in implClient!!.getMethods()!!) {
            if (m!!.getName() == expectedMethod) overrides = true
        }
        require(
            !overrides,
            "TalkServiceClientImpl inherits " + expectedMethod + " without overriding",
        )
        // Target method instantiates inner class e

        val methodImpl = targetMethod!!.getImplementation()
        require(methodImpl != null, expectedMethod!! + " has non-null implementation")
        var createsInnerE = false
        for (ins in methodImpl!!.getInstructions()!!) {
            if (ins is ReferenceInstruction) {
                if (
                    (ins as ReferenceInstruction)
                        .getReference()!!
                        .toString()!!
                        .contains("LegacyTalkServiceClientImpl\$e")
                ) {
                    createsInnerE = true
                }
            }
        }
        require(createsInnerE, expectedMethod!! + " instantiates LegacyTalkServiceClientImpl\$e")
        // Inner class LegacyTalkServiceClientImpl$e binds sendChatChecked

        val innerE =
            classes!!.get(
                "Ljp/naver/line/android/thrift/client/impl/LegacyTalkServiceClientImpl\$e;"
            )
        require(innerE != null, "LegacyTalkServiceClientImpl\$e exists")
        var hasSendChatChecked = false
        var callsThriftTransport = false
        for (m in innerE!!.getMethods()!!) {
            val impl = m!!.getImplementation()
            if (impl == null) continue
            for (ins in impl!!.getInstructions()!!) {
                if (ins is ReferenceInstruction) {
                    val ref = (ins as ReferenceInstruction).getReference()
                    if (
                        ref is StringReference &&
                            (ref as StringReference).getString() == "sendChatChecked"
                    ) {
                        hasSendChatChecked = true
                    }
                    if (
                        ref is MethodReference &&
                            (ref as MethodReference)
                                .getDefiningClass()!!
                                .contains("org/apache/thrift/o") &&
                            (ref as MethodReference).getParameterTypes()!!.toString() ==
                                "[Ljava/lang/String;, Lorg/apache/thrift/e;]" &&
                            (ref as MethodReference).getReturnType() == "V"
                    ) {
                        callsThriftTransport = true
                    }
                }
            }
        }
        require(
            hasSendChatChecked,
            "LegacyTalkServiceClientImpl\$e references sendChatChecked literal",
        )
        require(
            callsThriftTransport,
            "LegacyTalkServiceClientImpl\$e calls Thrift transport (String, e)->void",
        )
        // Version-specific callers

        if ("W0" == expectedMethod) {
            // LINE 26.17.0 read manager pi3.e

            val pi3e = classes!!.get("Lpi3/e;")
            require(pi3e != null, "LINE 26.17.0 read manager pi3.e exists")
            var pi3ed: Method? = null
            for (m in pi3e!!.getMethods()!!) {
                if (
                    m!!.getName() == "d" &&
                        m!!.getParameterTypes()!!.toString() == "[J, Ljava/lang/String;, Z]"
                ) {
                    pi3ed = m
                }
            }
            require(pi3ed != null, "pi3.e.d(long, String, boolean) exists")
            var dbIndex = -1
            var w0Index = -1
            var idx = 0
            for (ins in pi3ed!!.getImplementation()!!.getInstructions()!!) {
                if (
                    ins is ReferenceInstruction &&
                        (ins as ReferenceInstruction).getReference() is MethodReference
                ) {
                    if (
                        ((ins as ReferenceInstruction).getReference() as MethodReference)
                            .getName() == "f1" &&
                            ((ins as ReferenceInstruction).getReference() as MethodReference)
                                .getDefiningClass()!!
                                .contains("Lug3/k;")
                    )
                        dbIndex = idx
                    if (
                        ((ins as ReferenceInstruction).getReference() as MethodReference)
                            .getName() == "W0" &&
                            ((ins as ReferenceInstruction).getReference() as MethodReference)
                                .getDefiningClass()!!
                                .contains("TalkServiceClient")
                    )
                        w0Index = idx
                }
                idx++
            }
            require(dbIndex >= 0, "pi3.e.d updates local database before W0")
            require(w0Index > dbIndex, "Local DB update precedes outgoing W0 call")
        } else if ("q1" == expectedMethod) {
            // LINE 26.7.0 read manager cu2.e

            val cu2e = classes!!.get("Lcu2/e;")
            require(cu2e != null, "LINE 26.7.0 read manager cu2.e exists")
            var cu2ed: Method? = null
            for (m in cu2e!!.getMethods()!!) {
                if (
                    m!!.getName() == "d" &&
                        m!!.getParameterTypes()!!.toString() == "[J, Ljava/lang/String;, Z]"
                ) {
                    cu2ed = m
                }
            }
            require(cu2ed != null, "cu2.e.d(long, String, boolean) exists")
            var callsQ1 = false
            for (ins in cu2ed!!.getImplementation()!!.getInstructions()!!) {
                if (
                    ins is ReferenceInstruction &&
                        (ins as ReferenceInstruction).getReference() is MethodReference
                ) {
                    if (
                        ((ins as ReferenceInstruction).getReference() as MethodReference)
                            .getName() == "q1" &&
                            ((ins as ReferenceInstruction).getReference() as MethodReference)
                                .getDefiningClass()!!
                                .contains("TalkServiceClient")
                    )
                        callsQ1 = true
                }
            }
            require(callsQ1, "cu2.e.d calls TalkServiceClient.q1")
        }
    }

    private fun verifyReferenceApk(classes: Map<String?, ClassDef?>?) {
        println("  Verifying PrivateLEIN reference hooks")
        require(
            classes!!.containsKey("Lio/github/hiro/LEINs/hooks/PreventMarkAsRead;"),
            "Reference PreventMarkAsRead exists",
        )
        require(
            classes!!.containsKey("Lio/github/hiro/LEINs/hooks/PreventMarkAsRead_Setting;"),
            "Reference PreventMarkAsRead_Setting exists",
        )
        require(
            classes!!.containsKey("Lio/github/hiro/LEINs/hooks/ReadReceiptBlockState;"),
            "Reference ReadReceiptBlockState exists",
        )
    }

    @Throws(Exception::class)
    private fun loadClasses(apkPath: String?): Map<String?, ClassDef?>? {
        val container = DexFileFactory.loadDexContainer(File(apkPath), Opcodes.getDefault())
        val map = HashMap<String?, ClassDef?>()
        for (entry in container!!.getDexEntryNames()!!) {
            for (cls in container!!.getEntry(entry)!!.getDexFile()!!.getClasses()!!) {
                map.put(cls!!.getType(), cls)
            }
        }
        return map
    }

    private fun hasMethod(
        cls: ClassDef?,
        name: String?,
        paramTypes: String?,
        returnType: String?,
    ): Boolean {
        if (cls == null) return false
        for (m in cls!!.getMethods()!!) {
            if (
                m!!.getName() == name &&
                    m!!.getParameterTypes()!!.toString() == paramTypes &&
                    m!!.getReturnType() == returnType
            ) {
                return true
            }
        }
        return false
    }

    private fun require(condition: Boolean, label: String?) {
        if (!condition) {
            throw AssertionError("FAILED ASSERTION: " + label!!)
        }
        totalAssertions++
    }
}
