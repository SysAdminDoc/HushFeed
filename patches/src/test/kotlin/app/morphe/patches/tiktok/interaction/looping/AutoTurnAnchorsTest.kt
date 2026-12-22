package app.morphe.patches.tiktok.interaction.looping

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.misc.optimizer.isBranchTarget
import app.morphe.util.RegisterLiveness
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The scroller for a page nobody swiped to is picked on every path into the slide (#732). */
class AutoTurnAnchorsTest {
    @Test
    fun `the pager starts its slide on the scroller the extension answers`() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk)
            val pager = container.dexEntryNames.flatMap { container.getEntry(it)!!.dexFile.classes }
                .single { it.type == VIDEO_PAGER }
            val mark = pager.autoPlayMark()
            val stock = pager.pageSlide(mark)
            val patched = MutableMethod(stock)
            patched.chooseSlide(mark)
            assertEquals(stock.implementation!!.registerCount, patched.implementation!!.registerCount)
            val code = patched.implementation!!.instructions.toList()
            val at = code.indexOfFirst { it.getReference<MethodReference>()?.definingClass == AUTO_TURN }
            val call = code[at] as FiveRegisterInstruction

            // The mark TikTok's auto scroll sets, on the pager itself.
            val read = code[at - 1] as TwoRegisterInstruction
            assertEquals(mark, code[at - 1].getReference<FieldReference>())
            assertEquals(call.registerC, read.registerB)
            assertEquals(call.registerE, read.registerA)
            assertFalse("a live register is overwritten", read.registerA in
                RegisterLiveness.of(stock).liveInto(at - 1))

            // Nothing jumps in between the scroller's read and the pick.
            assertEquals(Opcode.IGET_OBJECT, code[at - 2].opcode)
            for (i in at - 1..at + 2) assertFalse("$i is jumped to", patched.isBranchTarget(i))

            // The answer is what slides, and what the pager's later frames read.
            assertEquals(Opcode.MOVE_RESULT_OBJECT, code[at + 1].opcode)
            assertEquals(code[at - 2].getReference<FieldReference>(), code[at + 2].getReference<FieldReference>())
            val slide = code.drop(at).first { it.getReference<MethodReference>()?.name == "startScroll" }
            assertEquals(call.registerD, (slide as RegisterRangeInstruction).startRegister)
            assertEquals(call.registerD, (code[at + 2] as TwoRegisterInstruction).registerA)
            assertTrue(pager.methods.single { it.name == "computeScroll" }.implementation!!.instructions.any {
                it.getReference<FieldReference>() == code[at + 2].getReference<FieldReference>()
            })
        }
    }
}
