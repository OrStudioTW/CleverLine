package tw.orstudio.cleverline.resolver

import com.android.tools.smali.dexlib2.iface.*
import com.android.tools.smali.dexlib2.iface.instruction.*
import com.android.tools.smali.dexlib2.iface.reference.*
import java.lang.reflect.Modifier
import tw.orstudio.cleverline.resolver.SemanticRules.Companion.STRING
import tw.orstudio.cleverline.resolver.SemanticRules.Companion.OBJECT
import tw.orstudio.cleverline.resolver.SemanticRules.Companion.LIST

class NativeRules(private val g: DexGraph, private val resources: Map<String,Int>) {
    fun menu(): Bindings = BindingBuilder("menu").run {
        val fragment="Lcom/linecorp/chathistory/menu/ChatHistoryMenuFragment;";type("fragment",fragment)
        val adapter=unique("menu adapter field",g.fields(fragment).filter {f ->
            !Modifier.isStatic(f.accessFlags) && f.type.startsWith("L") &&
                runCatching {g.inherited(f.type,"notifyItemInserted",listOf("I"),"V")}.isSuccess
        });field("fragmentAdapter",adapter);type("adapter",adapter.type)
        val data=unique("current menu data",g.fields(fragment).filter {f ->
            !Modifier.isStatic(f.accessFlags) && f.type.startsWith("L") &&
                runCatching {g.labelledField(f.type,"chatId=",STRING)}.isSuccess
        });field("fragmentData",data);field("chatId",g.labelledField(data.type,"chatId=",STRING))
        field("items",unique("native adapter item list",g.hierarchy(adapter.type).flatMap {it.fields.toList()}.filter {it.type=="Ljava/util/ArrayList;" && !Modifier.isStatic(it.accessFlags)}))
        val layout=resources.getValue("layout/chathistory_menu_text_with_icon_item");check(layout!=0)
        val constructors=g.find(Query(number=layout)).flatMap {g.calls(it)}.filter {call ->
            call.name=="<init>" && call.parameterTypes.size==6 && call.parameterTypes.take(5)==listOf("I","I","I","Z","Z")
        }.distinctBy {it.toString()}
        val construct=unique("native icon menu row",constructors)
        val item=type("item",construct.definingClass);val constructor=g.method(construct.toString())
        val title=g.constructorField(constructor,2);field("titleResource",title)
        val callback=type("callback",construct.parameterTypes[5].toString())
        check(g.clazz(callback).methods.any {it.name=="invoke" && it.matches(listOf(OBJECT),OBJECT,false)})
        val iface=unique("menu item interface",g.hierarchy(item).flatMap {it.interfaces}.distinct().filter {t ->g.methods(t).any {it.returnType=="I"}})
        val holders=g.find(Query(number=layout,params=listOf("Landroid/view/View;","I"),static=false)).flatMap {factory ->
            val flow=RegisterFlow(g,factory,parameters=mapOf(1 to Origin.Number(layout.toLong())))
            flow.reachableReferences().filterIsInstance<MethodReference>().filter {it.name=="<init>" && it.parameterTypes==listOf("Landroid/view/View;")}.map {it.definingClass}
        }.toSet()
        val bind=unique("native menu row binder",g.find(Query(params=listOf(iface),returns="V",static=false)).filter {m ->
            m.definingClass in holders && g.fields(m).any {it.toString()==title.toString()} && g.refs(m).filterIsInstance<TypeReference>().any {g.subtype(item,it.type)}
        });method("bind",bind)
        val flow=RegisterFlow(g,bind);val titleFields=mutableSetOf<String>()
        for(i in flow.code.indices) {
            val call=(flow.code[i] as? ReferenceInstruction)?.reference as? MethodReference ?: continue
            if(call.definingClass=="Landroid/widget/TextView;" && call.name=="setText" && call.parameterTypes==listOf("I")) {
                val args=flow.arguments(i)
                if((args.getOrNull(1) as? Origin.Field)?.descriptor==title.toString()) {
                    val view=args[0] as? Origin.Field ?: continue
                    if(g.field(view.descriptor).type=="Landroid/widget/TextView;")titleFields.add(view.descriptor)
                }
            }
        }
        field("titleView",g.field(unique("native row title view",titleFields.toList())))
        method("notifyInserted",g.inherited(adapter.type,"notifyItemInserted",listOf("I"),"V"))
        g.unit(this);build()
    }

    fun lyp(): Bindings = BindingBuilder("lyp").run {
        val render=unique("LYP renderer",g.find(Query(params=listOf(STRING,null,null,null),static=false)).filter {m ->
            m.definingClass.startsWith("Lcom/linecorp/line/home/ui/impl/lyprecommendation/") &&
            m.parameterTypes.size==4 && m.parameterTypes[0]==STRING && m.returnType.startsWith("L") &&
                Modifier.isPublic(m.accessFlags) && !Modifier.isStatic(m.accessFlags)
        });method("render",render)
        val model=type("model",render.returnType)
        val construct=unique("native rendering model constructor",g.methods(model).filter {it.name=="<init>" && it.parameterTypes.size==3})
        for(i in 0..2)field("emptyProperty$i",g.constructorField(construct,i))
        check(g.fields(model).count {Modifier.isStatic(it.accessFlags)&&it.type==model}>=1) {"Missing empty rendering models"}
        val composer=type("composer",render.parameterTypes[3].toString())
        g.flow(composer,this);build()
    }

    fun xml(): Bindings = BindingBuilder("xml").run {
        val fragment="Lcom/linecorp/line/chatlist/view/fragment/ChatListPageFragment;"
        val adapterField=unique("chat page adapter",g.fields(fragment).filter {f ->
            !Modifier.isStatic(f.accessFlags) && f.type.startsWith("L") && runCatching {
                g.methods(f.type).any {it.name=="onBindViewHolder" && it.parameterTypes.size==3 && it.parameterTypes[1]=="I" && it.parameterTypes[2]==LIST}
            }.getOrDefault(false)
        });val adapter=type("adapter",adapterField.type)
        val full=unique("full chat row binding",g.methods(adapter).filter {it.name=="onBindViewHolder" && it.matches(listOf(null,"I"),"V",false)})
        val baseHolder=type("baseHolder",full.parameterTypes[0].toString());method("fullBind",full)
        method("payloadBind",unique("payload binding",g.methods(adapter).filter {it.name=="onBindViewHolder" && it.matches(listOf(baseHolder,"I",LIST),"V",false)}))
        val getter=unique("positional item getter",g.hierarchy(adapter).flatMap {it.methods.toList()}.filter {m ->
            m.matches(listOf("I"),OBJECT,false) && g.calls(m).any {it.definingClass==LIST && it.name=="get" && it.parameterTypes==listOf("I")}
        });method("getItem",getter)
        val helpers=g.calls(full).filter {call ->call.parameterTypes.size==4 && call.parameterTypes[1]==baseHolder && call.parameterTypes[2]=="Z" && call.returnType=="V"}.distinctBy {it.toString()}
        val helper=unique("native universal row binder",helpers)
        val item=type("item",helper.parameterTypes[0].toString())
        val commons=g.methods(item).filter {m ->m.parameterTypes.isEmpty() && m.returnType.startsWith("L") && runCatching {g.labelledField(m.returnType,"chatId=",STRING)}.isSuccess}
        val common=unique("chat row common data getter",commons);method("common",common)
        field("chatId",g.labelledField(common.returnType,"chatId=",STRING))
        val holders=g.calls(g.method(helper.toString())).map {it.definingClass}.distinct().filter {it!=baseHolder && g.subtype(it,baseHolder)}
        type("holder",unique("concrete chat row holder",holders))
        field("root",unique("holder root view",g.fields(baseHolder).filter {it.type=="Landroid/view/View;" && !Modifier.isStatic(it.accessFlags)}))
        val selection=g.refs(full).filterIsInstance<TypeReference>().map {it.type}.distinct().flatMap {t ->
            runCatching {g.fields(t).filter {it.type==item && !Modifier.isStatic(it.accessFlags)}}.getOrDefault(emptyList())
        }
        val selected=unique("selection item wrapper",selection);type("selection",selected.definingClass);field("selectedItem",selected)
        build()
    }

    fun marker(): Bindings = BindingBuilder("marker").run {
        val id=resources.getValue("id/chat_ui_row_timestamp");check(id!=0)
        data class Timestamp(val clock: String,val text: Field,val footer: Field)
        val timestamps=mutableListOf<Timestamp>()
        for(m in g.find(Query(number=id))) {
            val flow=RegisterFlow(g,m)
            val findViews=flow.code.indices.filter {i ->
                val call=(flow.code[i] as? ReferenceInstruction)?.reference as? MethodReference
                call?.name=="findViewById" && flow.arguments(i).lastOrNull()==Origin.Number(id.toLong())
            }
            for(i in flow.code.indices) {
                val call=(flow.code[i] as? ReferenceInstruction)?.reference as? MethodReference ?: continue
                if(call.name!="<init>" || !call.parameterTypes.contains("Landroid/widget/TextView;"))continue
                for(p in call.parameterTypes.indices.filter {call.parameterTypes[it]=="Landroid/widget/TextView;"}) {
                    val source=flow.arguments(i).getOrNull(parameterSlot(call,p)) as? Origin.Call ?: continue
                    if(source.site !in findViews)continue
                    val text=runCatching {g.constructorField(g.method(call.toString()),p)}.getOrNull() ?: continue
                    for(j in flow.code.indices) {
                        val ins=flow.code[j];val f=(ins as? ReferenceInstruction)?.reference as? FieldReference ?: continue
                        if(ins.opcode.name!="iput-object" || ins !is TwoRegisterInstruction || f.type!=call.definingClass)continue
                        val origin=flow.origin(j,ins.registerA) as? Origin.Instance ?: continue
                        if(origin.type==call.definingClass)timestamps.add(Timestamp(call.definingClass,text,g.field(f.toString())))
                    }
                }
            }
        }
        val supported=timestamps.distinctBy {it.footer.toString()}.filter {stamp ->
            g.find(Query(params=emptyList(),returns=stamp.footer.definingClass,static=false)).any {footer ->
                g.methods(footer.definingClass).any {it.matches(listOf(null,null,null,"I",null,null,"Z"),"V",false)}
            }
        }
        val timestamp=unique("native timestamp graph",supported)
        type("clock",timestamp.clock);type("footer",timestamp.footer.definingClass)
        field("clock",timestamp.footer);field("text",timestamp.text)
        val footers=g.find(Query(params=emptyList(),returns=timestamp.footer.definingClass,static=false))
        val binds=footers.flatMap {footer ->g.methods(footer.definingClass).filter {m ->
            m.matches(listOf(null,null,null,"I",null,null,"Z"),"V",false)
        }.map {it to footer}}
        val (bind,footer)=unique("timestamp holder binding",binds)
        method("bind",bind);method("footer",footer)
        val data=bind.parameterTypes[2].toString()
        val common=unique("message common data getter",g.methods(data).filter {m ->
            m.parameterTypes.isEmpty() && m.returnType.startsWith("L") && runCatching {
                g.labelledField(m.returnType,"chatId=",STRING)
                messageId(m.returnType)
            }.isSuccess
        });method("common",common)
        field("chatId",g.labelledField(common.returnType,"chatId=",STRING));field("serverId",messageId(common.returnType))
        build()
    }

    private fun messageId(type: String): Field {
        val candidates=listOf("serverId=","serverMessageId=").mapNotNull {label ->runCatching {g.labelledField(type,label,"J")}.getOrNull()}.distinctBy {it.toString()}
        return unique("message server id",candidates)
    }
}
