/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.quality

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.takes
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The decoder TikTok's server picks for each format, between the server's answer and the player. */
class DecoderPicksTest {
    private val extension = "Lapp/morphe/extension/tiktok/playback/PlaybackQuality;"

    private fun Instruction.reference() = (this as? ReferenceInstruction)?.reference

    @Test
    fun `TikTok's player gets every pick through the extension`() =
        Fixtures.forEachDeclared { apk -> check(Fixtures.dexContainer(apk).let { container ->
            container.dexEntryNames.map { checkNotNull(container.getEntry(it)).dexFile }.flatMap { it.classes }
        }) }

    @Test
    fun `Lite's player gets every pick through the extension`() =
        check(Fixtures.dexContainer(Fixtures.liteApk()).let { container ->
            container.dexEntryNames.map { checkNotNull(container.getEntry(it)).dexFile }.flatMap { it.classes }
        })

    private fun check(classes: List<com.android.tools.smali.dexlib2.iface.ClassDef>) {
        val found = classes.flatMap { owner ->
            owner.methods.filter { PlayerDecoderFingerprint.takes(it, owner) }.map { owner to it }
        }
        assertEquals("${found.map { "${it.first.type}->${it.second.name}" }}", 1, found.size)
        val (owner, match) = found.single()
        val method = MutableClass(owner).methods.single {
            it.name == match.name && it.parameterTypes.map(CharSequence::toString) ==
                match.parameterTypes.map(CharSequence::toString)
        }
        val original = method.implementation!!.instructions.toList()
        val before = BridgeTypeFlow.check(method).map { it.message }
        method.hookDecoderPicks()
        val code = method.implementation!!.instructions.toList()

        // The player option each format's number lands in: 17 is ByteVC1's decoder, 16 is H.264's.
        for ((name, callback) in mapOf("bytevc1DecodeType" to "hevcDecoder", "h264DecodeType" to "avcDecoder")) {
            val stored = code.indices.filter { i ->
                val field = code[i].takeIf { it.opcode == Opcode.IGET }?.reference() as? FieldReference
                field?.name == name && field.definingClass.endsWith("/PlayerTypeAbConfig;") &&
                    code[i + 1].opcode != Opcode.IPUT
            }
            assertTrue("$name is never read", stored.isNotEmpty())
            for (i in stored) assertFiltered(code, i, callback, (code[i] as TwoRegisterInstruction).registerA)
            assertTrue("$name never reaches the player's options", stored.any { i ->
                (code[i + 3].reference() as? MethodReference)?.let {
                    it.definingClass == "Landroid/util/SparseIntArray;" && it.name == "put"
                } == true
            })
        }
        val everything = code.indices.single { i ->
            (code[i].reference() as? StringReference)?.string == "player_global_force_soft_decode"
        } + 2
        assertFiltered(code, everything, "softwareForEverything", (code[everything] as OneRegisterInstruction).registerA)

        // Nothing but the three callbacks was added, and every register still has its type.
        val added = code.indices.filter { i ->
            (code[i].reference() as? MethodReference)?.definingClass == extension
        }.flatMap { listOf(it, it + 1) }.toSet()
        assertEquals(original.map { it.opcode }, code.indices.filter { it !in added }.map { code[it].opcode })
        assertEquals(before, BridgeTypeFlow.check(method).map { it.message })
    }

    private fun assertFiltered(code: List<Instruction>, index: Int, callback: String, register: Int) {
        val call = code[index + 1]
        assertEquals(Opcode.INVOKE_STATIC_RANGE, call.opcode)
        val target = call.reference() as MethodReference
        assertEquals("$extension->$callback", "${target.definingClass}->${target.name}")
        assertEquals(register, (call as RegisterRangeInstruction).startRegister)
        assertEquals(Opcode.MOVE_RESULT, code[index + 2].opcode)
        assertEquals(register, (code[index + 2] as OneRegisterInstruction).registerA)
    }
}
