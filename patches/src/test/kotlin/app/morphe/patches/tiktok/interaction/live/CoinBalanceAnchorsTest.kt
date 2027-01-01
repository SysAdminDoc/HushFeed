/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.live

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Hide your coin balance (#868): both gift panels' coin counts go through the extension, on every path to them. */
class CoinBalanceAnchorsTest {
    @Test
    fun `the upright and the sideways gift panel both ask what to show`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val panels = mutableListOf<Method>()
            Fixtures.dexContainer(apk, Opcodes.getDefault()).let { container ->
                container.dexEntryNames.forEach { name ->
                    container.getEntry(name)!!.dexFile.classes.forEach { owner ->
                        panels += owner.methods.filter { CoinCountFingerprint.takes(it, owner) }
                    }
                }
            }
            assertEquals("$version: what writes the coin count: ${panels.map { it.definingClass + it.name }}", 2, panels.size)
            assertTrue("$version: the sideways panel isn't one of them",
                panels.any { it.definingClass.endsWith("/LiveNewGiftBottomWidget;") })
            assertEquals("$version: counts with a screen reader text", 1, panels.count { coinCountWrites(it).reader != null })

            panels.forEach { panel ->
                val hooked = MutableMethod(panel)
                val branches = jumps(hooked)
                hooked.hideCoinCount()
                val code = hooked.implementation!!.instructions.toList()
                fun check(call: String, asks: String) = code.indices.filter {
                    code[it].getReference<MethodReference>()?.name == call
                }.forEach { at ->
                    val text = (code[at] as FiveRegisterInstruction).registerD
                    assertEquals(Opcode.MOVE_RESULT_OBJECT, code[at - 1].opcode)
                    assertEquals(text, (code[at - 1] as OneRegisterInstruction).registerA)
                    val ask = code[at - 2].getReference<MethodReference>()!!
                    assertEquals(COIN_BALANCE_EXTENSION to asks, ask.definingClass to ask.name)
                    // A jump straight to the write would skip the question and show the count.
                    assertTrue("$version: a jump goes past the question", jumps(hooked).none { it == at || it == at - 1 })
                }
                check("setText", "shown")
                check("setContentDescription", "read")
                assertEquals("$version: jumps kept", branches.size, jumps(hooked).size)
            }
        }
    }

    /** Where each branch lands, as instruction indices. */
    private fun jumps(method: Method): List<Int> {
        val code = method.implementation!!.instructions.toList()
        val offsets = code.runningFold(0) { at, instruction -> at + instruction.codeUnits }
        return code.indices.filter { code[it] is OffsetInstruction }
            .map { offsets.indexOf(offsets[it] + (code[it] as OffsetInstruction).codeOffset) }
    }
}
