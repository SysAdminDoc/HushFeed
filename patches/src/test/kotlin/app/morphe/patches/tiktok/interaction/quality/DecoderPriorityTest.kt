/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.quality

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Test

/** The one place TikTok's Java decoder wrapper sets the priority, with or without the player option. */
class DecoderPriorityTest {
    @Test
    fun bothPathsPastThePriorityOptionReachTheCallback() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk)
            val methods = container.dexEntryNames
                .flatMap { checkNotNull(container.getEntry(it)).dexFile.classes }
                .filter { it.type == "Lcom/ss/ttm/player/AJMediaCodec;" }
                .flatMap { owner -> owner.methods.filter { ConfigureDecoderFingerprint.takes(it, owner) } }
                .map { MutableMethod(it) }
            assertEquals("decoder setup match in ${apk.name}", 1, methods.size)
            val method = methods.single()
            val original = method.implementation!!.instructions.map { it.opcode }
            val before = BridgeTypeFlow.check(method).map { it.message }
            method.hookDecoderPriority()
            val code = method.implementation!!.instructions.toList()
            val call = code.indexOfFirst {
                it.getReference<MethodReference>()?.name == "setDecoderPriority"
            }
            assertEquals("Landroid/media/MediaFormat;->setInteger(Ljava/lang/String;I)V",
                code[call - 1].getReference<MethodReference>().toString())
            assertEquals((code[call - 1] as FiveRegisterInstruction).registerC,
                (code[call] as FiveRegisterInstruction).registerC)
            // The player option's branch, which skips TikTok's own setInteger, lands on the call too.
            assertEquals(Opcode.IF_EQZ, code[call - 3].opcode)
            assertEquals(call, (code[call - 3] as BuilderOffsetInstruction).target.location.index)
            assertEquals(original, code.map { it.opcode }.toMutableList().apply { removeAt(call) })
            assertEquals(before, BridgeTypeFlow.check(method).map { it.message })
        }
    }
}
