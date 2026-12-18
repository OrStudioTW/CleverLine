package tw.orstudio.cleverline.resolver

import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.Field
import com.android.tools.smali.dexlib2.iface.reference.*
import java.lang.reflect.Modifier

/** Business anchors and validated graph relationships only. No version/obfuscated-name table. */
class SemanticRules(private val g: DexGraph, private val resources: Map<String,Int> = emptyMap()) {
    fun labs()=NativeRules(g,resources).labs()
    fun menu()=withMute(NativeRules(g,resources).menu())
    fun xml()=withMute(NativeRules(g,resources).xml())
    fun marker()=NativeRules(g,resources).marker()
    fun lyp()=NativeRules(g,resources).lyp()
    fun homeFlexAd()=NativeRules(g,resources).homeFlexAd()
    fun homeAdViews()=NativeRules(g,resources).homeAdViews()
    fun compose()=withMute(ComposeRules(g).compose())
    fun popup()=withMute(ComposeRules(g).popup())
    private fun withMute(base: Bindings) = runCatching { NativeMuteRules(g).extend(base) }.getOrDefault(base)
    companion object {
        const val STRING="Ljava/lang/String;"
        const val OBJECT="Ljava/lang/Object;"
        const val CONTEXT="Landroid/content/Context;"
        const val LIST="Ljava/util/List;"
        const val MAP="Ljava/util/Map;"
        const val SET="Ljava/util/Set;"
    }

    private fun rpc(method: Method, name: String): Boolean {
        val visited=mutableSetOf<String>();val helpers=mutableSetOf<String>()
        fun visit(m: Method, depth: Int) {
            if(!visited.add(m.toString()))return
            helpers.addAll(g.calls(m).filter {it.name=="<init>"}.map {it.definingClass})
            if(depth<3)g.calls(m).filter {it.definingClass==method.definingClass && it.name!="<init>"}.forEach {
                runCatching {g.method(it.toString())}.getOrNull()?.let {next ->visit(next,depth+1)}
            }
        }
        visit(method,0)
        return helpers.count { helper -> !helper.startsWith("Ljava/") && !helper.startsWith("Landroid/") && g.methods(helper).any { m ->
            name in g.strings(m) && g.calls(m).any { it.definingClass.startsWith("Lorg/apache/thrift/") &&
                it.returnType=="V" && it.parameterTypes.size==2 && it.parameterTypes[0]==STRING }
        } }==1
    }

    fun read(): Bindings = BindingBuilder("read").run {
        val rpc = "sendChatChecked"
        val helpers = g.find(Query(strings = listOf(rpc))).filter { method ->
            rpc in g.strings(method) && g.calls(method).any {
                it.definingClass.startsWith("Lorg/apache/thrift/") && it.returnType == "V" &&
                    it.parameterTypes.size == 2 && it.parameterTypes[0] == STRING
            }
        }.map { it.definingClass }.distinct()
        val callers = helpers.flatMap { helper ->
            g.methods(helper).filter { it.name == "<init>" }.flatMap { g.callers(it) }
        }
        val entrypoints = linkedSetOf<Method>()
        for (caller in callers) {
            val owner = caller.definingClass
            var frontier = listOf(caller)
            repeat(4) {
                entrypoints += frontier.filter {
                    it.matches(listOf("I", STRING, STRING), "V", false) && Modifier.isPublic(it.accessFlags)
                }
                frontier = frontier.flatMap { g.callers(it) }.filter { it.definingClass == owner }.distinct()
            }
        }
        val (target, service) = unique("read transport and service interface", entrypoints.flatMap { target ->
            g.hierarchy(target.definingClass).filter { Modifier.isInterface(it.accessFlags) }.flatMap { contract ->
                contract.methods.filter {
                    it.name == target.name && it.parameterTypes == target.parameterTypes && it.returnType == "V"
                }.map { target to it }
            }
        })
        val client = target.definingClass
        val implementation = g.clazz(unique("concrete read transport client", g.directSubclasses(client)))
        check(!Modifier.isAbstract(implementation.accessFlags) &&
            g.directSubclasses(implementation.type).isEmpty() &&
            implementation.methods.none { it.name == target.name && it.parameterTypes == target.parameterTypes })
        type("client",client); method("transport",target); method("service",service)
        build()
    }

    fun reply(read: Bindings): Bindings = BindingBuilder("reply").run {
        val service=g.method(read.methods.getValue("service"))
        val managerRead=unique("local read manager",g.callers(service).filter {
            it.matches(listOf("J",STRING,"Z"),"V",false)
        })
        val manager=type("manager",managerRead.definingClass); method("read",managerRead)
        val calls=g.calls(managerRead)
        val receiptIndex=calls.indexOfFirst { it.toString()==service.toString() }
        val managerFlow=RegisterFlow(g,managerRead)
        val receiptInstruction=managerFlow.code.indexOfFirst { (it as? com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction)?.reference?.toString()==service.toString() }
        val receiptRegisters=RegisterFlow.registers(managerFlow.code[receiptInstruction])
        check(managerFlow.arguments(receiptInstruction).getOrNull(2)==Origin.Parameter(1)) {"Read RPC chat role changed"}
        val conversions=managerFlow.code.indices.take(receiptInstruction).filter {i ->
            val call=(managerFlow.code[i] as? com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction)?.reference as? MethodReference
            call!=null && call.definingClass in listOf("Ljava/lang/String;","Ljava/lang/Long;") && call.name in listOf("valueOf","toString") && call.parameterTypes==listOf("J") &&
                (managerFlow.code.getOrNull(i+1) as? com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction)?.registerA==receiptRegisters.getOrNull(3)
        }
        val conversion=unique("read boundary conversion",conversions)
        val boundaryRegister=RegisterFlow.registers(managerFlow.code[conversion]).first()
        check(receiptIndex>=0 && managerFlow.code.indices.take(conversion).any { i ->
            val call=(managerFlow.code[i] as? com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction)?.reference as? MethodReference
                ?: return@any false
            if(call.returnType!="V")return@any false
            val args=managerFlow.arguments(i)
            val start=if(Modifier.isStatic(runCatching {g.method(call.toString()).accessFlags}.getOrDefault(0)))0 else 1
            val registers=RegisterFlow.registers(managerFlow.code[i])
            val shape=when(call.parameterTypes) {
                listOf("J",STRING)->registers.getOrNull(start)==boundaryRegister && args.getOrNull(start+2)==Origin.Parameter(1)
                listOf("Landroid/database/sqlite/SQLiteDatabase;",STRING,"J","Z")->args.getOrNull(start+1)==Origin.Parameter(1) && registers.getOrNull(start+2)==boundaryRegister
                else->false
            }
            shape && (i+1 until conversion).none {j ->
                val instruction=managerFlow.code[j]
                instruction.opcode.name.startsWith("if-") || instruction.opcode.name.startsWith("goto") ||
                    instruction.opcode.setsRegister() && (instruction as? com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction)?.registerA==boundaryRegister
            }
        }) { "Local read mutation must precede receipt with the same boundary/chat" }
        val sequence=unique("request sequence",calls.filter { call ->
            call.parameterTypes==listOf(CONTEXT) && call.returnType=="I" && Modifier.isStatic(g.method(call.toString()).accessFlags)
        }); method("sequence",sequence)
        val send=unique("message send RPC",g.methods(read.types.getValue("client")).filter { m ->
            m.parameterTypes.size==4 && m.parameterTypes[0]=="I" && m.parameterTypes[2]==MAP && m.returnType=="V" && rpc(m,"sendMessage")
        }); method("send",send)
        val message=type("message",send.parameterTypes[1].toString())
        val callback=type("callback",send.parameterTypes[3].toString())
        field("destination",g.labelledField(message,"to:",STRING))
        field("messageId",g.labelledField(message,"id:",STRING))
        val success=unique("send success",g.methods(callback).filter { m ->
            m.matches(listOf(OBJECT),"V",false) && g.hasCall(m,"Ljava/util/concurrent/CountDownLatch;","countDown") &&
                g.calls(m).any { it.parameterTypes==listOf(message,"Z") && it.returnType=="V" }
        }); method("success",success)
        val failure=unique("send failure",g.methods(callback).filter { it.matches(listOf("Ljava/lang/Throwable;"),"V",false) });method("failure",failure)
        val commit=unique("server success commit",g.calls(success).filter { it.parameterTypes==listOf(message,"Z") && it.returnType=="V" })
        val sender=type("sender",commit.definingClass)
        field("senderOwner",unique("callback sender",g.fields(callback).filter { !Modifier.isStatic(it.accessFlags) && it.type==sender }))
        val used=g.fields(g.method(commit.toString())).map {it.toString()}.toSet()
        val local=unique("local outgoing model",g.fields(sender).filter { f ->
            !Modifier.isStatic(f.accessFlags) && f.type.startsWith("L") && runCatching {
                f.toString() in used && g.fields(f.type).any { it.type=="Ljava/lang/Long;" } &&
                    g.methods(f.type).any {it.returnType==f.type && it.parameterTypes.firstOrNull()==message}
            }.getOrDefault(false)
        }); field("senderMessage",local);type("localMessage",local.type)
        val localId=unique("nullable local database identity",g.fields(local.type).filter {it.type=="Ljava/lang/Long;" && !Modifier.isStatic(it.accessFlags)})
        val readCallers=g.callers(managerRead)
        val chatRoles=mutableSetOf<String>()
        for(caller in readCallers) {
            val flow=RegisterFlow(g,caller)
            for(i in flow.code.indices) {
                if((flow.code[i] as? com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction)?.reference?.toString()!=managerRead.toString())continue
                val value=flow.arguments(i).getOrNull(3) as? Origin.Field ?: continue
                if(g.field(value.descriptor).definingClass==local.type && g.field(value.descriptor).type==STRING)chatRoles.add(value.descriptor)
            }
        }
        for(caller in g.methods(sender).filter {it.returnType==message || it.toString()==commit.toString()}) {
            val flow=RegisterFlow(g,caller)
            for(i in flow.code.indices) {
                val call=(flow.code[i] as? com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction)?.reference as? MethodReference ?: continue
                if (call.parameterTypes != listOf(STRING) || call.returnType != "Z" ||
                    !isSquareChatPredicate(call)) continue
                val value=flow.arguments(i).firstOrNull() as? Origin.Field ?: continue
                val f=g.field(value.descriptor)
                if(f.definingClass==local.type && f.type==STRING)chatRoles.add(value.descriptor)
            }
        }
        val identityWriters=g.find(Query(params=listOf(local.type),returns="J")).filter {m ->
            val flow=RegisterFlow(g,m)
            val stored=flow.code.indices.mapNotNull {i ->
                val ins=flow.code[i]
                if(ins.opcode.name=="iput-object" && (ins as? com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction)?.reference?.toString()==localId.toString())
                    (ins as? com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction)?.let {flow.origin(i,it.registerA) as? Origin.Call}
                else null
            }.map {it.descriptor}.toSet()
            stored.isNotEmpty() && flow.code.indices.any {i -> flow.code[i].opcode.name=="return-wide" &&
                (flow.code[i] as? com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction)?.let {(flow.origin(i,it.registerA) as? Origin.Call)?.descriptor in stored}==true }
        }
        check(identityWriters.isNotEmpty()) {"Local identity is not the native database result"}
        field("localId",localId)
        field("localChat",g.field(unique("native read chat source",chatRoles.toList())))
        val direct=g.fields(sender).filter { !Modifier.isStatic(it.accessFlags) && it.type==manager }
        if(direct.isNotEmpty()) {
            field("senderManager",unique("direct read manager",direct)); flags["provider"]=false
        } else {
            val paths=mutableListOf<Triple<Field,Field,Method>>()
            for (owner in g.fields(sender).filter { !Modifier.isStatic(it.accessFlags) && it.type.startsWith("L") }) {
                val holders=runCatching {g.fields(owner.type)}.getOrDefault(emptyList())
                for(provider in holders.filter { !Modifier.isStatic(it.accessFlags) && it.type.startsWith("L") }) {
                    val invokes=runCatching {g.methods(provider.type).filter { it.name=="invoke" && it.matches(emptyList(),OBJECT,false) }}.getOrDefault(emptyList())
                    if(invokes.size!=1)continue
                    val constructors=g.methods(owner.type).filter { it.name=="<init>" }
                    val assignments=constructors.flatMap { ctor -> g.assignedLambdas(ctor,provider) }.distinct()
                    if(assignments.size==1) {
                        val lambda=assignments.single()
                        if(lambda.flows(g).any { flow -> flow.reachableReferences().any {
                            it is FieldReference && it.type==manager || it is MethodReference && it.returnType==manager
                        } }) {
                            paths.add(Triple(owner,provider,invokes.single()))
                        }
                    }
                }
            }
            val (owner,provider,invoke)=unique("read provider path",paths)
            field("senderManager",owner);field("managerProvider",provider);method("provideManager",invoke);flags["provider"]=true
        }
        build()
    }

    private fun isSquareChatPredicate(reference: MethodReference): Boolean = runCatching {
        val predicate = g.method(reference.toString())
        if (!Modifier.isStatic(predicate.accessFlags)) return@runCatching false
        g.calls(predicate).any { selector ->
            if (selector.parameterTypes != listOf(STRING) || !selector.returnType.startsWith("L")) return@any false
            val category = g.clazz(selector.returnType)
            if (category.superclass != "Ljava/lang/Enum;") return@any false
            val selected = g.fields(g.method(selector.toString()))
            listOf("BASE", "THREAD").all { label ->
                g.enumConstant(category.type, label) in selected
            }
        }
    }.getOrDefault(false)

    fun recall(): Bindings = BindingBuilder("recall").run {
        val operationText=unique("Thrift operation",g.find(Query(strings=listOf("param1:","param2:","param3:"))).distinctBy {it.definingClass})
        val operation=type("operation",operationText.definingClass)
        val enumField=unique("operation type enum",g.fields(operation).filter {f ->
            f.type.startsWith("L") && runCatching {g.methods(f.type).any {it.name=="<clinit>" && "NOTIFIED_DESTROY_MESSAGE" in g.strings(it) && "SEND_CHAT_CHECKED" in g.strings(it)}}.getOrDefault(false)
        });type("opType",enumField.type);field("opType",enumField)
        field("chatId",g.labelledField(operation,"param1:",STRING))
        field("serverId",g.labelledField(operation,"param2:",STRING))
        val revision=g.thriftField(operation,"revision","J")
        val sequence=g.thriftField(operation,"reqSeq","I")
        field("revision",revision);field("requestSequence",sequence)
        val enumConstant=g.enumConstant(enumField.type,"NOTIFIED_DESTROY_MESSAGE")
        val constructors=g.find(Query(field=enumConstant.toString())).filter {it.name=="<init>" && it.parameterTypes.contains(enumField.type)}
        val candidates=constructors.map {g.clazz(it.definingClass)}.distinctBy {it.type}.filter {c ->
            c.methods.any {it.matches(listOf(null,operation,"Lkotlin/coroutines/Continuation;"),OBJECT,false)}
        }
        val handler=unique("incoming recall handler",candidates);type("handler",handler.type)
        val handle=unique("recall handler entry",handler.methods.filter {it.matches(listOf(null,operation,"Lkotlin/coroutines/Continuation;"),OBJECT,false)})
        method("handle",handle);type("base",requireNotNull(handler.superclass))
        val chatField=fields.getValue("chatId");val serverField=fields.getValue("serverId")
        check(g.fields(handle).any {it.toString()==serverField}) {"Recall handler does not consume server id"}
        val talk=unique("recall talk processor",handler.fields.filter {f ->
            f.type.startsWith("L") && runCatching {g.fields(f.type).count {it.type=="Landroid/database/sqlite/SQLiteDatabase;"}==1}.getOrDefault(false)
        });field("handlerTalk",talk);type("talk",talk.type)
        field("database",unique("talk database",g.fields(talk.type).filter {it.type=="Landroid/database/sqlite/SQLiteDatabase;"}))
        val mid=unique("current account MID provider",g.fields(talk.type).filter {f ->
            f.type.startsWith("L") && runCatching {g.methods(f.type).any {it.name=="getMid" && it.matches(emptyList(),STRING,false)}}.getOrDefault(false)
        });field("midProvider",mid);type("midType",mid.type)
        method("getMid",unique("native MID getter",g.methods(mid.type).filter {it.name=="getMid" && it.matches(emptyList(),STRING,false)}))
        val results=g.calls(handle).filter {it.name=="<init>" && it.parameterTypes==listOf("Z")}.map {it.definingClass}.distinct()
        val success=unique("handler success result",results.filter {t ->
            g.methods(t).any {it.name=="toString" && g.strings(it).any {s ->"Success(shouldNotifyListener=" in s}}
        });type("success",success)
        val notify=g.labelledField(success,"shouldNotifyListener=","Z");field("shouldNotify",notify)
        val pipeline=g.find(Query(params=listOf(null,operation,null),returns=OBJECT,static=false)).filter {m ->
            g.fields(m).any {it.toString()==revision.toString()} &&
                g.calls(m).any {call ->call.parameterTypes.size==3 && call.parameterTypes[1].toString()==operation}
        }
        check(pipeline.isNotEmpty()) {"Revision pipeline missing"}
        val sequenceUsers=g.find(Query(field=sequence.toString())).filter {it.parameterTypes.contains(operation)}
        check(sequenceUsers.any {g.calls(it).any {call ->call.parameterTypes.contains("I")}}) {"Request sequence acknowledgement missing"}
        val consumers=g.find(Query(field=notify.toString())).filter {it.name!="toString" && it.name!="hashCode" && it.name!="equals" && it.name!="<init>"}
        check(consumers.isNotEmpty()) {"Success notification flag has no pipeline consumer"}
        build()
    }
}
