package tw.orstudio.cleverline.resolver

import com.android.tools.smali.dexlib2.DexFileFactory
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.Field
import com.android.tools.smali.dexlib2.iface.instruction.*
import com.android.tools.smali.dexlib2.iface.reference.*
import java.io.Closeable
import java.io.File
import java.lang.reflect.Modifier

data class Query(val strings: List<String> = emptyList(), val params: List<String?>? = null,
                 val returns: String? = null, val static: Boolean? = null, val number: Int? = null,
                 val call: String? = null, val field: String? = null)

/** DexKit supplies small candidate sets on Android; the same rules use dexlib on the JVM.
 * APK instructions, not field declaration order, establish semantic member roles.
 */
class DexGraph(paths: List<File>, private val oracle: ((Query) -> List<String>)? = null,
               private val transform: ((ClassDef)->ClassDef)? = null) : Closeable {
    companion object {
        internal const val MAX_RETAINED_CLASSES = 64
    }
    private data class Location(val apk: File, val entry: String)
    private data class ClassPosition(val location: Location, val index: Int, val superclass: String?)
    private val locations = linkedMapOf<String, ClassPosition>()
    private val desktop = if (oracle == null) linkedMapOf<String, ClassDef>() else null
    private var lastLocation: Location? = null
    // A ClassDef retains its backing DEX. Keep only one entry and a small set of
    // recently used classes while DexKit holds the native index on Android.
    private var lastDex: DexBackedDexFile? = null
    private val recentClasses = object : LinkedHashMap<String, ClassDef>(MAX_RETAINED_CLASSES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ClassDef>?) =
            size > MAX_RETAINED_CLASSES
    }
    internal val retainedClassCount: Int get() = recentClasses.size
    private val queries = mutableMapOf<Query, List<String>>()
    private val methodIndex by lazy {desktop!!.values.flatMap {it.methods.toList()}.groupBy {it.parameterTypes.size}}

    init {
        val parents = hashMapOf<String, String>()
        for (apk in paths) {
            val dex = DexFileFactory.loadDexContainer(apk, Opcodes.getDefault())
            for (entry in dex.dexEntryNames) {
                val location = Location(apk, entry)
                for ((index, original) in dex.getEntry(entry)!!.dexFile.classes.withIndex()) {
                    val c=transform?.invoke(original) ?: original
                    val parent = c.superclass?.let { parents.getOrPut(it) { it } }
                    check(locations.put(c.type, ClassPosition(location,index,parent)) == null) { "Duplicate DEX class ${c.type}" }
                    desktop?.put(c.type, c)
                }
            }
        }
    }

    fun clazz(type: String): ClassDef {
        desktop?.get(type)?.let { return it }
        val position = locations[type] ?: error("Missing DEX type $type")
        val location = position.location
        if (lastLocation != location) {
            recentClasses.clear()
            lastDex = null
            lastLocation = null
            val dex = DexFileFactory.loadDexContainer(location.apk, Opcodes.getDefault())
            lastDex = dex.getEntry(location.entry)!!.dexFile as DexBackedDexFile
            lastLocation = location
        }
        recentClasses[type]?.let { return it }
        val found = requireNotNull(lastDex).classSection[position.index]
        check(found.type == type) { "DEX class index changed for $type" }
        return (transform?.invoke(found) ?: found).also { recentClasses[type] = it }
    }

    fun method(ref: String): Method {
        val owner = ref.substringBefore("->")
        return unique("method $ref", clazz(owner).methods.filter { it.toString() == ref })
    }

    fun field(ref: String): Field = unique("field $ref", clazz(ref.substringBefore("->")).fields.filter { it.toString() == ref })

    fun find(q: Query): List<Method> = queries.getOrPut(q) {
        val candidates = oracle?.invoke(q)?.map(::method)
            ?: if(q.params!=null)methodIndex[q.params.size].orEmpty() else methodIndex.values.flatten()
        candidates.filter { m ->
            (q.params == null || m.parameterTypes.size == q.params.size &&
                m.parameterTypes.zip(q.params).all { (a,b) -> b == null || a.toString() == b }) &&
                (q.returns == null || m.returnType == q.returns) &&
                (q.static == null || Modifier.isStatic(m.accessFlags) == q.static) &&
                (q.strings.isEmpty() || q.strings.all { s -> strings(m).any { s in it } }) &&
                (q.number == null || instructions(m).any { it is NarrowLiteralInstruction && it.narrowLiteral == q.number }) &&
                (q.call == null || calls(m).any { it.toString() == q.call }) &&
                (q.field == null || fields(m).any { it.toString() == q.field })
        }.map { it.toString() }.distinct()
    }.map(::method)

    fun calls(m: Method) = refs(m).filterIsInstance<MethodReference>()
    fun fields(m: Method) = refs(m).filterIsInstance<FieldReference>()
    fun strings(m: Method) = refs(m).filterIsInstance<StringReference>().map { it.string }
    fun refs(m: Method): List<Reference> = instructions(m).filterIsInstance<ReferenceInstruction>().map { it.reference }
    fun instructions(m: Method) = m.implementation?.instructions?.toList().orEmpty()
    fun methods(type: String) = clazz(type).methods.toList()
    fun directSubclasses(type: String): List<String> =
        locations.entries.filter { it.value.superclass == type }.map { it.key }
    fun fields(type: String) = clazz(type).fields.toList()
    fun callers(target: MethodReference, candidates: List<Method>? = null): List<Method> =
        (candidates ?: find(Query(call=target.toString()))).filter { calls(it).any { call -> call.toString() == target.toString() } }

    /** Field immediately following a stable StringBuilder label in a data/Thrift toString.
     * It must be read from this instance, have the expected type, and reach append before
     * another label/read/branch. Do not infer same-typed field meaning from its ordinal.
     */
    fun labelledField(type: String, label: String, expected: String): Field {
        val render = unique("$type.toString", methods(type).filter { it.name == "toString" && it.parameterTypes.isEmpty() })
        return field(unique("label $type $label", StringRoles(this).fields(render,label,type,expected)))
    }

    fun hasCall(m: Method, owner: String, name: String? = null) = calls(m).any { it.definingClass == owner && (name == null || it.name == name) }
    override fun close() { recentClasses.clear(); lastDex=null; lastLocation=null; desktop?.clear(); locations.clear(); queries.clear() }
}

fun <T> unique(role: String, items: List<T>): T = items.singleOrNull() ?: error("$role candidates=${items.size} ${items.take(4)}")
fun Method.matches(params: List<String?>, result: String, static: Boolean? = null): Boolean =
    returnType == result && parameterTypes.size == params.size &&
        parameterTypes.zip(params).all { (a,b) -> b == null || a.toString() == b } &&
        (static == null || Modifier.isStatic(accessFlags) == static)

data class Bindings(val capability: String, val types: Map<String,String>, val methods: Map<String,String>,
                    val fields: Map<String,String>, val flags: Map<String,Boolean> = emptyMap())

class BindingBuilder(private val capability: String) {
    val types = linkedMapOf<String,String>()
    val methods = linkedMapOf<String,String>()
    val fields = linkedMapOf<String,String>()
    val flags = linkedMapOf<String,Boolean>()
    fun type(role: String, descriptor: String): String { types[role]=descriptor; return descriptor }
    fun method(role: String, m: MethodReference): MethodReference { methods[role]=m.toString(); return m }
    fun field(role: String, f: FieldReference): FieldReference { fields[role]=f.toString(); return f }
    fun build() = Bindings(capability, types.toMap(), methods.toMap(), fields.toMap(), flags.toMap())
}
