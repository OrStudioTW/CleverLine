package tw.orstudio.cleverline.resolver

import com.android.tools.smali.dexlib2.iface.Field
import com.android.tools.smali.dexlib2.iface.instruction.*
import com.android.tools.smali.dexlib2.iface.reference.*

/** Read the wire-field name -> descriptor -> actual serializer value relationship. */
fun DexGraph.thriftField(owner: String, name: String, expected: String): Field {
    val init=unique("Thrift schema initializer",methods(owner).filter {it.name=="<clinit>"})
    val flow=RegisterFlow(this,init)
    val descriptors=mutableSetOf<String>()
    for(i in flow.code.indices) {
        val constructor=(flow.code[i] as? ReferenceInstruction)?.reference as? MethodReference ?: continue
        if(constructor.name!="<init>" || constructor.parameterTypes!=listOf(SemanticRules.STRING,"B","S"))continue
        val args=flow.arguments(i)
        if(args.getOrNull(1)!=Origin.Text(name))continue
        val instance=args[0]
        for(j in i+1 until flow.code.size) {
            val ins=flow.code[j];val field=(ins as? ReferenceInstruction)?.reference as? FieldReference ?: continue
            if(ins.opcode.name=="sput-object" && ins is OneRegisterInstruction && field.definingClass==owner &&
                flow.origin(j,ins.registerA)==instance)descriptors.add(field.toString())
        }
    }
    val descriptor=unique("wire field $owner $name",descriptors.toList())
    val values=mutableSetOf<String>()
    for(m in find(Query(field=descriptor))) {
        if(m.name=="<clinit>")continue
        val trace=RegisterFlow(this,m)
        var protocol: Origin?=null
        var selected=false
        for(i in trace.code.indices) {
            val call=(trace.code[i] as? ReferenceInstruction)?.reference as? MethodReference ?: continue
            val args=trace.arguments(i)
            val argument=args.getOrNull(1)
            if(argument is Origin.Field && argument.descriptor.startsWith("$owner->") && field(argument.descriptor).type==field(descriptor).type) {
                selected=argument.descriptor==descriptor;protocol=args.firstOrNull();continue
            }
            if(selected && protocol!=null && args.firstOrNull()==protocol && call.parameterTypes==listOf(expected) && call.returnType=="V") {
                val value=argument as? Origin.Field ?: continue
                val f=field(value.descriptor)
                if(f.definingClass==owner && f.type==expected)values.add(f.toString())
            }
        }
    }
    return field(unique("serialized $owner $name",values.toList()))
}

fun DexGraph.enumConstant(type: String, literal: String): Field {
    val init=unique("enum initialization",methods(type).filter {it.name=="<clinit>"})
    val flow=RegisterFlow(this,init);val instances=mutableSetOf<Origin?>()
    for(i in flow.code.indices) {
        val call=(flow.code[i] as? ReferenceInstruction)?.reference as? MethodReference ?: continue
        if (call.name != "<init>" || call.definingClass !in listOf(type, "Ljava/lang/Enum;")) continue
        val arguments = flow.arguments(i)
        val instance = arguments.firstOrNull() as? Origin.Instance ?: continue
        if (instance.type == type && arguments.getOrNull(1) == Origin.Text(literal)) instances.add(instance)
    }
    val result=flow.code.indices.mapNotNull {i ->
        val ins=flow.code[i];val f=(ins as? ReferenceInstruction)?.reference as? FieldReference
        if(ins.opcode.name=="sput-object" && ins is OneRegisterInstruction && f?.type==type && flow.origin(i,ins.registerA) in instances)f else null
    }.distinctBy {it.toString()}
    return field(unique("enum literal $literal",result).toString())
}
