package tw.orstudio.cleverline.resolver

import java.security.MessageDigest

/** Only APK member descriptions are serialized. Never object instances or user data. */
object BindingCodec {
    const val RULE = 1
    fun encode(value: Bindings): String = buildString {
        append("$RULE\t${value.capability}\n")
        for((kind,map) in listOf("T" to value.types,"M" to value.methods,"F" to value.fields,
            "B" to value.flags.mapValues { it.value.toString() })) {
            for((key,data) in map.toSortedMap()) {
                require(key.matches(Regex("[A-Za-z][A-Za-z0-9]*")) && data.none { it=='\n'||it=='\r'||it=='\t' })
                append("$kind\t$key\t$data\n")
            }
        }
    }
    fun decode(text: String, capability: String): Bindings {
        require(text.length in 1..131072 && text.startsWith("$RULE\t$capability\n"))
        val maps=mapOf("T" to linkedMapOf<String,String>(),"M" to linkedMapOf(),"F" to linkedMapOf(),"B" to linkedMapOf())
        val rows=text.lineSequence().drop(1).filter {it.isNotEmpty()}.toList()
        require(rows.size<=256)
        for(line in rows) {
            val parts=line.split('\t');require(parts.size==3 && parts[1].matches(Regex("[A-Za-z][A-Za-z0-9]*")))
            val map=maps[parts[0]] ?: error("Unknown member kind")
            require(map.put(parts[1],parts[2])==null) { "Duplicate cached role" }
        }
        val flags=maps.getValue("B").mapValues { (_,v) -> v.toBooleanStrict() }
        return Bindings(capability,maps.getValue("T"),maps.getValue("M"),maps.getValue("F"),flags)
    }
    fun digest(text: String): String = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it.toInt() and 255) }
    fun sourceToken(packageName: String, signer: String, build: String, sources: List<String>, module: String): String =
        digest("$RULE\n$packageName\n$signer\n$build\n$module\n${sources.sorted().joinToString("\n")}")
}

/** One producer, many independently named consumers, including late subscribers. */
class ResolutionBus<T>(private val callbackError: (Throwable)->Unit = {}) {
    private val values=mutableMapOf<String,T>()
    private val waiting=mutableMapOf<String,MutableMap<String,(T)->Unit>>()
    private val delivered=mutableSetOf<Pair<String,String>>()
    fun peek(capability: String): T? = synchronized(this) {values[capability]}
    fun subscribe(capability: String, consumer: String, action: (T)->Unit) {
        val value=synchronized(this) {
            if(capability to consumer in delivered)return
            val ready=values[capability]
            if(ready==null) { waiting.getOrPut(capability){linkedMapOf()}.putIfAbsent(consumer,action);return }
            delivered.add(capability to consumer);ready
        }
        invoke(action,value)
    }
    fun publish(capability: String, value: T) {
        val actions=synchronized(this) {
            check(values.putIfAbsent(capability,value)==null) { "Duplicate capability resolution" }
            waiting.remove(capability).orEmpty().filterKeys { delivered.add(capability to it) }.values.toList()
        }
        actions.forEach {invoke(it,value)}
    }
    private fun invoke(action: (T)->Unit, value: T) { try {action(value)}catch(error:Throwable){callbackError(error)} }
}
