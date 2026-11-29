package scripts

import com.android.tools.smali.dexlib2.DexFileFactory
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.*
import com.android.tools.smali.dexlib2.iface.instruction.*
import com.android.tools.smali.dexlib2.iface.reference.*
import java.io.File
import java.security.MessageDigest

/** Offline rename candidates only: normalized instruction shapes do not prove semantics. */
object CompareHostDex {
    fun classes(path: String) = DexFileFactory.loadDexContainer(File(path), Opcodes.getDefault()).let { dex ->
        dex.dexEntryNames.flatMap { dex.getEntry(it)!!.dexFile.classes }.associateBy { it.type }
    }
    fun type(t: String): String = if (t.startsWith("L") && !t.startsWith("Ljava/") && !t.startsWith("Landroid/") && !t.startsWith("Lorg/apache/")) "L?;" else if(t.startsWith("[")) "["+type(t.substring(1)) else t
    fun ref(r: Reference): String = when(r) {
        is StringReference -> "S:"+r.string
        is MethodReference -> type(r.definingClass)+"#"+(if (r.definingClass.startsWith("Ljava/") || r.definingClass.startsWith("Landroid/") || r.name.startsWith("<")) r.name else "?")+r.parameterTypes.map { type(it.toString()) }+type(r.returnType)
        is FieldReference -> type(r.definingClass)+":"+type(r.type)
        is TypeReference -> type(r.type)
        else -> "?"
    }
    fun body(m: Method): String = m.implementation?.instructions?.joinToString("|") { i -> i.opcode.name + if(i is ReferenceInstruction) ":"+ref(i.reference) else "" }.orEmpty()
    fun shape(m: Method) = "${m.accessFlags}:${if(m.name.startsWith("<")) m.name else "?"}:${m.parameterTypes.map {type(it.toString())}}:${type(m.returnType)}"
    fun hash(v: String) = java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(v.toByteArray()))
    fun signature(c: ClassDef, exact: Boolean): String = hash("${c.accessFlags}:${c.superclass?.let(::type)}:${c.interfaces.map(::type).sorted()}:"+c.fields.map { "${it.accessFlags}:${type(it.type)}" }.sorted()+c.methods.map { shape(it)+(if(exact) body(it) else "") }.sorted())
    @JvmStatic fun main(args: Array<String>) {
        require(args.size == 3) { "Pass previous.apk new.apk and a name list or HostSymbols.kt" }
        val old=classes(args[0]); val new=classes(args[1]);
        val targetFile = File(args[2])
        val names = if (targetFile.extension == "kt") {
            Regex("\"([^\"]+)\"\\s+to").findAll(targetFile.readText())
                .map { it.groupValues[1].replace("\\$", "$") }.toList()
        } else targetFile.readLines().filter { it.isNotBlank() }
        require(names.isNotEmpty()) { "No target symbols" }
        val targets=names.map { "L"+it.replace('.','/')+";" }.toSet()
        println("CANDIDATES ONLY: normalized shapes and reference votes require semantic verification")
        val exact=new.values.groupBy { signature(it,true) }; val rough=new.values.groupBy {signature(it,false)}
        val votes=mutableMapOf<String,MutableMap<String,Int>>()
        fun vote(a:String,b:String) { if(a.startsWith("L") && b.startsWith("L")) votes.getOrPut(a){mutableMapOf()}.merge(b,1,Int::plus) }
        fun refs(a:Reference,b:Reference) {
            when { a is TypeReference && b is TypeReference -> vote(a.type,b.type)
                a is FieldReference && b is FieldReference -> {vote(a.definingClass,b.definingClass);vote(a.type,b.type)}
                a is MethodReference && b is MethodReference -> {vote(a.definingClass,b.definingClass);vote(a.returnType,b.returnType);a.parameterTypes.zip(b.parameterTypes).forEach{(x,y)->vote(x.toString(),y.toString())}}
            }
        }
        for(c in old.values) {
            val nc=exact[signature(c,true)]?.singleOrNull() ?: continue
            vote(c.type,nc.type)
            for(m in c.methods) {
                val nm=nc.methods.filter {shape(it)==shape(m) && body(it)==body(m)}.singleOrNull() ?: continue
                vote(m.returnType,nm.returnType); m.parameterTypes.zip(nm.parameterTypes).forEach{(x,y)->vote(x.toString(),y.toString())}
                val ir=m.implementation?.instructions?.filterIsInstance<ReferenceInstruction>().orEmpty()
                val nr=nm.implementation?.instructions?.filterIsInstance<ReferenceInstruction>().orEmpty()
                ir.zip(nr).forEach{(x,y)->refs(x.reference,y.reference)}
            }
        }
        for(t in targets.sorted()) {
            val c=old[t] ?: continue
            val e=exact[signature(c,true)].orEmpty(); val r=rough[signature(c,false)].orEmpty()
            val v=votes[t].orEmpty(); val best=v.maxByOrNull{it.value}; val voted=best?.takeIf{it.value>=2 && it.value>=v.values.sum()*0.9}?.key?.let{new[it]}
            val hits=if(e.size==1)e else if(voted!=null)listOf(voted) else r
            println("CLASS\t$t\t${if(e.size==1) "exact" else if(voted!=null) "references:${best!!.value}/${v.values.sum()}" else "rough"}\t${hits.size}\t${hits.take(6).joinToString(",") {it.type}}")
            if(hits.size==1) {
                val nc=hits.single()
                for(m in c.methods) {
                    val ms=nc.methods.filter { shape(it)==shape(m) }
                    val bs=ms.filter { body(it)==body(m) }
                    val match=bs.singleOrNull() ?: ms.singleOrNull()
                    if(match!=null && match.name!=m.name) println("METHOD\t$t\t${m.name}${m.parameterTypes}:${m.returnType}\t${match.name}${match.parameterTypes}:${match.returnType}\t${if(bs.size==1) "exact" else "signature"}")
                }
            }
        }
    }
}
