/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.pausedbuttons

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patches.tiktok.interaction.videooverlays.PLAY_BUTTON_CLASSES
import app.morphe.patches.tiktok.interaction.videooverlays.hidePauseIconFadeIn
import app.morphe.patches.tiktok.misc.navigation.branchTargets
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val SHOWN =
    "Lapp/morphe/extension/tiktok/interaction/PausedVideoButtons;->shown(Landroid/view/View;)V"

/**
 * What Paused video buttons (#765) hooks, held to each declared build: both play button classes
 * hand their icon over once it's VISIBLE and before its fade starts, whichever order this and
 * Hide the pause icon land in.
 */
class PausedVideoButtonsAnchorsTest {
    @Test
    fun `the icon is visible by the time it is handed over`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            for (type in PLAY_BUTTON_CLASSES) {
                val method = MutableClass(classOf(apk, type)).pauseIconShown()
                val code = method.implementation!!.instructions.toList()
                val at = pauseIconAnimated(method)!!
                val icon = (code[at] as FiveRegisterInstruction).registerC
                // TikTok sets it through a static helper, (state, view), or on the view itself.
                val visible = (at - 1 downTo 0).firstOrNull { i ->
                    val call = code[i].getReference<MethodReference>() ?: return@firstOrNull false
                    val registers = code[i] as? FiveRegisterInstruction ?: return@firstOrNull false
                    if (call.name == "setVisibility") return@firstOrNull registers.registerC == icon
                    code[i].opcode == Opcode.INVOKE_STATIC && registers.registerD == icon &&
                        call.parameterTypes.map { it.toString() } == listOf("I", "Landroid/view/View;") &&
                        setsVisibility(apk, call)
                }
                assertTrue("$version: $type never shows the icon before its fade", visible != null)
                val show = code[visible!!] as FiveRegisterInstruction
                val state = if (code[visible].opcode == Opcode.INVOKE_STATIC) show.registerC else show.registerD
                val value = code.take(visible).last {
                    it.opcode.setsRegister() && (it as? OneRegisterInstruction)?.registerA == state
                }
                assertEquals("$version: $type sets another visibility", 0, (value as NarrowLiteralInstruction).narrowLiteral)
            }
        }
    }

    @Test
    fun `the hook adds one call and lives with Hide the pause icon in either order`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            for (type in PLAY_BUTTON_CLASSES) {
                val native = classOf(apk, type)
                for (order in listOf("alone", "first", "last")) {
                    val method = MutableClass(native).pauseIconShown()
                    val stock = method.implementation!!.instructions.toList()
                    if (order == "last") hidePauseIconFadeIn(method)
                    hookPauseIconShown(method)
                    if (order == "first") hidePauseIconFadeIn(method)

                    val code = method.implementation!!.instructions.toList()
                    val at = code.indices.single { isHook(code[it]) }
                    val hook = code[at] as RegisterRangeInstruction
                    assertEquals(1, hook.registerCount)
                    val next = code[at + 1]
                    assertEquals("$version: $type $order", "animate", next.getReference<MethodReference>()?.name)
                    assertEquals("the view that's animated is the one handed over",
                        (next as FiveRegisterInstruction).registerC, hook.startRegister)
                    assertFalse("$version: $type jumps past the hook", at + 1 in method.branchTargets())
                    assertEquals("$version: $type $order", emptyList<BridgeTypeFlow.Problem>(), BridgeTypeFlow.check(method))
                    if (order == "alone") {
                        assertEquals("$version: $type changed", codeOf(stock), codeOf(code.filterIndexed { i, _ -> i != at }))
                    }
                }
            }
        }
    }

    private fun setsVisibility(apk: File, helper: MethodReference) = classOf(apk, helper.definingClass).methods
        .single { it.name == helper.name && it.parameterTypes.map(CharSequence::toString) == helper.parameterTypes.map(CharSequence::toString) }
        .implementation!!.instructions.any { it.getReference<MethodReference>()?.name == "setVisibility" }

    private fun isHook(instruction: Instruction) = instruction.opcode == Opcode.INVOKE_STATIC_RANGE &&
        instruction.getReference<MethodReference>().toString() == SHOWN

    /** Opcodes with payload alignment nops left out and a widened goto read as a goto. */
    private fun codeOf(instructions: List<Instruction>): List<Opcode> = instructions
        .filter { it.opcode != Opcode.NOP }
        .map { if (it.opcode == Opcode.GOTO_16 || it.opcode == Opcode.GOTO_32) Opcode.GOTO else it.opcode }

    private fun classOf(apk: File, type: String): ClassDef {
        val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
        return container.dexEntryNames.firstNotNullOf { entry ->
            container.getEntry(entry)!!.dexFile.classes.firstOrNull { it.type == type }
        }
    }
}
