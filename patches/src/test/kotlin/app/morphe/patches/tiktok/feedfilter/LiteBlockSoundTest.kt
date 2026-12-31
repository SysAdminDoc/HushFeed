/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.feedfilter

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.interaction.publishdate.LiteAuthorRowBindFingerprint
import app.morphe.patches.tiktok.interaction.videooverlays.LITE_FEED_CELLS
import app.morphe.patches.tiktok.interaction.videooverlays.LiteFeedCellFingerprint
import app.morphe.patches.tiktok.interaction.videooverlays.liteFeedCellSite
import app.morphe.takes
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Block sound on TikTok Lite 47.8.2 (#860). Each feed cell hands its root over right after its
 * zoom setup, where the extension finds the music disc, and the author row hands its name view
 * and video over at its entry, so a long press knows which video its cell shows.
 */
class LiteBlockSoundTest {
    private val classes: Map<String, ClassDef> by lazy {
        val container = Fixtures.dexContainer(Fixtures.liteApk())
        container.dexEntryNames.flatMap { name -> checkNotNull(container.getEntry(name)).dexFile.classes }
            .associateBy { it.type }
    }

    private fun all(fingerprint: Fingerprint): List<Pair<ClassDef, Method>> =
        classes.values.flatMap { owner -> owner.methods.filter { fingerprint.takes(it, owner) }.map { owner to it } }

    private fun mutable(found: Pair<ClassDef, Method>): MutableMethod = MutableClass(found.first).methods.single {
        it.name == found.second.name &&
            it.parameterTypes.map(CharSequence::toString) == found.second.parameterTypes.map(CharSequence::toString)
    }

    private fun code(method: Method): List<Instruction> = method.implementation!!.instructions.filter { it.opcode != Opcode.NOP }

    private fun Instruction.call(): MethodReference? = (this as? ReferenceInstruction)?.reference as? MethodReference

    private fun Instruction.field(): FieldReference? = (this as? ReferenceInstruction)?.reference as? FieldReference

    private fun Instruction.callsExtension(name: String) = call()?.let {
        it.definingClass == LITE_BLOCK_SOUND && it.name == name
    } == true

    /** A widened goto is the same jump. */
    private fun kind(instruction: Instruction) = when (instruction.opcode) {
        Opcode.GOTO_16, Opcode.GOTO_32 -> Opcode.GOTO
        else -> instruction.opcode
    }

    @Test
    fun `the author row hands its name view and video over at its entry`() {
        val found = all(LiteAuthorRowBindFingerprint)
        assertEquals(1, found.size)
        val method = mutable(found.single())
        val stock = code(method)
        val site = planLiteBlockSoundBind(method)
        // The video is the bind's only parameter, the top of the frame.
        assertEquals(method.implementation!!.registerCount - 1, site.video)
        val before = BridgeTypeFlow.check(method).map { it.message }
        method.hookLiteBlockSoundBind(site)
        val code = code(method)
        assertEquals(Opcode.IGET_OBJECT, code[0].opcode)
        assertEquals(site.row.name, code[0].field())
        assertEquals(site.scratch, (code[0] as TwoRegisterInstruction).registerA)
        assertEquals(site.row.self, (code[0] as TwoRegisterInstruction).registerB)
        assertTrue(code[1].callsExtension("bind"))
        assertEquals(listOf("Landroid/view/View;", "Ljava/lang/Object;"), code[1].call()!!.parameterTypes.map(CharSequence::toString))
        val call = code[1] as FiveRegisterInstruction
        assertEquals(listOf(site.scratch, site.video), listOf(call.registerC, call.registerD).take(call.registerCount))
        assertEquals(stock.map { kind(it) }, code.drop(2).map { kind(it) })
        assertEquals(before, BridgeTypeFlow.check(method).map { it.message })
    }

    @Test
    fun `each feed cell hands its root over right after its zoom setup`() {
        val cells = all(LiteFeedCellFingerprint)
        assertEquals(LITE_FEED_CELLS, cells.size)
        cells.forEach { found ->
            val method = mutable(found)
            val stock = code(method)
            val site = liteFeedCellSite(method)!!
            val zoom = method.implementation!!.instructions.toList()[site.index]
            method.hookLiteBlockSoundCell()
            val code = code(method)
            val at = code.indexOfFirst { it.callsExtension("install") }
            assertEquals(1, code.count { it.callsExtension("install") })
            assertEquals(Opcode.IPUT_OBJECT, code[at - 1].opcode)
            assertEquals(zoom.field(), code[at - 1].field())
            val call = code[at] as RegisterRangeInstruction
            assertEquals(site.frame, call.startRegister)
            assertEquals(1, call.registerCount)
            assertEquals(stock.map { kind(it) }, code.filterIndexed { i, _ -> i != at }.map { kind(it) })
        }
    }
}
