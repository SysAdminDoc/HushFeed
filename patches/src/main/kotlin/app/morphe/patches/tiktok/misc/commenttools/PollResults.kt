/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.commenttools

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.methodCall
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.addInstructions
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

internal const val POLL_CELL = "Lcom/ss/android/ugc/aweme/commentv2/commentlist/powercell/PollCell;"
internal const val POLL_INFO = "Lcom/ss/android/ugc/aweme/comment/model/PollInfo;"
internal const val POLL_RESULTS_CLASS_DESCRIPTOR = "Lapp/morphe/extension/tiktok/comment/PollResults;"

/**
 * The comment poll row's check for drawing results: the poll has ended (the row's own check on
 * the poll's status and end time) or the reader voted (userPollOption at zero or more). The row
 * asks it as it binds, as it redraws after a vote and as it works out the bars' percentages, and
 * it wires a tap on each answer without asking it. The row and the poll model keep their names;
 * the check is z6 on 47.0.3 and has another name on every build.
 */
internal object PollShowsResultsFingerprint : Fingerprint(
    definingClass = POLL_CELL,
    returnType = "Z",
    parameters = listOf(POLL_INFO),
    custom = { method, _ -> method.isPollShowsResults() },
)

/**
 * A poll answer's box, drawing itself: it sets its fill paint to the comment sheet's solid color
 * (UISheetFlat2, or nothing once an answer is picked), fills itself with it and draws the bar over
 * that. No background is involved, so See-through comments left the answers solid (#784).
 */
internal object PollAnswerDrawFingerprint : Fingerprint(
    name = "onDraw",
    returnType = "V",
    parameters = listOf("Landroid/graphics/Canvas;"),
    filters = listOf(
        methodCall(name = "getHasSelection", returnType = "Z"),
        methodCall(definingClass = "Landroid/graphics/Paint;", name = "setColor"),
        methodCall(definingClass = "Landroid/graphics/Canvas;", name = "drawRect"),
        methodCall(name = "getFillPercent", returnType = "F"),
    ),
)

/** The fill's setColor in [PollAnswerDrawFingerprint]'s method, with the registers of the box and the paint. */
internal class PollAnswerFill(val index: Int, val box: Int, val paint: Int)

internal fun Method.pollAnswerFill(): PollAnswerFill {
    val instructions = implementation!!.instructions.toList()
    val index = instructions.indexOfFirst {
        it.getReference<MethodReference>()?.let { call ->
            call.definingClass == "Landroid/graphics/Paint;" && call.name == "setColor"
        } == true
    }
    val paint = instructions[index] as FiveRegisterInstruction
    // `this` is past v15 here, and the method keeps a copy it reads its own fields through.
    val box = instructions.take(index).last {
        it.opcode == Opcode.IGET_OBJECT && it.getReference<FieldReference>()?.definingClass == definingClass
    } as TwoRegisterInstruction
    return PollAnswerFill(index, box.registerB, paint.registerC)
}

/** Hands the box and its paint to the extension right after the color is set. A jump lands on the setColor, so not before it. */
internal fun MutableMethod.resolvePollAnswerFill(): CommentToolsWrite {
    val fill = pollAnswerFill()
    return {
        addInstructions(
            fill.index + 1,
            "invoke-static { v${fill.box}, v${fill.paint} }, $POLL_RESULTS_CLASS_DESCRIPTOR->" +
                "answerPainted(Landroid/view/View;Landroid/graphics/Paint;)V",
        )
    }
}

/** Static on the row, reads the reader's vote, and asks the row's own (PollInfo)Z ended check. */
internal fun Method.isPollShowsResults(): Boolean {
    if (!AccessFlags.STATIC.isSet(accessFlags)) return false
    val instructions = implementation?.instructions?.toList() ?: return false
    val readsVote = instructions.any {
        it.opcode == Opcode.IGET_OBJECT && it.getReference<FieldReference>()?.let { field ->
            field.definingClass == POLL_INFO && field.name == "userPollOption"
        } == true
    }
    val asksEnded = instructions.any {
        it.opcode == Opcode.INVOKE_STATIC && it.getReference<MethodReference>()?.let { call ->
            call.definingClass == POLL_CELL && call.returnType == "Z" &&
                call.parameterTypes.map(CharSequence::toString) == listOf(POLL_INFO)
        } == true
    }
    return readsVote && asksEnded
}
