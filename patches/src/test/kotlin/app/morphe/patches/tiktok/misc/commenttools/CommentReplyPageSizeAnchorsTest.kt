/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.commenttools

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Test

class CommentReplyPageSizeAnchorsTest {
    @Test
    fun `only the reply count changes and preloads go straight to the single native request`() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk)
            val classes = container.dexEntryNames.asSequence().flatMap {
                container.getEntry(it)!!.dexFile.classes.asSequence()
            }
            val api = classes.first { it.type == COMMENT_REPLY_API }
            val wrapper = classes.flatMap { owner ->
                owner.methods.asSequence().filter {
                    it.parameterTypes.size == 13 && CommentReplyPageFingerprint.takes(it, owner)
                }
            }.single()
            val method = MutableMethod(wrapper)
            val body = method.implementation!!
            val before = body.instructions.toList()
            val write = method.resolveReplyPageSize(api)
            assertEquals("preflight wrote to the method", before, body.instructions.toList())
            write()
            val after = body.instructions.toList()
            val apiCall = after.indices.single { index ->
                after[index].getReference<MethodReference>()?.definingClass ==
                    "Lcom/ss/android/ugc/aweme/commentv2/commentlist/CommentApiV2;"
            }
            val first = (after[apiCall] as RegisterRangeInstruction).startRegister
            val guard = after[apiCall - 3]
            val hook = after[apiCall - 2]
            val result = after[apiCall - 1]
            assertEquals(Opcode.IF_NEZ, guard.opcode)
            assertEquals(first + 16, (guard as OneRegisterInstruction).registerA)
            assertEquals(guard.codeUnits + hook.codeUnits + result.codeUnits, (guard as OffsetInstruction).codeOffset)
            assertEquals("Lapp/morphe/extension/tiktok/comment/CommentTools;->replyPageSize(I)I",
                hook.getReference<MethodReference>().toString())
            assertEquals(Opcode.INVOKE_STATIC_RANGE, hook.opcode)
            assertEquals(1, (hook as RegisterRangeInstruction).registerCount)
            // Receiver, comment_id and the two words of the cursor precede count.
            assertEquals(first + 4, hook.startRegister)
            assertEquals(Opcode.MOVE_RESULT, result.opcode)
            assertEquals(first + 4, (result as OneRegisterInstruction).registerA)
            assertEquals(before, after.take(apiCall - 3) + after.drop(apiCall))
            assertEquals(wrapper.implementation!!.registerCount, body.registerCount)
        }
    }
}
