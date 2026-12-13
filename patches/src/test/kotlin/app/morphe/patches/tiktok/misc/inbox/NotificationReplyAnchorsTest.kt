/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

private const val REPLY_RECEIVER = "Lcom/ss/android/ugc/awemepushlib/PushDirectReplyReceiver;"
private const val REPLIES = "Lapp/morphe/extension/tiktok/inbox/NotificationReplies;"

/**
 * A reply typed into a message notification ends in PushService.clearNotificationId, and the
 * extension gets the tag, context and id at its top before TikTok's cancel runs (#684).
 */
class NotificationReplyAnchorsTest {
    @Test
    fun `the reply receiver clears through the one hooked method on every declared build`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classes = classesOf(apk)

            val clears = classes.flatMap { classDef ->
                classDef.methods.filter { PushClearNotificationFingerprint.takes(it, classDef) }.map { classDef to it }
            }
            assertEquals("$version: clearNotificationId", 1, clears.size)
            val (_, clear) = clears.single()
            assertFalse("$version: an instance method", AccessFlags.STATIC.isSet(clear.accessFlags))

            // The reply receiver reads the typed text and ends in this clear, which is what the
            // hook rides on.
            val receiver = classes.single { it.type == REPLY_RECEIVER }
            val replyPath = receiver.methods.filter { method ->
                val code = method.implementation?.instructions?.toList() ?: return@filter false
                code.any { it.getReference<StringReference>()?.string == "key_text_reply" } &&
                    code.any { it.getReference<MethodReference>()?.name == "clearNotificationId" }
            }
            assertEquals("$version: the receiver's reply path", 1, replyPath.size)

            // Nothing jumps back to the first instruction, so the hook only runs on entry.
            val code = clear.implementation!!
            var at = 0
            val jumpsHome = code.instructions.any { instruction ->
                val home = instruction is OffsetInstruction && at + instruction.codeOffset == 0
                at += instruction.codeUnits
                home
            }
            assertFalse("$version: a branch onto index 0", jumpsHome)

            val hooked = MutableMethod(clear)
            val before = hooked.implementation!!.instructions.toList()
            hooked.finishRepliesBeforeClear()
            val after = hooked.implementation!!.instructions.toList()
            assertEquals("$version: one instruction added", before.size + 1, after.size)
            before.indices.forEach { assertSame("$version: index $it kept", before[it], after[it + 1]) }

            val call = after.first()
            assertEquals(Opcode.INVOKE_STATIC, call.opcode)
            val reference = call.getReference<MethodReference>()!!
            assertEquals(REPLIES, reference.definingClass)
            assertEquals("beforeClear", reference.name)
            assertEquals(listOf("Landroid/content/Context;", "Ljava/lang/String;", "I"),
                reference.parameterTypes.map(CharSequence::toString))
            // p0 is the service, then the tag, the context and the id: the context goes first.
            val first = code.registerCount - 4
            call as FiveRegisterInstruction
            assertEquals("$version: context, tag, id",
                listOf(first + 2, first + 1, first + 3), listOf(call.registerC, call.registerD, call.registerE))
            assertTrue("$version: four-bit registers", code.registerCount <= 16)
            assertEquals("$version: register types", emptyList<BridgeTypeFlow.Problem>(), BridgeTypeFlow.check(hooked))
        }
    }

    private fun classesOf(apk: java.io.File): List<ClassDef> {
        val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
        return container.dexEntryNames.flatMap { container.getEntry(it)!!.dexFile.classes }
    }
}
