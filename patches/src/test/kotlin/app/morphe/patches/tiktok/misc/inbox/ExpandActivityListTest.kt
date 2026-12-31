package app.morphe.patches.tiktok.misc.inbox

import app.morphe.Fixtures
import app.morphe.classesOf
import app.morphe.takes
import app.morphe.util.addInstructions
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.WideLiteralInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import org.junit.Assert.assertEquals
import org.junit.Test

class ExpandActivityListTest {
    @Test
    fun keepWidthAndSuffixWhenExpandingSeparateAndCombinedActivityText() {
        val method = MutableMethod(
            ImmutableMethod(
                "Lcom/example/Row;", "bind", emptyList(), "V", AccessFlags.PUBLIC.value,
                null, null, ImmutableMethodImplementation(28, emptyList(), null, null),
            ),
        )
        // Separate and combined Activity text, as on 48.4.2. The width and suffix must survive.
        method.addInstructions(
            """
                invoke-static/range {v18 .. v24}, LX/b;->a(Landroid/widget/TextView;Landroid/text/SpannableStringBuilder;Lcom/ss/android/ugc/aweme/notice/repo/list/bean/BaseNotice;IILX/c;LX/d;)V
                invoke-static/range {v11 .. v16}, LX/b;->b(Landroid/text/SpannableStringBuilder;Landroid/text/TextPaint;IIII)Landroid/text/SpannableStringBuilder;
                invoke-static/range {v7 .. v13}, LX/b;->a(Landroid/widget/TextView;Landroid/text/SpannableStringBuilder;Lcom/ss/android/ugc/aweme/notice/repo/list/bean/BaseNotice;IILX/c;LX/d;)V
                return-void
            """,
        )
        method.expandActivityText()
        val code = method.implementation!!.instructions
        val calls = code.filterIsInstance<RegisterRangeInstruction>().filter {
            ((it as ReferenceInstruction).reference as MethodReference).definingClass.endsWith("/InboxControls;")
        }
        assertEquals(listOf(18, 21, 14, 7, 10), calls.map { it.startRegister })
        assertEquals(listOf(21, 14, 10), code.filter { it.opcode == Opcode.MOVE_RESULT }.map {
            (it as OneRegisterInstruction).registerA
        })
    }

    /** The Inbox list's rows (#717): both kinds of row still set their preview where the switch waits. */
    @Test
    fun `each kind of notification row hands its preview over before the text is set`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classes = classesOf(apk)
            for ((fingerprint, routes) in listOf(NoticeRowBindFingerprint to 2, ActivityRowBindFingerprint to 1)) {
                val binds = classes.flatMap { owner -> owner.methods.filter { fingerprint.takes(it, owner) } }
                assertEquals("$version: row binds ${binds.map { it.definingClass + it.name }}", 1, binds.size)
                val code = binds.single().implementation!!.instructions.toList()
                assertEquals("$version: texts set by ${binds.single().definingClass}", routes, code.previewTexts().size)
            }
        }
    }

    @Test
    fun `the title set before the preview is left alone`() {
        val row = MutableMethod(
            ImmutableMethod(
                "Lcom/example/Row;", "bind", emptyList(), "V", AccessFlags.PUBLIC.value,
                null, null, ImmutableMethodImplementation(8, emptyList(), null, null),
            ),
        )
        val setText = "Landroid/widget/TextView;->setText(Ljava/lang/CharSequence;)V"
        row.addInstructions(
            """
                iget-object v0, p0, Lcom/ss/android/ugc/aweme/inbox/widget/multi/ActivityPod;->newNoticeContent:Ljava/lang/String;
                invoke-virtual {v1, v2}, $setText
                invoke-virtual {v3, v0}, $setText
                invoke-virtual {v4, v2}, $setText
                return-void
            """,
        )
        assertEquals(1, row.wrapRowPreviews())
        val code = row.implementation!!.instructions.toList()
        val handed = code.single { it.opcode == Opcode.INVOKE_STATIC_RANGE }
        assertEquals(3, (handed as RegisterRangeInstruction).startRegister)
        assertEquals("prepareRowPreview", ((handed as ReferenceInstruction).reference as MethodReference).name)
        assertEquals(2, code.indexOf(handed))
    }

    @Test
    fun `native field and constructor flags survive when expansion is off`() {
        for (atomic in listOf(false, true)) {
            for (native in listOf(false, true)) {
                assertEquals(native, runFlag(nativeFlag(atomic, native), expand = false))
            }
        }
    }

    @Test
    fun `expansion clears both kinds of collapsed flag`() {
        for (atomic in listOf(false, true)) {
            for (native in listOf(false, true)) {
                assertEquals(false, runFlag(nativeFlag(atomic, native), expand = true))
            }
        }
    }

    private fun nativeFlag(atomic: Boolean, collapsed: Boolean): MutableMethod {
        val method = MutableMethod(
            ImmutableMethod(
                "Lcom/example/Widget;", "onCreate", emptyList(), "V", AccessFlags.PUBLIC.value,
                null, null, ImmutableMethodImplementation(16, emptyList(), null, null),
            ),
        )
        val value = if (collapsed) 1 else 0
        // These are the actual 46.2.3 caller shapes: onCreate writes v3, while the followers
        // constructor passes v13 as its AtomicBoolean's argument and v0 as the receiver.
        if (atomic) {
            method.addInstructions(
                """
                    new-instance v0, Ljava/util/concurrent/atomic/AtomicBoolean;
                    const/16 v13, $value
                    invoke-direct {v0, v13}, Ljava/util/concurrent/atomic/AtomicBoolean;-><init>(Z)V
                    return-void
                """,
            )
            method.overrideCollapsedFlag(2, 13)
        } else {
            method.addInstructions(
                """
                    const/4 v3, $value
                    iput-boolean v3, p0, Lcom/example/Widget;->collapsed:Z
                    return-void
                """,
            )
            method.overrideCollapsedFlag(1, 3)
        }
        return method
    }

    /** Read the emitted invocation argument and final native consumer, including the high v13. */
    private fun runFlag(method: MutableMethod, expand: Boolean): Boolean {
        val registers = BooleanArray(method.implementation!!.registerCount)
        var result = false
        var consumed: Boolean? = null
        for (instruction in method.implementation!!.instructions) {
            when (instruction.opcode) {
                Opcode.CONST_4, Opcode.CONST_16 ->
                    registers[(instruction as OneRegisterInstruction).registerA] =
                        (instruction as WideLiteralInstruction).wideLiteral != 0L
                Opcode.NEW_INSTANCE -> Unit
                Opcode.INVOKE_STATIC_RANGE -> {
                    val target = (instruction as ReferenceInstruction).reference as MethodReference
                    assertEquals("Lapp/morphe/extension/tiktok/inbox/InboxControls;", target.definingClass)
                    assertEquals("shouldCollapseActivityList", target.name)
                    assertEquals(listOf("Z"), target.parameterTypes.map(CharSequence::toString))
                    assertEquals("Z", target.returnType)
                    val call = instruction as RegisterRangeInstruction
                    assertEquals(1, call.registerCount)
                    result = registers[call.startRegister] && !expand
                }
                Opcode.MOVE_RESULT -> registers[(instruction as OneRegisterInstruction).registerA] = result
                Opcode.IPUT_BOOLEAN -> consumed = registers[(instruction as TwoRegisterInstruction).registerA]
                Opcode.INVOKE_DIRECT -> consumed = registers[(instruction as FiveRegisterInstruction).registerD]
                Opcode.RETURN_VOID -> return checkNotNull(consumed)
                else -> error("Unexpected instruction: ${instruction.opcode}")
            }
        }
        error("Collapsed flag was not consumed")
    }
}
