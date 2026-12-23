package app.morphe.patches.tiktok.interaction.looping

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.misc.optimizer.isBranchTarget
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where a finger lets go is asked before TikTok picks the page to turn to (#799). */
class SwipeReleaseAnchorsTest {
    @Test
    fun `the page to turn to starts from what the extension answers`() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk)
            val pager = container.dexEntryNames.flatMap { container.getEntry(it)!!.dexFile.classes }
                .single { it.type == VIDEO_PAGER }
            val stock = pager.pageAfterRelease()
            val before = stock.implementation!!.instructions.toList()

            // It's what a finger lifted off the pager asks, and it weighs the page the pager calls
            // its current one, which is the one a slide is going to.
            val touch = pager.methods.single { it.name == "onTouchEvent" }.implementation!!.instructions
            assertTrue(touch.any { it.getReference<MethodReference>()?.let { call ->
                call.definingClass == VIDEO_PAGER && call.name == stock.name &&
                    call.parameterTypes.map(Any::toString) == stock.parameterTypes.map(Any::toString)
            } == true })
            val current = pager.methods.single { it.name == "getCurrentItem" }.implementation!!.instructions
                .firstNotNullOf { it.getReference<FieldReference>() }
            assertTrue(before.any { it.getReference<FieldReference>() == current })
            assertFalse("TikTok jumps back to its first instruction", MutableMethod(stock).isBranchTarget(0))

            val patched = MutableMethod(stock)
            patched.startReleaseFromHeading()
            val code = patched.implementation!!.instructions.toList()
            assertEquals(stock.implementation!!.registerCount, patched.implementation!!.registerCount)
            val added = code.size - before.size
            assertEquals("TikTok's own code is all there", before.map { it.opcode },
                code.drop(added).map { it.opcode })

            // Every argument is the method's own: the pager, page, offset, velocity and distance.
            val self = stock.implementation!!.registerCount - 5
            val ask = code[0] as RegisterRangeInstruction
            assertEquals("letGoAt", code[0].getReference<MethodReference>()!!.name)
            assertEquals(self, ask.startRegister)
            assertEquals(5, ask.registerCount)

            // Below zero is TikTok's own, from its first instruction on.
            val skip = code.indexOfFirst { it.opcode == Opcode.IF_LTZ }
            assertTrue(skip in 1 until added)
            assertEquals(added, (code[skip] as BuilderOffsetInstruction).target.location.index)
            assertEquals(Opcode.CMPG_FLOAT, code[skip - 1].opcode)

            // Only the page and the offset change, and only past that check.
            assertEquals(Opcode.FLOAT_TO_INT, code[skip + 1].opcode)
            assertEquals(self + 1, (code[skip + 1] as TwoRegisterInstruction).registerA)
            assertEquals(Opcode.SUB_FLOAT, code[added - 1].opcode)
            val written = code.take(added).filter { it.opcode.setsRegister() }
                .map { (it as OneRegisterInstruction).registerA }.filter { it >= self }
            assertEquals(listOf(self + 1, self + 2), written)
        }
    }
}
