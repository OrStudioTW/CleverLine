package tw.orstudio.cleverline.resolver

import com.android.tools.smali.dexlib2.iface.*
import com.android.tools.smali.dexlib2.iface.instruction.*
import com.android.tools.smali.dexlib2.iface.reference.*
import java.lang.reflect.Modifier
import tw.orstudio.cleverline.resolver.SemanticRules.Companion.STRING
import tw.orstudio.cleverline.resolver.SemanticRules.Companion.OBJECT
import tw.orstudio.cleverline.resolver.SemanticRules.Companion.LIST
import tw.orstudio.cleverline.resolver.SemanticRules.Companion.SET

/** Two recognized native calling conventions, selected by signatures and call graphs.
 * Unknown Compose ABIs are rejected; no host version or obfuscated names participate. */
class ComposeRules(private val g: DexGraph) {
    fun popup(): Bindings = BindingBuilder("popup").run {
        val models=g.find(Query(strings=listOf("chatId=","chatType=","isNotificationOn=","isPinned="),params=emptyList(),returns=STRING)).filter {it.name=="toString"}.map {it.definingClass}.distinct().filter {t ->
            g.fields(t).any {f ->runCatching {g.methods(f.type).any {it.name=="<clinit>" && g.strings(it).containsAll(listOf("SINGLE","GROUP","ROOM","OA"))}}.getOrDefault(false)}
        }
        val entries=models.flatMap {model ->
            val modern=g.find(Query(params=listOf(model,null,null,"I"),returns="V",static=true))
            val legacy=g.find(Query(params=listOf(null,null,null,g.clazz(model).superclass,null,"I"),returns="V",static=true))
            (modern+legacy).filter {m ->g.calls(m).any {call->call.returnType=="V" && call.parameterTypes.size==7 && call.parameterTypes.takeLast(2)==listOf("I","I") && call.parameterTypes[2]==call.parameterTypes[3]}}
                .map {model to it}
        }
        val (model,actions)=unique("native chat popup actions",entries)
        type("chatModel",model);method("actions",actions)
        val modern=actions.parameterTypes.size==4;flags["modern"]=modern
        val composer=actions.parameterTypes[if(modern)2 else 4].toString()
        requireMask(actions,if(modern)3 else 5,14)
        val button=unique("native popup button",g.calls(actions).filter {call ->call.returnType=="V" && call.parameterTypes.size==7 && call.parameterTypes[4].toString()==composer && call.parameterTypes.takeLast(2)==listOf("I","I") && call.parameterTypes[2]==call.parameterTypes[3]}.distinctBy {it.toString()})
        method("button",button)
        val function0=type("function0",button.parameterTypes[0].toString())
        val function2=type("function2",button.parameterTypes[2].toString())
        method("dismiss",g.inherited(function0,"invoke",emptyList(),OBJECT))
        field("chatId",g.labelledField(model,"chatId=",STRING))
        val chatType=unique("popup native chat type",g.fields(model).filter {f ->runCatching {g.methods(f.type).any {it.name=="<clinit>" && g.strings(it).containsAll(listOf("SINGLE","GROUP","ROOM","OA"))}}.getOrDefault(false)})
        field("chatType",g.labelledField(model,"chatType=",chatType.type))
        if(modern) {
            val list=unique("native popup action list",g.calls(actions).filter {it.parameterTypes==listOf(model) && it.returnType=="Ljava/util/ArrayList;"}.distinctBy {it.toString()})
            method("actionList",list)
            val selection=unique("native popup selection type",g.calls(g.method(list.toString())).filter {it.name=="<init>" && it.parameterTypes.size==2 && it.parameterTypes[0]=="I"}.map {it.parameterTypes[1].toString()}.distinct().filter {g.subtype(it,"Landroid/os/Parcelable;")})
            val function1=actions.parameterTypes[1].toString()
            val owners = g.find(Query(call = actions.toString(), params = listOf(OBJECT, OBJECT, OBJECT), returns = OBJECT))
                .flatMap { g.calls(it) }.filter { it.name == "<init>" && function0 in it.parameterTypes }
                .map { it.definingClass }.distinct()
            val dismissers=owners.flatMap(g::methods).filter {m ->
                m.name=="invoke" && g.subtype(m.definingClass,function1) && g.refs(m).filterIsInstance<TypeReference>().any {it.type==selection}
            }.mapNotNull {m ->g.fields(m.definingClass).singleOrNull {it.type==function0 && !Modifier.isStatic(it.accessFlags)}}.distinctBy {it.toString()}
            field("selectionDismiss",unique("native popup dismiss capture",dismissers))
            runCatching { preview(model, composer, function0, function2, list) }.getOrNull()?.let {
                methods.putAll(it.methods)
                fields.putAll(it.fields)
            }
        }
        val callbacks=g.refs(actions).mapNotNull {ref ->when(ref) {is MethodReference->if(ref.name=="<init>")ref.definingClass else null;is FieldReference->ref.type;else->null}}.distinct().filter {g.subtype(it,function2)}
        val textCandidates=callbacks.flatMap {g.methods(it)}.flatMap {m ->g.calls(m).map {m to it}}.filter {(_,call)->
            call.returnType=="V" && call.parameterTypes.size in listOf(20,21) && call.parameterTypes[0].toString()==STRING && call.parameterTypes[1]==button.parameterTypes[1] && call.parameterTypes[call.parameterTypes.size-4].toString()==composer && call.parameterTypes.takeLast(3)==listOf("I","I","I")
        }.distinctBy {it.second.toString()}
        val (label,text)=unique("native popup Text renderer",textCandidates)
        val textModern=text.parameterTypes.size==21;flags["textModern"]=textModern
        val expected=if(textModern)listOf(STRING,button.parameterTypes[1].toString(),"J",null,"J",null,null,"J",null,null,"J","I","Z","I","I",null,null,composer,"I","I","I")
            else listOf(STRING,button.parameterTypes[1].toString(),"J","J",null,null,"J",null,null,"J","I","Z","I","I",null,null,composer,"I","I","I")
        check(g.method(text.toString()).matches(expected,"V",true)) {"Unknown Text ABI"}
        val labelFlow=RegisterFlow(g,label)
        check(labelFlow.code.indices.any {i ->(labelFlow.code[i] as? ReferenceInstruction)?.reference?.toString()==text.toString() && labelFlow.arguments(i).getOrNull(parameterSlot(text,text.parameterTypes.lastIndex,true))==Origin.Number(if(textModern)262142L else 131070L)}) {"Native Text defaults changed"}
        method("text",text)
        val key=contextKey();field("contextKey",key);method("readLocal",consume(composer,key.type))
        g.unit(this);build()
    }

    private fun preview(model: String, composer: String, click: String, label: String, list: MethodReference) =
        BindingBuilder("popup").run {
            val holder = unique("preview menu items", g.find(Query(
                strings = listOf("ChatPreviewMenuItems(items="), params = emptyList(), returns = STRING
            )).filter { it.name == "toString" }).definingClass
            val items = unique("preview item list", g.fields(holder).filter {
                it.type == LIST && !Modifier.isStatic(it.accessFlags)
            })
            val consumer = unique("preview action factory consumer", g.find(Query(call = list.toString())).filter {
                g.calls(it).any { call -> call.definingClass == holder && call.name == "<init>" && call.parameterTypes == listOf(LIST) }
            })
            check(model in consumer.parameterTypes)
            val actions = unique("preview action group", g.find(Query(field = items.toString())).filter {
                it.matches(listOf(holder, null, click, null, composer, "I"), "V", true) &&
                    g.hasCall(it, "Ljava/lang/Iterable;", "iterator")
            })
            requireMask(actions, 5, 6)
            val calls = g.calls(actions)
            val button = unique("preview optional and regular buttons", calls.filter {
                it.definingClass == actions.definingClass && it.returnType == "V" && it.parameterTypes.size == 4 &&
                    it.parameterTypes.first() == click && it.parameterTypes.takeLast(2) == listOf(composer, "I")
            }.groupBy { it.toString() }.values.filter { it.size == 2 }.map { it.first() })
            val factory = unique("preview label lambda", calls.filter {
                it.returnType == button.parameterTypes[1] && it.parameterTypes.size == 3 &&
                    it.parameterTypes.first() == "I" && it.parameterTypes.last() == composer &&
                    g.subtype(label, it.parameterTypes[1].toString())
            }.distinctBy { it.toString() })
            val text = unique("preview label", calls.filter { it.name == "<init>" }
                .map { it.definingClass }.distinct().filter { g.subtype(it, label) }
                .flatMap(g::methods).flatMap { g.calls(it) }.filter {
                    it.definingClass == actions.definingClass && it.parameterTypes == listOf(STRING, composer, "I") &&
                        it.returnType == "V"
                }.distinctBy { it.toString() })
            val route = unique("preview activity", g.find(Query(
                strings = listOf("extra_preview_open_full_chat_id", "extra_preview_open_full_chat_is_group"),
                params = emptyList(), returns = "V", static = false
            )).filter { g.subtype(it.definingClass, "Landroid/app/Activity;") })
            val getter = unique("preview chat getter", g.calls(route).filter {
                it.definingClass == route.definingClass && it.returnType == model && it.parameterTypes.isEmpty()
            }.distinctBy { it.toString() })
            field("previewItems", items)
            method("previewModel", getter)
            method("previewActions", actions)
            method("previewButton", button)
            method("previewLambda", factory)
            method("previewText", text)
            build()
        }

    private fun contextKey(): Field {
        val owner="Landroidx/compose/ui/platform/AndroidCompositionLocals_androidKt;"
        val init=unique("Android composition locals",g.methods(owner).filter {it.name=="<clinit>"})
        val flow=RegisterFlow(g,init);val keys=mutableSetOf<String>()
        for(i in flow.code.indices) {
            val ins=flow.code[i]
            if(ins.opcode.name!="sput-object")continue
            val key=(ins as ReferenceInstruction).reference as FieldReference
            val source=flow.origin(i,(ins as OneRegisterInstruction).registerA)
            val argument=when(source) {
                is Origin.Call -> {
                    val factory=g.method(source.descriptor)
                    if(!Modifier.isStatic(factory.accessFlags) || factory.parameterTypes.size!=1)continue
                    flow.arguments(source.site).firstOrNull()
                }
                is Origin.Instance -> {
                    val constructors=flow.code.indices.filter {j ->
                        val ref=(flow.code[j] as? ReferenceInstruction)?.reference as? MethodReference
                        ref?.name=="<init>" && ref.parameterTypes.size==1 && flow.arguments(j).firstOrNull()==source
                    }
                    flow.arguments(constructors.singleOrNull() ?: continue).getOrNull(1)
                }
                else->continue
            }
            val lambda=g.capture(flow,argument) ?: continue
            if(lambda.flows(g).any {body->body.reachableReferences().filterIsInstance<StringReference>().any {it.string=="LocalContext" || it.string=="CompositionLocal LocalContext not present"}})keys.add(key.toString())
        }
        return g.field(unique("Android LocalContext key",keys.toList()))
    }

    fun compose(): Bindings = BindingBuilder("compose").run {
        val common=unique("Compose chat identity model",g.find(Query(strings=listOf("ComposeChatListChatCommonViewData(chatId="))).filter {it.name=="toString"}).definingClass
        field("chatId",g.labelledField(common,"chatId=",STRING))
        val unread=g.labelledField(common,"unreadCounter=","Ljava/lang/Integer;")
        val trailing=unique("Compose unread trailing renderer",g.find(Query(strings=listOf("unread_count"),params=listOf(common,null,SET,null,null,"I","I"),returns="V",static=true)).filter {g.fields(it).any {f->f.toString()==unread.toString()}})
        method("trailing",trailing)
        requireMask(trailing,5,6)
        val modifier=trailing.parameterTypes[1].toString();val composer=trailing.parameterTypes[4].toString()
        val renderer=trailing.definingClass
        val iconCandidates=g.methods(renderer).filter {m ->
            m.returnType=="V" && Modifier.isStatic(m.accessFlags) && runCatching {
                ComposeIconLayout.resolve(m.parameterTypes.map {it.toString()},"I",modifier,composer,STRING,LIST)
            }.isSuccess
        }
        val icons=unique("native Compose icon list",iconCandidates.filter {m->g.calls(trailing).any {it.toString()==m.toString()}})
        method("icons",icons)
        val layout=ComposeIconLayout.resolve(icons.parameterTypes.map {it.toString()},"I",modifier,composer,STRING,LIST)
        requireMask(icons,layout.mask,384)
        // The row convention is independent of the icon-list parameter order.
        val row=unique("native Compose icon row",g.methods(renderer).filter {m->
            (m.matches(listOf(LIST,modifier,composer,"I"),"V",true) ||
                m.matches(listOf("I",modifier,LIST,composer),"V",true)) &&
                g.calls(icons).any {it.toString()==m.toString()}
        })
        flags["modern"]=row.parameterTypes[0].toString()==LIST
        method("iconRow",row)
        val badge=type("badge",unique("native badge model",g.find(Query(strings=listOf("ChatListRowEndIcon(icons="))).filter {it.name=="toString"}).definingClass)
        val ctor=unique("native badge constructor",g.methods(badge).filter {it.name=="<init>" && it.matches(listOf(LIST,"Lkotlin/Pair;","Ljava/lang/Integer;",SET,"J",SET,STRING,"I"),"V",false)})
        field("badgeTag",g.constructorField(ctor,6))
        val draw=unique("native badge renderer",g.methods(renderer).filter {m->m.matches(listOf(badge,modifier,composer,"I"),"V",true) && g.calls(row).any {it.toString()==m.toString()}})
        method("badgeRender",draw)
        val rowFlow=RegisterFlow(g,row)
        val policies=mutableListOf<Pair<MethodReference,Field>>()
        for(i in rowFlow.code.indices) {
            val call=(rowFlow.code[i] as? ReferenceInstruction)?.reference as? MethodReference ?: continue
            if(call.parameterTypes.size!=4 || call.parameterTypes[2].toString()!=composer || call.parameterTypes[3]!="I" || !call.returnType.startsWith("L"))continue
            if(!Modifier.isStatic(g.method(call.toString()).accessFlags))continue
            val value=rowFlow.arguments(i).firstOrNull() as? Origin.Field ?: continue
            val field=g.field(value.descriptor)
            if(Modifier.isStatic(field.accessFlags) && g.subtype(field.type,call.parameterTypes[0].toString()))policies.add(call to field)
        }
        val (policy,start)=unique("outer row Start arrangement",policies.distinctBy {it.first.toString()})
        method("rowPolicy",policy);field("startArrangement",start)
        val spacing=unique("native spaced arrangement",g.find(Query(params=listOf("F","Z",null),returns="V",static=false)).filter {it.name=="<init>" && g.subtype(it.definingClass,policy.parameterTypes[0].toString())})
        val spacingFlow=RegisterFlow(g,spacing)
        check(spacingFlow.code.indices.any {i ->val ins=spacingFlow.code[i];ins.opcode.name=="iput" && (ins as? ReferenceInstruction)?.reference is FieldReference && spacingFlow.origin(i,(ins as TwoRegisterInstruction).registerA)==Origin.Parameter(0)} && g.constructorField(spacing,1).type=="Z")
        type("spacing",spacing.definingClass);type("spacingFunction",spacing.parameterTypes[2].toString())
        val image=unique("native badge Image",g.calls(draw).filter {it.parameterTypes.size==10 && it.parameterTypes[1].toString()==STRING && it.parameterTypes[2].toString()==modifier && it.parameterTypes[5]=="F" && it.parameterTypes[7].toString()==composer && it.parameterTypes.takeLast(2)==listOf("I","I") && it.returnType=="V"}.distinctBy {it.toString()})
        method("image",image)
        requireMask(g.method(image.toString()),9,16)
        requireMask(g.method(image.toString()),9,64)
        requireMask(g.method(image.toString()),8,48)
        val painter=unique("native drawable painter",g.calls(draw).filter {call ->call.returnType==image.parameterTypes[0].toString() && call.parameterTypes in listOf(listOf("I",composer,"I"),listOf("I","I",composer))}.distinctBy {it.toString()})
        check(g.strings(g.method(painter.toString())).any {".xml" in it} && g.calls(g.method(painter.toString())).any {it.definingClass=="Landroidx/compose/ui/graphics/painter/BitmapPainter;" && it.name=="<init>"}) {"Unrecognized native painter ABI"}
        val tint=unique("native image color filter",g.find(Query(params=listOf("I","J"),returns="V",static=false)).plus(g.find(Query(params=listOf("J","I","Landroid/graphics/BlendModeColorFilter;"),returns="V",static=false))).filter {it.name=="<init>" && g.subtype(it.definingClass,image.parameterTypes[6].toString())})
        type("tint",tint.definingClass);flags["tintModern"]=tint.parameterTypes==listOf("I","J")
        g.flow(composer,this)
        val color=unique("semantic resource palette",g.find(Query(params=listOf("I"),returns="J",static=false)).filter {m ->
            g.fields(m.definingClass).any {it.type=="Landroid/content/res/Resources;"} && g.fields(m.definingClass).any {it.type=="Landroid/content/res/Resources\$Theme;"} && g.calls(m).any {it.definingClass=="Landroid/content/res/Resources;" && it.name=="getColor"}
        });method("paletteColor",color)
        val key=paletteKey(color.definingClass);field("paletteKey",key)
        method("readPalette",consume(composer,key.type))
        build()
    }

    private fun paletteKey(palette: String): Field {
        val ctor=unique("semantic palette constructor",g.methods(palette).filter {it.name=="<init>" && it.parameterTypes==listOf("Landroid/content/res/Resources;","Landroid/content/res/Resources\$Theme;")})
        val keys=mutableSetOf<String>()
        val initial=g.callers(ctor)
        val providers=(initial+initial.filter {it.returnType==palette}.flatMap {g.callers(it)}).distinctBy {it.toString()}
        for(caller in providers) {
            val flow=RegisterFlow(g,caller)
            for(i in flow.code.indices) {
                val call=(flow.code[i] as? ReferenceInstruction)?.reference as? MethodReference ?: continue
                if(call.parameterTypes!=listOf(OBJECT) || !call.returnType.startsWith("L") || call.name=="<init>")continue
                val args=flow.arguments(i);val value=args.getOrNull(1)
                val type=when(value) {is Origin.Typed->value.type;is Origin.Instance->value.type;is Origin.Call->value.descriptor.substringAfter(')');else->continue}
                if(type!=palette)continue
                val key=args.firstOrNull() as? Origin.Field ?: continue
                val f=g.field(key.descriptor)
                if(Modifier.isStatic(f.accessFlags) && g.subtype(f.type,call.definingClass))keys.add(f.toString())
            }
        }
        return g.field(unique("provided semantic palette key",keys.toList()))
    }

    private fun consume(composer: String,key: String): Method {
        return unique("composition local consume",g.hierarchy(composer).flatMap {it.methods.toList()}.filter {m ->
            m.matches(listOf(null),OBJECT,false) && g.subtype(key,m.parameterTypes[0].toString())
        }.distinctBy {it.name+it.parameterTypes+it.returnType})
    }

    private fun requireMask(method:Method,parameter:Int,mask:Int) {
        val flow=RegisterFlow(g,method)
        check(flow.code.indices.any {i ->
            val ins=flow.code[i]
            ins.opcode.name.startsWith("and-int/lit") && ins is NarrowLiteralInstruction && ins.narrowLiteral==mask &&
                flow.origin(i,(ins as TwoRegisterInstruction).registerB).let {it==Origin.Parameter(parameter) || it is Origin.OrInputs && parameter in it.parameters}
        }) {"Unrecognized Compose mask role $parameter/$mask in $method"}
    }
}
