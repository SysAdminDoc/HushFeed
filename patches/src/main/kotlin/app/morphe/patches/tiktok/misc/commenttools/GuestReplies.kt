/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.commenttools

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.addInstruction
import app.morphe.util.getReference
import app.morphe.util.writeRegister
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.util.MethodUtil

private const val GUEST_REPLIES = "Lapp/morphe/extension/tiktok/comment/GuestReplies;"
private const val ACTIVE_LOGIN = "Lcom/ss/android/ugc/aweme/service/proactive/IActiveLoginCommentService;"
private const val REPLY_RESULT = "Lcom/ss/android/ugc/aweme/comment/model/CommentItemList;"

internal object GuestReplyTapFingerprint : Fingerprint(
    definingClass = "Lcom/ss/android/ugc/aweme/commentv2/commentlist/viewmodel/CommentListAssemVM;",
    returnType = "V",
    parameters = listOf("L"),
    strings = listOf("clickViewMoreButton "),
    filters = listOf(methodCall(definingClass = ACTIVE_LOGIN, returnType = "Z")),
)

internal object GuestReplyResultFingerprint : Fingerprint(
    name = "invokeSuspend",
    returnType = "Ljava/lang/Object;",
    parameters = listOf("Ljava/lang/Object;"),
    strings = listOf("fetchCommentList error "),
    custom = { method, _ ->
        method.implementation?.instructions?.any {
            it.opcode == Opcode.INVOKE_DIRECT_RANGE &&
                it.getReference<MethodReference>()?.parameterTypes?.getOrNull(2)?.toString() == REPLY_RESULT
        } == true
    },
)

/** Watch the native decision and both result callbacks without changing a register or branch. */
internal fun MutableMethod.resolveGuestReplies(result: MutableMethod): CommentToolsWrite {
    fun fail(site: String): Nothing = throw PatchException("Comment tools: guest reply $site changed")
    val model = parameterTypes.single().toString()
    val body = implementation ?: fail("tap")
    val code = body.instructions
    val gate = code.indices.singleOrNull { i ->
        val ref = code[i].getReference<MethodReference>()
        code[i].opcode == Opcode.INVOKE_INTERFACE && ref?.definingClass == ACTIVE_LOGIN &&
            ref.returnType == "Z" && ref.parameterTypes.map(CharSequence::toString) ==
            listOf("Ljava/lang/String;", "Ljava/lang/ref/WeakReference;")
    } ?: fail("login decision")
    val decision = code.getOrNull(gate + 1)
    val branch = code.getOrNull(gate + 2)
    if (decision?.opcode != Opcode.MOVE_RESULT || branch?.opcode != Opcode.IF_NEZ) fail("decision branch")
    val answer = (decision as OneRegisterInstruction).registerA
    val copy = code.take(gate).singleOrNull {
        it.opcode == Opcode.MOVE_OBJECT_FROM16 && (it as TwoRegisterInstruction).registerB == body.registerCount - 1
    } as? TwoRegisterInstruction ?: fail("button model")
    val button = copy.registerA
    if (answer > 15 || button > 15 || (branch as OneRegisterInstruction).registerA != answer ||
        code.take(gate + 2).lastOrNull { it.writeRegister == button } !== copy
    ) fail("button registers")

    // Both constructors take the same three adjacent words after their view model:
    // the tapped button, the page (or exception) and the boxed-query preload source bit.
    val response = result.implementation ?: fail("result")
    val writes = listOf(REPLY_RESULT, "Ljava/lang/Throwable;").map { type ->
        val index = response.instructions.indices.singleOrNull { i ->
            val op = response.instructions[i]
            val ref = op.getReference<MethodReference>() ?: return@singleOrNull false
            op.opcode == Opcode.INVOKE_DIRECT_RANGE && ref.name == "<init>" &&
                ref.parameterTypes.firstOrNull()?.toString()?.startsWith("L") == true &&
                ref.parameterTypes.drop(1).take(3).map(CharSequence::toString) == listOf(model, type, "Z") &&
                (op as RegisterRangeInstruction).registerCount == MethodUtil.getParameterRegisterCount(ref, false)
        } ?: fail("callback for $type")
        val call = response.instructions[index] as RegisterRangeInstruction
        if (call.startRegister + call.registerCount > response.registerCount) fail("callback frame")
        index to call.startRegister + 2
    }
    return {
        addInstruction(gate + 2, "invoke-static {v$button, v$answer}, $GUEST_REPLIES->onTap(Ljava/lang/Object;Z)V")
        for ((index, start) in writes.sortedByDescending { it.first }) {
            result.addInstruction(index, "invoke-static/range {v$start .. v${start + 2}}, " +
                "$GUEST_REPLIES->onResult(Ljava/lang/Object;Ljava/lang/Object;Z)V")
        }
    }
}
