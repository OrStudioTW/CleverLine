package scripts

import tw.orstudio.cleverline.resolver.*
import java.io.File
import java.util.Properties

object VerifySemanticResolvers {
    private fun resolve(graph:DexGraph,resources:Map<String,Int>,label:String,output:File?,failures:MutableList<String>):Map<String,Bindings> {
        val rules=SemanticRules(graph,resources);val values=linkedMapOf<String,Bindings>()
        val capabilities=linkedMapOf("labs" to {rules.labs()},"read" to {rules.read()},"reply" to {rules.reply(values.getValue("read"))},"recall" to {rules.recall()},"marker" to {rules.marker()},"menu" to {rules.menu()},"xml" to {rules.xml()},"lyp" to {rules.lyp()},"homeAdViews" to {rules.homeAdViews()},"homeFlexAd" to {rules.homeFlexAd()},"compose" to {rules.compose()},"popup" to {rules.popup()})
        capabilities["recallTrace"] = { RecallTraceRules(graph).resolve(values.getValue("recall")) }
        for((name,action) in capabilities) {
            val start=System.nanoTime()
            try {
                val binding=action()
                if (name in setOf("menu", "xml", "compose", "popup")) {
                    check("notificationOn" in binding.fields) { "Native notification state missing" }
                    if (name == "compose") check("titleContent" in binding.methods) { "Mute title missing" }
                    if (name == "popup") {
                        val preview = graph.find(Query(strings = listOf("ChatPreviewMenuItems(items="),
                            params = emptyList(), returns = SemanticRules.STRING)).isNotEmpty()
                        check(preview == ("previewActions" in binding.methods)) { "Preview menu coverage mismatch" }
                    }
                }
                values[name]=binding
                check(BindingCodec.decode(BindingCodec.encode(binding),name)==binding)
                output?.resolve("$name.txt")?.writeText(BindingCodec.encode(binding),Charsets.UTF_8)
                println("RESOLVED $label $name ms=${(System.nanoTime()-start)/1_000_000} $binding")
            } catch(error:Throwable) {
                println("REJECTED $label $name ${error.message}")
                failures.add("$label $name ${error.message}")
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
            val output=File("work/semantic-results/${apk.parentFile.name}").apply {mkdirs()}
            val renamer=SemanticMutation();var expected:Map<String,Bindings> = emptyMap()
            DexGraph(listOf(apk)).use {graph ->
                val original=resolve(graph,resources,apk.parentFile.name,output.takeUnless { mutation },failures);total+=original.size
                DexGraph(listOf(apk),oracle={emptyList()}).use {runtime ->
                    val lookupStart=System.nanoTime()
                    var members=0
                    for(binding in original.values) {
                        binding.types.values.forEach {runtime.clazz(it);members++}
                        binding.methods.values.forEach {runtime.method(it);members++}
                        binding.fields.values.forEach {runtime.field(it);members++}
                    }
                    println("RUNTIME_LOOKUP_PASS ${apk.parentFile.name} members=$members ms=${(System.nanoTime()-lookupStart)/1_000_000}")
                }
                if(mutation)expected=original.mapValues {renamer.expected(it.value,graph)}
            }
            if(mutation)DexGraph(listOf(apk),transform=renamer::rewrite).use {renamed ->
                val actual=resolve(renamed,resources,"relocated-${apk.parentFile.name}",null,failures)
                check(expected==actual) {"Relocation changed semantic roles: expected=$expected actual=$actual"}
                total+=actual.size;println("RELOCATION_MATCH ${actual.size} capabilities; all types/methods/fields preserve original roles")
            }
        }
        check(failures.isEmpty()) {failures.joinToString("\n")}
        println("SEMANTIC_PASS $total capability contracts; ${paths.size} samples; relocated=$mutation")
    }
}
