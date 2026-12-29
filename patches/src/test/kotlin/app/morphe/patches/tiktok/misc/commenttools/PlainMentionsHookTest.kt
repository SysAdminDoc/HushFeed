/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.commenttools

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.misc.comment.COMMENT_CELL
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Plain names in comments (#777). The comment row hands its text view TikTok's mention color, the
 * text view builds each @name's span with it, and the span paints it. The span's paint step asks
 * the switch right after reading that color, before the pressed shade and the paint call.
 */
class PlainMentionsHookTest {
    @Test
    fun `the comment text view's one mention span asks the switch for its color as it paints`() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk)
            val classes = container.dexEntryNames.flatMap { container.getEntry(it)!!.dexFile.classes }
                .associateBy { it.type }
            val version = Fixtures.versionOf(apk)
            val view = classes.getValue(classes.getValue(COMMENT_CELL).mentionColorTextView())
            val spans = view.mentionSpanClasses(view.mentionColorField())
            assertEquals("$version mention spans", 1, spans.size)
            val span = classes.getValue(spans.single())
            val stock = span.methods.single { it.name == "updateDrawState" }
            val color = span.spanColorField()
            val (read, register) = stock.spanColorRead(color)
            val paint = MutableMethod(stock)
            val before = BridgeTypeFlow.check(paint).map { it.message }
            paint.resolvePlainMentions(color)()
            assertEquals(before, BridgeTypeFlow.check(paint).map { it.message })
            val code = paint.implementation!!.instructions.toList()
            val call = code[read + 1]
            assertEquals("$version: the color read skips the switch",
                "$PLAIN_MENTIONS_CLASS_DESCRIPTOR->color", call.getReference<MethodReference>()?.let { "${it.definingClass}->${it.name}" })
            val paintRegister = paint.implementation!!.registerCount - 1
            assertEquals(listOf(paintRegister, register), (call as FiveRegisterInstruction).let { listOf(it.registerC, it.registerD) })
            assertEquals(Opcode.MOVE_RESULT, code[read + 2].opcode)
            assertEquals(register, (code[read + 2] as OneRegisterInstruction).registerA)
            // The paint call still comes after, with the answered color.
            val setColor = code.indexOfFirst { it.getReference<MethodReference>()?.name == "setColor" }
            assertTrue("$version: the paint call moved before the switch", setColor > read + 2)
        }
    }

    @Test
    fun `Comment tools hands the mention spans over`() {
        val root = File("src/main/kotlin").takeIf { it.isDirectory } ?: File("patches/src/main/kotlin")
        val source = File(root, "app/morphe/patches/tiktok/misc/commenttools/CommentToolsPatch.kt").readText()
        assertTrue(source.contains("{ resolvePlainMentions() }"))
    }
}
