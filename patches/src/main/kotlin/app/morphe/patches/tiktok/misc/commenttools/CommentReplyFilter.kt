/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.commenttools

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.misc.optimizer.isBranchTarget
import app.morphe.patches.tiktok.shared.callThroughLocals
import app.morphe.patches.tiktok.shared.objectIn
import app.morphe.util.addInstructions
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference

private const val REPLY_PAGE = "Lcom/ss/android/ugc/aweme/comment/model/CommentItemList;"
private const val REPLY_FILTER = "Lapp/morphe/extension/tiktok/comment/CommentTools;->onCommentListLoaded(Ljava/lang/Object;)V"

/**
 * The step a "View replies" tap ends in once its page of replies is back, before TikTok adds them
 * under the comment. The top-level page handler's hook never sees these pages (#858).
 */
internal object CommentReplyPageLoadedFingerprint : Fingerprint(
    returnType = "Ljava/lang/Object;",
    parameters = listOf("Ljava/lang/Object;"),
    strings = listOf("click comment view more result last="),
)

/**
 * Hands the reply page to the comment filter right after the step's first read of it, so
 * `Hide picture comments` and the other comment filters take replies out before TikTok merges
 * them, the user's own kept. Nothing branches before that read, so every path sees the
 * filtered page.
 */
internal fun MutableMethod.resolveReplyPageFilter(): CommentToolsWrite {
    fun fail(reason: String): Nothing = throw PatchException("Comment tools: $reason")
    val instructions = implementation?.instructions?.toList() ?: fail("the reply step has no body")
    val read = instructions.indexOfFirst { instruction ->
        instruction.opcode == Opcode.IGET_OBJECT &&
            instruction.getReference<FieldReference>()?.let {
                it.definingClass == definingClass && it.type == REPLY_PAGE
            } == true
    }
    if (read < 0) fail("the reply step doesn't read its page")
    if (instructions.take(read).any { it is OffsetInstruction }) fail("the reply step branches before reading its page")
    val hook = read + 1
    if (isBranchTarget(hook)) fail("the reply step branches onto the reply filter")
    val page = (instructions[read] as TwoRegisterInstruction).registerA
    val call = callThroughLocals("Comment tools", "invoke-static", REPLY_FILTER, false, objectIn("v$page"))
    return { addInstructions(hook, call) }
}
