package tw.orstudio.cleverline.resolver

import com.android.tools.smali.dexlib2.iface.*
import com.android.tools.smali.dexlib2.iface.instruction.*
import com.android.tools.smali.dexlib2.iface.reference.*
import java.lang.reflect.Modifier

fun DexGraph.hierarchy(type: String): List<ClassDef> {
    val result=mutableListOf<ClassDef>();val seen=mutableSetOf<String>()
    fun visit(t: String) {
        if(!seen.add(t))return
        val c=runCatching {clazz(t)}.getOrNull() ?: return
        result.add(c);c.superclass?.let(::visit);c.interfaces.forEach(::visit)
    }
    visit(type);return result
}
fun DexGraph.subtype(type: String, base: String)=type==base || hierarchy(type).any {it.type==base || it.superclass==base || base in it.interfaces}
fun DexGraph.inherited(type: String, name: String, params: List<String?>, result: String): Method =
    unique("inherited $type $name",hierarchy(type).asSequence().flatMap {it.methods.asSequence()}
        .filter {it.name==name && it.matches(params,result,false)}.distinctBy {it.name+it.parameterTypes+it.returnType}.toList())

fun parameterSlot(method: MethodReference, index: Int, static: Boolean=false): Int =
    (if(static)0 else 1)+method.parameterTypes.take(index).sumOf {if(it.toString() in listOf("J","D"))2 else 1}

fun DexGraph.constructorField(constructor: Method, parameter: Int, seen: Set<String> = emptySet()): Field {
    val key="$constructor/$parameter";check(key !in seen)
    val flow=RegisterFlow(this,constructor);val result=mutableSetOf<String>()
    for(i in flow.code.indices) {
        val ins=flow.code[i];val ref=(ins as? ReferenceInstruction)?.reference
        if(ins.opcode.name.startsWith("iput") && ref is FieldReference && ins is TwoRegisterInstruction &&
            flow.origin(i,ins.registerA)==Origin.Parameter(parameter) && flow.origin(i,ins.registerB)==Origin.Receiver)result.add(ref.toString())
        if(ref is MethodReference && ref.name=="<init>" && ref.definingClass!= "Ljava/lang/Object;") {
            val args=flow.arguments(i)
            if(args.firstOrNull()!=Origin.Receiver)continue
            for(p in ref.parameterTypes.indices) if(args.getOrNull(parameterSlot(ref,p))==Origin.Parameter(parameter)) {
                runCatching {constructorField(method(ref.toString()),p,seen+key)}.getOrNull()?.let {result.add(it.toString())}
            }
        }
    }
    return field(unique("constructor role $key",result.toList()))
}

fun DexGraph.unit(builder: BindingBuilder) {
    val text=unique("native Kotlin Unit",find(Query(strings=listOf("kotlin.Unit"),params=emptyList(),returns=SemanticRules.STRING)).filter {
        it.name=="toString" && fields(it.definingClass).any {f->Modifier.isStatic(f.accessFlags)&&f.type==it.definingClass}
    })
    builder.type("unit",text.definingClass)
    builder.field("unit",unique("Unit singleton",fields(text.definingClass).filter {Modifier.isStatic(it.accessFlags)&&it.type==text.definingClass}))
}

fun DexGraph.flow(composer: String,builder: BindingBuilder) {
    val factories=find(Query(params=listOf(SemanticRules.OBJECT),static=true)).filter {m ->
        m.returnType.startsWith("L") && runCatching {
            val methods=hierarchy(m.returnType).flatMap {it.methods.toList()}
            methods.any {it.name=="getValue" && it.matches(emptyList(),SemanticRules.OBJECT,false)} &&
                methods.any {it.name=="setValue" && it.matches(listOf(SemanticRules.OBJECT),"V",false)} &&
                methods.any {it.name=="collect" && it.parameterTypes.size==2 && it.parameterTypes[1]=="Lkotlin/coroutines/Continuation;"}
        }.getOrDefault(false) && calls(m).any {it.name=="<init>" && it.definingClass==m.returnType}
    }
    val factory=unique("mutable state flow factory",factories)
    val collect=unique("native Compose state observation",find(Query(params=listOf(null,composer,"I"),static=true)).filter {m ->
        subtype(factory.returnType,m.parameterTypes[0].toString()) && m.returnType.startsWith("L") &&
            runCatching {hierarchy(m.returnType).any {c ->c.methods.any {it.name=="getValue" && it.matches(emptyList(),SemanticRules.OBJECT,false)}}}.getOrDefault(false)
    })
    builder.method("makeFlow",factory);builder.method("collect",collect)
    builder.type("flow",collect.parameterTypes[0].toString());builder.type("flowValue",factory.returnType)
    builder.method("value",inherited(collect.returnType,"getValue",emptyList(),SemanticRules.OBJECT))
}
