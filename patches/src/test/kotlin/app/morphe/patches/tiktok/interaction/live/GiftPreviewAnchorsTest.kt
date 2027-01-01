/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.live

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.cloneMutable
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction11n
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction11x
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Preview gifts (#868) spends no coins only while every gift goes through the methods it guards. */
class GiftPreviewAnchorsTest {
    @Test
    fun `each declared build sends a gift only through the guarded methods`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val network = mutableListOf<Method>()
            val networkCalls = mutableListOf<String>()
            val named = mutableMapOf<String, ClassDef>()
            var sender: ClassDef? = null
            val classes = mutableListOf<ClassDef>()
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            container.dexEntryNames.forEach { classes += container.getEntry(it)!!.dexFile.classes }
            classes.forEach { owner ->
                if (owner.type in setOf(GIFT_API, GIFT_RESULT, GIFT_MESSAGE, "Lcom/bytedance/android/livesdk/model/Gift;")) {
                    named[owner.type] = owner
                }
                owner.methods.forEach { method ->
                    if (method.calls().any { it.definingClass == GIFT_API && it.name == GIFT_SEND_CALL }) {
                        networkCalls += "${owner.type}->${method.name}"
                    }
                    if (GiftNetworkSendFingerprint.takes(method, owner)) {
                        network += method
                        sender = owner
                    }
                }
            }
            assertEquals("$version: methods that put a gift on the network: $networkCalls", 1, networkCalls.size)
            assertEquals("$version: the fingerprint", 1, network.size)
            val route = giftSender(sender!!)
            val guarded = route.sends.map { it.name }.toSet()

            // Every call into the network method, from anywhere, is made by a guarded one.
            val call = network.single()
            val callers = classes.flatMap { owner ->
                owner.methods.filter { method ->
                    method.calls().any { it.definingClass == call.definingClass && it.name == call.name && it.parameterTypes == call.parameterTypes }
                }.map { owner.type to it.name }
            }
            assertTrue("$version: who calls the network method: $callers",
                callers.isNotEmpty() && callers.all { it.first == sender!!.type && it.second in guarded })

            // What the panel starts is guarded before it asks the wallet: the coin check comes first there.
            val checked = route.sends.filter { send ->
                send.calls().any { it.name == "walletCenter" || it.name == "walletExchange" }
            }
            assertTrue("$version: no guarded method looks at the wallet", checked.isNotEmpty())

            // The room skips your own gift unless the message carries the mark the preview sets.
            val skipsOwn = classes.flatMap { it.methods }.filter { method ->
                val fields = if (method.name == "onMessage") method.fields() else emptyList()
                fields.any { it.name == "SKIPPING_SELF_SEND" } && fields.any { it.definingClass == GIFT_MESSAGE }
            }
            assertEquals("$version: what skips your own gift", 1, skipsOwn.size)
            assertTrue("$version: ${route.shownHere} isn't what lets your own gift through",
                skipsOwn.single().fields().any { it.toString() == route.shownHere.toString() })

            // The fields the preview fills in and reads by name.
            fun has(type: String, vararg fields: Pair<String, String>) = fields.forEach { (name, of) ->
                assertTrue("$version: $type has no public $of $name", named[type]!!.fields.any {
                    it.name == name && it.type == of && AccessFlags.PUBLIC.isSet(it.accessFlags) && !AccessFlags.STATIC.isSet(it.accessFlags)
                })
            }
            has(GIFT_RESULT, "msgId" to "J", "mGiftId" to "J", "groupId" to "J", "repeatCount" to "I", "comboCount" to "I", "groupCount" to "I")
            has(GIFT_MESSAGE, "mGift" to "Lcom/bytedance/android/livesdk/model/Gift;")
            has("Lcom/bytedance/android/livesdk/model/Gift;", "combo" to "Z")
            val request = classes.single { it.type == route.request }
            assertTrue("$version: ${route.request} is what gifts are asked for with",
                request.methods.any { it.name == "getGiftId" && it.returnType == "J" } &&
                    request.methods.any { it.name == "getCount" && it.returnType == "I" })

            // Both bodies assemble into a stub of the extension's shape, and return before the stub's own code.
            listOf(route.messageBody() to Opcode.RETURN_OBJECT, route.showBody(sender!!.type) to Opcode.RETURN).forEach { (body, leaves) ->
                val filled = stub(leaves).cloneMutable(additionalRegisters = 8)
                val before = filled.implementation!!.instructions.count()
                filled.addInstructionsWithLabels(0, body)
                val code = filled.implementation!!.instructions.toList()
                assertEquals("$version: the body's last instruction", leaves, code[code.size - before - 1].opcode)
            }
        }
    }

    private fun Method.fields() = implementation?.instructions?.mapNotNull { it.getReference<FieldReference>() }.orEmpty()

    private fun Method.calls() = implementation?.instructions?.mapNotNull { it.getReference<MethodReference>() }.orEmpty()

    /** `static X roomMessage(Object, Object)` with the one local its short body needs. */
    private fun stub(leaves: Opcode): MutableMethod = MutableMethod(
        ImmutableMethod(
            GIFT_PREVIEW_EXTENSION, "stub",
            List(2) { ImmutableMethodParameter("Ljava/lang/Object;", null, null) },
            if (leaves == Opcode.RETURN) "Z" else "Ljava/lang/Object;",
            AccessFlags.PRIVATE.value or AccessFlags.STATIC.value, null, null,
            ImmutableMethodImplementation(
                3, listOf(ImmutableInstruction11n(Opcode.CONST_4, 0, 0), ImmutableInstruction11x(leaves, 0)), null, null,
            ),
        ),
    )
}
