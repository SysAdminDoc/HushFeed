/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.exactcounts

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * #552: the LIVE pages' own request, on each declared build. Post and get each hand their answer
 * to LivePageScores right after it comes in, and so does the protobuf answer once it's JSON, so
 * every way an answer reaches the page passes the hook.
 */
class LivePageAnswersTest {
    private val scores = "Lapp/morphe/extension/tiktok/live/LivePageScores;"

    private fun Method.code(): List<Instruction> = implementation?.instructions?.filter { it.opcode != Opcode.NOP } ?: emptyList()

    @Test
    fun `every answer a LIVE page gets passes the score hook on each declared build`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val classes = container.dexEntryNames.flatMap { container.getEntry(it)!!.dexFile.classes }
            val taken = classes.flatMap { type -> type.methods.filter { LivePageRequestFingerprint.takes(it, type) } }
            assertEquals("$version: ${taken.map { it.definingClass }}", 1, taken.size)
            val request = taken.single()
            val answers = livePageAnswers(request)

            // The answer's bytes are a field the extension's answer can be written back to.
            val byType = classes.associateBy { it.type }
            val response = byType.getValue(answers.body.definingClass)
            val bytes = response.fields.single { it.name == answers.body.name }
            assertEquals("a public field that isn't final", 0x1, bytes.accessFlags and 0x17)
            // The request belongs to the bridge LIVE pages call "fetch", a name its base class answers.
            val named = byType.getValue(request.definingClass).fields.any { field ->
                val base = byType[byType[field.type]?.superclass]
                base != null && base.methods.any { method ->
                    method.code().any { it.getReference<StringReference>()?.string == "fetch" }
                }
            }
            assertTrue("$version: ${request.definingClass} isn't the fetch bridge's", named)

            val hooked = MutableMethod(request).apply { hookLivePageAnswers(answers) }
            val code = hooked.code()
            val calls = code.indices.filter { code[it].getReference<MethodReference>()?.definingClass == scores }
            assertEquals(listOf("body", "body", "json"),
                calls.map { code[it].getReference<MethodReference>()!!.name }.sorted())
            for (call in calls.filter { code[it].getReference<MethodReference>()!!.name == "body" }) {
                // Right after the request's own result: read its bytes, ask, and write them back.
                val answer = (code[call - 3] as OneRegisterInstruction).registerA
                assertEquals(Opcode.MOVE_RESULT_OBJECT, code[call - 3].opcode)
                val read = code[call - 1]
                assertEquals(answers.body.name, read.getReference<FieldReference>()!!.name)
                assertEquals(answer, (read as TwoRegisterInstruction).registerB)
                assertEquals(answers.url.name, code[call - 2].getReference<FieldReference>()!!.name)
                assertEquals(Opcode.IPUT_OBJECT, code[call + 2].opcode)
                assertEquals(answer, (code[call + 2] as TwoRegisterInstruction).registerB)
                assertEquals(answers.body.name, code[call + 2].getReference<FieldReference>()!!.name)
            }
            assertEquals("nothing of TikTok's is gone", request.code().size + 5 + 5 + 2, code.size)
            assertEquals(BridgeTypeFlow.check(request).map { it.message }, BridgeTypeFlow.check(hooked).map { it.message })
        }
    }
    @Test
    fun `the list a worker fetches before Viewer rankings opens passes the score hook`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val worker = container.dexEntryNames.firstNotNullOf { entry ->
                container.getEntry(entry)!!.dexFile.classes.firstOrNull { it.type == PREFETCH_WORKER }
            }
            val saves = worker.methods.filter { it.isPrefetchSave() }
            assertEquals(version, PREFETCH_SAVES.sorted(), saves.map { it.name }.sorted())
            for (save in saves) {
                val hooked = MutableMethod(save).apply { hookPrefetchedList(prefetchedList(save)) }
                val code = hooked.code()
                val call = code.indices.single { code[it].getReference<MethodReference>()?.definingClass == scores }
                assertEquals("prefetched", code[call].getReference<MethodReference>()!!.name)
                // The map is the worker's list, before TikTok reads or keeps any of it.
                assertEquals("toHashMap", code[call - 2].getReference<MethodReference>()!!.name)
                assertEquals((code[call - 1] as OneRegisterInstruction).registerA,
                    (code[call] as FiveRegisterInstruction).registerC)
                assertEquals("nothing of TikTok's is gone", save.code().size + 1, code.size)
                assertEquals(BridgeTypeFlow.check(save).map { it.message }, BridgeTypeFlow.check(hooked).map { it.message })
            }
        }
    }
}
