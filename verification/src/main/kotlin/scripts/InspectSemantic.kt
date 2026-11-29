package scripts

import tw.orstudio.cleverline.resolver.*
import com.android.tools.smali.dexlib2.iface.instruction.*
import java.io.File

/** Developer-only APK metadata inspection; never connects to a device. */
object InspectSemantic {
    @JvmStatic fun main(args: Array<String>) {
        if (args[1] == "--implementors") {
            CompareHostDex.classes(args[0]).values
                .filter { args[2] in it.interfaces }
                .forEach { c -> println("${c.type} super=${c.superclass} methods=${c.methods.count()}") }
            return
        }
        if (args[1] == "--literal") {
            val target = args[2].removePrefix("0x").toLong(16).toInt()
            CompareHostDex.classes(args[0]).values.asSequence().flatMap { it.methods.asSequence() }
                .filter { method -> method.implementation?.instructions?.any {
                    (it as? NarrowLiteralInstruction)?.narrowLiteral == target
                } == true }
                .forEach(::println)
            return
        }
        if (args[1] == "--names") {
            CompareHostDex.classes(args[0]).keys.asSequence()
                .filter { it.contains(args[2], ignoreCase = true) }
                .forEach(::println)
            return
        }
        DexGraph(listOf(File(args[0]))).use { g ->
            if(args[1]=="--classes") {
                for(type in args.drop(2)) {
                    val c=g.clazz(type)
                    println("CLASS ${c.type}")
                    c.fields.forEach { println("FIELD $it") }
                    c.methods.forEach { println("METHOD $it") }
                }
            } else if(args[1]=="--call") {
                for(m in g.find(Query(call=args[2])))println("$m\n  ${g.fields(m).distinct()}")
            } else if(args[1]=="--field") {
                for(m in g.find(Query(field=args[2])))println("$m\n  ${g.strings(m)}")
            } else if (args[1] == "--strings") {
                for (m in g.find(Query(strings=args.drop(2)))) println("${m}\n  ${g.strings(m)}")
            } else {
                val c=g.clazz(args[1]); println("${c.type} super=${c.superclass} interfaces=${c.interfaces}")
                c.fields.forEach { println("FIELD $it flags=${it.accessFlags}") }
                for (m in c.methods) {
                    println("METHOD $m flags=${m.accessFlags}")
                    if (args.size>2 && m.name in args.drop(2)) g.instructions(m).forEachIndexed { i, ins ->
                        val regs=when(ins) {
                            is FiveRegisterInstruction -> listOf(ins.registerC,ins.registerD,ins.registerE,ins.registerF,ins.registerG).take(ins.registerCount)
                            is ThreeRegisterInstruction -> listOf(ins.registerA,ins.registerB,ins.registerC)
                            is TwoRegisterInstruction -> listOf(ins.registerA,ins.registerB)
                            is OneRegisterInstruction -> listOf(ins.registerA)
                            else -> emptyList()
                        }
                        println("  $i ${ins.opcode.name} r=$regs ${(ins as? ReferenceInstruction)?.reference ?: (ins as? NarrowLiteralInstruction)?.narrowLiteral ?: ""}")
                    }
                }
            }
        }
    }
}
