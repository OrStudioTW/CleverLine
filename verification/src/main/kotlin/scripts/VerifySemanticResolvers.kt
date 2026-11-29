package scripts

import tw.orstudio.cleverline.resolver.*
import java.io.File
import java.util.Properties

object VerifySemanticResolvers {
    private fun resolve(graph:DexGraph,resources:Map<String,Int>,label:String,allowMissingLyp:Boolean,output:File?,failures:MutableList<String>):Map<String,Bindings> {
        val rules=SemanticRules(graph,resources);val values=linkedMapOf<String,Bindings>()
        val capabilities=linkedMapOf("read" to {rules.read()},"reply" to {rules.reply(values.getValue("read"))},"recall" to {rules.recall()},"marker" to {rules.marker()},"menu" to {rules.menu()},"xml" to {rules.xml()},"lyp" to {rules.lyp()},"compose" to {rules.compose()},"popup" to {rules.popup()})
        for((name,action) in capabilities) {
            val start=System.nanoTime()
            try {
                val binding=action();values[name]=binding
                check(BindingCodec.decode(BindingCodec.encode(binding),name)==binding)
                output?.resolve("$name.txt")?.writeText(BindingCodec.encode(binding),Charsets.UTF_8)
                println("RESOLVED $label $name ms=${(System.nanoTime()-start)/1_000_000} $binding")
            } catch(error:Throwable) {
                if(name=="lyp" && allowMissingLyp && error.message=="LYP renderer candidates=0 []")println("EXPECTED_UNAVAILABLE $label lyp: renderer absent in historical fixture")
                else {println("REJECTED $label $name ${error.message}");failures.add("$label $name ${error.message}")}
            }
        }
        return values
    }
    @JvmStatic fun main(args:Array<String>) {
        require(args.isNotEmpty());val mutation=args[0]=="--rename";val paths=if(mutation)args.drop(1) else args.toList()
        val failures=mutableListOf<String>();var total=0
        for(path in paths) {
            val apk=File(path)
            val resources=Properties().apply {File(apk.parentFile,"semantic-resources.properties").inputStream().use(::load)}
                .entries.associate {it.key.toString() to it.value.toString().removePrefix("0x").toLong(16).toInt()}
            val missingLyp=apk.parentFile.name=="line-26.7.0" // Historical fixture expectation, never a runtime rule.
            val output=File("work/semantic-results/${apk.parentFile.name}").apply {mkdirs()}
            val renamer=SemanticMutation();var expected:Map<String,Bindings> = emptyMap()
            DexGraph(listOf(apk)).use {graph ->
                val original=resolve(graph,resources,apk.parentFile.name,missingLyp,output,failures);total+=original.size
                if(mutation)expected=original.mapValues {renamer.expected(it.value,graph)}
            }
            if(mutation)DexGraph(listOf(apk),transform=renamer::rewrite).use {renamed ->
                val actual=resolve(renamed,resources,"relocated-${apk.parentFile.name}",missingLyp,null,failures)
                check(expected==actual) {"Relocation changed semantic roles: expected=$expected actual=$actual"}
                total+=actual.size;println("RELOCATION_MATCH ${actual.size} capabilities; all types/methods/fields preserve original roles")
            }
        }
        check(failures.isEmpty()) {failures.joinToString("\n")}
        println("SEMANTIC_PASS $total capability contracts; ${paths.size} samples; relocated=$mutation")
    }
}
