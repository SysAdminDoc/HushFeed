/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.comment

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.addInstructionsWithLabels
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** The register the time row reads its comment through has to be the cell the row belongs to. */
class CommentTimeSiteTest {
    private val otherCell = "iget-object v4, p0, $COMMENT_CELL->other:$COMMENT_CELL"

    /** A time row that asks [receiver] for its comment, after [setup] has run. Five locals, then p0. */
    private fun timeRow(receiver: String, setup: String = "") = MutableMethod(ImmutableMethod(
        COMMENT_CELL, "row", listOf("I", "Z").map { ImmutableMethodParameter(it, null, null) }, "V",
        AccessFlags.PUBLIC.value, null, null, ImmutableMethodImplementation(8, emptyList(), null, null),
    )).apply {
        addInstructionsWithLabels(0, """
            $setup
            invoke-virtual {$receiver}, $COMMENT_CELL->comment()$COMMENT_MODEL
            move-result-object v1
            invoke-virtual {v1}, $COMMENT_MODEL->getCreateTime()J
            move-result-wide v2
            invoke-static {v2, v3}, Ljava/lang/String;->valueOf(J)Ljava/lang/String;
            move-result-object v1
            iget-object v0, p0, $COMMENT_CELL->time:Landroid/widget/TextView;
            invoke-virtual {v0, v1}, Landroid/widget/TextView;->setText(Ljava/lang/CharSequence;)V
            return-void
        """)
    }

    private fun refused(row: MutableMethod) {
        val error = assertThrows(PatchException::class.java) { row.commentTimeSites("comment") }
        assertEquals("the comment at", Regex("the comment at").find(error.message!!)?.value)
    }

    @Test
    fun `the cell itself and a local that only ever holds the cell are taken`() {
        assertEquals(listOf(TimeSite(7, 1, 0)), timeRow("p0").commentTimeSites("comment"))
        // 48.3.3's row copies the cell first and asks the copy.
        assertEquals(listOf(TimeSite(8, 1, 0)), timeRow("v4", "move-object v4, p0").commentTimeSites("comment"))
    }

    @Test
    fun `another cell and a copy that is written again are refused`() {
        refused(timeRow("v4", otherCell))
        refused(timeRow("v4", "move-object v4, p0\n$otherCell"))
        refused(timeRow("v4", "$otherCell\nmove-object v4, p0"))
    }
}
