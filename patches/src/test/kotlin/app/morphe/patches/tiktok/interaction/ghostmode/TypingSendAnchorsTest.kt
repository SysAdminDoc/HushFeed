/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.patches.tiktok.interaction.ghostmode

import app.morphe.Fixtures
import app.morphe.takes
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Where Hide typing status holds the typing indicator back, held to each declared build. 48.4.2 has
 * no TypingStatusSenderTimer to guard: the chat box's TextWatcher builds the send coroutine from
 * the conversation id and launches it itself. Exactly one watcher may do that, the guard has to go
 * in front of the coroutine's build, and the id it hands the extension has to be the chat's.
 */
class TypingSendAnchorsTest {
    @Test
    fun `each declared build launches one typing send, and the guard reads the chat's id before it`() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val classes = container.dexEntryNames.flatMap { container.getEntry(it)!!.dexFile.classes }.associateBy { it.type }
            val plans = classes.values.flatMap { owner ->
                owner.methods.filter { TypingSendLaunchFingerprint.takes(it, owner) }
                    .mapNotNull { method -> planTypingSendGuard(method) { classes[it] }?.let { method to it } }
            }
            assertEquals("${apk.name}: ${plans.map { it.first.definingClass }}", 1, plans.size)
            val (watcher, plan) = plans.single()
            val code = watcher.implementation!!.instructions.toList()
            val name = "${apk.name}: ${watcher.definingClass}->${watcher.name}"
            assertEquals("$name: the guard doesn't go before the send's build", Opcode.NEW_INSTANCE, code[plan.index].opcode)
            assertEquals("$name: the guard's answer isn't the register the build writes next",
                (code[plan.index] as OneRegisterInstruction).registerA, plan.free)
            // The id comes from the open chat's SessionInfo, the last write of its register before the build.
            val idWrite = code.take(plan.index).indexOfLast {
                it is OneRegisterInstruction && it.opcode.setsRegister() && it.registerA == plan.conversation
            }
            val source = (code.getOrNull(idWrite - 1) as? ReferenceInstruction)?.reference as? MethodReference
            assertTrue("$name: the id handed to the guard isn't the chat's conversation id ($source)",
                idWrite >= 0 && code[idWrite].opcode == Opcode.MOVE_RESULT_OBJECT && source?.name == "getConversationId")
        }
    }
}
