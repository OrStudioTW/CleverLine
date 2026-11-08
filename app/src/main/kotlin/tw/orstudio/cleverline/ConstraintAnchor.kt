package tw.orstudio.cleverline

import java.lang.reflect.Field
import java.lang.reflect.Modifier

object ConstraintAnchor {

    @Throws(IllegalAccessException::class)
    fun find(params: Any?, anchorId: Int): Field? {
        if (anchorId <= 0) throw IllegalArgumentException("Invalid anchor")
        var result: Field? = null
        for (field in params!!.javaClass.getFields()!!) {
            val flags = field!!.getModifiers()
            if (
                field!!.getType() != Int::class.javaPrimitiveType ||
                    Modifier.isStatic(flags) ||
                    Modifier.isFinal(flags)
            )
                continue
            if (field!!.getInt(params) != anchorId) continue
            if (result != null) throw IllegalStateException("Ambiguous anchor")
            result = field
        }
        if (result == null) throw IllegalStateException("Missing anchor")
        return result
    }
}
