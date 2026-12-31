/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.resume

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * #860: Resume videos after scrolling on TikTok Lite 47.8.2. Lite has none of TikTok's resume
 * anchors, so its player session's pause hands the extension where the video was, and its prepare
 * lets the extension fill the start map Lite reads its start out of. Each anchor has to be exactly
 * one Lite method on one session class, or a position would be kept for one player and asked for
 * by another.
 */
class LiteResumeTest {
    private val extension = "Lapp/morphe/extension/tiktok/interaction/ResumeVideoAfterScrollPatch;"

    private val classes: Map<String, ClassDef> by lazy {
        val container = Fixtures.dexContainer(Fixtures.liteApk())
        container.dexEntryNames.flatMap { name -> checkNotNull(container.getEntry(name)).dexFile.classes }
            .associateBy { it.type }
    }

    private fun only(fingerprint: Fingerprint): Pair<ClassDef, Method> {
        val found = classes.values.flatMap { owner ->
            owner.methods.filter { fingerprint.takes(it, owner) }.map { owner to it }
        }
        assertEquals("$fingerprint: ${found.map { "${it.first.type}->${it.second.name}" }}", 1, found.size)
        return found.single()
    }

    private fun mutable(owner: MutableClass, method: Method): MutableMethod = owner.methods.single {
        it.name == method.name &&
            it.parameterTypes.map(CharSequence::toString) == method.parameterTypes.map(CharSequence::toString)
    }

    private fun code(method: Method): List<Instruction> = method.implementation!!.instructions.filter { it.opcode != Opcode.NOP }

    private fun Instruction.method(): MethodReference? = ((this as? ReferenceInstruction)?.reference as? MethodReference)

    private fun Instruction.field(): FieldReference? = ((this as? ReferenceInstruction)?.reference as? FieldReference)

    @Test
    fun `Lite's player session hands over where a video was and gets the kept position back on its next prepare`() {
        val (player, pauseStock) = only(LitePlayerPauseFingerprint)
        val (prepareOwner, prepareStock) = only(LitePlayerPrepareFingerprint)
        val (_, completion) = only(LitePlayerCompletionFingerprint)
        assertEquals("the prepare is the pausing session's", player.type, prepareOwner.type)

        val session = MutableClass(player)
        val pause = mutable(session, pauseStock)
        val prepare = mutable(session, prepareStock)
        val pauseBefore = code(pause)
        val prepareBefore = code(prepare)
        val pauseTypes = BridgeTypeFlow.check(pause).map { it.message }
        val prepareTypes = BridgeTypeFlow.check(prepare).map { it.message }

        val site = planLiteResume(pause, prepare, completion, player)
        assertEquals("the id is the session's own", player.type, site.id.definingClass)
        assertEquals("Ljava/lang/String;", site.id.type)
        assertEquals("Ljava/util/HashMap;", site.starts.type)
        assertNotEquals("the start map is Lite's, not the session's", player.type, site.starts.definingClass)
        assertEquals(player.type, site.finishes.definingClass)
        assertEquals("I", site.finishes.type)
        site.hook()

        // The pause: the id, the position, the length and the finish count, then everything as it was.
        val pauseCode = code(pause)
        val self = pause.implementation!!.registerCount - 1
        assertEquals(Opcode.IGET_OBJECT, pauseCode[0].opcode)
        assertEquals(site.id, pauseCode[0].field())
        assertEquals("from this", self, (pauseCode[0] as TwoRegisterInstruction).registerB)
        assertEquals("getCurrentPosition", pauseCode[1].method()?.name)
        assertEquals(self, (pauseCode[1] as FiveRegisterInstruction).registerC)
        assertEquals(Opcode.MOVE_RESULT_WIDE, pauseCode[2].opcode)
        assertEquals(1, (pauseCode[2] as OneRegisterInstruction).registerA)
        assertEquals("getDuration", pauseCode[3].method()?.name)
        assertEquals(Opcode.MOVE_RESULT_WIDE, pauseCode[4].opcode)
        assertEquals(3, (pauseCode[4] as OneRegisterInstruction).registerA)
        assertEquals(Opcode.IGET, pauseCode[5].opcode)
        assertEquals(site.finishes, pauseCode[5].field())
        assertEquals(5, (pauseCode[5] as OneRegisterInstruction).registerA)
        val record = pauseCode[6]
        assertEquals(Opcode.INVOKE_STATIC_RANGE, record.opcode)
        assertEquals(extension, record.method()?.definingClass)
        assertEquals("recordLitePosition", record.method()?.name)
        assertEquals(listOf("Ljava/lang/String;", "J", "J", "I"), record.method()!!.parameterTypes.map(CharSequence::toString))
        assertEquals(0, (record as RegisterRangeInstruction).startRegister)
        assertEquals(6, record.registerCount)
        assertEquals("nothing else in the pause moves", pauseBefore.map { it.opcode }, pauseCode.drop(7).map { it.opcode })

        // The prepare: Lite's start map and the id it was handed (p2), then everything as it was.
        val prepareCode = code(prepare)
        val idParameter = prepare.implementation!!.registerCount - 7 + 2
        assertEquals(Opcode.SGET_OBJECT, prepareCode[0].opcode)
        assertEquals(site.starts, prepareCode[0].field())
        assertEquals(Opcode.MOVE_OBJECT_FROM16, prepareCode[1].opcode)
        assertEquals("the id parameter", idParameter, (prepareCode[1] as TwoRegisterInstruction).registerB)
        val queue = prepareCode[2] as FiveRegisterInstruction
        assertEquals(extension, prepareCode[2].method()?.definingClass)
        assertEquals("queueLiteStart", prepareCode[2].method()?.name)
        assertEquals("the map and the id", listOf(0, 1), listOf(queue.registerC, queue.registerD))
        assertEquals("nothing else in the prepare moves", prepareBefore.map { it.opcode }, prepareCode.drop(3).map { it.opcode })

        // The prepare still reads its start out of that map by the id it keeps, after the hook.
        assertTrue(prepareCode.any { it.opcode == Opcode.IPUT_OBJECT && it.field() == site.id })
        assertTrue(prepareCode.any { it.opcode == Opcode.IPUT && it.field() == site.finishes })

        assertEquals("the pause hook adds no type problem", pauseTypes, BridgeTypeFlow.check(pause).map { it.message })
        assertEquals("the prepare hook adds no type problem", prepareTypes, BridgeTypeFlow.check(prepare).map { it.message })
    }

    @Test
    fun `a prepare on another class than the pause is refused by name`() {
        val (player, pauseStock) = only(LitePlayerPauseFingerprint)
        val (completionOwner, completion) = only(LitePlayerCompletionFingerprint)
        val pause = mutable(MutableClass(player), pauseStock)
        val elsewhere = MutableClass(completionOwner).methods.first { it.implementation != null }
        val thrown = assertThrows(PatchException::class.java) {
            planLiteResume(pause, elsewhere, completion, player)
        }
        assertTrue(thrown.message, thrown.message!!.startsWith("Resume videos after scrolling: TikTok Lite's player prepare"))
    }
}
