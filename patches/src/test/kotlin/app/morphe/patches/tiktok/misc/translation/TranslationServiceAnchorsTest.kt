/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.translation

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Where the reader's own translation service (#852) meets TikTok's comment translations, held to
 * each declared build: the newer path's store for one comment's translation, the one map that
 * stores a batch of them, and the older path's text completion, whose translation and span reads
 * go through the extension and which waits for the service first. Each hook reads the registers
 * the stock instructions name, and TikTok's own instructions keep their order.
 */
class TranslationServiceAnchorsTest {
    @Test
    fun `each declared build keeps one translation store the service reads first`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classes = classes(apk)
            val stores = classes.values.flatMap { owner -> owner.methods.filter { it.isTranslationStore() } }
            assertEquals("$version: translation stores", 1, stores.size)
            val store = stores.single()

            val hooked = MutableMethod(store)
            val stock = hooked.implementation!!.instructions.toList()
            val first = hooked.implementation!!.registerCount - TRANSLATION_STORE_PARAMETERS.size
            hooked.sendStoredTranslationThroughService()
            val after = hooked.implementation!!.instructions.toList()

            call(after[0], "storedText", listOf(first, first + 1, first + 4))
            assertEquals(first + 1, (after[1] as OneRegisterInstruction).registerA)
            assertEquals(Opcode.MOVE_RESULT_OBJECT, after[1].opcode)
            call(after[2], "storedExtras", listOf(first, first + 4, first + 2))
            assertEquals(Opcode.MOVE_RESULT_OBJECT, after[3].opcode)
            assertEquals(first + 2, (after[3] as OneRegisterInstruction).registerA)
            assertStockKept(version, stock, after.drop(4))
            assertEquals(emptyList<BridgeTypeFlow.Problem>(), BridgeTypeFlow.check(hooked))

            val map = classes.getValue(store.definingClass).storeBatchMap(store) { classes[it] }
            assertEquals("apply", map.name)
            val mapHooked = MutableMethod(map)
            val mapStock = mapHooked.implementation!!.instructions.toList()
            mapHooked.noteStoredBatch()
            val mapAfter = mapHooked.implementation!!.instructions.toList()
            val note = mapAfter[0]
            assertEquals(Opcode.INVOKE_STATIC_RANGE, note.opcode)
            assertEquals("noteBatch", note.getReference<MethodReference>()!!.name)
            assertEquals("$version: the batch is p1", mapHooked.implementation!!.registerCount - 1,
                (note as RegisterRangeInstruction).startRegister)
            assertEquals(1, note.registerCount)
            assertStockKept(version, mapStock, mapAfter.drop(1))
            assertEquals(emptyList<BridgeTypeFlow.Problem>(), BridgeTypeFlow.check(mapHooked))
        }
    }

    @Test
    fun `each declared build's text completion waits for the service and shows its translations`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classes = classes(apk)
            val carriers = classes.values.flatMap { owner ->
                owner.methods.filter { isTextTranslationCompletionCarrier(owner, it) && it.readsTranslationResults() }
            }
            assertTrue("$version: no text completion reads a translation result", carriers.isNotEmpty())
            for (carrier in carriers) {
                carrier.checkResultReads()
                val hooked = MutableMethod(carrier)
                val stock = hooked.implementation!!.instructions.toList()
                val reads = stock.mapNotNull { instruction ->
                    if (instruction.opcode != Opcode.IGET_OBJECT) return@mapNotNull null
                    val field = instruction.getReference<FieldReference>()!!
                    if (field.definingClass != TRANSLATION_RESULT) return@mapNotNull null
                    field.name.takeIf { it == "translatedContent" || it == "textExtra" }?.let { instruction to it }
                }
                assertTrue("$version: ${carrier.definingClass} reads no translation", reads.any { it.second == "translatedContent" })

                hooked.routeResultReadsThroughService()
                hooked.holdForTranslationService()
                val after = hooked.implementation!!.instructions.toList()

                val hold = after[0]
                assertEquals(Opcode.INVOKE_STATIC_RANGE, hold.opcode)
                assertEquals("holds", hold.getReference<MethodReference>()!!.name)
                assertEquals("$version: the runner is p0", hooked.implementation!!.registerCount - 1,
                    (hold as RegisterRangeInstruction).startRegister)
                assertEquals(Opcode.MOVE_RESULT, after[1].opcode)
                assertEquals(Opcode.IF_EQZ, after[2].opcode)
                assertEquals((after[1] as OneRegisterInstruction).registerA, (after[2] as OneRegisterInstruction).registerA)
                assertEquals("$version: going on lands on TikTok's first instruction", 4,
                    (after[2] as BuilderOffsetInstruction).target.location.index)
                assertEquals(Opcode.RETURN_VOID, after[3].opcode)

                val body = after.drop(4)
                val kept = mutableListOf<Instruction>()
                var index = 0
                while (index < body.size) {
                    val instruction = body[index]
                    kept += instruction
                    val read = reads.firstOrNull { it.first.sameAs(instruction) }
                    if (read != null) {
                        val value = (instruction as TwoRegisterInstruction).registerA
                        val next = body[index + 1]
                        if (read.second == "translatedContent") {
                            call(next, "shownText", listOf(instruction.registerB, value))
                        } else {
                            assertEquals(Opcode.INVOKE_STATIC_RANGE, next.opcode)
                            assertEquals("shownExtras", next.getReference<MethodReference>()!!.name)
                            assertEquals(value, (next as RegisterRangeInstruction).startRegister)
                        }
                        assertEquals(Opcode.MOVE_RESULT_OBJECT, body[index + 2].opcode)
                        assertEquals("$version: the read's own register takes the answer", value,
                            (body[index + 2] as OneRegisterInstruction).registerA)
                        index += 3
                    } else {
                        index++
                    }
                }
                assertStockKept(version, stock, kept)
                // The hold branches, so the registers it leaves at TikTok's first instruction are
                // typed the way ART's verifier will type them.
                assertEquals("$version", emptyList<BridgeTypeFlow.Problem>(), BridgeTypeFlow.check(hooked))
            }
        }
    }

    private fun classes(apk: java.io.File): Map<String, ClassDef> {
        val container = Fixtures.dexContainer(apk)
        return container.dexEntryNames.asSequence()
            .flatMap { container.getEntry(it)!!.dexFile.classes.asSequence() }
            .associateBy { it.type }
    }

    private fun call(instruction: Instruction, name: String, registers: List<Int>) {
        assertEquals(Opcode.INVOKE_STATIC, instruction.opcode)
        val reference = instruction.getReference<MethodReference>()!!
        assertEquals(SERVICE_TRANSLATIONS, reference.definingClass)
        assertEquals(name, reference.name)
        val call = instruction as FiveRegisterInstruction
        val used = listOf(call.registerC, call.registerD, call.registerE, call.registerF, call.registerG)
            .take(call.registerCount)
        assertEquals("$name's registers", registers, used)
    }

    /** The same instruction, read back from the hooked body: its opcode, registers and reference. */
    private fun Instruction.sameAs(other: Instruction): Boolean {
        if (opcode != other.opcode || this !is TwoRegisterInstruction || other !is TwoRegisterInstruction) return false
        return registerA == other.registerA && registerB == other.registerB &&
            getReference<FieldReference>()?.toString() == other.getReference<FieldReference>()?.toString()
    }

    private fun assertStockKept(version: String, stock: List<Instruction>, kept: List<Instruction>) {
        fun kinds(list: List<Instruction>) = list.filter { it.opcode != Opcode.NOP }.map {
            if (it.opcode == Opcode.GOTO_16 || it.opcode == Opcode.GOTO_32) Opcode.GOTO else it.opcode
        }
        assertEquals("$version: TikTok's instructions moved", kinds(stock), kinds(kept))
    }
}
