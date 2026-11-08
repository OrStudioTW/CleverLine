package scripts

import com.android.tools.smali.dexlib2.DexFileFactory
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import java.io.File
import java.util.*

object VerifyHomeDex {

    var count: Int = 0

    @Throws(Exception::class)
    @JvmStatic
    fun main(args: Array<String>) {
        val line = classes(args[0])
        val main = line!!.get("Ljp/naver/line/android/activity/main/MainActivity;")
        require(main != null, "Original MainActivity")
        var resume = false
        for (method in main!!.getMethods()!!) {
            if (
                method!!.getName() == "onResume" &&
                    method!!.getParameterTypes()!!.isEmpty() &&
                    method!!.getReturnType() == "V" &&
                    method!!.getImplementation() != null
            )
                resume = true
        }
        require(resume, "MainActivity onResume()V hook")
        for (cls in
            listOf(
                "Ljp/naver/line/android/activity/homev2/view/HomeGcsFragment;",
                "Lcom/linecorp/line/home26/Home26Fragment;",
                "Lcom/linecorp/line/home/ui/impl/lyprecommendation/LypRecommendationViewModel;",
            )!!) {
            require(line!!.containsKey(cls), "Original presentation class " + cls!!)
        }
        val ref = classes(args[1])
        val callback = ref!!.get("Lio/github/hiro/LEINs/hooks/RemoveFlexibleContents$7;")
        require(callback != null, "Original reference callback")
        val fields = HashSet<String?>()
        for (method in callback!!.getMethods()!!) {
            if (method!!.getName() == "beforeHookedMethod") {
                for (instruction in method!!.getImplementation()!!.getInstructions()!!) {
                    if (
                        instruction is ReferenceInstruction &&
                            (instruction as ReferenceInstruction).getReference() is FieldReference
                    ) {
                        fields.add(
                            ((instruction as ReferenceInstruction).getReference() as FieldReference)
                                .getName()
                        )
                    }
                }
            }
        }
        for (field in
            listOf("removeRecommendation", "removeServiceLabels", "removeAllServices")!!) {
            require(fields.contains(field), "Reference DEX option branch " + field!!)
        }
        val options = ref!!.get("Lio/github/hiro/LEINs/LEINsOptions;")
        val optionKeys = HashSet<String?>()
        for (method in options!!.getMethods()!!) {
            if (method!!.getName() != "<init>") continue
            for (instruction in method!!.getImplementation()!!.getInstructions()!!) {
                if (
                    instruction is ReferenceInstruction &&
                        (instruction as ReferenceInstruction).getReference() is StringReference
                ) {
                    optionKeys.add(
                        ((instruction as ReferenceInstruction).getReference() as StringReference)
                            .getString()
                    )
                }
            }
        }
        for (key in
            listOf(
                "remove_Services",
                "remove_service_labels",
                "RemoveProfileNotification",
                "RemoveCommerce",
                "RemoveMini",
                "remove_recommendation",
                "remove_premium_recommendation",
            )!!) {
            require(optionKeys.contains(key), "Reference option key " + key!!)
        }
        require(
            ref!!.containsKey("Lio/github/hiro/LEINs/hooks/RemoveGcsLypRecommend;"),
            "Reference LYP hook",
        )
        require(
            ref!!.containsKey("Lio/github/hiro/LEINs/hooks/RemoveIcons;"),
            "Reference navigation hook",
        )
        val renderer = line!!.get("Lcom/linecorp/line/home/ui/impl/lyprecommendation/b;")
        require(renderer != null, "Original LYP renderer")
        require(
            hasMethod(renderer, "a", "[Ljava/lang/String;, Leh2/a1;, Lbj2/s;, Lj3/q;]", "Lri2/g;"),
            "Exact LYP renderer signature",
        )
        val model = line!!.get("Lri2/g;")
        require(model != null, "Native rendering model")
        val modelFields = HashSet<String?>()
        for (f in model!!.getFields()!!) {
            if (
                f!!.getName() == "e" &&
                    f!!.getType() == "Lri2/g;" &&
                    (f!!.getAccessFlags() and 8) != 0
            )
                modelFields.add("e")
            if (setOf("a", "b", "c")!!.contains(f!!.getName())) modelFields.add(f!!.getName())
        }
        require(
            modelFields.containsAll(setOf("a", "b", "c", "e")),
            "Raw DEX empty-model field names",
        )
        require(
            hasMethod(line!!.get("Lly8/d3;"), "a", "[Ljava/lang/Object;]", "Lly8/c3;"),
            "Flow factory contract",
        )
        require(
            hasMethod(line!!.get("Lap4/c;"), "c", "[Lly8/b3;, Lj3/q;, I]", "Lj3/l2;"),
            "Native Compose observation contract",
        )
        require(
            hasMethod(line!!.get("Lly8/c3;"), "setValue", "[Ljava/lang/Object;]", "V"),
            "Mutable flow update contract",
        )
        require(
            hasInheritedMethod(
                line,
                "Lj3/l2;",
                "getValue",
                "[]",
                "Ljava/lang/Object;",
                HashSet<String?>(),
            ),
            "Observed preference read contract (including inherited API)",
        )
        println("PASS: " + count + " original/reference DEX assertions")
    }

    @Throws(Exception::class)
    fun classes(file: String?): Map<String?, ClassDef?>? {
        val container = DexFileFactory.loadDexContainer(File(file), Opcodes.getDefault())
        val result = HashMap<String?, ClassDef?>()
        for (name in container!!.getDexEntryNames()!!) {
            for (cls in container!!.getEntry(name)!!.getDexFile()!!.getClasses()!!) result.put(
                cls!!.getType(),
                cls,
            )
        }
        return result
    }

    fun hasMethod(cls: ClassDef?, name: String?, params: String?, result: String?): Boolean {
        if (cls == null) return false
        for (method in cls!!.getMethods()!!) {
            if (
                method!!.getName() == name &&
                    method!!.getParameterTypes()!!.toString() == params &&
                    method!!.getReturnType() == result
            )
                return true
        }
        return false
    }

    fun hasInheritedMethod(
        classes: Map<String?, ClassDef?>?,
        type: String?,
        name: String?,
        params: String?,
        result: String?,
        visited: MutableSet<String?>?,
    ): Boolean {
        if (type == null || !visited!!.add(type)) return false
        val cls = classes!!.get(type)
        if (cls == null) return false
        if (hasMethod(cls, name, params, result)) return true
        if (hasInheritedMethod(classes, cls!!.getSuperclass(), name, params, result, visited))
            return true
        for (iface in cls!!.getInterfaces()!!) {
            if (hasInheritedMethod(classes, iface, name, params, result, visited)) return true
        }
        return false
    }

    fun require(condition: Boolean, name: String?) {
        if (!condition) throw AssertionError(name)
        count++
    }
}
