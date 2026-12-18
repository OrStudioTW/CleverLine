package tw.orstudio.cleverline.resolver

import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import tw.orstudio.cleverline.resolver.SemanticRules.Companion.LIST
import tw.orstudio.cleverline.resolver.SemanticRules.Companion.SET
import tw.orstudio.cleverline.resolver.SemanticRules.Companion.STRING

class NativeMuteRules(private val graph: DexGraph) {
    fun extend(base: Bindings): Bindings {
        val owner = base.fields.getValue("chatId").substringBefore("->")
        val label = if (base.capability == "menu") "isNotificationEnabled=" else "isNotificationOn="
        val notification = graph.labelledField(owner, label, "Z")
        val extra = BindingBuilder(base.capability)
        extra.field("notificationOn", notification)
        if (base.capability in setOf("xml", "compose")) {
            extra.field("validChat", graph.labelledField(owner, "isValidChat=", "Z"))
        }
        if (base.capability == "compose") {
            val trailing = graph.method(base.methods.getValue("trailing"))
            val composer = trailing.parameterTypes[4].toString()
            val modifier = trailing.parameterTypes[1].toString()
            val title = unique("chat title with mute", graph.find(Query(field = notification.toString())).filter {
                it.matches(listOf(owner, modifier, null, "Ljava/lang/Long;", "Z", composer, "I", "I"), "V", true) &&
                    graph.fields(it).any { reference -> reference.toString() == extra.fields["validChat"] }
            })
            val line = unique("chat title content", graph.calls(title).filter {
                val parameters = it.parameterTypes
                it.definingClass == title.definingClass && it.returnType == "V" &&
                    (parameters.size == 10 || parameters.size == 11 && parameters[1] == modifier) &&
                    parameters[0] == STRING && parameters.takeLast(7).take(2) == listOf(LIST, LIST) &&
                    it.parameterTypes.takeLast(2) == listOf(composer, "I") && it.returnType == "V"
            }.distinctBy { it.toString() })
            val body = graph.method(line.toString())
            val render = unique("chat title icon renderer", graph.calls(body).filter {
                it.parameterTypes == listOf(LIST, STRING, "Ljava/lang/Long;", LIST, composer, "I") &&
                    it.returnType == "V" && it.definingClass == title.definingClass
            })
            val flow = RegisterFlow(graph, body)
            val site = flow.code.indices.single {
                (flow.code[it] as? ReferenceInstruction)?.reference?.toString() == render.toString()
            }
            check(flow.arguments(site)[3] == Origin.Parameter(line.parameterTypes.size - 6))
            check(flow.code.filterIsInstance<NarrowLiteralInstruction>().any { it.narrowLiteral == 196608 })
            val icons = graph.fields(title).filter { it.type.startsWith("L") && it.definingClass != owner }
                .groupBy { it.definingClass }.filterValues { group -> group.map { it.type }.distinct().size == 1 && group.size >= 3 }
            val native = unique("chat title mute icon", icons.mapNotNull { (holder, fields) ->
                if (holder.startsWith("Ljava/")) return@mapNotNull null
                val init = graph.methods(holder).singleOrNull { it.name == "<clinit>" } ?: return@mapNotNull null
                if (!graph.strings(init).containsAll(listOf("mute", "draft", "block"))) return@mapNotNull null
                val initFlow = RegisterFlow(graph, init)
                val instance = unique("mute icon construction", initFlow.code.indices.mapNotNull { index ->
                    val call = (initFlow.code[index] as? ReferenceInstruction)?.reference as? MethodReference
                    if (call?.name != "<init>" || call.parameterTypes != listOf("I", SET, "J", STRING, "I")) return@mapNotNull null
                    val args = initFlow.arguments(index)
                    if (args.getOrNull(5) == Origin.Text("mute")) args.first() as? Origin.Instance else null
                })
                initFlow.code.indices.singleOrNull { index ->
                    val op = initFlow.code[index]
                    op.opcode.name == "sput-object" && initFlow.origin(index, (op as OneRegisterInstruction).registerA) == instance
                }?.let { index ->
                    val field = (initFlow.code[index] as ReferenceInstruction).reference as FieldReference
                    fields.singleOrNull { it.toString() == field.toString() }
                }
            })
            val constructor = unique("title icon constructor", graph.methods(native.type).filter {
                it.name == "<init>" && it.matches(listOf("I", SET, "J", "Z", "F", "F", STRING), "V", false)
            })
            extra.method("title", title)
            extra.method("titleContent", line)
            extra.field("nativeMute", native)
            extra.field("titleImage", graph.constructorField(constructor, 0))
            extra.field("titleTag", graph.constructorField(constructor, 6))
        }
        return base.copy(fields = base.fields + extra.fields, methods = base.methods + extra.methods)
    }
}
