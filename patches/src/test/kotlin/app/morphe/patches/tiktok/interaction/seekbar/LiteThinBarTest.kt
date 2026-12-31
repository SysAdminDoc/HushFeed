/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.seekbar

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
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
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Show the progress bar on TikTok Lite 47.8.2 (#860). Lite's video cell shows its thin bar from
 * two methods, each only while the video's show type is 1; the hook hands that type to the
 * extension right after it's read, and the cell's progress callback moves the same bar.
 */
class LiteThinBarTest {
    private val classes: Map<String, ClassDef> by lazy {
        val container = Fixtures.dexContainer(Fixtures.liteApk())
        container.dexEntryNames.flatMap { name -> checkNotNull(container.getEntry(name)).dexFile.classes }
            .associateBy { it.type }
    }

    private val shows: List<Pair<ClassDef, Method>> by lazy {
        classes.values.flatMap { owner -> owner.methods.filter { LiteThinBarFingerprint.takes(it, owner) }.map { owner to it } }
    }

    private fun mutable(found: Pair<ClassDef, Method>): MutableMethod = MutableClass(found.first).methods.single {
        it.name == found.second.name &&
            it.parameterTypes.map(CharSequence::toString) == found.second.parameterTypes.map(CharSequence::toString)
    }

    private fun code(method: Method): List<Instruction> = method.implementation!!.instructions.filter { it.opcode != Opcode.NOP }

    private fun Instruction.call(): MethodReference? = (this as? ReferenceInstruction)?.reference as? MethodReference

    private fun Instruction.field(): FieldReference? = (this as? ReferenceInstruction)?.reference as? FieldReference

    private fun Instruction.callsShowType() = call()?.let { it.definingClass == LITE_SEEKBAR && it.name == "showType" } == true

    /** A widened goto is the same jump. */
    private fun kind(instruction: Instruction) = when (instruction.opcode) {
        Opcode.GOTO_16, Opcode.GOTO_32 -> Opcode.GOTO
        else -> instruction.opcode
    }

    private fun isProgressBar(type: String): Boolean {
        var current: String? = type
        while (current != null) {
            if (current == "Landroid/widget/ProgressBar;") return true
            current = classes[current]?.superclass
        }
        return false
    }

    @Test
    fun `both thin bar shows are on one cell class, whose bar the progress callback moves`() {
        assertEquals(shows.map { "${it.first.type}->${it.second.name}" }.toString(), 2, shows.size)
        val owner = shows.map { it.first.type }.distinct().single()
        val bars = shows.flatMap { (_, show) ->
            code(show).mapNotNull { it.field() }.filter { it.definingClass == owner && isProgressBar(it.type) }
        }.map { it.toString() }.distinct()
        assertEquals(1, bars.size)
        val movers = classes.values.flatMap { it.methods }.filter { method ->
            method.name == "onPlayProgressChange" && method.implementation?.instructions?.let { instructions ->
                instructions.any { it.field()?.toString() == bars.single() } &&
                    instructions.any { it.call()?.let { call -> call.name == "setProgress" && isProgressBar(call.definingClass) } == true }
            } == true
        }
        assertTrue("nothing moves ${bars.single()}", movers.isNotEmpty())
    }

    @Test
    fun `the progress callback hands the shows' bar to the time right after moving it`() {
        val found = classes.values.flatMap { owner ->
            owner.methods.filter { LiteThinBarProgressFingerprint.takes(it, owner) }.map { owner to it }
        }
        assertEquals(found.map { "${it.first.type}->${it.second.name}" }.toString(), 1, found.size)
        val owner = shows.map { it.first.type }.distinct().single()
        val bar = code(shows.first().second).mapNotNull { it.field() }
            .filter { it.definingClass == owner && isProgressBar(it.type) }.map { it.toString() }.distinct().single()
        val method = mutable(found.single())
        val stock = code(method)
        assertTrue("the callback doesn't move $bar", stock.any { it.field()?.toString() == bar })
        val site = planLiteThinBarTime(method)
        val before = BridgeTypeFlow.check(method).map { it.message }
        method.hookLiteThinBarTime(site)
        val code = code(method)
        val at = code.indexOfFirst { it.call()?.let { call -> call.definingClass == LITE_SEEKBAR_TIME && call.name == "onProgress" } == true }
        assertEquals("setProgress", code[at - 1].call()!!.name)
        assertEquals(listOf("Landroid/widget/ProgressBar;"), code[at].call()!!.parameterTypes.map(CharSequence::toString))
        val call = code[at] as FiveRegisterInstruction
        assertEquals(1, call.registerCount)
        assertEquals(site.register, call.registerC)
        assertEquals(site.register, (code[at - 1] as FiveRegisterInstruction).registerC)
        assertEquals(stock.map { kind(it) }, code.filterIndexed { i, _ -> i != at }.map { kind(it) })
        assertEquals(before, BridgeTypeFlow.check(method).map { it.message })
    }

    @Test
    fun `each show hands the show type to the extension before comparing it with 1`() {
        shows.forEach { found ->
            val method = mutable(found)
            val stock = code(method)
            val site = planLiteThinBar(method)
            val read = method.implementation!!.instructions.toList()[site.index]
            val before = BridgeTypeFlow.check(method).map { it.message }
            method.hookLiteThinBar(site)
            val code = code(method)
            val at = code.indexOfFirst { it.callsShowType() }
            assertEquals(1, code.count { it.callsShowType() })
            assertEquals(read.field(), code[at - 1].field())
            assertEquals(listOf("I"), code[at].call()!!.parameterTypes.map(CharSequence::toString))
            assertEquals("I", code[at].call()!!.returnType)
            val call = code[at] as FiveRegisterInstruction
            assertEquals(1, call.registerCount)
            assertEquals(site.register, call.registerC)
            assertEquals(site.register, (code[at - 1] as TwoRegisterInstruction).registerA)
            assertEquals(Opcode.MOVE_RESULT, code[at + 1].opcode)
            assertEquals(site.register, (code[at + 1] as OneRegisterInstruction).registerA)
            // Lite's own comparison follows, on the register the extension answered into.
            assertEquals(Opcode.CONST_4, code[at + 2].opcode)
            assertEquals(Opcode.IF_NE, code[at + 3].opcode)
            assertEquals(site.register, (code[at + 3] as TwoRegisterInstruction).registerA)
            val kept = code.indices.filterNot { it == at || it == at + 1 }
            assertEquals(stock.map { kind(it) }, kept.map { kind(code[it]) })
            assertEquals(before, BridgeTypeFlow.check(method).map { it.message })
        }
    }
}
