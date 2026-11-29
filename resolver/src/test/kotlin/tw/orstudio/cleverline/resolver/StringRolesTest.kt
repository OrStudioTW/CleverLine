package tw.orstudio.cleverline.resolver

import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.immutable.*
import com.android.tools.smali.dexlib2.immutable.instruction.*
import com.android.tools.smali.dexlib2.immutable.reference.*
import com.android.tools.smali.dexlib2.writer.pool.DexPool
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files

class StringRolesTest {
    private val owner="Lfixture/Renamed;";private val helper="Lfixture/Outline;"
    private val string="Ljava/lang/String;";private val builder="Ljava/lang/StringBuilder;"
    private val chat=ImmutableFieldReference(owner,"zMoved",string)
    private val unrelated=ImmutableFieldReference(owner,"aFirst",string)
    private val outline=ImmutableMethodReference(helper,"outlined",listOf(string,string),string)
    private fun call(ref:ImmutableMethodReference,vararg regs:Int)=ImmutableInstruction35c(Opcode.INVOKE_STATIC,regs.size,regs.getOrElse(0){0},regs.getOrElse(1){0},0,0,0,ref)
    private fun fixture(ambiguous:Boolean,fromOther:Boolean=false,crossBranch:Boolean=false,action:(DexGraph)->Unit) {
        val helperCode=listOf<Instruction>(
            ImmutableInstruction21c(Opcode.NEW_INSTANCE,0,ImmutableTypeReference(builder)),
            ImmutableInstruction35c(Opcode.INVOKE_DIRECT,2,0,1,0,0,0,ImmutableMethodReference(builder,"<init>",listOf(string),"V")),
            ImmutableInstruction35c(Opcode.INVOKE_VIRTUAL,2,0,2,0,0,0,ImmutableMethodReference(builder,"append",listOf(string),builder)),
            ImmutableInstruction35c(Opcode.INVOKE_VIRTUAL,1,0,0,0,0,0,ImmutableMethodReference(builder,"toString",emptyList(),string)),
            ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT,0),ImmutableInstruction11x(Opcode.RETURN_OBJECT,0))
        val helperMethod=ImmutableMethod(helper,"outlined",listOf(ImmutableMethodParameter(string,emptySet(),null),ImmutableMethodParameter(string,emptySet(),null)),string,9,emptySet(),emptySet(),ImmutableMethodImplementation(3,helperCode,emptyList(),emptyList()))
        val code=mutableListOf<Instruction>()
        val next=ImmutableFieldReference(owner,"otherRecord",owner)
        if(fromOther)code.add(ImmutableInstruction22c(Opcode.IGET_OBJECT,2,3,next))
        for(field in if(ambiguous)listOf(chat,unrelated) else listOf(chat))code.addAll(listOf(
            ImmutableInstruction22c(Opcode.IGET_OBJECT,1,if(fromOther)2 else 3,field),
            ImmutableInstruction21c(Opcode.CONST_STRING,0,ImmutableStringReference("Record(chatId=")),call(outline,0,1),ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT,0)))
        code.add(ImmutableInstruction11x(Opcode.RETURN_OBJECT,0))
        if(crossBranch) {
            code.clear();code.addAll(listOf(
                ImmutableInstruction21c(Opcode.NEW_INSTANCE,0,ImmutableTypeReference(builder)),
                ImmutableInstruction35c(Opcode.INVOKE_DIRECT,1,0,0,0,0,0,ImmutableMethodReference(builder,"<init>",emptyList(),"V")),
                ImmutableInstruction22c(Opcode.IGET_OBJECT,1,3,chat),ImmutableInstruction21t(Opcode.IF_EQZ,1,8),
                ImmutableInstruction21c(Opcode.CONST_STRING,2,ImmutableStringReference("Record(chatId=")),
                ImmutableInstruction35c(Opcode.INVOKE_VIRTUAL,2,0,2,0,0,0,ImmutableMethodReference(builder,"append",listOf(string),builder)),
                ImmutableInstruction10t(Opcode.GOTO,4),
                ImmutableInstruction35c(Opcode.INVOKE_VIRTUAL,2,0,1,0,0,0,ImmutableMethodReference(builder,"append",listOf(string),builder)),
                ImmutableInstruction35c(Opcode.INVOKE_VIRTUAL,1,0,0,0,0,0,ImmutableMethodReference(builder,"toString",emptyList(),string)),
                ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT,0),ImmutableInstruction11x(Opcode.RETURN_OBJECT,0)))
        }
        val render=ImmutableMethod(owner,"toString",emptyList(),string,1,emptySet(),emptySet(),ImmutableMethodImplementation(4,code,emptyList(),emptyList()))
        val fields=listOf(unrelated,chat,next).map {ImmutableField(it.definingClass,it.name,it.type,1,null,emptySet(),emptySet())}
        val classes=listOf(ImmutableClassDef(owner,1,"Ljava/lang/Object;",listOf("Ljava/io/Serializable;"),null,emptyList(),fields,listOf(render)),ImmutableClassDef(helper,1,"Ljava/lang/Object;",emptyList(),null,emptyList(),emptyList(),listOf(helperMethod)))
        val path=Files.createTempFile("cleverline-semantic-", ".dex").toFile()
        try {DexPool.writeTo(path.absolutePath,ImmutableDexFile(Opcodes.getDefault(),classes));DexGraph(listOf(path)).use(action)}finally {path.delete()}
    }
    @Test fun findsHoistedFieldThroughOutlinedStringHelperDespiteRenamedReorderedFields() {
        fixture(false) {g ->assertEquals(chat.toString(),g.labelledField(owner,"chatId=",string).toString())}
    }
    @Test fun rejectsDuplicateSemanticLabelsRatherThanTakingTheFirst() {
        fixture(true) {g ->assertThrows(IllegalStateException::class.java) {g.labelledField(owner,"chatId=",string)}}
    }
    @Test fun missingLabelFailsClosed() {
        fixture(false) {g ->assertThrows(IllegalStateException::class.java) {g.labelledField(owner,"serverId=",string)}}
    }
    @Test fun rejectsAFieldReadFromAnotherRecordOfTheSameType() {
        fixture(false,true) {g ->assertThrows(IllegalStateException::class.java) {g.labelledField(owner,"chatId=",string)}}
    }
    @Test fun recognizesPlatformInterfaceWithoutRequiringItsClassInsideTheApk() {
        fixture(false) {g ->assertTrue(g.subtype(owner,"Ljava/io/Serializable;"));assertFalse(g.subtype(owner,"Ljava/lang/Cloneable;"))}
    }
    @Test fun rejectsLabelAndValueThatOnlyOccurInMutuallyExclusiveBranches() {
        fixture(false,crossBranch=true) {g ->assertThrows(IllegalStateException::class.java) {g.labelledField(owner,"chatId=",string)}}
    }
}
