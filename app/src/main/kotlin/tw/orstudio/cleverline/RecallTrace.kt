package tw.orstudio.cleverline

import android.content.ContentValues
import android.os.SystemClock
import java.lang.reflect.Modifier
import java.util.UUID

internal data class RecallState(
    val type: Int?,
    val text: Boolean?,
    val unsent: Boolean? = when (type) {
        27, 28, 38 -> true
        1, 17 -> false
        else -> null
    },
    val silent: Boolean? = type?.let { it == 38 },
) {
    fun summary(): String =
        "type=${type?.takeIf { it in 0..999 } ?: "unknown"} text=${text ?: "unknown"} " +
            "unsent=${unsent ?: "unknown"} silent=${silent ?: "unknown"}"

    companion object {
        fun wire(type: Int?, text: Boolean, metadata: Map<*, *>?): RecallState {
            fun enabled(key: String): Boolean {
                val value = metadata?.get(key) as? String
                return value == "1" || value.toBoolean()
            }
            val silent = enabled("SILENTLY_UNSENT")
            return RecallState(type, text, silent || enabled("UNSENT"), silent)
        }
    }
}

internal class RecallTimeline {
    enum class Stage { SYNC, MODEL, RECALL }
    private data class Sample(val stage: Stage, val at: Long, val state: RecallState)
    private class Event(val start: Long) {
        val samples = mutableListOf<Sample>()
        var recalled = false
    }
    private val salt = UUID.randomUUID().toString()
    private val events = linkedMapOf<String, Event>()
    private val serverPattern = Regex("[0-9]{1,32}")

    @Synchronized
    fun record(chat: String?, server: String?, stage: Stage, state: RecallState, now: Long): String? {
        if (!ChatPrivacySettings.isSupportedChatId(chat) || server == null || !serverPattern.matches(server)) return null
        while (events.isNotEmpty() && now - events.values.first().start >= 300_000L) {
            events.remove(events.keys.first())
        }
        val key = PrivacyKeys.hash("$salt\n$chat\n$server")
        val event = events.getOrPut(key) { Event(now) }
        if (events.size > 128) events.remove(events.keys.first())
        val sample = Sample(stage, now - event.start, state)
        if (stage == Stage.RECALL) event.recalled = true
        if (!event.recalled) {
            if (event.samples.lastOrNull()?.let { it.stage == stage && it.state == state } != true) {
                if (event.samples.size == 6) event.samples.removeAt(1)
                event.samples.add(sample)
            }
            return null
        }
        val line = (event.samples + sample).joinToString(" | ") {
            "${it.stage}+${it.at}ms ${it.state.summary()}"
        }
        event.samples.clear()
        return "Recall trace event=${key.take(16)} $line"
    }
}

internal object RecallTrace {
    private val timeline = RecallTimeline()

    fun install(settings: ChatPrivacySettings) {
        SemanticRuntime.onReady("recallTrace", "recallTrace") { binding ->
            val sync = binding.method("sync")
            val writer = binding.method("modelValues")
            val code = binding.method("contentCode")
            val message = binding.type("message")
            val chatIndex = if (Modifier.isStatic(sync.modifiers)) 1 else 0
            check(sync.declaringClass == binding.type("talk") && sync.returnType == Any::class.java)
            check(chatIndex == 0 || sync.parameterTypes.first() == sync.declaringClass)
            check(sync.parameterTypes.size == chatIndex + 6 &&
                sync.parameterTypes[chatIndex] == String::class.java && sync.parameterTypes[chatIndex + 1] == message)
            check(writer.returnType == ContentValues::class.java && writer.parameterTypes.isEmpty() &&
                !Modifier.isStatic(writer.modifiers))
            val server = binding.field("server")
            val sender = binding.field("sender")
            val text = binding.field("text")
            val content = binding.field("content")
            val metadata = binding.field("metadata")
            val fields = listOf(server, sender, text, content, metadata)
            check(fields.distinct().size == fields.size && fields.all {
                it.declaringClass == message && !Modifier.isStatic(it.modifiers)
            })
            check(listOf(server, sender, text).all { it.type == String::class.java })
            check(metadata.type == Map::class.java && content.type.isEnum && code.declaringClass == content.type &&
                code.parameterTypes.isEmpty() && code.returnType == Int::class.javaPrimitiveType)
            Hooks.transaction {
                Hooks.hookMethod(sync, object : HookCallback() {
                    override fun beforeHookedMethod(param: HookCall) {
                        val chat = param.args[chatIndex] as? String ?: return
                        if (!settings.preventsUnsend(chat)) return
                        val input = param.args[chatIndex + 1] ?: return
                        if (chat.startsWith("u") && sender.get(input) != chat) return
                        val state = RecallState.wire(
                            content.get(input)?.let { code.invoke(it) as? Int },
                            !(text.get(input) as? String).isNullOrEmpty(),
                            metadata.get(input) as? Map<*, *>,
                        )
                        observe(chat, server.get(input) as? String, RecallTimeline.Stage.SYNC, state)
                    }
                })
                Hooks.hookMethod(writer, object : HookCallback() {
                    override fun afterHookedMethod(param: HookCall) {
                        if (param.hasThrowable() || !settings.isEnabled) return
                        val values = param.getResult() as? ContentValues ?: return
                        val chat = values.getAsString("chat_id") ?: return
                        if (!settings.isUnsendBlocked(chat)) return
                        if (chat.startsWith("u") && values.getAsString("from_mid") != chat) return
                        val state = RecallState(
                            values.getAsInteger("type"),
                            if (values.containsKey("content")) !values.getAsString("content").isNullOrEmpty() else null,
                        )
                        observe(chat, values.getAsString("server_id"), RecallTimeline.Stage.MODEL, state)
                    }
                })
            }
            ModuleEntry.log("Recall trace ready")
        }
    }

    fun observe(chat: String, server: String?, stage: RecallTimeline.Stage, state: RecallState) {
        timeline.record(chat, server, stage, state, SystemClock.elapsedRealtime())?.let(ModuleEntry::log)
    }
}
