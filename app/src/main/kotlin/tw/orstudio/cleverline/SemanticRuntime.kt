package tw.orstudio.cleverline

import android.content.Context
import android.os.Debug
import java.io.File
import java.util.concurrent.Executors
import org.luckypray.dexkit.DexKitBridge
import tw.orstudio.cleverline.resolver.*

/** One source-isolated resolver session per process. No scans run in a hook/UI callback. */
object SemanticRuntime {
    private val capabilities=listOf("read","recall","labs","menu","popup","homeAdViews","homeFlexAd","xml","compose","reply","marker","lyp","recallTrace")
    private val ready=ResolutionBus<HostContract> { error ->
        ModuleEntry.log("Semantic consumer unavailable: ${error.javaClass.simpleName}")
    }
    private var started=false

    fun onReady(capability: String, consumer: String, action: (HostContract)->Unit) {
        require(capability in capabilities);ready.subscribe(capability,consumer,action)
    }

    fun start(host: Context, identity: String) {
        synchronized(this) {if(started)return;started=true}
        val sources=(listOf(host.applicationInfo.sourceDir)+host.applicationInfo.splitSourceDirs.orEmpty()).map(::File)
        val token=BindingCodec.sourceToken(host.packageName,LineIdentity.fingerprint(host),identity,
            sources.map {"${it.canonicalPath}:${it.length()}:${it.lastModified()}"},BuildConfig.VERSION_CODE.toString())
        val preferences=host.getSharedPreferences("tw.orstudio.cleverline.semantic-resolver",Context.MODE_PRIVATE)
        val missing=mutableListOf<String>()
        for(capability in capabilities) {
            val cached=runCatching {
                if(preferences.getString("source",null)!=token)return@runCatching null
                val data=preferences.getString(capability,null) ?: return@runCatching null
                if(preferences.getString("$capability.digest",null)!=BindingCodec.digest(data))return@runCatching null
                HostContract(BindingCodec.decode(data,capability),host.classLoader)
            }.getOrNull()
            if(cached!=null) {ready.publish(capability,cached);ModuleEntry.log("Semantic $capability cache ready")}
            else missing.add(capability)
        }
        val startupRoles = listOf("read", "recall", "labs", "menu", "popup", "homeAdViews", "recallTrace").filter(missing::contains)
        val startupBindings = runCatching { PinnedSemanticBindings.load(host, identity, startupRoles) }
            .onFailure { ModuleEntry.log("Pinned startup bindings unavailable: ${it.javaClass.simpleName}") }
            .getOrDefault(emptyMap())
        for ((capability, binding) in startupBindings) {
            ready.publish(capability, binding)
            missing.remove(capability)
            ModuleEntry.log("Semantic $capability verified source ready")
        }
        if(missing.isEmpty())return
        val worker=Executors.newSingleThreadExecutor {task -> Thread(task,"CleverLine-semantic").apply {isDaemon=true}}
        worker.execute {
            val began=System.nanoTime()
            try {
                check(LineIdentity.verify(host)==identity) {"Host changed before semantic scan"}
                val pinned = runCatching { PinnedSemanticBindings.load(host, identity, missing) }
                    .onFailure { ModuleEntry.log("Pinned semantic bindings unavailable: ${it.javaClass.simpleName}") }
                    .getOrDefault(emptyMap())
                for ((capability, binding) in pinned) {
                    ready.publish(capability, binding)
                    ModuleEntry.log("Semantic $capability verified source ready")
                }
                val unresolved = missing.filterNot(pinned::containsKey)
                if (unresolved.isEmpty()) return@execute
                // Build the Java DEX location index before creating DexKit's native index.
                lateinit var candidates: DexKitCandidates
                DexGraph(sources,{ query -> candidates.find(query) }).use {graph ->
                    System.loadLibrary("dexkit")
                    DexKitBridge.create(host.classLoader,false).use {bridge ->
                        candidates=DexKitCandidates(bridge)
                        val resourceNames=listOf("id/chat_ui_row_timestamp","id/unread_message_count","id/unread_alert_container",
                            "layout/chathistory_menu_text_with_icon_item","layout/fragment_chat_history_menu",
                            "string/chatmenu_mainlist_button_othersettings")
                        val ids=resourceNames.associateWith {name ->host.resources.getIdentifier(name.substringAfter('/'),name.substringBefore('/'),ModuleEntry.LINE_PACKAGE)}
                        val rules=SemanticRules(graph,ids)
                        var read=ready.peek("read")?.description
                        for(capability in unresolved) {
                            val roleStart=System.nanoTime()
                            ModuleEntry.log("Semantic $capability scan started")
                            try {
                                val result=when(capability) {
                                    "read"->rules.read().also {read=it}
                                    "labs"->rules.labs()
                                    "reply"->rules.reply(requireNotNull(read))
                                    "recall"->rules.recall()
                                    "recallTrace"->RecallTraceRules(graph).resolve(requireNotNull(ready.peek("recall")).description)
                                    "marker"->rules.marker()
                                    "menu"->rules.menu()
                                    "xml"->rules.xml()
                                    "compose"->rules.compose()
                                    "popup"->rules.popup()
                                    "lyp"->rules.lyp()
                                    "homeFlexAd"->rules.homeFlexAd()
                                    "homeAdViews"->rules.homeAdViews()
                                    else->error("Unknown capability")
                                }
                                val checked=HostContract(result,host.classLoader)
                                check(LineIdentity.verify(host)==identity) {"Host changed during semantic scan"}
                                val data=BindingCodec.encode(result)
                                if(preferences.getString("source",null)!=token)check(preferences.edit().clear().putString("source",token).commit()) {"Semantic source cache write failed"}
                                check(preferences.edit().putString(capability,data).putString("$capability.digest",BindingCodec.digest(data)).commit()) {"Semantic cache write failed"}
                                ready.publish(capability,checked)
                                ModuleEntry.log("Semantic $capability resolved; elapsedMs=${(System.nanoTime()-began)/1_000_000}")
                            } catch(error:Throwable) {
                                ModuleEntry.log("Semantic $capability unavailable: ${error.javaClass.simpleName}: ${error.message}")
                            } finally {
                                val heap=Runtime.getRuntime()
                                val javaMiB=(heap.totalMemory()-heap.freeMemory()) / (1024*1024)
                                val nativeMiB=Debug.getNativeHeapAllocatedSize() / (1024*1024)
                                ModuleEntry.log("Semantic $capability scan: ms=${(System.nanoTime()-roleStart)/1_000_000}, javaMiB=$javaMiB, nativeMiB=$nativeMiB")
                            }
                        }
                    }
                }
            } catch(error:Throwable) {
                ModuleEntry.log("Semantic session unavailable: ${error.javaClass.simpleName}")
            } finally {worker.shutdown()}
        }
    }
}
