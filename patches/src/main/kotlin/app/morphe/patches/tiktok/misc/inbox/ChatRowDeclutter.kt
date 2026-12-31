/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

/*
 * Two things a chat draws around its messages (#758): the date and time lines between them, and the
 * forward button beside them. Both classes keep their names on 48.4.2, and both already have a way
 * to show nothing, which the switches take.
 */

private const val CHAT_ROWS_EXTENSION = "Lapp/morphe/extension/tiktok/inbox/ChatRows;"
private const val STRING = "Ljava/lang/String;"

/** The date and time line between a chat's messages. */
internal const val CHAT_TIME_LINE_CELL =
    "Lcom/ss/android/ugc/aweme/im/sdk/chat/ui/datetime/DateSeparatorPowerCell;"

/** What each small button beside a message extends: forward, reply, add to story and the rest. */
internal const val CHAT_SIDE_ACTION =
    "Lcom/ss/android/ugc/aweme/im/sdk/chat/messagelist/skeleton/sideaction/SideActionAssem;"
internal const val CHAT_SIDE_ACTIONS = "Lcom/ss/android/ugc/aweme/im/sdk/chat/data/model/SideActions;"
internal const val CHAT_SIDE_ACTION_ITEM = "Lcom/ss/android/ugc/aweme/im/sdk/chat/data/model/SideActionItem;"

internal object ChatTimeLineBindFingerprint : Fingerprint(
    definingClass = CHAT_TIME_LINE_CELL,
    name = "onBindItemView",
    returnType = "V",
    custom = { method, _ -> method.timeLineSite() != null },
)

internal object ChatSideActionBindFingerprint : Fingerprint(
    definingClass = CHAT_SIDE_ACTION,
    returnType = "V",
    custom = { method, _ -> method.sideActionSite() != null },
)

/**
 * TikTok's own test of the line's text at [branch]: with none it folds the line away, its text gone
 * and its padding 0, at [folded]. [free] is a register both ways write before they read it.
 */
internal data class TimeLineSite(val branch: Int, val text: Int, val folded: Int, val free: Int)

internal fun Method.timeLineSite(): TimeLineSite? {
    val code = implementation?.instructions?.toList() ?: return null
    val read = code.indexOfFirst {
        it.opcode == Opcode.IGET_OBJECT && it.getReference<FieldReference>()?.type == STRING
    }
    if (read < 0) return null
    val text = (code[read] as TwoRegisterInstruction).registerA
    val branch = (read + 1 until code.size).firstOrNull {
        code[it].opcode == Opcode.IF_EQZ && (code[it] as OneRegisterInstruction).registerA == text
    } ?: return null
    val length = code.getOrNull(branch + 1) ?: return null
    if (length.getReference<MethodReference>()?.toString() != "$STRING->length()I") return null
    val answer = code.getOrNull(branch + 2)?.takeIf { it.opcode == Opcode.MOVE_RESULT } ?: return null
    val free = (answer as OneRegisterInstruction).registerA
    val at = code.runningFold(0) { sum, instruction -> sum + instruction.codeUnits }
    val folded = at.indexOf(at[branch] + (code[branch] as OffsetInstruction).codeOffset)
    val first = code.getOrNull(folded) ?: return null
    if (!first.opcode.setsRegister() || (first as? OneRegisterInstruction)?.registerA != free) return null
    if (first is TwoRegisterInstruction && first.registerB == free) return null
    return TimeLineSite(branch, text, folded, free)
}

/** Sends the line to TikTok's own way of folding it whenever the switch is on. */
internal fun MutableMethod.hideChatTimeLines() {
    val site = timeLineSite() ?: throw PatchException("the chat's time line no longer folds away without a text")
    addInstructionsWithLabels(
        site.branch,
        """
            invoke-static/range { v${site.text} .. v${site.text} }, $CHAT_ROWS_EXTENSION->showsTimeLine($STRING)Z
            move-result v${site.free}
            if-eqz v${site.free}, :folded
        """,
        ExternalLabel("folded", getInstruction(site.folded)),
    )
}

/**
 * Where a side button asks whether its own kind is in the message's list: the answer at [answer] in
 * [register], the list it asked in [list], which both ways write again before they read it.
 */
internal data class SideActionSite(val answer: Int, val register: Int, val list: Int, val item: FieldReference)

internal fun Method.sideActionSite(): SideActionSite? {
    if (parameterTypes.size != 2 || parameterTypes[1].toString() != CHAT_SIDE_ACTIONS) return null
    val code = implementation?.instructions?.toList() ?: return null
    val ask = code.indexOfFirst {
        it.getReference<MethodReference>()?.toString() == "Ljava/util/List;->contains(Ljava/lang/Object;)Z"
    }
    if (ask < 1 || code.getOrNull(ask + 1)?.opcode != Opcode.MOVE_RESULT) return null
    val item = code[ask - 1].getReference<FieldReference>()
        ?.takeIf { it.definingClass == CHAT_SIDE_ACTION && it.type == CHAT_SIDE_ACTION_ITEM } ?: return null
    val branch = code.getOrNull(ask + 2)?.takeIf { it.opcode == Opcode.IF_NEZ } ?: return null
    val list = (code[ask] as FiveRegisterInstruction).registerC
    val at = code.runningFold(0) { sum, instruction -> sum + instruction.codeUnits }
    val shown = at.indexOf(at[ask + 2] + (branch as OffsetInstruction).codeOffset)
    // Either way the next thing in the list's register is the button's own view.
    for (way in listOf(ask + 3, shown)) {
        val view = code.getOrNull(way + 1)?.takeIf { it.opcode == Opcode.MOVE_RESULT_OBJECT } ?: return null
        if ((view as OneRegisterInstruction).registerA != list) return null
        if (code[way].getReference<MethodReference>()?.name != "getContainerView") return null
    }
    return SideActionSite(ask + 1, (code[ask + 1] as OneRegisterInstruction).registerA, list, item)
}

/** Answers "not in the list" for the forward button while the switch is on, and TikTok hides it. */
internal fun MutableMethod.hideChatForwardButton() {
    val site = sideActionSite() ?: throw PatchException("the buttons beside a message no longer ask for their kind")
    addInstructions(
        site.answer + 1,
        """
            iget-object v${site.list}, p0, ${site.item}
            invoke-static { v${site.register}, v${site.list} }, $CHAT_ROWS_EXTENSION->showsSideAction(ZLjava/lang/Object;)Z
            move-result v${site.register}
        """,
    )
}
