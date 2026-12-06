package app.morphe.patches.tiktok.interaction.live

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.addInstructionsWithLabels
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * #625: Show the LIVE itself, not its highlight. A feed LIVE card plays the highlight TikTok picked
 * from earlier in the stream only when TikTok's highlight experiment answers yes for the account,
 * read in one static gate that hands a Pair(play, reasons) to the feed's LIVE cards. The hook
 * answers that read through the extension, so a no takes TikTok's own "experiment off" path.
 * Each declared build must keep one such gate, its read right before the branch on it, and the
 * cards must still turn the Pair's first into the flag the highlight player reads, or the switch
 * would do nothing with no failure anywhere.
 */
class LivePreviewHighlightAnchorsTest {
    private val highlightPlayer =
        "Lcom/ss/android/ugc/aweme/feed/adapter/widget/player/highlight/LivePreviewHighlightsPlayerVM;"

    private fun classes(apk: java.io.File): List<ClassDef> {
        val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
        return container.dexEntryNames.flatMap { container.getEntry(it)!!.dexFile.classes }
    }

    private fun method(instruction: Instruction?) = (instruction as? ReferenceInstruction)?.reference as? MethodReference

    private fun field(instruction: Instruction?) = (instruction as? ReferenceInstruction)?.reference as? FieldReference

    /** The index of the instruction [branch] (at [at]) lands on. */
    private fun landing(instructions: List<Instruction>, at: Int, branch: OffsetInstruction): Int {
        val addresses = instructions.runningFold(0) { address, instruction -> address + instruction.codeUnits }
        return addresses.indexOf(addresses[at] + branch.codeOffset)
    }

    @Test
    fun `each declared build has one LIVE preview highlight gate the hook answers`() {
        Fixtures.forEachDeclared { apk ->
            val classes = classes(apk)
            val taken = classes.flatMap { classDef ->
                classDef.methods.filter { it.implementation != null && LivePreviewHighlightGateFingerprint.takes(it, classDef) }
                    .map { classDef to it }
            }
            assertEquals("${taken.map { "${it.first.type}->${it.second.name}" }}", 1, taken.size)
            val (gateClass, gate) = taken.single()
            assertTrue("static, so p0 is the room", AccessFlags.STATIC.isSet(gate.accessFlags))

            val stock = gate.implementation!!.instructions.toList()
            val answer = previewHighlightAnswer(stock)
            assertTrue("${gate.name} no longer reads $LIVE_PREVIEW_HIGHLIGHT_KEY into a move-result", answer > 0)
            val experiment = method(stock[answer - 1])
            assertEquals("the experiment read answers a boolean", "Z", experiment?.returnType)
            val register = (stock[answer] as OneRegisterInstruction).registerA

            // The answer goes straight into the branch, and the no side is TikTok's own
            // "experiment off" path, the one that notes ab_miss and plays the stream.
            val branch = stock[answer + 1]
            assertTrue("${branch.opcode} after the read", branch.opcode == Opcode.IF_NEZ || branch.opcode == Opcode.IF_EQZ)
            assertEquals(register, (branch as OneRegisterInstruction).registerA)
            val no = if (branch.opcode == Opcode.IF_NEZ) answer + 2 else landing(stock, answer + 1, branch as OffsetInstruction)
            assertEquals(
                "the no side of the branch notes ab_miss",
                "ab_miss",
                ((stock[no] as? ReferenceInstruction)?.reference as? StringReference)?.string,
            )

            // The hook as the patch writes it.
            val hooked = MutableMethod(gate)
            hookPreviewHighlight(hooked)
            val code = hooked.implementation!!.instructions.toList()
            val call = code[answer + 1]
            assertEquals(Opcode.INVOKE_STATIC_RANGE, call.opcode)
            assertEquals("Lapp/morphe/extension/tiktok/live/LiveControls;->playPreviewHighlight(I)Z", method(call).toString())
            assertEquals(listOf(register, 1), (call as RegisterRangeInstruction).let { listOf(it.startRegister, it.registerCount) })
            assertEquals(Opcode.MOVE_RESULT, code[answer + 2].opcode)
            assertEquals(register, (code[answer + 2] as OneRegisterInstruction).registerA)
            assertEquals(branch.opcode, code[answer + 3].opcode)
            // Nothing lands on the branch, so no path skips the hook.
            assertTrue("a branch skips the hook", code[answer + 3].location.labels.isEmpty())
            assertEquals(emptyList<BridgeTypeFlow.Problem>(), BridgeTypeFlow.check(hooked))

            // The feed's LIVE cards keep the Pair's first in the flag the highlight player reads.
            val callers = classes.flatMap { classDef -> classDef.methods.map { classDef to it } }.filter { (_, it) ->
                it.implementation?.instructions?.any { instruction ->
                    method(instruction)?.let { it.definingClass == gateClass.type && it.name == gate.name } == true
                } == true
            }
            assertTrue("nothing calls ${gateClass.type}->${gate.name}", callers.isNotEmpty())
            val flags = callers.flatMap { (_, caller) -> flagsOf(caller, gateClass.type, gate.name) }.toSet()
            assertTrue("no caller keeps the Pair's first in a boolean field", flags.isNotEmpty())
            val player = classes.singleOrNull { it.type == highlightPlayer }
                ?: throw AssertionError("$highlightPlayer is gone")
            val playerReads = player.methods.any { method ->
                method.implementation?.instructions?.any {
                    it.opcode == Opcode.IGET_BOOLEAN && field(it).toString() in flags
                } == true
            }
            assertTrue("the highlight player no longer reads any of $flags", playerReads)
        }
    }

    /** The boolean fields [caller] writes the gate's Pair.getFirst into. */
    private fun flagsOf(caller: Method, gateClass: String, gate: String): List<String> {
        val instructions = caller.implementation!!.instructions.toList()
        return instructions.indices.filter { index ->
            method(instructions[index])?.let { it.definingClass == gateClass && it.name == gate } == true
        }.mapNotNull { call ->
            val first = (call until instructions.size).firstOrNull {
                method(instructions[it])?.let { ref -> ref.definingClass == "Lkotlin/Pair;" && ref.name == "getFirst" } == true
            } ?: return@mapNotNull null
            (first until instructions.size).firstOrNull { instructions[it].opcode == Opcode.IPUT_BOOLEAN }
                ?.let { field(instructions[it]).toString() }
        }
    }

    /** A gate that reads the experiment with [body] between the key and the branch on it. */
    private fun gate(body: String, key: String = LIVE_PREVIEW_HIGHLIGHT_KEY) = MutableMethod(ImmutableMethod("LX/Gate;", "play",
        listOf(ImmutableMethodParameter(LIVE_ROOM_STRUCT, null, null)), "Lkotlin/Pair;",
        AccessFlags.PUBLIC.value or AccessFlags.STATIC.value, null, null,
        ImmutableMethodImplementation(3, emptyList(), null, null))).apply {
        addInstructionsWithLabels(0, """
            const-string v1, "$key"
            $body
            const-string v1, "ab_miss"
            :on
            const/4 v1, 0x0
            return-object v1
        """)
    }

    private val experimentRead = "invoke-static {v1}, LX/Ab;->on(Ljava/lang/String;)Z"

    @Test
    fun `the hook answers the read and refuses a gate it can't hook safely`() {
        val hooked = gate("$experimentRead\nmove-result v0\nif-nez v0, :on")
        hookPreviewHighlight(hooked)
        val code = hooked.implementation!!.instructions.toList()
        assertEquals("playPreviewHighlight", method(code[3])?.name)
        assertEquals(0, (code[3] as RegisterRangeInstruction).startRegister)
        assertEquals(Opcode.MOVE_RESULT, code[4].opcode)
        assertEquals(Opcode.IF_NEZ, code[5].opcode)

        assertThrows("no key", PatchException::class.java) {
            hookPreviewHighlight(gate("$experimentRead\nmove-result v0\nif-nez v0, :on", key = "other"))
        }
        assertThrows("the answer dropped", PatchException::class.java) { hookPreviewHighlight(gate("$experimentRead\nif-nez v0, :on")) }
        assertThrows("a branch lands on the branch after the read", PatchException::class.java) {
            hookPreviewHighlight(gate("$experimentRead\nmove-result v0\n:again\nif-nez v0, :on\nconst/4 v0, 0x1\ngoto :again"))
        }
    }
}
