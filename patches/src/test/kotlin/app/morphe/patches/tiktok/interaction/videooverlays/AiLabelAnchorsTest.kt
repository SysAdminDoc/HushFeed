/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.videooverlays

import app.morphe.Fixtures
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableClassDef
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction11x
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction35c
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

private const val AI_LABEL_GUARD_SIZE = 6
private const val AI_LABEL_TEST_PARAMS = "Lcom/ss/android/ugc/aweme/feed/model/VideoItemParams;"

/**
 * What Hide the AI label hooks (#777), held to each declared build: the "Contains AI-generated
 * media" line under a video's caption and its twin on an advert, each a trigger that answers the
 * trigger base's one question. And the one place where that base asks the question, which the
 * diagnostics export's list of pieces counts from.
 */
class AiLabelAnchorsTest {
    @Test
    fun `with the switch on both label triggers answer false first, and the rest stays`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val found = labelClasses(apk)
            val base = found.getValue(CELL_TRIGGER)
            val question = mountQuestionName(base)!!
            for (type in AI_LABEL_TRIGGERS) assertNotNull("$version: $type is gone", found[type])
            val hooked = resolveAiLabels("Hide video overlays", base) { type -> found[type]?.methods?.map(::MutableMethod) }
            assertEquals(AI_LABEL_TRIGGERS, hooked.map { it.definingClass })
            val stock = hooked.map { method -> method.implementation!!.instructions.map { it.opcode } }
            hooked.dropAiLabels("Hide video overlays")
            hooked.forEachIndexed { index, method ->
                assertEquals(question, method.name)
                val after = method.implementation!!.instructions.toList()
                val target = after[0].getReference<MethodReference>()!!
                assertEquals("$version: ${method.definingClass} asks the switch first", Opcode.INVOKE_STATIC, after[0].opcode)
                assertEquals(AI_LABEL_SWITCH, "${target.definingClass}->${target.name}()${target.returnType}")
                assertEquals(listOf(Opcode.MOVE_RESULT, Opcode.IF_EQZ, Opcode.CONST_4, Opcode.RETURN, Opcode.NOP),
                    after.subList(1, AI_LABEL_GUARD_SIZE).map { it.opcode })
                assertEquals((after[1] as OneRegisterInstruction).registerA, (after[2] as OneRegisterInstruction).registerA)
                assertEquals(AI_LABEL_GUARD_SIZE - 1, (after[2] as BuilderOffsetInstruction).target.location.index)
                assertEquals("$version: the answer is false", 0, (after[3] as NarrowLiteralInstruction).narrowLiteral)
                assertEquals((after[3] as OneRegisterInstruction).registerA, (after[4] as OneRegisterInstruction).registerA)
                assertEquals(stock[index].filter { it != Opcode.NOP },
                    after.drop(AI_LABEL_GUARD_SIZE).map { it.opcode }.filter { it != Opcode.NOP })
            }
            // One of the two missing stops the patch, so a declared build can't lose half of it unseen.
            for (gone in AI_LABEL_TRIGGERS) assertThrows(PatchException::class.java) {
                resolveAiLabels("Hide video overlays", base) { type ->
                    found[type]?.takeIf { type != gone }?.methods?.map(::MutableMethod)
                }
            }
        }
    }

    @Test
    fun `the base hands each answer and itself to the count, right after it asks`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val base = labelClasses(apk).getValue(CELL_TRIGGER)
            val question = mountQuestionName(base)!!
            val methods = base.methods.map(::MutableMethod)
            val asker = mountAsker(base, methods, question)
            assertNotNull("$version: the base doesn't ask $question in one place", asker)
            val (method, result) = asker!!
            assertEquals("$version: the asker isn't the base's own", 0, method.accessFlags and AccessFlags.STATIC.value)
            val stock = method.implementation!!.instructions.map { it.opcode }
            // The base's `this`: the register the question is asked on when nothing moved it.
            val asked = method.implementation!!.instructions.toList()[result - 1] as FiveRegisterInstruction
            val self = method.implementation!!.registerCount - 1 - method.parameterTypes.size
            assertEquals("$version: the question isn't asked on this", self, asked.registerC)
            reportCellPieces("Hide video overlays", base, methods)
            val after = method.implementation!!.instructions.toList()
            val call = after[result + 1]
            val target = call.getReference<MethodReference>()!!
            assertEquals(Opcode.INVOKE_STATIC, call.opcode)
            assertEquals(CELL_PIECE_ANSWERED,
                "${target.definingClass}->${target.name}(${target.parameterTypes.joinToString("")})${target.returnType}")
            call as FiveRegisterInstruction
            assertEquals(2, call.registerCount)
            assertEquals("$version: the count doesn't get the trigger", self, call.registerC)
            assertEquals("$version: the count doesn't get the answer",
                (after[result] as OneRegisterInstruction).registerA, call.registerD)
            assertEquals(stock.filter { it != Opcode.NOP },
                after.filterIndexed { index, _ -> index != result + 1 }.map { it.opcode }.filter { it != Opcode.NOP })
        }
    }

    @Test
    fun `a base that asks in two places, or in none, isn't counted`() {
        fun base(askers: Int) = ImmutableClassDef(CELL_TRIGGER, AccessFlags.ABSTRACT.value, "Ljava/lang/Object;",
            null, null, null, null, listOf(question()) + List(askers) { asks("ask$it") })
        val one = base(1)
        assertNotNull(mountAsker(one, one.methods.map(::MutableMethod), "Dr"))
        for (count in listOf(0, 2)) {
            val changed = base(count)
            assertNull(mountAsker(changed, changed.methods.map(::MutableMethod), "Dr"))
            assertThrows(PatchException::class.java) {
                reportCellPieces("Hide video overlays", changed, changed.methods.map(::MutableMethod))
            }
        }
    }

    private fun params() = listOf(ImmutableMethodParameter(AI_LABEL_TEST_PARAMS, null, null))

    private fun question() = ImmutableMethod(CELL_TRIGGER, "Dr", params(), "Z",
        AccessFlags.PUBLIC.value or AccessFlags.ABSTRACT.value, null, null, null)

    /** A method of the base that asks the question on itself and gives the answer back. */
    private fun asks(name: String) = ImmutableMethod(CELL_TRIGGER, name, params(), "Z", AccessFlags.PUBLIC.value, null, null,
        ImmutableMethodImplementation(3, listOf(
            ImmutableInstruction35c(Opcode.INVOKE_VIRTUAL, 2, 1, 2, 0, 0, 0,
                ImmutableMethodReference(CELL_TRIGGER, "Dr", listOf(AI_LABEL_TEST_PARAMS), "Z")),
            ImmutableInstruction11x(Opcode.MOVE_RESULT, 0),
            ImmutableInstruction11x(Opcode.RETURN, 0),
        ), null, null))

    /** The named classes of one build, walked once and never held (the dex has millions of methods). */
    private fun labelClasses(apk: File): Map<String, ClassDef> {
        val types = AI_LABEL_TRIGGERS.toSet() + CELL_TRIGGER
        val found = mutableMapOf<String, ClassDef>()
        val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
        for (entry in container.dexEntryNames) {
            for (classDef in container.getEntry(entry)!!.dexFile.classes) {
                if (classDef.type in types) found[classDef.type] = classDef
            }
        }
        return found
    }
}
