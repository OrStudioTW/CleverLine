package tw.orstudio.cleverline.resolver

import org.junit.Assert.*
import org.junit.Test

class BindingCodecTest {
    private val binding=Bindings("reply",mapOf("manager" to "Lchanged/Manager;"),mapOf("read" to "Lchanged/Manager;->renamed(JLjava/lang/String;Z)V"),mapOf("chatId" to "Lchanged/Model;->moved:Ljava/lang/String;"),mapOf("provider" to true))
    @Test fun roundTripKeepsDescriptorsAndIsDeterministic() {
        val encoded=BindingCodec.encode(binding)
        assertEquals(binding,BindingCodec.decode(encoded,"reply"))
        assertEquals(encoded,BindingCodec.encode(binding.copy(types=binding.types.toSortedMap())))
    }
    @Test fun rejectsWrongCapabilitySchemaDuplicateAndInvalidFlag() {
        val text=BindingCodec.encode(binding)
        for(broken in listOf(text.replace("1\treply","2\treply"),text+"T\tmanager\tLOther;\n",text.replace("true","perhaps"),text+"X\tinvalid\tvalue\n",text+"F\tbad-key\tvalue\n","x".repeat(131073))) {
            assertThrows(IllegalArgumentException::class.java) {
                try {BindingCodec.decode(broken,"reply")}catch(error:IllegalStateException){throw IllegalArgumentException(error)}
            }
        }
        assertThrows(IllegalArgumentException::class.java) {BindingCodec.decode(text,"recall")}
    }
    @Test fun cacheIdentityChangesWithEverySourceBoundary() {
        fun token(p:String="line",s:String="signer",b:String="build",a:List<String> = listOf("base:100:1","split:200:2"),m:String="18")=BindingCodec.sourceToken(p,s,b,a,m)
        val original=token()
        assertEquals(original,token(a=listOf("split:200:2","base:100:1")))
        for(changed in listOf(token(p="other"),token(s="other"),token(b="other"),token(a=listOf("base:101:1","split:200:2")),token(a=listOf("base:100:1")),token(m="19")))assertNotEquals(original,changed)
        assertNotEquals(BindingCodec.digest("same"),BindingCodec.digest("changed"))
    }
}
