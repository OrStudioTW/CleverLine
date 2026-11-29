package tw.orstudio.cleverline.resolver

import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.*
import com.android.tools.smali.dexlib2.iface.reference.*
import java.lang.reflect.Modifier

/** Follow StringBuilder arguments through R8's extracted append helpers. The labels and
 * values must reach the same builder; hoisted field reads and reordered fields are safe.
 */
class StringRoles(private val g: DexGraph) {
    data class Step(val flow: RegisterFlow,val site: Int)
    data class Append(val builder: Origin?, val value: Origin?,val path: List<Step>)
    private data class Render(val appends: List<Append>, val result: Origin?)
    private var budget=12000
    fun fields(method: Method, label: String, owner: String, expected: String): List<String> {
        val events=render(method,emptyList(),Origin.Receiver,"root",0,emptyList()).appends
        val found=mutableSetOf<String>()
        for(i in events.indices) {
            if((events[i].value as? Origin.Text)?.value?.endsWith(label)!=true || events[i].builder==null)continue
            for(next in events.drop(i+1)) {
                if(next.builder!=events[i].builder)continue
                val value=next.value
                if(value is Origin.Text && value.value!="null")break
                if(value is Origin.Field) {
                    val f=g.field(value.descriptor)
                    if(f.definingClass==owner && f.type==expected && value.receiver==Origin.Receiver && dominates(events[i],next))found.add(f.toString())
                }
            }
        }
        return found.toList()
    }

    private fun dominates(label:Append,value:Append):Boolean {
        for((a,b) in label.path.zip(value.path)) {
            if(a.flow!==b.flow)return false
            if(a.site!=b.site)return a.flow.dominates(a.site,b.site)
        }
        return label.path==value.path
    }

    private fun render(method: Method, parameters: List<Origin?>, receiver: Origin?, context: String, depth: Int, path:List<Step>): Render {
        val flow=RegisterFlow(g,method)
        budget-=flow.code.size;check(budget>=0) {"Formatter trace exceeds budget"}
        val aliases=mutableMapOf<Origin,Origin?>()
        fun mapped(origin: Origin?): Origin? {
            if(origin==null)return null
            if(aliases.containsKey(origin))return aliases[origin]
            return when(origin) {
                is Origin.Parameter->parameters.getOrNull(origin.index)
                Origin.Receiver->receiver
                is Origin.Field->origin.copy(receiver=mapped(origin.receiver))
                is Origin.Instance->origin.copy(type="$context:${origin.type}")
                is Origin.Call->origin.copy(descriptor="$context:${origin.descriptor}")
                else->origin
            }
        }
        val events=mutableListOf<Append>()
        for(i in flow.code.indices) {
            if(!flow.reachable(i))continue
            val call=(flow.code[i] as? ReferenceInstruction)?.reference as? MethodReference ?: continue
            val args=flow.arguments(i).map(::mapped)
            if(call.definingClass=="Ljava/lang/StringBuilder;" && call.name in listOf("append","<init>") && call.parameterTypes.isNotEmpty()) {
                events.add(Append(args.firstOrNull(),args.getOrNull(1),path+Step(flow,i)))
                continue
            }
            if(depth>=4 || call.definingClass.startsWith("Ljava/") || call.definingClass.startsWith("Landroid/"))continue
            val helper=runCatching {g.method(call.toString())}.getOrNull() ?: continue
            val helperCode=g.instructions(helper)
            if(helperCode.size !in 1..700)continue
            val formatSignature=call.returnType in listOf("Ljava/lang/StringBuilder;","Ljava/lang/String;") || call.parameterTypes.contains("Ljava/lang/StringBuilder;")
            if(!formatSignature)continue
            if(g.calls(helper).none {it.definingClass=="Ljava/lang/StringBuilder;" && it.name in listOf("append","<init>")} )continue
            val static=Modifier.isStatic(helper.accessFlags)
            val parameters=call.parameterTypes.indices.map {p -> args.getOrNull(parameterSlot(call,p,static))}
            val traced=render(helper,parameters,if(static)null else args.firstOrNull(),"$context/$i",depth+1,path+Step(flow,i))
            events.addAll(traced.appends)
            if(call.returnType=="Ljava/lang/StringBuilder;")aliases[Origin.Call(call.toString(),i)]=traced.result
        }
        val returned=flow.code.indices.filter {flow.code[it].opcode.name=="return-object"}.map {
            mapped(flow.origin(it,(flow.code[it] as OneRegisterInstruction).registerA))
        }.distinct().singleOrNull()
        return Render(events,returned)
    }
}
