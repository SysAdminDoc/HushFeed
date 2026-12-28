/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.commenttools

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.util.addInstructionsWithLabels
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.StringReference

internal const val COMMENT_ROW_TAP_CLASS_DESCRIPTOR = "Lapp/morphe/extension/tiktok/comment/CommentRowTap;"
internal const val COMMENT_ROW_CELL = "Lcom/ss/android/ugc/aweme/commentv2/commentlist/powercell/BaseCommentCell;"

/** The source the row's tap hands the reply composer. Reply's own is "click_button". */
internal const val COMMENT_ROW_REPLY_SOURCE = "click_text"

/**
 * A tap on a comment's row, off its buttons (#827). The row's click listener, its single tap
 * after the double-tap wait and the screen reader's Reply action all call this method of
 * BaseCommentCell (W7 on 48.4.2, P7 on 48.3.3), which checks the comment can be answered and opens the reply
 * composer as "click_text"; the reply cell, CommentSecondaryItemCell, overrides it and opens a
 * video reply's video first. Reply itself calls the composer as "click_button" and never comes
 * here. The cells keep their names; the method is the one of each that loads both "click_text"
 * and the "local_test" channel check after it.
 */
internal object CommentRowTapFingerprint : Fingerprint(
    returnType = "V",
    parameters = emptyList(),
    strings = listOf(COMMENT_ROW_REPLY_SOURCE, "local_test"),
    custom = { _, classDef -> classDef.type == COMMENT_ROW_CELL || classDef.superclass == COMMENT_ROW_CELL },
)

/**
 * The index of the row tap's "click_text" load, the instruction just before it opens the reply
 * composer, or -1. The row's checks and a video reply's own video come before it and stay.
 */
internal fun Method.commentRowReplyLoad(): Int =
    implementation?.instructions?.indexOfFirst { instruction ->
        (instruction.opcode == Opcode.CONST_STRING || instruction.opcode == Opcode.CONST_STRING_JUMBO) &&
            ((instruction as ReferenceInstruction).reference as StringReference).string == COMMENT_ROW_REPLY_SOURCE
    } ?: -1

/**
 * Asks the extension right before the row's tap opens the reply composer, and leaves the method
 * when the reply box should stay closed. The answer goes in the register the "click_text" load is
 * about to write, which nothing reads before then, and the way on lands on that load itself.
 */
internal fun MutableMethod.guardRowReply(load: Int) {
    val register = (getInstruction(load) as OneRegisterInstruction).registerA
    addInstructionsWithLabels(
        load,
        """
            invoke-static {}, $COMMENT_ROW_TAP_CLASS_DESCRIPTOR->leaveClosed()Z
            move-result v$register
            if-eqz v$register, :morphe_row_reply
            return-void
        """,
        ExternalLabel("morphe_row_reply", getInstruction(load)),
    )
}
