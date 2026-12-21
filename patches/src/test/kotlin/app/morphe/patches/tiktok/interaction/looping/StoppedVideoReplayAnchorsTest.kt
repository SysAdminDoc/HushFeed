package app.morphe.patches.tiktok.interaction.looping

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Test

class StoppedVideoReplayAnchorsTest {
    @Test
    fun `the toggle reads the completed player's state only after the forced pause branch`() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk)
            val controller = container.dexEntryNames.asSequence()
                .flatMap { container.getEntry(it)!!.dexFile.classes.asSequence() }
                .single { it.type == "Lcom/ss/android/ugc/aweme/feed/controller/PlayerController;" }
            val method = MutableMethod(controller.methods.single { VideoToggleFingerprint.takes(it, controller) })
            val body = method.implementation!!
            val original = body.instructions.map { it.opcode }
            method.hookStoppedReplay()
            val code = body.instructions.toList()
            val call = code.indices.single { code[it].getReference<MethodReference>()?.name == "stateForTap" }
            val inputs = code[call] as FiveRegisterInstruction
            val helper = code.indexOfFirst { it.getReference<FieldReference>()?.name == "mPlayStateHelper" }
            val state = code[helper + 1].getReference<FieldReference>().toString()
            val post = code.first() as TwoRegisterInstruction
            assertEquals(body.registerCount - 4, post.registerB)
            assertEquals((code[helper] as TwoRegisterInstruction).registerB, inputs.registerC)
            assertEquals(post.registerA, inputs.registerD)
            assertEquals((code[helper + 1] as TwoRegisterInstruction).registerA, inputs.registerE)
            assertEquals(inputs.registerE, (code[call + 1] as OneRegisterInstruction).registerA)
            assertEquals(inputs.registerE, (code[call + 3] as TwoRegisterInstruction).registerA)
            assertEquals(original, (code.take(call) + code.drop(call + 2)).map { it.opcode })

            // Explicit pause (p4) still lands at the same place as PLAYING (2).
            assertEquals(body.registerCount - 1, (code[call - 2] as TwoRegisterInstruction).registerB)
            assertEquals((code[call - 1] as BuilderOffsetInstruction).target.location.index,
                (code[call + 3] as BuilderOffsetInstruction).target.location.index)
            for ((event, status) in listOf("onResumePlay" to 2, "onPausePlay" to 3)) {
                val writes = controller.methods.filter { it.name == event }.flatMap { callback ->
                    val instructions = callback.implementation!!.instructions.toList()
                    instructions.indices.filter { i ->
                        instructions[i].opcode == Opcode.IPUT &&
                            instructions[i].getReference<FieldReference>().toString() == state
                    }.map { i -> (instructions[i - 1] as NarrowLiteralInstruction).narrowLiteral }
                }
                assertEquals(event, listOf(status), writes)
            }
        }
    }
}
