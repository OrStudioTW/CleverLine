package tw.orstudio.cleverline

import org.junit.Assert.*
import org.junit.Test
import tw.orstudio.cleverline.resolver.Bindings

class HostContractTest {
    class Renamed {
        @JvmField var moved:String?=null
        fun changed(value:Long,enabled:Boolean):String = "$value:$enabled"
    }
    private val owner="Ltw/orstudio/cleverline/HostContractTest\$Renamed;"
    private fun bindings(method:String="changed(JZ)Ljava/lang/String;",field:String="moved:Ljava/lang/String;")=Bindings("test",mapOf("model" to owner),mapOf("action" to "$owner->$method"),mapOf("chatId" to "$owner->$field"),mapOf("modern" to true))
    @Test fun resolvesWholeContractAgainstActualLoaderBeforeUse() {
        val c=HostContract(bindings(),javaClass.classLoader!!);val model=Renamed()
        c.field("chatId").set(model,"chat")
        assertEquals("chat",model.moved);assertEquals("9:true",c.method("action").invoke(model,9L,true));assertTrue(c.flag("modern"))
        assertEquals(Renamed::class.java,c.type("model"))
    }
    @Test fun rejectsMissingMembersAndWrongResultOrFieldTypes() {
        assertThrows(NoSuchMethodException::class.java) {HostContract(bindings(method="absent(JZ)Ljava/lang/String;"),javaClass.classLoader!!)}
        assertThrows(IllegalStateException::class.java) {HostContract(bindings(method="changed(JZ)I"),javaClass.classLoader!!)}
        assertThrows(IllegalStateException::class.java) {HostContract(bindings(field="moved:J"),javaClass.classLoader!!)}
        assertThrows(NoSuchFieldException::class.java) {HostContract(bindings(field="absent:Ljava/lang/String;"),javaClass.classLoader!!)}
    }
    @Test fun parsesPrimitivesReferenceAndMultidimensionalArraysWithoutSplittingObjectNames() {
        assertEquals(listOf("J","Z","[[I","[Ljava/lang/String;","Ljava/util/Map;"),HostContract.splitTypes("JZ[[I[Ljava/lang/String;Ljava/util/Map;"))
        for(value in listOf("[","Lmissing","[V","Q"))assertThrows(IllegalArgumentException::class.java) {HostContract.splitTypes(value)}
    }
}
