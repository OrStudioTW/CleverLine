package scripts

import java.io.File
import tw.orstudio.cleverline.resolver.*

object VerifyNativeMute {
    @JvmStatic fun main(args: Array<String>) {
        val roles = listOf("menu", "popup", "xml", "compose")
        val failures = mutableListOf<String>()
        for (path in args) {
            val apk = File(path)
            val label = apk.parentFile.name
            val mutation = SemanticMutation()
            val output = File("work/native-mute/$label").apply { mkdirs() }
            val expected = mutableMapOf<String, Pair<Bindings, Bindings>>()
            DexGraph(listOf(apk)).use { graph ->
                for (role in roles) runCatching {
                    val source = File("work/semantic-results/$label/$role.txt")
                    val base = BindingCodec.decode(source.readText(), role)
                    val result = NativeMuteRules(graph).extend(base)
                    val text = BindingCodec.encode(result)
                    check(BindingCodec.decode(text, role) == result)
                    val asset = File("app/src/main/assets/semantic/$label/$role.txt")
                    if (asset.exists()) check(asset.readText() == text) { "Mismatch for $label $role" }
                    output.resolve("$role.txt").writeText(text)
                    expected[role] = mutation.expected(base, graph) to mutation.expected(result, graph)
                    println("PASS $label $role ${BindingCodec.digest(text)} ${result.fields["notificationOn"]}")
                }.onFailure {
                    failures.add("$label $role")
                    it.printStackTrace()
                }
            }
            DexGraph(listOf(apk), transform = mutation::rewrite).use { graph ->
                for ((role, pair) in expected) {
                    check(NativeMuteRules(graph).extend(pair.first) == pair.second)
                    println("RELOCATION_MATCH $label $role")
                }
            }
        }
        check(failures.isEmpty()) { failures.joinToString() }
    }
}
