package tw.orstudio.cleverline.resolver

import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.*
import com.android.tools.smali.dexlib2.iface.reference.*

/** R8 merges unrelated lambdas behind a captured discriminator. Trace the constructor's
 * actual constants before accepting a reachable business anchor in invoke(). */
data class LambdaCapture(val type: String,val constants: Map<String,Origin>) {
    fun flows(g: DexGraph)=g.methods(type).filter {it.name=="invoke"}.map {RegisterFlow(g,it,constants)}
}

fun DexGraph.capture(flow: RegisterFlow,value: Origin?,depth: Int=0): LambdaCapture? {
    if(depth>4)return null
    if(value is Origin.Field) {
        val field=field(value.descriptor)
        val init=methods(field.definingClass).singleOrNull {it.name=="<clinit>"} ?: return null
        val initFlow=RegisterFlow(this,init)
        val sources=initFlow.code.indices.mapNotNull {i ->
            val ins=initFlow.code[i]
            if(ins.opcode.name=="sput-object" && (ins as? ReferenceInstruction)?.reference?.toString()==field.toString())
                initFlow.origin(i,(ins as OneRegisterInstruction).registerA) else null
        }.distinct()
        return capture(initFlow,sources.singleOrNull(),depth+1)
    }
    val instance=value as? Origin.Instance ?: return null
    val calls=flow.code.indices.filter {i ->
        val ref=(flow.code[i] as? ReferenceInstruction)?.reference as? MethodReference
        ref?.name=="<init>" && ref.definingClass==instance.type && flow.arguments(i).firstOrNull()==instance
    }
    if(calls.isEmpty() && fields(instance.type).none {!java.lang.reflect.Modifier.isStatic(it.accessFlags) && it.type in listOf("I","B","S","Z","J")})return LambdaCapture(instance.type,emptyMap())
    val i=calls.singleOrNull() ?: return null
    val ref=(flow.code[i] as ReferenceInstruction).reference as MethodReference
    val ctor=method(ref.toString());val args=flow.arguments(i)
    val constants=linkedMapOf<String,Origin>()
    for(p in ref.parameterTypes.indices) {
        val argument=args.getOrNull(parameterSlot(ref,p))
        if(argument is Origin.Number || argument is Origin.Text) {
            val field=runCatching {constructorField(ctor,p)}.getOrNull() ?: return null
            constants[field.toString()]=argument
        }
    }
    return LambdaCapture(instance.type,constants)
}

fun RegisterFlow.reachableReferences(): List<Reference> = code.indices.filter(::reachable)
    .mapNotNull {(code[it] as? ReferenceInstruction)?.reference}

fun DexGraph.assignedLambdas(constructor: Method,field: FieldReference): List<LambdaCapture> {
    val flow=RegisterFlow(this,constructor)
    return flow.code.indices.mapNotNull {i ->
        val ins=flow.code[i]
        if(ins.opcode.name=="iput-object" && (ins as? ReferenceInstruction)?.reference?.toString()==field.toString())
            capture(flow,flow.origin(i,(ins as TwoRegisterInstruction).registerA)) else null
    }.distinct()
}
