/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.gesture

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * #631: TikTok Lite 47.8.2's feed double taps. Each of its two listeners is found, hands the tap
 * to a like through a (Float, Float) interface call, and asks the extension before anything else,
 * answering true without the like when the extension takes the tap.
 */
class LiteDoubleTapTest {
    private val classes: Map<String, ClassDef> by lazy {
        val container = Fixtures.dexContainer(Fixtures.liteApk())
        container.dexEntryNames.flatMap { name -> checkNotNull(container.getEntry(name)).dexFile.classes }
            .associateBy { it.type }
    }

    private fun listeners(): List<Pair<ClassDef, Method>> = classes.values.flatMap { owner ->
        owner.methods.filter { LiteDoubleTapFingerprint.takes(it, owner) }.map { owner to it }
    }.sortedBy { it.first.type }

    private fun mutable(owner: ClassDef, method: Method): MutableMethod = MutableClass(owner).methods.single {
        it.name == method.name && it.parameterTypes.map(CharSequence::toString) == method.parameterTypes.map(CharSequence::toString)
    }

    private fun code(method: Method) = method.implementation!!.instructions.toList()

    private fun withoutNops(opcodes: List<Opcode>) = opcodes.filter { it != Opcode.NOP }

    private fun called(method: Method) = code(method).mapNotNull { (it as? ReferenceInstruction)?.reference as? MethodReference }

    @Test
    fun `Lite has two feed double tap listeners, each handing the tap to a like`() {
        val found = listeners()
        assertEquals("listeners: ${found.map { it.first.type }}", LITE_DOUBLE_TAP_LISTENERS, found.size)
        found.forEach { (owner, method) ->
            val like = called(method).filter { it.parameterTypes.map(CharSequence::toString) == listOf("Ljava/lang/Float;", "Ljava/lang/Float;") }
            assertEquals("${owner.type}: one call with the tap's place", 1, like.size)
            assertEquals("V", like.single().returnType)
            val returns = code(method).filter { it.opcode == Opcode.RETURN }.map { (it as OneRegisterInstruction).registerA }
            val trues = code(method).filter { it.opcode == Opcode.CONST_4 && (it as NarrowLiteralInstruction).narrowLiteral == 1 }
                .map { (it as OneRegisterInstruction).registerA }
            assertTrue("${owner.type} answers true for the tap", returns.isNotEmpty() && returns.all { it in trues })
        }
    }

    @Test
    fun `each listener asks the extension first and swallows a tap it takes`() {
        listeners().forEach { (owner, found) ->
            val method = mutable(owner, found)
            val stock = code(method)
            val before = BridgeTypeFlow.check(method).map { it.message }
            method.hookLiteDoubleTap()
            val code = code(method)

            val ask = (code[0] as ReferenceInstruction).reference as MethodReference
            assertEquals(Opcode.INVOKE_STATIC, code[0].opcode)
            assertEquals("Lapp/morphe/extension/tiktok/interaction/GestureActions;", ask.definingClass)
            assertEquals("liteDoubleTapTaken", ask.name)
            assertEquals("Z", ask.returnType)
            assertEquals(Opcode.MOVE_RESULT, code[1].opcode)
            assertEquals(Opcode.IF_EQZ, code[2].opcode)
            assertEquals("${owner.type}: a tap left alone goes on to Lite's own code", 5, (code[2] as BuilderOffsetInstruction).target.location.index)
            assertEquals(Opcode.CONST_4, code[3].opcode)
            assertEquals("true", 1, (code[3] as NarrowLiteralInstruction).narrowLiteral)
            assertEquals(Opcode.RETURN, code[4].opcode)
            assertEquals((code[3] as OneRegisterInstruction).registerA, (code[4] as OneRegisterInstruction).registerA)
            assertEquals("nothing else moves", withoutNops(stock.map { it.opcode }), withoutNops(code.drop(5).map { it.opcode }))
            assertEquals("the hook adds no type problem", before, BridgeTypeFlow.check(method).map { it.message })
        }
    }

    @Test
    fun `a count other than Lite's two listeners fails the patch by name`() {
        val thrown = assertThrows(PatchException::class.java) { liteDoubleTapListeners(emptyList()) }
        assertTrue(thrown.message, thrown.message!!.startsWith("Double tap on TikTok Lite: "))
        val one = listeners().first().let { (owner, method) -> mutable(owner, method) }
        assertThrows(PatchException::class.java) { liteDoubleTapListeners(listOf(one)) }
    }
}
