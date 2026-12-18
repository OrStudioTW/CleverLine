package tw.orstudio.cleverline.resolver

import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import java.lang.reflect.Modifier
import tw.orstudio.cleverline.resolver.SemanticRules.Companion.MAP
import tw.orstudio.cleverline.resolver.SemanticRules.Companion.OBJECT
import tw.orstudio.cleverline.resolver.SemanticRules.Companion.STRING

class RecallTraceRules(private val graph: DexGraph) {
    fun resolve(recall: Bindings): Bindings = BindingBuilder("recallTrace").run {
        val talk = type("talk", recall.types.getValue("talk"))
        val sync = unique("full message sync", graph.methods(talk).filter { candidate ->
            val prefix = if (Modifier.isStatic(candidate.accessFlags)) listOf(talk) else emptyList()
            candidate.matches(prefix + listOf(STRING, null, "J", "Z", "Z", null), OBJECT) &&
                "FullSync-Message" in graph.strings(candidate)
        })
        method("sync", sync)
        val message = type("message", sync.parameterTypes[sync.parameterTypes.size - 5].toString())
        field("server", graph.labelledField(message, "id:", STRING))
        field("sender", graph.labelledField(message, "from:", STRING))
        field("metadata", graph.labelledField(message, "contentMetadata:", MAP))
        val render = graph.methods(message).single { it.name == "toString" && it.parameterTypes.isEmpty() }
        field("text", labelledRead(render, "hasText:", STRING))
        val content = labelledRead(render, "contentType:", null)
        check(graph.clazz(content.type).superclass == "Ljava/lang/Enum;")
        field("content", content)
        val references = graph.fields(sync).map { it.toString() }.toSet()
        val enums = graph.fields(sync).filter {
            it.definingClass == it.type && !it.type.startsWith("Ljava/") && !it.type.startsWith("Landroid/")
        }.map { it.type }.distinct().filter { graph.clazz(it).superclass == "Ljava/lang/Enum;" }
        fun referencedEnum(labels: List<String>): String = unique("sync enum $labels", enums.filter { owner ->
            val init = graph.methods(owner).singleOrNull { it.name == "<clinit>" } ?: return@filter false
            graph.strings(init).containsAll(labels) &&
                labels.all { graph.enumConstant(owner, it).toString() in references }
        })
        val metadata = referencedEnum(listOf("KEY_UNSENT_MESSAGE", "KEY_SILENTLY_UNSENT"))
        check(graph.strings(graph.methods(metadata).single { it.name == "<clinit>" })
            .containsAll(listOf("UNSENT", "SILENTLY_UNSENT")))
        val history = referencedEnum(listOf("UNSENT", "UNSENT_NO_MARK", "UNSENT_SILENT"))
        val model = unique("converted history model", graph.calls(sync).filter {
            it.name == "<init>" && it.parameterTypes.size == 1
        }.map { it.parameterTypes.single().toString() }.distinct().filter { owner ->
            owner.startsWith("L") && !owner.startsWith("Ljava/") &&
                graph.fields(owner).any { it.type == history && !Modifier.isStatic(it.accessFlags) }
        })
        val converter = unique("history converter", graph.methods(talk).flatMap { graph.calls(it) }
            .filter { it.returnType == model && it.parameterTypes.size == 2 }
            .distinctBy { it.toString() }.map { graph.method(it.toString()) }.filter { candidate ->
                graph.fields(candidate).any { it.definingClass == metadata && it.toString() in references }
            })
        val values = "Landroid/content/ContentValues;"
        val writers = graph.methods(converter.definingClass).filter {
            it.parameterTypes == listOf(model) && it.returnType.startsWith("L")
        }.flatMap { graph.methods(it.returnType) }.filter { candidate ->
            candidate.matches(emptyList(), values, false) &&
                graph.fields(candidate).any { it.type == history } &&
                graph.fields(candidate).any { it.type == content.type } &&
                graph.calls(candidate).count { it.definingClass == values && it.name == "put" } >= 5
        }.distinctBy { it.toString() }
        val writer = unique("history content values", writers)
        method("modelValues", writer)
        val getter = unique("wire content code", graph.calls(writer).filter {
            it.definingClass == content.type && it.returnType == "I" && it.parameterTypes.isEmpty()
        }.distinctBy { it.toString() })
        method("contentCode", graph.method(getter.toString()))
        build()
    }

    private fun labelledRead(render: Method, label: String, expected: String?): FieldReference {
        val code = graph.instructions(render)
        val start = unique("message label $label", code.indices.filter { index ->
            ((code[index] as? ReferenceInstruction)?.reference as? StringReference)?.string?.endsWith(label) == true
        })
        val read = code.drop(start + 1).take(4).first { it.opcode.name == "iget-object" }
        val field = (read as ReferenceInstruction).reference as FieldReference
        check(field.definingClass == render.definingClass && (expected == null || field.type == expected))
        return graph.field(field.toString())
    }
}
