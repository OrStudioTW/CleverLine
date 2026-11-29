package scripts

import java.io.File
import tw.orstudio.cleverline.resolver.DexGraph
import tw.orstudio.cleverline.resolver.Query

/** Verifies the two pinned local LINE contracts, never an account or device. */
object VerifyPremiumMessages {
    @JvmStatic fun main(args: Array<String>) {
        val newer = args.single().contains("26.18.2")
        val config = if (newer) "Lld5/p;" else "Ldc5/u;"
        val lab = if (newer) "Lld5/s0;" else "Ldc5/a1;"
        val selectorType = if (newer) "Lrn1/f1\$b0;" else "Lxm1/e1\$b0;"
        val eligibilityType = if (newer) "Lrn1/n2;" else "Lxm1/o2;"
        val eligibilityResult = if (newer) "Lrn1/n2\$a;" else "Lxm1/o2\$a;"
        val message = if (newer) "Lge1/a;" else "Lld1/a;"
        val action = if (newer) "Lge1/c;" else "Lld1/c;"
        val room = if (newer) "Ls91/a;" else "Lw81/a;"
        val roomType = if (newer) "Lp91/e;" else "Lt81/e;"
        val roomMeta = if (newer) "Lfq8/o;" else "Ljq8/o;"
        val editType = if (newer) "Lje1/b;" else "Lod1/c;"
        val muteSendType = if (newer) "Lhs8/o1;" else "Lks8/n1;"
        val muteData = if (newer) "Lcp8/b;" else "Lgp8/b;"
        val muteMode = if (newer) "Llm8/f;" else "Lpm8/f;"
        DexGraph(listOf(File(args.single()))).use { graph ->
            val methods = listOf(
                "$config->${if (newer) "p" else "j"}()I",
                "$selectorType->a(Landroid/content/Context;$room$message" + "Z)$action",
                "$selectorType->b($message)Z",
                "$eligibilityType->a(Z$roomType" + "Z)$eligibilityResult",
                "$eligibilityResult->isAvailable()Z",
                "$room->${if (newer) "D" else "G"}()$roomType",
                "$room->j0()$roomMeta",
                "$roomMeta->b0()Z",
                "$lab->e()Z",
                "$editType->a()Z",
                "$editType->${if (newer) "b" else "g"}($roomType" + "J)Z",
                "$lab->l()Z",
                "$muteSendType->b($muteData)$muteMode",
            )
            methods.forEach(graph::method)
            val fields = listOf(
                "$message->t:${message.dropLast(1)}\$a;",
                "$message->q:$room",
                "${message.dropLast(1)}\$a;->d:Z",
                "$action->UNSEND_MESSAGE:$action",
                "$action->PREMIUM_UNSEND_MESSAGE:$action",
                "$muteMode->TO_BE_SENT_SILENTLY:$muteMode",
                "${muteData.dropLast(1)}\$b;->KEY_PREMIUM_MUTE_MESSAGE:${muteData.dropLast(1)}\$b;",
            )
            fields.forEach(graph::field)
            check(graph.fields(graph.method(methods[0])).any {
                it.toString() == "$config->f:I"
            })
            check(graph.find(Query(strings = listOf(
                "function.chatroom.message.unsend.premium.timelimit",
            ))).any { parser -> graph.calls(parser).any { it.toString() == methods[0] } })
            val selector = graph.method(methods[1])
            check(graph.fields(selector).any { it.toString() == fields[4] })
            check(graph.fields(selector).any { it.toString() == fields[3] })
            val availability = graph.method(methods[2])
            check(graph.calls(availability).any { it.toString() == methods[3] })
            check(graph.calls(availability).any { it.toString() == methods[4] })
            val edit = graph.method(methods[9])
            check(graph.calls(edit).any { it.toString() == methods[8] })
            val editTime = graph.method(methods[10])
            check(graph.calls(editTime).any { it.toString() == "$config->f()J" })
            val muteSend = graph.method(methods[12])
            check(graph.fields(muteSend).any { it.toString() == fields[5] })
            check(graph.fields(muteSend).any { it.toString() == fields[6] })
            check(graph.find(Query(strings = listOf("silentlyUnsendMessage"))).isNotEmpty())

            val api = if (newer) "Lhh3/b;" else "Lzf3/b;"
            val owner = if (newer) "Ljh3/i;" else "Lbg3/m;"
            val benefit = if (newer) "Lai3/c;" else "Lsg3/c;"
            val entitlement = if (newer) "Lai3/j;" else "Lsg3/i;"
            val subscribed = if (newer) "Lai3/j\$b;" else "Lsg3/i\$b;"
            val continuation = if (newer) "Lru8/d;" else "Luu8/c;"
            val query = "$api->${if (newer) "j" else "A"}($benefit" +
                "Lkotlin/coroutines/Continuation;)Ljava/lang/Object;"
            val implementation = "$owner->${if (newer) "j" else "A"}($benefit" +
                "Lkotlin/coroutines/Continuation;)Ljava/lang/Object;"
            graph.method(query)
            graph.method(implementation)
            check(api in graph.clazz(owner).interfaces)
            graph.field("$subscribed->a:$subscribed")
            check(graph.method("$subscribed->a()Z").returnType == "Z")
            check(graph.fields(graph.method("$subscribed-><clinit>()V")).any {
                it.toString() == "$subscribed->b:Z"
            })
            val gateSites = listOf(
                Triple(
                    if (newer) "Lrn1/f2;->c(Landroid/content/Context;$continuation)Ljava/lang/Object;"
                    else "Lxm1/g2;->c(Landroid/content/Context;$continuation)Ljava/lang/Object;",
                    "PREMIUM_UNSEND", query,
                ),
                Triple(
                    if (newer) "Lje1/b;->g($continuation)Ljava/lang/Object;"
                    else "Lod1/c;->b($continuation)Ljava/lang/Object;",
                    "MESSAGE_EDIT", query,
                ),
                Triple(
                    "Lcom/linecorp/line/chat/ui/impl/message/premiumguide/a;->b($continuation)Ljava/lang/Enum;",
                    "PREMIUM_MUTE_MESSAGE", query,
                ),
            )
            for ((site, name, call) in gateSites) {
                val method = graph.method(site)
                check(graph.fields(method).any { it.toString() == "$benefit->$name:$benefit" })
                check(graph.calls(method).any { it.toString() == call })
            }
            println("PASS pinned ${if (newer) "26.18.2" else "26.17.0"} Premium message contracts: ${methods.size} methods, ${fields.size} fields, three scoped entitlement call sites")
        }
    }
}
