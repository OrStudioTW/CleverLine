package tw.orstudio.cleverline.resolver

import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.immutable.*
import com.android.tools.smali.dexlib2.immutable.instruction.*
import com.android.tools.smali.dexlib2.immutable.reference.*
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import org.junit.Assert.*
import org.junit.Test

class RegisterFlowTest {
    private fun method(code:List<Instruction>,static:Boolean=true)=ImmutableMethod("Lfixture/Renamed;","renamed",if(static)listOf(ImmutableMethodParameter("I",emptySet(),null)) else emptyList(),"I",if(static)9 else 1,emptySet(),emptySet(),ImmutableMethodImplementation(2,code,emptyList(),emptyList()))
    private val branch=listOf<Instruction>(ImmutableInstruction21t(Opcode.IF_EQZ,1,4),ImmutableInstruction11n(Opcode.CONST_4,0,7),ImmutableInstruction10t(Opcode.GOTO,2),ImmutableInstruction11n(Opcode.CONST_4,0,6),ImmutableInstruction11x(Opcode.RETURN,0))
    @Test fun unknownBranchesDoNotChooseAnArbitraryValueAtJoin() {
        DexGraph(emptyList()).use {g ->assertNull(RegisterFlow(g,method(branch)).origin(4,0))}
    }
    @Test fun followsOnlyTheBranchSelectedByActualConstructorConstant() {
        DexGraph(emptyList()).use {g ->
            val zero=RegisterFlow(g,method(branch),parameters=mapOf(0 to Origin.Number(0)))
            assertFalse(zero.reachable(1));assertTrue(zero.reachable(3));assertEquals(Origin.Number(6),zero.origin(4,0))
            val other=RegisterFlow(g,method(branch),parameters=mapOf(0 to Origin.Number(1)))
            assertTrue(other.reachable(1));assertFalse(other.reachable(3));assertEquals(Origin.Number(7),other.origin(4,0))
        }
    }
    @Test fun capturedLambdaTagPrunesUnrelatedBusinessBranch() {
        val field=ImmutableFieldReference("Lfixture/Renamed;","movedTag","B")
        val code=listOf<Instruction>(ImmutableInstruction22c(Opcode.IGET_BYTE,1,1,field))+branch
        DexGraph(emptyList()).use {g ->
            val flow=RegisterFlow(g,method(code,false),mapOf(field.toString() to Origin.Number(0)))
            assertFalse(flow.reachable(2));assertTrue(flow.reachable(4))
            assertEquals(Origin.Number(6),flow.origin(5,0))
        }
    }
    @Test fun castsPreserveFieldAndViewProvenance() {
        val field=ImmutableFieldReference("Lfixture/Renamed;","moved","Ljava/lang/Object;")
        val code=listOf<Instruction>(ImmutableInstruction21c(Opcode.SGET_OBJECT,0,field),ImmutableInstruction21c(Opcode.CHECK_CAST,0,ImmutableTypeReference("Lfixture/Type;")),ImmutableInstruction11x(Opcode.RETURN_OBJECT,0))
        DexGraph(emptyList()).use {g ->assertEquals(Origin.Field(field.toString()),RegisterFlow(g,method(code)).origin(2,0))}
    }
    @Test fun packedSwitchUsesCapturedTagAndKeepsUnknownBranchesConservative() {
        val code=listOf<Instruction>(ImmutableInstruction31t(Opcode.PACKED_SWITCH,1,8),
            ImmutableInstruction11n(Opcode.CONST_4,0,7),ImmutableInstruction10t(Opcode.GOTO,3),
            ImmutableInstruction11n(Opcode.CONST_4,0,6),ImmutableInstruction10t(Opcode.GOTO,1),
            ImmutableInstruction11x(Opcode.RETURN,0),ImmutablePackedSwitchPayload(listOf(ImmutableSwitchElement(0,5))))
        DexGraph(emptyList()).use {g ->
            assertNull(RegisterFlow(g,method(code)).origin(5,0))
            val known=RegisterFlow(g,method(code),parameters=mapOf(0 to Origin.Number(0)))
            assertFalse(known.reachable(1));assertEquals(Origin.Number(6),known.origin(5,0))
        }
    }
    @Test fun tracesChangedFlagsThroughNativeOrCombination() {
        val code=listOf<Instruction>(ImmutableInstruction11n(Opcode.CONST_4,0,4),ImmutableInstruction12x(Opcode.OR_INT_2ADDR,0,1),ImmutableInstruction22b(Opcode.AND_INT_LIT8,0,0,14),ImmutableInstruction11x(Opcode.RETURN,0))
        DexGraph(emptyList()).use {g ->assertEquals(Origin.OrInputs(setOf(0)),RegisterFlow(g,method(code)).origin(2,0))}
    }
}
