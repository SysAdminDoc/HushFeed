/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.shared.requireLocals
import app.morphe.patches.tiktok.shared.requireLowRegisters
import app.morphe.util.addInstructionsAtControlFlowLabel
import app.morphe.util.getReference
import app.morphe.util.numberOfParameterRegisters
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val TUX_ICON = "Lcom/bytedance/tux/icon/TuxIconView;"
internal const val INBOX_HEADER_ARROW = "Lapp/morphe/extension/tiktok/inbox/InboxHeaderArrow;"

/**
 * TikTok's layout pass over the Inbox header's icons (#758): the add icon at the start, search and
 * the menu at the end. It only moves the add icon out of the back arrow's way when the Inbox was
 * opened as a page of its own.
 */
internal object InboxHeaderIconsFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf(TUX_ICON, TUX_ICON, TUX_ICON, "Z", "Z"),
    strings = listOf("InboxPageHelper", "adjustCreateChatOrSearchEntranceViewIfNeed"),
)

/** The back arrow and the end icons' row, in the order the pass looks them up in the header. */
internal data class InboxHeaderIds(val arrow: Int, val endIcons: Int)

internal fun inboxHeaderIds(method: Method): InboxHeaderIds? {
    val code = method.implementation?.instructions?.toList() ?: return null
    val ids = code.withIndex().filter { (_, instruction) ->
        instruction.opcode == Opcode.INVOKE_VIRTUAL &&
            instruction.getReference<MethodReference>()?.let { it.name == "findViewById" && it.returnType == "Landroid/view/View;" } == true
    }.map { (index, instruction) ->
        val register = (instruction as FiveRegisterInstruction).registerD
        val literal = code.getOrNull(index - 1) as? NarrowLiteralInstruction ?: return null
        if ((literal as OneRegisterInstruction).registerA != register) return null
        literal.narrowLiteral
    }
    return ids.takeIf { it.size == 2 && it[0] != it[1] }?.let { InboxHeaderIds(it[0], it[1]) }
}

/**
 * Has [INBOX_HEADER_ARROW] look at the header every time TikTok's pass ends. Accounts TikTok gives
 * the Inbox as a page swiped to from the feed get the back arrow at the header's start, and the
 * pass leaves the add icon right under it.
 */
internal fun MutableMethod.clearInboxHeaderArrow(patch: String) {
    val ids = inboxHeaderIds(this) ?: throw PatchException("$patch: the Inbox header's back arrow lookup changed.")
    requireLocals(patch, 2)
    requireLowRegisters(patch)
    val add = implementation!!.registerCount - numberOfParameterRegisters + 1
    if (instructions.any { it.sets(add) }) throw PatchException("$patch: the Inbox header pass now writes over its add icon.")
    val returns = instructions.withIndex().filter { it.value.opcode == Opcode.RETURN_VOID }.map { it.index }
    for (index in returns.asReversed()) {
        addInstructionsAtControlFlowLabel(
            index,
            """
                const v0, ${ids.arrow}
                const v1, ${ids.endIcons}
                invoke-static { p1, v0, v1 }, $INBOX_HEADER_ARROW->arrange(Landroid/view/View;II)V
            """,
        )
    }
}

private fun Instruction.sets(register: Int) =
    opcode.setsRegister() && (this as? OneRegisterInstruction)?.registerA?.let {
        it == register || (opcode.setsWideRegister() && it + 1 == register)
    } == true
