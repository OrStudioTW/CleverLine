package tw.orstudio.cleverline

import android.content.Context
import java.io.File
import java.util.concurrent.Executors
import org.luckypray.dexkit.DexKitBridge
import tw.orstudio.cleverline.resolver.*

/** One source-isolated resolver session per process. No scans run in a hook/UI callback. */
object SemanticRuntime {
    val capabilities=listOf("read","reply","recall","marker","menu","xml","compose","popup","lyp")
    private val ready=ResolutionBus<HostContract> { error ->
        ModuleEntry.log("Semantic consumer unavailable: ${error.javaClass.simpleName}")
    }
    private var started=false

    fun onReady(capability: String, consumer: String, action: (HostContract)->Unit) {
        require(capability in capabilities);ready.subscribe(capability,consumer,action)
    }
    fun peek(capability: String): HostContract? = ready.peek(capability)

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
        if(missing.isEmpty())return
        val worker=Executors.newSingleThreadExecutor {task -> Thread(task,"CleverLine-semantic").apply {isDaemon=true}}
        worker.execute {
            val began=System.nanoTime()
            try {
                check(LineIdentity.verify(host)==identity) {"Host changed before semantic scan"}
                System.loadLibrary("dexkit")
                DexKitBridge.create(host.classLoader,false).use {bridge ->
                    val candidates=DexKitCandidates(bridge)
                    DexGraph(sources,candidates::find).use {graph ->
                        val resourceNames=listOf("id/chat_ui_row_timestamp","id/unread_message_count","id/unread_alert_container",
                            "layout/chathistory_menu_text_with_icon_item","string/chatmenu_mainlist_button_othersettings")
                        val ids=resourceNames.associateWith {name ->host.resources.getIdentifier(name.substringAfter('/'),name.substringBefore('/'),ModuleEntry.LINE_PACKAGE)}
                        val rules=SemanticRules(graph,ids)
                        var read=ready.peek("read")?.description
                        for(capability in missing) {
                            try {
                                val result=when(capability) {
                                    "read"->rules.read().also {read=it}
                                    "reply"->rules.reply(requireNotNull(read))
                                    "recall"->rules.recall()
                                    "marker"->rules.marker()
                                    "menu"->rules.menu()
                                    "xml"->rules.xml()
                                    "compose"->rules.compose()
                                    "popup"->rules.popup()
                                    "lyp"->rules.lyp()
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
