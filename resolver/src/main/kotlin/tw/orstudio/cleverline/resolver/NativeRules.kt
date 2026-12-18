package tw.orstudio.cleverline.resolver

import com.android.tools.smali.dexlib2.iface.*
import com.android.tools.smali.dexlib2.iface.instruction.*
import com.android.tools.smali.dexlib2.iface.reference.*
import java.lang.reflect.Modifier
import tw.orstudio.cleverline.resolver.SemanticRules.Companion.STRING
import tw.orstudio.cleverline.resolver.SemanticRules.Companion.OBJECT
import tw.orstudio.cleverline.resolver.SemanticRules.Companion.LIST

class NativeRules(private val g: DexGraph, private val resources: Map<String,Int>) {
    fun labs(): Bindings = BindingBuilder("labs").run {
        val routes = g.find(Query(strings = listOf("arguments_extra"), params = listOf("Landroid/os/Bundle;"), returns = "V"))
            .filter { it.name == "onCreate" && g.subtype(it.definingClass, "Landroid/app/Activity;") }
        val routeEnum = unique("Labs settings route enum", g.find(Query(strings = listOf("LABS_SETTINGS")))
            .filter { it.name == "<clinit>" && g.clazz(it.definingClass).superclass == "Ljava/lang/Enum;" &&
                "LABS_SETTINGS" in g.strings(it) }).definingClass
        val labs = g.enumConstant(routeEnum, "LABS_SETTINGS")
        val fragment = unique("Labs fragment", routes.mapNotNull { route ->
            runCatching { labsFragment(route, labs) }.getOrNull()
        }.distinct())
        method("created", created(fragment))
        build()
    }

    private fun labsFragment(route: Method, labs: Field): String {
        val mapping = unique("settings switch map", g.fields(route).filter { it.type == "[I" }.distinct())
        val initializer = unique("settings switch initializer", g.methods(mapping.definingClass)
            .filter { it.name == "<clinit>" && g.fields(it).any { field -> field == mapping } })
        val assignments = RegisterFlow(g, initializer)
        val labsCase = unique("Labs switch case", assignments.code.indices.mapNotNull { index ->
            val store = assignments.code[index] as? ThreeRegisterInstruction ?: return@mapNotNull null
            if (store.opcode.name != "aput") return@mapNotNull null
            val ordinal = assignments.origin(index, store.registerC) as? Origin.Call ?: return@mapNotNull null
            if (ordinal.descriptor != "Ljava/lang/Enum;->ordinal()I" ||
                assignments.arguments(ordinal.site).singleOrNull() != Origin.Field(labs.toString())) return@mapNotNull null
            (assignments.origin(index, store.registerA) as? Origin.Number)?.value?.toInt()
        })
        val routing = RegisterFlow(g, route)
        val code = routing.code
        var address = 0
        val addresses = code.map { instruction -> address.also { address += instruction.codeUnits } }
        val switch = unique("settings routing switch", code.indices.filter { index ->
            val instruction = code[index]
            instruction.opcode.name in setOf("packed-switch", "sparse-switch") &&
                (code.getOrNull(index - 2) as? ThreeRegisterInstruction)?.let { load ->
                    load.opcode.name == "aget" && load.registerA == (instruction as OneRegisterInstruction).registerA &&
                        routing.origin(index - 2, load.registerB) == Origin.Field(mapping.toString())
                } == true
        })
        val payload = code[addresses.indexOf(addresses[switch] + (code[switch] as OffsetInstruction).codeOffset)] as SwitchPayload
        val branch = addresses.indexOf(addresses[switch] + unique("Labs route target",
            payload.switchElements.filter { it.key == labsCase }).offset)
        check(code[branch].opcode.name == "new-instance") { "Labs route no longer constructs a fragment" }
        val fragment = ((code[branch] as ReferenceInstruction).reference as TypeReference).type
        val constructor = (code.getOrNull(branch + 1) as? ReferenceInstruction)?.reference as? MethodReference
        check(constructor?.definingClass == fragment && constructor.name == "<init>" &&
            constructor.parameterTypes.isEmpty() && routing.arguments(branch + 1).singleOrNull() == Origin.Instance(fragment, branch))
        return fragment
    }

    private fun created(fragment: String): Method = unique("fragment onViewCreated", g.methods(fragment).filter {
        it.name == "onViewCreated" && Modifier.isPublic(it.accessFlags) &&
            it.matches(listOf("Landroid/view/View;", "Landroid/os/Bundle;"), "V", false) &&
            it.implementation != null
    })

    fun menu(): Bindings = BindingBuilder("menu").run {
        val screen = resources.getValue("layout/fragment_chat_history_menu")
        check(screen != 0)
        val inflater = "Landroid/view/LayoutInflater;"
        val group = "Landroid/view/ViewGroup;"
        val view = "Landroid/view/View;"
        val fragment = unique("chat history menu fragment",
            g.find(Query(number = screen, params = listOf(inflater, group, "Landroid/os/Bundle;"), returns = view))
                .filter { candidate ->
                    if (candidate.name != "onCreateView") return@filter false
                    val flow = RegisterFlow(g, candidate)
                    flow.code.indices.any { index ->
                        val call = (flow.code[index] as? ReferenceInstruction)?.reference as? MethodReference
                        call?.definingClass == inflater && call.name == "inflate" &&
                            call.parameterTypes == listOf("I", group, "Z") && call.returnType == view &&
                            flow.arguments(index).getOrNull(1) == Origin.Number(screen.toLong())
                    }
                }).definingClass
        type("fragment",fragment)
        method("created", created(fragment))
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
        val recommendation = g.find(Query(strings = listOf("HomeTabLypRecommendation(lypRecommendation="),
            params = emptyList(), returns = STRING, static = false)).filter { it.name == "toString" }
        if (recommendation.isEmpty()) error("LYP renderer candidates=0 []")
        val render = rendererForModel("LYP renderer", unique("LYP recommendation model", recommendation).definingClass)
        method("render",render)
        val model=type("model",render.returnType)
        val construct=unique("native rendering model constructor",g.methods(model).filter {it.name=="<init>" && it.parameterTypes.size==3})
        for(i in 0..2)field("emptyProperty$i",g.constructorField(construct,i))
        check(g.fields(model).count {Modifier.isStatic(it.accessFlags)&&it.type==model}>=1) {"Missing empty rendering models"}
        val composer=type("composer",render.parameterTypes[3].toString())
        g.flow(composer,this);build()
    }

    fun homeAdViews(): Bindings = BindingBuilder("homeAdViews").run {
        val view = "Landroid/view/View;"
        val candidates = g.find(Query(strings = listOf("targetView"), params = emptyList(), returns = view, static = false))
            .filter { getter ->
                "targetView" in g.strings(getter) &&
                    g.fields(getter).any { it.definingClass == getter.definingClass && it.type == view } &&
                    g.subtype(getter.definingClass, "Landroidx/constraintlayout/widget/ConstraintLayout;") &&
                    g.subtype(getter.definingClass, "Landroidx/lifecycle/DefaultLifecycleObserver;") &&
                    g.methods(getter.definingClass).any { it.name == "onDrawForeground" &&
                        it.matches(listOf("Landroid/graphics/Canvas;"), "V", false) }
            }.map { it.definingClass }.distinct()
        val (drawing, lifecycle) = candidates.partition { owner ->
            g.methods(owner).any { it.name == "<init>" && g.hasCall(it, view, "setWillNotDraw") }
        }
        type("legacy", unique("LAD ad view base", drawing))
        type("modern", unique("LYAD ad view base", lifecycle))
        build()
    }

    fun homeFlexAd(): Bindings = BindingBuilder("homeFlexAd").run {
        val flex = unique("GCS Flex model", g.find(Query(strings = listOf("Flex(jsonString=", ", templateId=")))
            .filter { it.name == "toString" && it.matches(emptyList(), STRING, false) }).definingClass
        val render = rendererForModel("GCS Flex renderer", flex)
        field("json", flexPayload(flex, render))
        method("render", render)
        val compose = render.parameterTypes[3].toString()
        val surface = render.parameterTypes[2].toString()
        val contentModel = render.parameterTypes[1].toString()
        fun adModel(label: String): String = unique("GCS $label model", g.find(Query(strings = listOf(label)))
            .filter { it.name == "toString" && g.subtype(it.definingClass, contentModel) }).definingClass
        val ad = type("nativeAd", adModel("AdModel(mediaPage="))
        val performanceAd = type("performanceAd", adModel("HomePerformanceAd(inventoryId="))
        val nativeRender = unique("GCS native ad renderer", g.find(Query(
            params = render.parameterTypes.map { it.toString() }, returns = render.returnType, static = false
        )).filter { candidate ->
            val initializer = g.methods(candidate.definingClass).singleOrNull {
                it.name == "<init>" && it.parameterTypes.size == 1
            } ?: return@filter false
            val factory = initializer.parameterTypes.single().toString()
            if (g.calls(candidate).none {
                    it.definingClass == factory && it.returnType.startsWith("L") && STRING in it.parameterTypes
                }) {
                return@filter false
            }
            val registeredModels = g.methods(factory).filter { it.name == "<init>" }
                .flatMap { base -> g.callers(base) }
                .filter { it.name == "<init>" && g.clazz(it.definingClass).superclass == factory }
                .flatMap { implementation -> g.refs(implementation).filterIsInstance<TypeReference>().map { it.type } }
            ad in registeredModels && performanceAd in registeredModels
        })
        method("nativeRender", nativeRender)
        val pageAccessors = g.methods(surface).filter { candidate ->
            candidate.parameterTypes.isEmpty() && !Modifier.isStatic(candidate.accessFlags) &&
                candidate.returnType.startsWith("L")
        }
        val dynamicPage = unique("GCS dynamic page model", g.find(Query(
            strings = listOf("DynamicPage(primary=", ", extra="), params = emptyList(), returns = STRING, static = false
        )).filter { it.name == "toString" }).definingClass
        val primaryField = g.labelledField(dynamicPage, "DynamicPage(primary=", STRING)
        val primaryGetter = unique("GCS dynamic page primary getter", g.methods(dynamicPage).filter { getter ->
            getter.matches(emptyList(), STRING, false) && g.calls(getter).isEmpty() &&
                g.fields(getter).singleOrNull() == primaryField
        })
        val homeEnums = g.find(Query(strings = listOf("home-v3tab", "HOME_TAB")))
            .filter { it.name == "<clinit>" && "home-v3tab" in g.strings(it) && "HOME_TAB" in g.strings(it) }
            .map { it.definingClass }.filter { g.clazz(it).superclass == "Ljava/lang/Enum;" }
        fun pageType(type: String) = type != OBJECT && g.subtype(dynamicPage, type) && homeEnums.any { g.subtype(it, type) }
        val accessors = pageAccessors.filter { pageType(it.returnType) }
        val page = if (accessors.isNotEmpty()) {
            method("page", unique("GCS Home page accessor", accessors)).returnType
        } else {
            val member = unique("GCS Home page field", g.fields(surface).filter {
                !Modifier.isStatic(it.accessFlags) && Modifier.isFinal(it.accessFlags) && pageType(it.type)
            })
            field("page", member).type
        }
        method("primary", g.inherited(page, primaryGetter.name, emptyList(), STRING))
        val model = render.returnType
        val constructor = unique("GCS rendering model constructor", g.methods(model).filter {
            it.name == "<init>" && it.parameterTypes.size == 3
        })
        val classInit = unique("GCS rendering model initializer", g.methods(model).filter { it.name == "<clinit>" })
        val flow = RegisterFlow(g, classInit)
        val empty = flow.code.indices.mapNotNull { index ->
            val instruction = flow.code[index]
            val ref = (instruction as? ReferenceInstruction)?.reference as? FieldReference
            if (instruction.opcode.name != "sput-object" || instruction !is OneRegisterInstruction ||
                ref?.definingClass != model || ref.type != model) return@mapNotNull null
            val instance = flow.origin(index, instruction.registerA) ?: return@mapNotNull null
            val isEmpty = (0 until index).any { site ->
                val call = (flow.code[site] as? ReferenceInstruction)?.reference
                val args = if (call == constructor) flow.arguments(site) else emptyList()
                args.size == 4 && args.first() == instance && args.drop(1).all { it == Origin.Number(0) } &&
                    flow.dominates(site, index)
            }
            if (isEmpty && listOf(render, nativeRender).all { renderer -> g.fields(renderer).any { it == ref } }) {
                g.field(ref.toString())
            } else null
        }
        field("empty", unique("GCS empty rendering model", empty))
        type("flex", flex)
        g.flow(compose, this)
        build()
    }

    private fun flexPayload(model: String, render: Method): Field {
        val description = g.methods(model).single { it.name == "toString" && it.matches(emptyList(), STRING, false) }
        if (g.strings(description).none { it.contains("Flex(jsonString=__MASKED__, templateId=") }) {
            return g.labelledField(model, "Flex(jsonString=", STRING)
        }
        val constructor = unique("masked Flex constructor", g.methods(model).filter {
            it.name == "<init>" && it.matches(listOf(OBJECT, STRING), "V", false)
        })
        val payload = g.constructorField(constructor, 0)
        val template = g.constructorField(constructor, 1)
        check(payload.type == OBJECT && template.type == STRING && template in g.fields(description))
        val flow = RegisterFlow(g, render)
        check(flow.code.indices.any { index ->
            val call = (flow.code[index] as? ReferenceInstruction)?.reference as? MethodReference
                ?: return@any false
            call.parameterTypes.take(3) == listOf(render.parameterTypes[2], OBJECT, STRING) &&
                flow.arguments(index).take(3) == listOf(
                    Origin.Parameter(2), Origin.Field(payload.toString(), Origin.Parameter(1)),
                    Origin.Field(template.toString(), Origin.Parameter(1))
                )
        }) { "Unverified Flex payload and template flow" }
        return payload
    }

    private fun rendererForModel(role: String, model: String): Method =
        unique(role, g.find(Query(params = listOf(STRING, null, null, null), static = false))
            .filter { candidate ->
                candidate.returnType.startsWith("L") &&
                    g.refs(candidate).filterIsInstance<TypeReference>().any { it.type == model } &&
                    g.subtype(model, candidate.parameterTypes[1].toString()) &&
                    g.methods(candidate.definingClass).any { constructor ->
                        constructor.name == "<init>" && g.refs(constructor)
                            .filterIsInstance<TypeReference>().any { it.type == model }
                    }
            })

    fun xml(): Bindings = BindingBuilder("xml").run {
        val fragment = unique("chat list page fragment", g.find(Query(
            strings = listOf("onPageViewActionObserved", "onItemViewActionObserved"),
            params = listOf("Landroid/view/LayoutInflater;", "Landroid/view/ViewGroup;", "Landroid/os/Bundle;"),
            returns = "Landroid/view/View;", static = false
        )).filter { it.name == "onCreateView" }).definingClass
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
