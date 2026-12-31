/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.feedtext

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.BridgeTypeFlow
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The height handed over is the one TikTok's text view builds its line span from (#732). */
class TextLineHeightAnchorsTest {
    @Test
    fun `the scaled height reaches the span that caps a line`() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk)
            val classes = container.dexEntryNames.flatMap { container.getEntry(it)!!.dexFile.classes }.associateBy { it.type }
            val native = classes.getValue("Lcom/bytedance/tux/input/TuxTextView;").methods.single {
                it.name == "setText" && it.parameterTypes.size == 2 && it.returnType == "V"
            }
            val patched = MutableMethod(native)
            val height = patched.lineHeightRead().height
            patched.scaleLineHeight()
            assertEquals(emptyList<BridgeTypeFlow.Problem>(), BridgeTypeFlow.check(patched))
            val code = patched.implementation!!.instructions.toList()
            assertEquals(native.implementation!!.instructions.count() + 2, code.size)
            val at = code.indices.single { code[it].getReference<MethodReference>()?.definingClass == TEXT_LINE_HEIGHT }
            assertEquals(height, (code[at + 1] as OneRegisterInstruction).registerA)

            // One of its spans is made from that register, and the class is a line height span.
            val made = code.drop(at).filter { it.opcode == Opcode.INVOKE_DIRECT }.mapNotNull { call ->
                val target = call.getReference<MethodReference>()!!
                target.definingClass.takeIf {
                    target.name == "<init>" && target.parameterTypes.map(CharSequence::toString) == listOf("I") &&
                        (call as FiveRegisterInstruction).registerD == height
                }
            }.distinct().single()
            assertTrue("$made isn't a line height span", classes.getValue(made).interfaces.any {
                it.startsWith("Landroid/text/style/LineHeightSpan")
            })
            assertTrue(code.any { it.opcode == Opcode.NEW_INSTANCE && it.getReference<TypeReference>()?.type == made })
        }
    }
}
