package app.morphe.patches.tiktok.interaction.looping

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A video marked Not interested leaves the full screen player's pager and its later pages (#732). */
class LandscapeDislikesAnchorsTest {
    @Test
    fun `the delete event, its answer, the opened video and each load reach the extension`() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk)
            val all = container.dexEntryNames.flatMap { container.getEntry(it)!!.dexFile.classes }
                .filter { it.type.startsWith("Lcom/ss/android/ugc/aweme/feed/landscape/") }
            val names = landscapeDislikeHooks { name -> all.single { it.type == name } }.map { hook ->
                val patched = MutableMethod(hook.method)
                hook.install(patched)
                assertEquals(hook.method.implementation!!.registerCount, patched.implementation!!.registerCount)
                val code = patched.implementation!!.instructions.toList()
                val at = code.indexOfFirst { it.getReference<MethodReference>()?.definingClass == LANDSCAPE_DISLIKES }
                val call = code[at] as FiveRegisterInstruction
                val self = patched.implementation!!.registerCount - 1 - patched.parameterTypes.size
                when (val name = code[at].getReference<MethodReference>()!!.name) {
                    "staysOpen" -> {
                        assertEquals(Opcode.MOVE_RESULT, code[at - 1].opcode)
                        assertEquals((code[at - 1] as OneRegisterInstruction).registerA, call.registerC)
                        assertEquals(call.registerC, (code[at + 1] as OneRegisterInstruction).registerA)
                        assertEquals(Opcode.IF_EQZ, code[at + 2].opcode)
                        assertEquals(call.registerC, (code[at + 2] as OneRegisterInstruction).registerA)
                        // No leads to the player closing.
                        val no = (code[at + 2] as BuilderOffsetInstruction).target.location.index
                        assertTrue(code.drop(no).take(6).any { it.getReference<MethodReference>()?.name == "finish" })
                    }
                    "notInterested" -> {
                        // The video TikTok goes on to take out of the pager.
                        val read = code[at - 1] as TwoRegisterInstruction
                        assertEquals(self + 1, read.registerB)
                        assertEquals(read.registerA, call.registerC)
                        val field = code[at - 1].getReference<FieldReference>()!!
                        assertTrue(code.drop(at + 1).any { it.getReference<FieldReference>() == field })
                    }
                    "opened" -> {
                        assertEquals(Opcode.IGET_OBJECT, code[at - 1].opcode)
                        assertEquals((code[at - 1] as TwoRegisterInstruction).registerA, call.registerC)
                        // TikTok then puts the same video in the list, unless there is none.
                        assertEquals(Opcode.IF_EQZ, code[at + 1].opcode)
                        assertEquals(call.registerC, (code[at + 1] as OneRegisterInstruction).registerA)
                        assertTrue(code.any { it.getReference<MethodReference>()?.name == "listAddItem" })
                    }
                    "without" -> {
                        assertEquals(self + 1, call.registerC)
                        assertEquals(Opcode.INSTANCE_OF, code[at - 1].opcode)
                        assertEquals((code[at - 1] as TwoRegisterInstruction).registerA, call.registerD)
                        // TikTok tests the same field against the same class further down.
                        val field = code[at - 2].getReference<FieldReference>()!!
                        val type = code[at - 1].getReference<TypeReference>()!!.type
                        val own = (at + 1 until code.lastIndex).filter {
                            code[it].getReference<FieldReference>() == field &&
                                code[it + 1].opcode == Opcode.INSTANCE_OF
                        }
                        assertTrue(own.isNotEmpty())
                        own.forEach { assertEquals(type, code[it + 1].getReference<TypeReference>()!!.type) }
                        assertEquals(Opcode.MOVE_RESULT_OBJECT, code[at + 1].opcode)
                        assertEquals(self + 1, (code[at + 1] as OneRegisterInstruction).registerA)
                    }
                    else -> error("${apk.name}: unexpected hook $name")
                }
                code[at].getReference<MethodReference>()!!.name
            }
            assertEquals(listOf("staysOpen", "notInterested", "opened", "without"), names)
        }
    }
}
