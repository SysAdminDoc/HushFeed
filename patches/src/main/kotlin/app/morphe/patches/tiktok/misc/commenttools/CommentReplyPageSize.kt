/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.commenttools

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Annotation
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.value.StringEncodedValue
import com.android.tools.smali.dexlib2.util.MethodUtil

internal const val COMMENT_REPLY_API = "Lcom/ss/android/ugc/aweme/commentv2/commentlist/ICommentApiV2;"
private const val REPLY_CLIENT = "Lcom/ss/android/ugc/aweme/commentv2/commentlist/CommentApiV2;"

/** The comment sheet's caller. An export calls the API directly and keeps its own page size. */
internal object CommentReplyPageFingerprint : Fingerprint(
    returnType = "Ljava/lang/Object;",
    parameters = listOf(
        "Ljava/lang/String;", "J", "I", "Ljava/lang/String;", "Lcom/ss/android/ugc/aweme/feed/model/Aweme;",
        "Ljava/lang/String;", "Z", "Ljava/util/List;", "Z", "Ljava/lang/Long;", "Z", "Ljava/lang/Integer;", "L",
    ),
    filters = listOf(methodCall(definingClass = REPLY_CLIENT)),
)

private fun Set<Annotation>.hasValue(value: String) = any { annotation ->
    annotation.elements.any { it.name == "value" && (it.value as? StringEncodedValue)?.value == value }
}

internal fun MutableMethod.resolveReplyPageSize(api: ClassDef): CommentToolsWrite {
    fun fail(reason: String): Nothing = throw PatchException("Comment tools: $reason")
    // Photo previews use the same path without a cursor.
    val page = api.virtualMethods.singleOrNull { method ->
        method.annotations.hasValue("/aweme/v1/comment/list/reply/") &&
            method.parameters.any { it.annotations.hasValue("cursor") }
    } ?: fail("expected one paged reply endpoint")
    val body = implementation ?: fail("reply request has no body")
    val index = body.instructions.indices.singleOrNull { i ->
        val instruction = body.instructions[i]
        val ref = instruction.getReference<MethodReference>() ?: return@singleOrNull false
        instruction.opcode == Opcode.INVOKE_VIRTUAL_RANGE && ref.definingClass == REPLY_CLIENT &&
            ref.name == page.name && ref.returnType == page.returnType &&
            ref.parameterTypes.map(CharSequence::toString) == page.parameterTypes.map(CharSequence::toString)
    } ?: fail("expected one native paged reply request")
    val call = body.instructions[index] as RegisterRangeInstruction
    if (call.registerCount != MethodUtil.getParameterRegisterCount(page)) fail("reply request frame changed")
    fun register(query: String, type: String): Int {
        val position = page.parameters.indices.singleOrNull { page.parameters[it].annotations.hasValue(query) }
            ?: fail("expected one reply $query")
        val preceding = page.parameters.take(position)
        val reg = call.startRegister + 1 + position + preceding.count { it.type == "J" || it.type == "D" }
        if (page.parameters[position].type != type || reg > 255) fail("reply $query register changed")
        return reg
    }
    val count = register("count", "I")
    // Only background loads send a boxed preload flag. A tap sends null.
    val preload = register("preload", "Ljava/lang/Integer;")
    return {
        addInstructionsWithLabels(
            index,
            """
                if-nez v$preload, :request
                invoke-static/range {v$count .. v$count}, Lapp/morphe/extension/tiktok/comment/CommentTools;->replyPageSize(I)I
                move-result v$count
            """,
            ExternalLabel("request", getInstruction(index)),
        )
    }
}
