/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.commenttools

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.misc.comment.COMMENT_CELL
import app.morphe.patches.tiktok.misc.optimizer.isBranchTarget
import app.morphe.util.addInstructions
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference

internal const val FIRST_COMMENT_LABEL_CLASS_DESCRIPTOR = "Lapp/morphe/extension/tiktok/comment/FirstCommentLabel;"

/** The comment row's base, which draws the label and makes room for it, and the row, which asks once more. */
internal val FIRST_COMMENT_ROWS = listOf(
    COMMENT_CELL,
    "Lcom/ss/android/ugc/aweme/commentv2/commentlist/powercell/CommentItemCell;",
)

/** Every read of the comment's own "first comment" flag, last to first, with the register it lands in. */
internal fun Method.firstCommentReads(): List<Pair<Int, Int>> {
    val body = implementation?.instructions?.toList().orEmpty()
    return body.indices.reversed().filter {
        val field = body[it].getReference<FieldReference>()
        body[it].opcode == Opcode.IGET_BOOLEAN && field?.name == "hasFirstCommentTag" &&
            field.definingClass == "Lcom/ss/android/ugc/aweme/comment/model/Comment;"
    }.map { it to (body[it] as TwoRegisterInstruction).registerA }
}

/** The row asks the switch along with the flag each time, whatever it reads it for. */
internal fun MutableMethod.resolveFirstCommentLabel(): CommentToolsWrite {
    val reads = firstCommentReads()
    if (reads.any { isBranchTarget(it.first + 1) }) {
        throw PatchException("Comment tools: something in $definingClass->$name jumps past its first comment flag")
    }
    return {
        reads.forEach { (index, first) ->
            addInstructions(
                index + 1,
                """
                    invoke-static/range { v$first .. v$first }, $FIRST_COMMENT_LABEL_CLASS_DESCRIPTOR->shown(Z)Z
                    move-result v$first
                """,
            )
        }
    }
}
