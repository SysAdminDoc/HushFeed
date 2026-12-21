/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.commenttools

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import app.morphe.patcher.patch.PatchException
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction3rc
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class GuestReplyAnchorsTest {
    @Test
    fun `the decision and both callback frames are observed without replacing any native instruction`() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk)
            val classes = container.dexEntryNames.asSequence().flatMap {
                container.getEntry(it)!!.dexFile.classes.asSequence()
            }
            val vm = classes.single {
                it.type == "Lcom/ss/android/ugc/aweme/commentv2/commentlist/viewmodel/CommentListAssemVM;"
            }
            val tap = MutableMethod(vm.methods.single { GuestReplyTapFingerprint.takes(it, vm) })
            val result = MutableMethod(classes.flatMap { owner ->
                owner.methods.asSequence().filter {
                    it.name == "invokeSuspend" && GuestReplyResultFingerprint.takes(it, owner)
                }
            }.single())
            val tapBody = tap.implementation!!
            val callbackBody = result.implementation!!
            // A wider first parameter would make the observer read half a long as the button.
            val constructorIndex = callbackBody.instructions.indexOfFirst {
                it.opcode == Opcode.INVOKE_DIRECT_RANGE &&
                    it.getReference<MethodReference>()?.parameterTypes?.getOrNull(2)?.toString() == "Ljava/lang/Throwable;"
            }
            val old = callbackBody.instructions[constructorIndex]
            val call = old as RegisterRangeInstruction
            val ref = old.getReference<MethodReference>()!!
            val shifted = ImmutableMethodReference(ref.definingClass, ref.name,
                listOf("J") + ref.parameterTypes.drop(1), ref.returnType)
            callbackBody.replaceInstruction(constructorIndex, BuilderInstruction3rc(
                old.opcode, call.startRegister - 1, call.registerCount + 1, shifted))
            assertThrows(PatchException::class.java) { tap.resolveGuestReplies(result) }
            callbackBody.replaceInstruction(constructorIndex, old)
            val beforeTap = tapBody.instructions.toList()
            val beforeResult = callbackBody.instructions.toList()
            val write = tap.resolveGuestReplies(result)
            assertEquals(beforeTap, tapBody.instructions.toList())
            assertEquals(beforeResult, callbackBody.instructions.toList())
            write()
            val afterTap = tapBody.instructions.toList()
            val afterResult = callbackBody.instructions.toList()
            val owner = "Lapp/morphe/extension/tiktok/comment/GuestReplies;"
            val hook = afterTap.indices.single { i ->
                afterTap[i].getReference<MethodReference>()?.definingClass == owner
            }
            val args = afterTap[hook] as FiveRegisterInstruction
            assertEquals("onTap", afterTap[hook].getReference<MethodReference>()!!.name)
            assertEquals(2, args.registerCount)
            assertEquals(Opcode.MOVE_RESULT, afterTap[hook - 1].opcode)
            assertEquals(Opcode.IF_NEZ, afterTap[hook + 1].opcode)
            assertEquals(args.registerD, (afterTap[hook - 1] as OneRegisterInstruction).registerA)
            assertEquals(args.registerD, (afterTap[hook + 1] as OneRegisterInstruction).registerA)
            assertEquals(beforeTap, afterTap.filterIndexed { i, _ -> i != hook })

            val hooks = afterResult.indices.filter { i ->
                afterResult[i].getReference<MethodReference>()?.definingClass == owner
            }
            assertEquals(2, hooks.size)
            for (i in hooks) {
                assertEquals("onResult", afterResult[i].getReference<MethodReference>()!!.name)
                val call = afterResult[i] as RegisterRangeInstruction
                val constructor = afterResult[i + 1] as RegisterRangeInstruction
                assertEquals(Opcode.INVOKE_DIRECT_RANGE, constructor.opcode)
                assertEquals(constructor.startRegister + 2, call.startRegister)
                assertEquals(3, call.registerCount)
            }
            assertEquals(beforeResult, afterResult.filterIndexed { i, _ -> i !in hooks })
        }
    }
}
