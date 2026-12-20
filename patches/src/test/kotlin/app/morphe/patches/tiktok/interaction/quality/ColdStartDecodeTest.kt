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
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import org.junit.Assert.assertEquals
import org.junit.Test

/** The startup-only decision, before the player's own codec support and fallback checks. */
class ColdStartDecodeTest {
    @Test
    fun thePlayIndexIsComparedWithTheFilteredColdStartLimit() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk)
            val dex = container.dexEntryNames.map { checkNotNull(container.getEntry(it)).dexFile }
            val methods = dex.filter { file ->
                file.stringReferences.any { it.string == "updateDecodeTypeWhenPlay" }
            }.flatMap { file ->
                file.classes.flatMap { owner ->
                    owner.methods.filter { ColdStartDecodeFingerprint.takes(it, owner) }.map { method ->
                        MutableClass(owner).methods.single { it.name == method.name }
                    }
                }
            }
            assertEquals("startup decoder match in ${apk.name}", 1, methods.size)
            val method = methods.single()
            val original = method.implementation!!.instructions.toList()
            val branch = original.single { it.opcode == Opcode.IF_GE } as TwoRegisterInstruction
            val config = original.first { it.opcode == Opcode.SGET_OBJECT }
            val field = (config as ReferenceInstruction).reference as FieldReference
            val owner = dex.first { file ->
                file.stringReferences.any { it.string == "cold_start_force_soft_decode_num_tt" } &&
                    file.classes.any { it.type == field.definingClass }
            }.classes.single { it.type == field.definingClass }
            val init = owner.methods.single { it.name == "<clinit>" }.implementation!!.instructions.toList()
            val key = init.indexOfFirst {
                ((it as? ReferenceInstruction)?.reference as? StringReference)?.string == "cold_start_force_soft_decode_num_tt"
            }
            assertEquals(Opcode.SPUT_OBJECT, init[key + 3].opcode)
            assertEquals(field, (init[key + 3] as ReferenceInstruction).reference)
            val before = BridgeTypeFlow.check(method).map { it.message }
            method.hookStartupDecode()
            val code = method.implementation!!.instructions.toList()
            val index = code.indexOfFirst { it.opcode == Opcode.IF_GE }
            val call = code[index - 2]
            assertEquals(Opcode.INVOKE_STATIC, call.opcode)
            val target = (call as ReferenceInstruction).reference as MethodReference
            assertEquals("Lapp/morphe/extension/tiktok/playback/PlaybackQuality;", target.definingClass)
            assertEquals("startupSoftwareLimit", target.name)
            assertEquals(branch.registerA, (call as FiveRegisterInstruction).registerC)
            assertEquals(branch.registerB, call.registerD)
            assertEquals(Opcode.MOVE_RESULT, code[index - 1].opcode)
            assertEquals(branch.registerB, (code[index - 1] as OneRegisterInstruction).registerA)
            assertEquals(original.map { it.opcode }, code.map { it.opcode }.toMutableList().apply {
                subList(index - 2, index).clear()
            })
            assertEquals(before, BridgeTypeFlow.check(method).map { it.message })
        }
    }
}
