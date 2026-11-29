package tw.orstudio.cleverline

import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Method
import tw.orstudio.cleverline.resolver.Bindings

/** Resolve the entire contract before a consumer can register any hook. */
class HostContract(val description: Bindings, private val loader: ClassLoader) {
    private val classes=description.types.mapValues { (_,v)->load(v) }
    private val methods=description.methods.mapValues {(_,v)->resolveMethod(v)}
    private val fields=description.fields.mapValues {(_,v)->resolveField(v)}
    fun type(role: String): Class<*> = classes.getValue(role)
    fun method(role: String): Method = methods.getValue(role)
    fun field(role: String): Field = fields.getValue(role)
    fun flag(role: String): Boolean = description.flags.getValue(role)
    fun constructor(role: String, vararg params: Class<*>?): Constructor<*> =
        type(role).getDeclaredConstructor(*params).apply {isAccessible=true}

    private fun resolveMethod(value: String): Method {
        val owner=value.substringBefore("->");val name=value.substringAfter("->").substringBefore('(')
        val parameters=value.substringAfter('(').substringBefore(')')
        val result=value.substringAfter(')')
        val method=load(owner).getDeclaredMethod(name,*splitTypes(parameters).map(::load).toTypedArray())
        check(method.returnType==load(result)) { "Cached method result mismatch" }
        method.isAccessible=true
        return method
    }
    private fun resolveField(value: String): Field {
        val field=load(value.substringBefore("->")).getDeclaredField(value.substringAfter("->").substringBefore(':'))
        check(field.type==load(value.substringAfter(':'))) { "Cached field type mismatch" }
        field.isAccessible=true;return field
    }
    private fun load(type: String): Class<*> = when(type) {
        "V"->Void.TYPE;"Z"->Boolean::class.javaPrimitiveType!!;"B"->Byte::class.javaPrimitiveType!!
        "S"->Short::class.javaPrimitiveType!!;"I"->Int::class.javaPrimitiveType!!;"J"->Long::class.javaPrimitiveType!!
        "F"->Float::class.javaPrimitiveType!!;"D"->Double::class.javaPrimitiveType!!;"C"->Char::class.javaPrimitiveType!!
        else -> if(type.startsWith("["))Class.forName(type.replace('/','.'),false,loader)
                else { require(type.startsWith("L")&&type.endsWith(';'));loader.loadClass(type.substring(1,type.length-1).replace('/','.')) }
    }
    companion object {
        internal fun splitTypes(value: String): List<String> {
            val result=mutableListOf<String>();var i=0
            while(i<value.length) {
                val start=i;while(i<value.length&&value[i]=='[')i++
                require(i<value.length)
                if(value[i]=='L') {i=value.indexOf(';',i);require(i>=0);i++}
                else {require(value[i] in "ZBSIJFDC");i++}
                result.add(value.substring(start,i))
            }
            return result
        }
    }
}
