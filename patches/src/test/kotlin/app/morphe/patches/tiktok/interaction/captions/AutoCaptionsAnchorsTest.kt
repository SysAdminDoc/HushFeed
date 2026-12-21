/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.captions

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction10x
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoCaptionsAnchorsTest {
    @Test
    fun `the sound decision changes only the renderer's drawing state and can redraw the same cue`() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            fun type(name: String) = container.dexEntryNames.asSequence()
                .flatMap { container.getEntry(it)!!.dexFile.classes.asSequence() }.first { it.type == name }
            val view = type("Lcom/ss/android/ugc/aweme/autocaption/refactor/CLACaptionAssemV2;")
            val create = view.methods.single { it.name == "onViewCreated" }
            val constructor = create.implementation!!.instructions.mapNotNull { it.getReference<MethodReference>() }
                .first { it.name == "<init>" && it.parameterTypes.firstOrNull()?.toString() == "Landroid/widget/FrameLayout;" }
            val renderer = type(constructor.definingClass)
            val render = MutableMethod(renderer.methods.single { method ->
                val params = method.parameterTypes.map { it.toString() }
                params.size == 4 && params[0] == STRING && params[2] == STRING && method.returnType == "V"
            })
            val state = type(render.parameterTypes[1].toString())
            assertEquals(setOf("HIDDEN", "EXPANDED"), state.fields.filter { it.type == state.type }.map { it.name }.toSet())
            val p0 = render.implementation!!.registerCount - 5
            render.hookAutoCaptions()
            val code = render.implementation!!.instructions.toList()
            val decision = code.indexOfFirst { it.getReference<MethodReference>()?.name == "expandForSound" }
            val call = code[decision] as RegisterRangeInstruction
            assertEquals(p0, call.startRegister)
            assertEquals(4, call.registerCount)
            val store = code.indexOfFirst { it.opcode == Opcode.IPUT_OBJECT && it.getReference<FieldReference>()?.type == state.type }
            assertTrue("TikTok keeps the original state", store in 0 until decision)
            val branch = code[decision + 2] as BuilderOffsetInstruction
            assertEquals(Opcode.IF_EQZ, branch.opcode)
            val expand = code[decision + 3]
            assertEquals("EXPANDED", expand.getReference<FieldReference>()?.name)
            val draw = code[branch.target.location.index]
            assertEquals("ordinal", draw.getReference<MethodReference>()?.name)
            assertEquals((draw as FiveRegisterInstruction).registerC, (expand as OneRegisterInstruction).registerA)
            assertTrue("the original parameter survives", expand.registerA < p0)
            assertEquals(emptyList<BridgeTypeFlow.Problem>(), BridgeTypeFlow.check(render))

            val stub = MutableMethod(ImmutableMethod(
                "Lapp/morphe/extension/tiktok/captions/CaptionTools;", "redraw",
                listOf(OBJECT, STRING, OBJECT, STRING, OBJECT).map { ImmutableMethodParameter(it, null, null) },
                "V", AccessFlags.PRIVATE.value or AccessFlags.STATIC.value, null, null,
                ImmutableMethodImplementation(5, listOf(ImmutableInstruction10x(Opcode.RETURN_VOID)), null, null),
            ))
            stub.replayCaption(render)
            val replay = stub.implementation!!.instructions.toList()
            assertEquals(listOf(renderer.type, state.type, render.parameterTypes.last().toString()),
                replay.mapNotNull { it.getReference<TypeReference>()?.type })
            val invoke = replay.single { it.opcode == Opcode.INVOKE_VIRTUAL_RANGE }
            val target = invoke.getReference<MethodReference>()!!
            assertEquals(render.definingClass, target.definingClass)
            assertEquals(render.name, target.name)
            assertEquals(render.parameterTypes.map { it.toString() }, target.parameterTypes.map { it.toString() })
            assertEquals(0, (invoke as RegisterRangeInstruction).startRegister)
            assertEquals(5, invoke.registerCount)
            assertEquals(emptyList<BridgeTypeFlow.Problem>(), BridgeTypeFlow.check(stub))

            val producer = container.dexEntryNames.asSequence()
                .flatMap { container.getEntry(it)!!.dexFile.classes.asSequence() }
                .flatMap { cls -> cls.methods.asSequence().filter { CaptionTrackFilterFingerprint.takes(it, cls) } }
                .single()
            val patched = MutableMethod(producer)
            patched.noteFilteredCaption(state.type)
            val checks = patched.implementation!!.instructions.toList()
            val at = checks.indexOfFirst { it.getReference<MethodReference>()?.name == "onTrackFiltered" }
            val read = checks[at] as FiveRegisterInstruction
            assertEquals((checks[at + 1] as OneRegisterInstruction).registerA, read.registerD)
            assertEquals((checks[at + 2] as OneRegisterInstruction).registerA, read.registerE)
            for (i in at + 1..at + 2) {
                val hidden = (checks[i] as BuilderOffsetInstruction).target.location.index
                assertEquals("HIDDEN", checks[hidden].getReference<FieldReference>()?.name)
            }
            assertEquals(emptyList<BridgeTypeFlow.Problem>(), BridgeTypeFlow.check(patched))
        }
    }

    private companion object {
        const val STRING = "Ljava/lang/String;"
        const val OBJECT = "Ljava/lang/Object;"
    }
}
