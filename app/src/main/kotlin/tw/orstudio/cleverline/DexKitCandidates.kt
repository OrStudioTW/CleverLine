package tw.orstudio.cleverline

import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.enums.StringMatchType
import tw.orstudio.cleverline.resolver.Query

/** Native candidate narrowing; shared JVM rules subsequently verify actual APK instructions. */
class DexKitCandidates(private val bridge: DexKitBridge) {
    fun find(query: Query): List<String> {
        query.call?.let { return bridge.getMethodData(it)?.callers?.map { m->m.descriptor }.orEmpty() }
        query.field?.let {
            val field=bridge.getFieldData(it) ?: return emptyList()
            return (field.readers+field.writers).map {m->m.descriptor}.distinct()
        }
        require(query.strings.isNotEmpty() || query.params!=null || query.number!=null) { "Unbounded native query" }
        return bridge.findMethod {
            matcher {
                if(query.strings.isNotEmpty())usingStrings(query.strings,StringMatchType.Contains)
                query.params?.let {paramTypes(it.map {t->t?.let(::javaType)})}
                query.returns?.let {returnType(javaType(it))}
                query.number?.let {usingNumbers(it)}
            }
        }.map {it.descriptor}
    }
    private fun javaType(type: String): String = when(type) {
        "V"->"void";"Z"->"boolean";"B"->"byte";"S"->"short";"I"->"int";"J"->"long";"F"->"float";"D"->"double";"C"->"char"
        else -> if(type.startsWith("["))javaType(type.substring(1))+"[]" else type.removePrefix("L").removeSuffix(";").replace('/','.')
    }
}
