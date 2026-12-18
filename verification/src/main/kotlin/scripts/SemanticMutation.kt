package scripts

import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.reference.*
import com.android.tools.smali.dexlib2.immutable.reference.*
import com.android.tools.smali.dexlib2.rewriter.*
import tw.orstudio.cleverline.resolver.*

/** Verification-only relocation. Preserves public framework/language method contracts and
 * business literals; renames obfuscated types and every non-framework field reference. */
class SemanticMutation {
    private val publicMethods=setOf("<init>","<clinit>","toString","equals","hashCode","invoke","getValue","setValue","collect","getMid","onBindViewHolder","notifyItemInserted","onCreate","onCreateView","onViewCreated","onDrawForeground")
    private val hostTypes = listOf(
        "Lcom/linecorp/line/settings/lab/LineUserLabSettingsFragment",
        "Lcom/linecorp/line/settings/base/LineUserSettingsFragmentActivity",
        "Lcom/linecorp/line/settings/base/LineUserSettingsTwoPaneFragmentActivity",
        "Lcom/linecorp/chathistory/menu/ChatHistoryMenuFragment",
        "Lcom/linecorp/line/chatlist/view/fragment/ChatListPageFragment",
        "Lcom/linecorp/line/chat/ui/impl/preview/ChatHistoryPreviewActivity",
        "Lcom/linecorp/line/home/ui/impl/lyprecommendation/",
        "Lcom/linecorp/line/ladsdk/ui/common/view/lifecycle/LadAdView",
        "Lcom/linecorp/line/ladsdk/ui/v2/common/lifecycle/LyadAdView",
        "Lcom/linecorp/square/chat/SquareChatUtils",
        "Lcom/linecorp/square/chat/SquareChatCategory",
        "Ljp/naver/line/android/thrift/client/TalkServiceClient",
        "Ljp/naver/line/android/thrift/client/impl/LegacyTalkServiceClientImpl",
        "Ljp/naver/line/android/thrift/client/impl/TalkServiceClientImpl",
    )
    private fun platform(t:String)=listOf("Ljava/","Ljavax/","Landroid/","Lorg/apache/thrift/","Lkotlin/").any(t::startsWith)
    private val names=mutableMapOf<Pair<String,String>,String>()
    private val types=mutableMapOf<String,String>()
    private fun name(prefix:String,value:String)=names.getOrPut(prefix to value) {prefix+value.toByteArray(Charsets.UTF_8).joinToString("") {"%02x".format(it.toInt() and 255)}}
    fun type(t:String):String = types.getOrPut(t) {when {
        t.startsWith("[")->"["+type(t.substring(1))
        hostTypes.any(t::startsWith)->"Lrelocated/t${BindingCodec.digest(t).take(24)};"
        !t.startsWith("L") || listOf("Ljava/","Ljavax/","Landroid/","Landroidx/","Lkotlin/","Lcom/","Ljp/","Lorg/","Lio/","Lnet/").any(t::startsWith)->t
        else->"Lrelocated/t${BindingCodec.digest(t).take(24)};"
    }}
    fun field(ref:FieldReference)=ImmutableFieldReference(type(ref.definingClass),if(platform(ref.definingClass))ref.name else name("field_",ref.name),type(ref.type))
    fun method(ref:MethodReference)=ImmutableMethodReference(type(ref.definingClass),if(platform(ref.definingClass)||ref.name in publicMethods)ref.name else name("method_",ref.name),ref.parameterTypes.map {type(it.toString())},type(ref.returnType))
    private val rewriter=DexRewriter(object:RewriterModule() {
        override fun getTypeRewriter(rewriters:Rewriters)=Rewriter<String> {type(it)}
        override fun getFieldReferenceRewriter(rewriters:Rewriters)=Rewriter<FieldReference> {field(it)}
        override fun getMethodReferenceRewriter(rewriters:Rewriters)=Rewriter<MethodReference> {method(it)}
    })
    fun rewrite(c:ClassDef):ClassDef=rewriter.classDefRewriter.rewrite(c)
    fun expected(original:Bindings,graph:DexGraph)=original.copy(
        types=original.types.mapValues {type(it.value)},
        fields=original.fields.mapValues {field(graph.field(it.value)).toString()},
        methods=original.methods.mapValues {method(graph.method(it.value)).toString()})
}
