/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.videooverlays

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.interaction.looping.INDICATOR_BASE
import app.morphe.patches.tiktok.interaction.looping.TABLET_BUTTON
import app.morphe.patches.tiktok.misc.optimizer.isBranchTarget
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Auto scroll button hands over its text, icon and pill, and nothing else (#732). */
class AutoScrollLabelAnchorsTest {
    @Test
    fun `each part goes to the extension from the register TikTok keeps it from`() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk)
            val classes = container.dexEntryNames.flatMap { container.getEntry(it)!!.dexFile.classes }
            val button = classes.single { it.type == INDICATOR_BASE }
            val stock = button.methods.single { button.isAutoScrollLabel(it) }
            val patched = MutableMethod(stock)
            patched.hookAutoScrollLabel()
            val code = patched.implementation!!.instructions.toList()
            val calls = code.indices.filter {
                code[it].getReference<MethodReference>()?.definingClass == AUTO_SCROLL_LABEL
            }
            assertEquals(AUTO_SCROLL_PARTS, calls.map { code[it - 1].getReference<FieldReference>()!!.type }.toSet())
            assertEquals(3, calls.size)
            for (at in calls) {
                assertEquals(Opcode.IPUT_OBJECT, code[at - 1].opcode)
                assertEquals((code[at - 1] as TwoRegisterInstruction).registerA,
                    (code[at] as RegisterRangeInstruction).startRegister)
                assertFalse("$at is jumped to", patched.isBranchTarget(at))
            }
            assertEquals(stock.implementation!!.instructions.count() + 3, code.size)

            // The round button of an unfolded foldable finds its parts through the same method.
            val round = classes.single { it.type == TABLET_BUTTON }
            assertEquals(INDICATOR_BASE, round.superclass)
            assertTrue(round.methods.single { it.name == "onViewCreated" }.implementation!!.instructions.any {
                it.opcode == Opcode.INVOKE_SUPER &&
                    it.getReference<MethodReference>()?.definingClass == INDICATOR_BASE
            })
        }
    }
}
