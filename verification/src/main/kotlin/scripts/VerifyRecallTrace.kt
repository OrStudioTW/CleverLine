package scripts

import java.io.File
import tw.orstudio.cleverline.resolver.*

object VerifyRecallTrace {
    @JvmStatic fun main(args: Array<String>) {
        require(args.isNotEmpty())
        val failures = mutableListOf<String>()
        for (path in args) runCatching {
            val apk = File(path)
            val label = apk.parentFile.name
            val assets = File("app/src/main/assets/semantic/$label")
            val recall = BindingCodec.decode(assets.resolve("recall.txt").readText(), "recall")
            val mutation = SemanticMutation()
            val (renamedRecall, expected) = DexGraph(listOf(apk)).use { graph ->
                val binding = RecallTraceRules(graph).resolve(recall)
                val output = BindingCodec.encode(binding)
                check(BindingCodec.decode(output, "recallTrace") == binding)
                File("work/semantic-results/$label").apply { mkdirs() }.resolve("recallTrace.txt").writeText(output)
                check(assets.resolve("recallTrace.txt").readText() == output) { "Stale recallTrace asset" }
                DexGraph(listOf(apk), oracle = { error("Unexpected global scan") }).use { runtime ->
                    check(RecallTraceRules(runtime).resolve(recall) == binding)
                    println("RUNTIME_LOOKUP_PASS $label recallTrace")
                }
                println("RESOLVED $label ${BindingCodec.digest(output)} ${binding.methods}")
                mutation.expected(recall, graph) to mutation.expected(binding, graph)
            }
            DexGraph(listOf(apk), transform = mutation::rewrite).use { graph ->
                check(RecallTraceRules(graph).resolve(renamedRecall) == expected)
                println("RELOCATION_MATCH $label recallTrace")
            }
        }.onFailure {
            it.printStackTrace()
            failures.add(path)
        }
        check(failures.isEmpty()) { failures.joinToString() }
    }
}
