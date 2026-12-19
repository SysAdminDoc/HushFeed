package app.morphe.util

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.instruction.BuilderArrayPayload
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction10t
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction10x
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction10x
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction31t
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutablePackedSwitchPayload
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableSwitchElement
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The patcher's inline smali leaves out an instruction whose register doesn't fit its operand
 * without a word; the checked versions of its add functions turn that into a stopped patch.
 */
class CheckedInstructionsTest {
    /** An instance method `hook()V` with [registers] registers, so p0 sits in the last one. */
    private fun method(registers: Int): MutableMethod = MutableMethod(
        ImmutableMethod(
            "Lapp/Host;", "hook", emptyList(), "V", AccessFlags.PUBLIC.value, null, null,
            ImmutableMethodImplementation(registers, listOf(ImmutableInstruction10x(Opcode.RETURN_VOID)), null, null),
        ),
    )

    @Test
    fun `a p register the operand can hold goes in`() {
        val host = method(4)
        host.addInstructions(0, "iget-object v0, p0, Lapp/Host;->field:Ljava/lang/Object;")
        assertEquals(2, host.implementation!!.instructions.size)
    }

    @Test
    fun `a p register above v15 in a four-bit operand stops the patch`() {
        val read = assertThrows(PatchException::class.java) {
            method(20).addInstructions(0, "iget-object v0, p0, Lapp/Host;->field:Ljava/lang/Object;")
        }
        // Patcher 2.8 left the instruction out; 2.9.0 moves the register through a temporary one
        // and adds an instruction. Either way the count is off and the patch stops.
        assertTrue(read.message, miscount(read.message!!, written = 1))
        assertTrue(read.message, read.message!!.contains("Host;->hook"))
    }

    /** Patcher 2.9.0 writes a call that names a p register above v15 in its range form, one for one. */
    @Test
    fun `a call naming a p register above v15 goes in as its range form`() {
        val host = method(20)
        host.addInstructions(
            0,
            """
                invoke-static { p0 }, Lapp/Hook;->seen(Ljava/lang/Object;)V
                return-void
            """,
        )
        val code = host.implementation!!.instructions.toList()
        assertEquals(listOf(Opcode.INVOKE_STATIC_RANGE, Opcode.RETURN_VOID, Opcode.RETURN_VOID), code.map { it.opcode })
        val call = code.first() as RegisterRangeInstruction
        assertEquals("p0 is the last of 20 registers", 19, call.startRegister)
        assertEquals(1, call.registerCount)
    }

    @Test
    fun `a replacement checks the full instruction stream before writing`() {
        val host = method(20)
        for (code in listOf(
            "return-void return-void",
            "const/4 v16, 0x0\nreturn-void",
            "return-object v20",
            ".array-data 1\n 0x1t\n.end array-data",
            ":start return-void\nreturn-void",
            "iget-object v0, p0, Lapp/Host;->field:Ljava/lang/Object; return-void",
        )) {
            assertThrows(PatchException::class.java) { host.replaceInstruction(0, code) }
            assertEquals(Opcode.RETURN_VOID, host.implementation!!.instructions.single().opcode)
        }
        host.replaceInstruction(0, "nop\t# padding")
        assertEquals(Opcode.NOP, host.implementation!!.instructions.single().opcode)
    }

    @Test
    fun `an operand must fit this method even when it fits the opcode`() {
        assertThrows(PatchException::class.java) { method(4).addInstruction("return-object v4") }
        assertThrows(PatchException::class.java) { method(4).addInstructions(0, "nop\nconst-wide/16 v3, 0x0") }
        assertThrows(PatchException::class.java) { method(4).replaceInstruction(0, "const-wide/16 v3, 0x0") }
        method(4).replaceInstruction(0, "const-wide/16 v2, 0x0")
    }

    @Test
    fun `wide sources need two words but a shift distance and an array index need only one`() {
        val host = method(4)
        for (code in listOf("return-wide v3", "move-wide v0, v3", "add-long v0, v2, v3", "double-to-int v0, v3")) {
            assertThrows(code, PatchException::class.java) { host.replaceInstruction(0, code) }
        }
        assertThrows(PatchException::class.java) { host.replaceInstruction(0, BuilderArrayPayload(1, listOf(0))) }
        assertThrows(PatchException::class.java) { host.addInstructions(0, "nop\nreturn-wide v3") }
        assertEquals(Opcode.RETURN_VOID, host.implementation!!.instructions.single().opcode)
        host.replaceInstruction(0, "shl-long v0, v2, v3")
        host.replaceInstruction(0, "aget-wide v0, v2, v3")
        host.replaceInstruction(0, "int-to-double v0, v3")
    }

    @Test
    fun `a rejected insertion is removed even when it widens the next branch`() {
        val host = method(4)
        val body = host.implementation!!
        repeat(128) { body.addInstruction(0, BuilderInstruction10x(Opcode.NOP)) }
        body.replaceInstruction(128, BuilderInstruction10t(Opcode.GOTO, body.newLabelForIndex(0)))
        assertThrows(PatchException::class.java) { host.addInstructions(128, "return-wide v3") }
        assertEquals(129, body.instructions.size)
        assertTrue(body.instructions.last().opcode in setOf(Opcode.GOTO, Opcode.GOTO_16))
    }

    @Test
    fun `widening an earlier branch can remove a padding nop before the rejected hook`() {
        val host = method(4)
        val body = host.implementation!!
        repeat(124) { body.addInstruction(0, BuilderInstruction10x(Opcode.NOP)) }
        body.replaceInstruction(4, BuilderArrayPayload(1, listOf(0)))
        body.replaceInstruction(1, BuilderInstruction10t(Opcode.GOTO, body.newLabelForIndex(124)))
        body.replaceInstruction(124, BuilderInstruction10t(Opcode.GOTO, body.newLabelForIndex(0)))
        assertEquals(128, body.instructions.last().location.codeAddress)
        assertThrows(PatchException::class.java) { host.addInstructions(124, "return-wide v3") }
        assertTrue(body.instructions.none { it.opcode == Opcode.RETURN_WIDE })
        assertEquals(1, body.instructions.count { it.opcode == Opcode.ARRAY_PAYLOAD })
    }

    @Test
    fun `a replacement must keep the whole operation or leave the method alone`() {
        val host = method(20)
        val failure = assertThrows(PatchException::class.java) {
            host.replaceInstruction(0, "iget-object v0, p0, Lapp/Host;->field:Ljava/lang/Object;")
        }
        assertTrue(failure.message, failure.message!!.contains("Host;->hook"))
        assertTrue(failure.message, failure.message!!.contains("20 registers"))
        assertEquals(listOf(Opcode.RETURN_VOID), host.implementation!!.instructions.map { it.opcode })
    }

    @Test
    fun `a single replacement can change a nop and keep a high argument in range form`() {
        val host = method(20)
        host.replaceInstruction(0, "nop")
        assertEquals(Opcode.NOP, host.implementation!!.instructions.single().opcode)
        host.replaceInstruction(0, "invoke-static { p0 }, Lapp/Hook;->seen(Ljava/lang/Object;)V")
        val call = host.implementation!!.instructions.single()
        assertEquals(Opcode.INVOKE_STATIC_RANGE, call.opcode)
        assertEquals(19, (call as RegisterRangeInstruction).startRegister)
        assertThrows(PatchException::class.java) {
            host.replaceInstruction(0, "nop\nreturn-void")
        }
        assertEquals(call, host.implementation!!.instructions.single())
    }

    /** The guard's message says it kept some other number than the [written] instructions. */
    private fun miscount(message: String, written: Int): Boolean =
        Regex("""kept (\d+) of $written instructions""").find(message)?.groupValues?.get(1)?.toInt()?.let { it != written } == true

    @Test
    fun `this copied down first goes in whatever the register count`() {
        val host = method(20)
        host.addInstructionsWithLabels(
            0,
            """
                # this, copied into a register every operand can name
                move-object/from16 v0, p0
                :read
                iget-object v0, v0, Lapp/Host;->field:Ljava/lang/Object;
            """,
        )
        assertEquals(3, host.implementation!!.instructions.size)
    }

    /**
     * dexlib2 keeps a switch payload on a four-byte boundary, so an insert that moves it adds or
     * takes away a nop before it. Counting that nop refused four working patches on 47.0.3 and
     * 47.1.3 (Disable telemetry, the browser guard, Playback speed, Region spoof).
     */
    @Test
    fun `a payload's alignment nop is not counted as a kept or lost instruction`() {
        // packed-switch at 0 (three units), return-void at 3, its payload at 4: aligned as built.
        // One unit inserted at the top moves the payload to 5, and dexlib2 pads it with a nop.
        val host = MutableMethod(
            ImmutableMethod(
                "Lapp/Host;", "hook", emptyList(), "V", AccessFlags.PUBLIC.value, null, null,
                ImmutableMethodImplementation(
                    4,
                    listOf(
                        ImmutableInstruction31t(Opcode.PACKED_SWITCH, 0, 4),
                        ImmutableInstruction10x(Opcode.RETURN_VOID),
                        ImmutablePackedSwitchPayload(listOf(ImmutableSwitchElement(0, 3))),
                    ),
                    null, null,
                ),
            ),
        )
        host.addInstruction(0, "const/4 v0, 0x0")
        val opcodes = host.implementation!!.instructions.map { it.opcode }
        assertTrue("dexlib2 no longer pads the payload here: $opcodes", Opcode.NOP in opcodes)
        assertEquals(Opcode.CONST_4, opcodes.first())
    }

    @Test
    fun `labels comments and annotating directives are not instructions`() {
        assertEquals(
            2,
            smaliInstructionCount(
                """

                    # a comment
                    :start
                    .line 12
                    const/4 v0, 0x1
                    if-eqz v0, :start  # trailing words
                """,
            ),
        )
        assertThrows(PatchException::class.java) { smaliInstructionCount(".packed-switch 0x0\n:a\n.end packed-switch") }
    }

    /** Every patch goes through the checked versions; the patcher's own are imported in one place. */
    @Test
    fun `no patch imports unchecked insertion or replacement functions`() {
        val root = listOf("../$SOURCES", SOURCES).map(::File).firstOrNull { it.isDirectory }
        assertTrue("could not find the patch sources from ${File(".").absolutePath}", root != null)
        val unchecked = Regex("""^import app\.morphe\.patcher\.extensions\.InstructionExtensions\.(addInstruction|addInstructions|addInstructionsWithLabels|replaceInstruction)\b""", RegexOption.MULTILINE)
        val offenders = root!!.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name != "CheckedInstructions.kt" }
            .filter { unchecked.containsMatchIn(it.readText()) || "InstructionExtensions.*" in it.readText() }
            .map { it.relativeTo(root).path }
            .toList()
        assertEquals("patch files importing unchecked insertion or replacement functions", emptyList<String>(), offenders)
    }

    private companion object {
        const val SOURCES = "patches/src/main/kotlin"
    }
}
