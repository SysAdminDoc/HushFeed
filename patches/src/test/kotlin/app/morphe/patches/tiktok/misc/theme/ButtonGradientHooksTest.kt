/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.theme

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ButtonGradientHooksTest {
    @Test
    fun `only the fresh native fill reaches the gradient hook with the original variant and token`() {
        Fixtures.forEachDeclared { apk ->
            val dex = Fixtures.dexContainer(apk)
            val classes = dex.dexEntryNames.asSequence().flatMap { dex.getEntry(it)!!.dexFile.classes.asSequence() }
            val stock = classes.filter { it.superclass == "Lcom/bytedance/tux/input/TuxTextView;" }
                .flatMap { it.methods.asSequence() }.single { it.name == "setButtonVariantInner" }
            val hooked = MutableMethod(stock)
            val body = hooked.implementation!!
            val button = body.registerCount - 2
            val variant = button + 1
            val before = body.instructions.toList()
            val primary = before.single { (it as? NarrowLiteralInstruction)?.narrowLiteral == 0x7f0603be }
            val token = (primary as OneRegisterInstruction).registerA
            val zero = before.single { it.opcode == Opcode.IF_EQZ && (it as OneRegisterInstruction).registerA == variant }
            val start = (zero as BuilderOffsetInstruction).target.location.index
            val boxed = before[start + 2] as FiveRegisterInstruction
            assertEquals("valueOf", boxed.getReference<MethodReference>()?.name)
            assertEquals(token, boxed.registerC)

            val bind = before.indexOfLast { it.getReference<MethodReference>()?.name == "setBackground" }
            // The variant controls every branch. Only the primary path needs its theme token.
            fun writes(index: Int, register: Int): Boolean {
                val ins = before[index]
                return ins.opcode.setsRegister() && (ins as? OneRegisterInstruction)?.registerA == register
            }
            assertTrue((0 until bind).none { writes(it, variant) })
            val branch = before.indexOf(zero)
            val load = before.indexOf(primary)
            assertTrue(load in 0 until branch && branch < start && start < bind)
            assertTrue((load + 1 until branch).none { writes(it, token) })
            assertTrue((start until bind).none { writes(it, token) })
            val factory = before[bind - 2].getReference<MethodReference>()!!
            val create = classes.first { it.type == factory.definingClass }.methods.single {
                it.name == factory.name && it.parameterTypes == factory.parameterTypes && it.returnType == factory.returnType
            }
            val build = create.implementation!!.instructions.toList()
            val shape = build.single {
                it.opcode == Opcode.NEW_INSTANCE &&
                    it.getReference<TypeReference>()?.type == "Landroid/graphics/drawable/GradientDrawable;"
            } as OneRegisterInstruction
            val returned = build.single { it.opcode == Opcode.RETURN_OBJECT } as OneRegisterInstruction
            assertEquals(shape.registerA, returned.registerA)

            hooked.hookButtonGradient()
            val after = body.instructions.toList()
            assertEquals(before.size + 1, after.size)
            assertEquals(before.map { it.opcode }, after.filterIndexed { index, _ -> index != bind + 1 }.map { it.opcode })
            val call = after[bind + 1] as FiveRegisterInstruction
            assertEquals(Opcode.INVOKE_STATIC, call.opcode)
            assertTrue(call.getReference<MethodReference>()!!.definingClass.endsWith("/theme/ButtonGradient;"))
            assertEquals("apply", call.getReference<MethodReference>()!!.name)
            assertEquals(listOf(button, variant, token), listOf(call.registerC, call.registerD, call.registerE))
            val known = BridgeTypeFlow.check(stock).map { it.message }.toSet()
            assertEquals(emptyList<String>(), BridgeTypeFlow.check(hooked).map { it.message }.filter { it !in known })
        }
    }
}
