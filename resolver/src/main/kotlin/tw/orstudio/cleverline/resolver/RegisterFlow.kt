package tw.orstudio.cleverline.resolver

import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.*
import com.android.tools.smali.dexlib2.iface.reference.*
import java.lang.reflect.Modifier
import java.util.ArrayDeque

sealed class Origin {
    data class Parameter(val index: Int): Origin()
    data object Receiver: Origin()
    data class Field(val descriptor: String,val receiver: Origin? = null): Origin()
    data class Text(val value: String): Origin()
    data class Number(val value: Long): Origin()
    data class Instance(val type: String, val index: Int): Origin()
    data class Call(val descriptor: String, val site: Int): Origin()
    data class Typed(val type: String): Origin()
    data class OrInputs(val parameters: Set<Int>): Origin()
}

/** Conservative forward dataflow. At joins, conflicting/unknown origins stay unknown.
 * Includes conditional/switch and exception edges; never chooses a predecessor at a join.
 */
class RegisterFlow(private val g: DexGraph, val method: Method, private val captured: Map<String,Origin> = emptyMap(), parameters: Map<Int,Origin> = emptyMap()) {
    val code=g.instructions(method)
    private val count=method.implementation?.registerCount ?: 0
    private val states=arrayOfNulls<Array<Origin?>>(code.size)
    private val successors=Array(code.size){mutableSetOf<Int>()}
    private val offsets=IntArray(code.size)
    private val indexes=mutableMapOf<Int,Int>()

    init {
        var address=0
        code.forEachIndexed { i, instruction -> offsets[i]=address;indexes[address]=i;address+=instruction.codeUnits }
        if(code.isNotEmpty()) {
            val initial=arrayOfNulls<Origin>(count+1)
            val widths=method.parameterTypes.map { if(it.toString() in listOf("J","D")) 2 else 1 }
            var reg=count-widths.sum()
            if(!Modifier.isStatic(method.accessFlags)) initial[reg-1]=Origin.Receiver
            widths.forEachIndexed { i,w -> initial[reg]=parameters[i] ?: Origin.Parameter(i);reg+=w }
            states[0]=initial
            val queue=ArrayDeque<Int>();queue.add(0)
            var steps=0
            while(queue.isNotEmpty()) {
                check(++steps < maxOf(10000,code.size*(count+2)*4)) { "Dataflow did not converge" }
                val i=queue.removeFirst();val state=states[i]!!.copyOf()
                apply(i,state)
                val op=code[i].opcode.name
                val branches=mutableListOf<Int>()
                val offset=code[i] as? OffsetInstruction
                if(op.startsWith("goto")) indexes[offsets[i]+offset!!.codeOffset]?.let(branches::add)
                else if(op=="packed-switch" || op=="sparse-switch") {
                    val payload=indexes[offsets[i]+offset!!.codeOffset]?.let {code[it] as? SwitchPayload}
                        ?: error("Invalid switch payload")
                    val value=(state[(code[i] as OneRegisterInstruction).registerA] as? Origin.Number)?.value
                    payload.switchElements.filter {value==null || it.key.toLong()==value}.forEach { indexes[offsets[i]+it.offset]?.let(branches::add) }
                    if((value==null || payload.switchElements.none {it.key.toLong()==value}) && i+1<code.size)branches.add(i+1)
                } else if(!op.startsWith("return") && op!="throw") {
                    val test=if(op.startsWith("if-"))condition(i,state) else null
                    if(test!=true && i+1<code.size)branches.add(i+1)
                    if(op.startsWith("if-") && test!=false) indexes[offsets[i]+offset!!.codeOffset]?.let(branches::add)
                }
                for(next in branches.distinct()) {successors[i].add(next);if(merge(next,state))queue.add(next)}
                for(block in method.implementation!!.tryBlocks) {
                    if(offsets[i] in block.startCodeAddress until block.startCodeAddress+block.codeUnitCount) {
                        for(handler in block.exceptionHandlers) indexes[handler.handlerCodeAddress]?.let { next ->
                            successors[i].add(next)
                            // Exceptions can precede an instruction's write; merge both states.
                            val exceptionState=states[i]!!.copyOf();exceptionState[count]=null
                            if(merge(next,exceptionState))queue.add(next)
                        }
                    }
                }
            }
        }
    }

    private fun condition(index: Int,state: Array<Origin?>): Boolean? {
        val ins=code[index];val op=ins.opcode.name
        val a=(state[(ins as OneRegisterInstruction).registerA] as? Origin.Number)?.value ?: return null
        val b=if(op.endsWith("z"))0L else (state[(ins as TwoRegisterInstruction).registerB] as? Origin.Number)?.value ?: return null
        return when(op.removeSuffix("z")) {
            "if-eq"->a==b;"if-ne"->a!=b;"if-lt"->a<b;"if-ge"->a>=b;"if-gt"->a>b;"if-le"->a<=b;else->null
        }
    }

    private fun merge(index: Int, incoming: Array<Origin?>): Boolean {
        val previous=states[index]
        if(previous==null) {states[index]=incoming.copyOf();return true}
        var changed=false
        previous.indices.forEach { r -> if(previous[r]!=null && previous[r]!=incoming[r]) {previous[r]=null;changed=true} }
        return changed
    }

    private fun apply(index: Int, state: Array<Origin?>) {
        val ins=code[index];val op=ins.opcode.name
        val one=ins as? OneRegisterInstruction; val two=ins as? TwoRegisterInstruction
        val ref=(ins as? ReferenceInstruction)?.reference
        val result=state[count];state[count]=null
        when {
            op.startsWith("move-result") && one!=null -> state[one.registerA]=result
            op.startsWith("move") && two!=null -> state[two.registerA]=state[two.registerB]
            op=="const-string" || op=="const-string/jumbo" -> state[one!!.registerA]=Origin.Text((ref as StringReference).string)
            op.startsWith("const") && ins is WideLiteralInstruction -> state[one!!.registerA]=Origin.Number(ins.wideLiteral)
            op=="new-instance" -> state[one!!.registerA]=Origin.Instance((ref as TypeReference).type,index)
            (op.startsWith("iget") || op.startsWith("sget")) && ref is FieldReference -> {
                val receiver=if(op.startsWith("iget"))state[two!!.registerB] else null
                state[one!!.registerA]=captured[ref.toString()] ?: Origin.Field(ref.toString(),receiver.takeIf {it is Origin.Parameter || it==Origin.Receiver})
            }
            op=="check-cast" && ref is TypeReference -> {
                val current=state[one!!.registerA]
                if(current==null || current is Origin.Typed || current is Origin.Call && current.descriptor.endsWith(")Ljava/lang/Object;"))state[one.registerA]=Origin.Typed(ref.type)
            }
            op.startsWith("or-int") -> {
                fun inputs(value:Origin?)=when(value) {is Origin.Parameter->setOf(value.index);is Origin.OrInputs->value.parameters;else->emptySet()}
                val sources=when(ins) {
                    is ThreeRegisterInstruction->listOf(state[ins.registerB],state[ins.registerC])
                    is NarrowLiteralInstruction->listOf(state[two!!.registerB])
                    else->listOf(state[two!!.registerA],state[two.registerB])
                }
                val parameters=sources.flatMap {inputs(it)}.toSet()
                state[one!!.registerA]=if(parameters.isEmpty())null else Origin.OrInputs(parameters)
            }
            op.startsWith("invoke-") && ref is MethodReference -> {
                val args=registers(ins).map {state[it]}
                state[count]=when {
                    ref.definingClass=="Ljava/lang/StringBuilder;" && ref.name=="append" -> args.firstOrNull()
                    ref.definingClass in listOf("Ljava/lang/Long;","Ljava/lang/Integer;") && ref.name in listOf("longValue","intValue") -> args.firstOrNull()
                    ref.name in listOf("valueOf","toString") && ref.definingClass in listOf("Ljava/lang/Long;","Ljava/lang/Integer;","Ljava/lang/String;") && Modifier.isStatic(g.methodOrExternalFlags(ref)) -> args.firstOrNull()
                    else -> Origin.Call(ref.toString(),index)
                }
            }
            ins.opcode.setsRegister() && one!=null -> state[one.registerA]=null
        }
        if(ins.opcode.setsWideRegister() && one!=null && one.registerA+1<count)state[one.registerA+1]=null
    }

    fun origin(index: Int, register: Int) = states.getOrNull(index)?.getOrNull(register)
    fun reachable(index: Int)=states.getOrNull(index)!=null
    /** Every reachable path to the value must pass its label, including exception edges. */
    fun dominates(label: Int,value: Int): Boolean {
        if(!reachable(label)||!reachable(value))return false
        if(label==value || label==0)return true
        val queue=ArrayDeque<Int>();val seen=mutableSetOf<Int>();queue.add(0)
        while(queue.isNotEmpty()) {
            val at=queue.removeFirst()
            if(at==label || !seen.add(at))continue
            if(at==value)return false
            successors[at].forEach(queue::add)
        }
        return true
    }
    fun arguments(index: Int) = registers(code[index]).map {origin(index,it)}
    companion object {
        fun registers(ins: Instruction): List<Int> = when(ins) {
            is FiveRegisterInstruction -> listOf(ins.registerC,ins.registerD,ins.registerE,ins.registerF,ins.registerG).take(ins.registerCount)
            is RegisterRangeInstruction -> (ins.startRegister until ins.startRegister+ins.registerCount).toList()
            else -> emptyList()
        }
    }
}

private fun DexGraph.methodOrExternalFlags(ref: MethodReference): Int =
    runCatching {method(ref.toString()).accessFlags}.getOrElse { if(ref.name in listOf("valueOf","toString") && ref.parameterTypes.isNotEmpty()) Modifier.STATIC else 0 }
