package app.morphe.patches.tiktok.interaction.live

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.getReference
import app.morphe.util.namedRegisters
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LivePinchAnchorsTest {
    @Test
    fun onlyPortraitViewersCanOverrideTheTwoZoomGatesAndTheClearScreenRequirement() {
        Fixtures.forEachDeclared { apk ->
            val dex = Fixtures.dexContainer(apk)
            val files = dex.dexEntryNames.map { dex.getEntry(it)!!.dexFile }
            val edits = mutableListOf<MutableMethod>()
            // The native setup merges two detector classes into the same constructor argument.
            // BridgeTypeFlow has no class hierarchy. Check the same instruction objects before
            // and after the insertions so a new warning at any instruction still fails.
            fun warnings(method: MutableMethod) = BridgeTypeFlow.check(method).map { issue ->
                method.implementation!!.instructions[issue.index] to issue.message
            }
            val original = mutableMapOf<MutableMethod, List<Pair<Any, String>>>()
            installLivePinch({ type ->
                files.asSequence().flatMap { it.classes }.first { it.type == type }
            }) { method ->
                MutableMethod(method).also { edit ->
                    original[edit] = warnings(edit)
                    edits += edit
                }
            }
            assertEquals(4, edits.size)
            val portrait = "Lcom/bytedance/android/livesdk/chatroom/ui/PortraitAudienceInteractionFragment;"
            val base = "Lcom/bytedance/android/livesdk/chatroom/ui/AbsAudienceInteractionFragment;"
            val setup = edits.single { it.definingClass == base }
            val code = setup.implementation!!.instructions.toList()
            val calls = code.indices.filter { code[it].getReference<MethodReference>()?.name == "pinchZoomEnabled" }
            assertEquals(2, calls.size)
            val (shared, inner) = calls
            val gate = code[shared - 5].getReference<MethodReference>()!!
            assertEquals("enablePinch", gate.name)
            assertTrue(gate.parameterTypes.isEmpty())
            assertEquals(Opcode.MOVE_RESULT, code[shared - 4].opcode)
            val result = code[shared - 4].namedRegisters().single()
            assertEquals(Opcode.INSTANCE_OF, code[shared - 2].opcode)
            assertEquals(portrait, code[shared - 2].getReference<TypeReference>()!!.type)
            assertEquals(listOf(result, setup.implementation!!.registerCount - 1), code[shared - 2].namedRegisters())
            // A stock yes skips the override. A landscape no must still land on the stock no.
            assertEquals(Opcode.IF_NEZ, code[shared - 3].opcode)
            assertEquals(Opcode.IF_EQZ, code[shared - 1].opcode)
            for (i in listOf(shared - 3, shared - 1, inner - 1)) {
                val check = if (i < shared) shared + 2 else inner + 2
                assertEquals(check, (code[i] as BuilderOffsetInstruction).target.location.index)
                assertEquals(Opcode.IF_EQZ, code[check].opcode)
                assertEquals(code[check].namedRegisters(), code[i].namedRegisters())
                assertEquals(Opcode.MOVE_RESULT, code[check - 1].opcode)
                assertEquals(code[check].namedRegisters(), code[check - 1].namedRegisters())
            }
            assertEquals("enablePinch", code[inner - 2].getReference<FieldReference>()!!.name)
            assertEquals(Opcode.IF_NEZ, code[inner - 1].opcode)
            val checks = code.subList(shared + 2, inner).mapNotNull { it.getReference<MethodReference>()?.name }
            assertTrue("audio rooms still skip zoom", "isLiveTypeAudio" in checks)
            val landscape = code.indices.single {
                val call = code[it].getReference<MethodReference>()
                call?.name == "enablePinch" && call.parameterTypes.size == 1
            }
            assertEquals(Opcode.MOVE_RESULT, code[landscape + 1].opcode)
            assertEquals(Opcode.IF_EQZ, code[landscape + 2].opcode)
            val touch = edits.single { it.definingClass == portrait }.implementation!!.instructions.toList()
            val only = touch.indexOfFirst { it.getReference<FieldReference>()?.name == "enableOnlyInClearScreen" }
            assertEquals("pinchOnlyInClearScreen", touch[only + 1].getReference<MethodReference>()!!.name)
            assertEquals(Opcode.MOVE_RESULT, touch[only + 2].opcode)
            assertEquals(Opcode.IF_EQZ, touch[only + 3].opcode)
            assertTrue(touch.any { it.getReference<MethodReference>()?.name == "getPointerCount" })

            val callbacks = edits.filter { it.definingClass != base && it.definingClass != portrait }
            assertEquals(1, callbacks.map { it.definingClass }.distinct().size)
            for (callback in callbacks) {
                val body = callback.implementation!!.instructions.toList()
                assertEquals(portrait, body[0].getReference<FieldReference>()!!.type)
                val channel = body[1].getReference<FieldReference>()!!
                assertEquals(base, channel.definingClass)
                assertEquals("Lcom/bytedance/ies/sdk/datachannel/DataChannel;", channel.type)
                assertTrue(touch.any { it.getReference<FieldReference>() == channel })
                val begin = callback.parameterTypes.isEmpty()
                val hook = body[2].getReference<MethodReference>()!!
                assertEquals(if (begin) "onPinchStart" else "onPinchEnd", hook.name)
                assertEquals("Lapp/morphe/extension/tiktok/live/LiveChat;", hook.definingClass)
                assertTrue(body.any { it.getReference<MethodReference>()?.name == "alpha" })
                assertEquals(begin, body.any { it.getReference<MethodReference>()?.name == "withEndAction" })
            }
            for (edit in edits) assertEquals(edit.name, original.getValue(edit), warnings(edit))
        }
    }
}
