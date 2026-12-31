/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.feedfilter

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The number Hushfeed answers with is the one TikTok picks the episode list's buttons by (#463). */
class PineDramaButtonsAnchorsTest {
    @Test
    fun `zero keeps the layout without the PineDrama button`() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk)
            val classes = container.dexEntryNames.flatMap { container.getEntry(it)!!.dexFile.classes }
            val owner = classes.single { it.type == PINEDRAMA_BUTTONS }
            val native = owner.methods.single { it.implementation != null && PineDramaButtonsFingerprint.takes(it, owner) }
            val patched = MutableMethod(native).apply { hookPineDramaButtons() }
            assertEquals(emptyList<BridgeTypeFlow.Problem>(), BridgeTypeFlow.check(patched))

            val code = patched.implementation!!.instructions.toList()
            val asked = code.indexOfFirst { it.getReference<MethodReference>()?.name == "episodeListButtons" }
            val number = (code[asked + 1] as OneRegisterInstruction).registerA
            // Both tests of the number send it to a layout with the button, and what's left when
            // neither takes it is the plain one.
            val tests = code.indices.filter { code[it].opcode == Opcode.IF_EQ }
            assertEquals(2, tests.size)
            assertTrue(tests.all { it > asked && (code[it] as TwoRegisterInstruction).registerA == number })
            val left = code.drop(tests.last() + 1).first { it.opcode == Opcode.SGET_OBJECT }
            assertEquals("CONTROL", left.getReference<FieldReference>()!!.name)
        }
    }
}
