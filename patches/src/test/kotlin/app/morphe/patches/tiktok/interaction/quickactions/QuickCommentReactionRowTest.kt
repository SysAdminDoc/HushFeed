package app.morphe.patches.tiktok.interaction.quickactions

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.takes
import app.morphe.util.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction10x
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableFieldReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

private const val ROW = "Landroid/widget/LinearLayout;"
private const val VIEW = "Landroid/view/View;"
private const val VISIBILITY = "LX/ViewUtils;->setVisibility(ILandroid/view/View;)V"
private const val EXTENSION =
    "Lapp/morphe/extension/tiktok/featurecontrols/FeatureControls;"

class QuickCommentReactionRowTest {
    private val rowField = ImmutableFieldReference(QUICK_COMMENT_ASSEM, "obfuscated", ROW)

    @Test
    fun `the row selector follows both native visibility writes without naming the utility`() {
        val method = bindMethod()

        val writes = method.quickCommentVisibilityWrites(rowField)

        assertEquals(2, writes.size)
        assertEquals(listOf(1, 4), writes.map { it.visibilityRegister })
    }

    @Test
    fun `every selected native write is followed by the row hook`() {
        val method = bindMethod()

        assertEquals(2, method.hookQuickCommentVisibility(rowField))

        val instructions = method.implementation!!.instructions.toList()
        val hooks = instructions.withIndex().filter { it.value.isRowHook() }
        assertEquals(2, hooks.size)
        hooks.forEach { hook ->
            val native = instructions[hook.index - 1]
            assertEquals(Opcode.INVOKE_STATIC, hook.value.opcode)
            assertEquals(VISIBILITY, native.getReference<MethodReference>()?.toString())
            val call = hook.value as FiveRegisterInstruction
            assertEquals("the row TikTok just set", (native as FiveRegisterInstruction).registerD, call.registerC)
            assertEquals(1, call.registerCount)
        }
        assertTrue("the hook writes no register", instructions.none { it.opcode == Opcode.MOVE_RESULT })
    }

    @Test
    fun `each declared build hides the row after TikTok's own writes and keeps TikTok's registers`() {
        // 48.3.2 sets the row VISIBLE from the const 0 it later hands to Qu(Z) as false, so the old
        // (I)I swap of that value left an int where ART wants a boolean and failed the whole class.
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val owner = container.dexEntryNames.firstNotNullOf { entry ->
                container.getEntry(entry)!!.dexFile.classes.firstOrNull { it.type == QUICK_COMMENT_ASSEM }
            }
            val bind = owner.methods.single { QuickCommentBindFingerprint.takes(it, owner) }
            val row = owner.fields.single { it.type == QUICK_COMMENT_ROW }
            val known = BridgeTypeFlow.check(bind).map { it.message }.toSet()
            val mutable = MutableMethod(bind)
            val stock = mutable.implementation!!.instructions.toList()
            val writes = mutable.quickCommentVisibilityWrites(row)
            val natives = writes.map { stock[it.invokeIndex] }
            // Read before the hooks go in: a branch's target is live and moves with them.
            val jumpsPast = writes.map { write ->
                stock.filterIsInstance<BuilderOffsetInstruction>().filter { it.target.location.index == write.invokeIndex + 1 }
            }

            assertEquals(apk.name, writes.size, mutable.hookQuickCommentVisibility(row))

            val patched = mutable.implementation!!.instructions.toList()
            writes.forEachIndexed { i, write ->
                val at = patched.indexOfFirst { it === natives[i] }
                val hook = patched[at + 1]
                assertTrue("${apk.name}: the hook follows write $i", hook.isRowHook())
                assertEquals(write.rowRegister, (hook as FiveRegisterInstruction).registerC)
                jumpsPast[i].forEach {
                    assertEquals("${apk.name}: a jump past write $i still skips the hook", at + 2, it.target.location.index)
                }
            }
            assertEquals("${apk.name}: TikTok's code", stock.map { kind(it) }.filter { it != Opcode.NOP },
                patched.filterNot { it.isRowHook() }.map { kind(it) }.filter { it != Opcode.NOP })
            assertEquals("${apk.name}: register types", emptyList<String>(),
                BridgeTypeFlow.check(mutable).map { it.message }.filter { it !in known })
        }
    }

    private fun kind(instruction: Instruction) = when (instruction.opcode) {
        Opcode.GOTO_16, Opcode.GOTO_32 -> Opcode.GOTO
        else -> instruction.opcode
    }

    private fun Instruction.isRowHook() = getReference<MethodReference>()?.toString() ==
        "$EXTENSION->hideQuickCommentReactionRow(Landroid/view/View;)V"

    @Test
    fun `a partial row contract fails instead of reporting a silent patch`() {
        val method = methodWithBody(
            """
                iget-object v2, p0, $QUICK_COMMENT_ASSEM->obfuscated:$ROW
                nop
                invoke-static { v1, v2 }, $VISIBILITY
            """,
        )

        val error = assertThrows(PatchException::class.java) {
            method.hookQuickCommentVisibility(rowField)
        }

        assertTrue(error.message!!.contains("expected at least two visibility writes"))
    }

    private fun bindMethod() = methodWithBody(
        """
            iget-object v2, p0, $QUICK_COMMENT_ASSEM->obfuscated:$ROW
            nop
            invoke-static { v1, v2 }, $VISIBILITY
            iget-object v3, p0, $QUICK_COMMENT_ASSEM->other:$VIEW
            nop
            invoke-static { v0, v3 }, $VISIBILITY
            iget-object v2, p0, $QUICK_COMMENT_ASSEM->obfuscated:$ROW
            nop
            invoke-static { v4, v2 }, $VISIBILITY
        """,
    )

    private fun methodWithBody(body: String) = MutableMethod(
        ImmutableMethod(
            QUICK_COMMENT_ASSEM,
            "onBind",
            listOf(ImmutableMethodParameter("Ljava/lang/Object;", null, null)),
            "V",
            AccessFlags.PUBLIC.value or AccessFlags.FINAL.value,
            null,
            null,
            ImmutableMethodImplementation(
                6,
                listOf(ImmutableInstruction10x(Opcode.RETURN_VOID)),
                null,
                null,
            ),
        ),
    ).apply {
        addInstructions(0, body)
    }
}
