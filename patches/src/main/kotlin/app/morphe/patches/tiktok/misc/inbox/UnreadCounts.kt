/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.misc.optimizer.isBranchTarget
import app.morphe.util.ControlFlow
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsAtControlFlowLabel
import app.morphe.util.getReference
import app.morphe.util.namedRegisters
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

internal const val UNREAD_COUNTS = "Lapp/morphe/extension/tiktok/inbox/UnreadCounts;"
private const val CONVERSATION_MODEL = "Lcom/bytedance/im/core/conversation/core/model/Conversation;"
private const val ACTION_SHEET = "Lcom/bytedance/tux/sheet/actionsheet/TuxActionSheet;"
private const val MENU_LIST = "Ljava/util/List;"

internal object UnreadInfoFingerprint : Fingerprint(
    name = "toString",
    returnType = "Ljava/lang/String;",
    parameters = listOf(),
    strings = listOf("SessionUnreadInfo(unreadCountForCell="),
)

internal class UnreadRowFingerprint(info: String) : Fingerprint(
    returnType = info,
    parameters = listOf("L"),
    custom = { method, _ -> method.conversationAnswer() != null },
)

internal object UnreadMenuFingerprint : Fingerprint(
    returnType = ACTION_SHEET,
    parameters = listOf("L", "L", MENU_LIST, "Landroid/view/View;"),
    strings = listOf("IMSessionLongPressHelper"),
    custom = { method, _ -> AccessFlags.STATIC.isSet(method.accessFlags) },
)

/** Other branches return placeholders and notification counts through the same result type. */
private fun Method.conversationAnswer(): Pair<Int, Int>? {
    val code = implementation?.instructions?.toList() ?: return null
    val cast = code.indices.singleOrNull {
        code[it].opcode == Opcode.CHECK_CAST && code[it].getReference<TypeReference>()?.type == CONVERSATION_MODEL
    } ?: return null
    val chat = code[cast].namedRegisters().single()
    val mute = (cast + 1 until code.size).firstOrNull {
        val call = code[it].getReference<MethodReference>()
        call?.definingClass == CONVERSATION_MODEL && call.name == "isMute" &&
            code[it].namedRegisters().singleOrNull() == chat
    } ?: return null
    val flow = ControlFlow.of(this)
    // Follow the value, not the order of blocks in the file. The other return can be
    // between the mute check and its answer. No path may reach the hook without that check.
    fun reachable(start: Int, stop: Int): Set<Int> {
        val seen = mutableSetOf<Int>()
        val pending = ArrayDeque<Int>()
        pending.add(start)
        while (pending.isNotEmpty()) {
            val index = pending.removeFirst()
            if (index == stop || !seen.add(index)) continue
            pending.addAll(flow.normal[index])
            pending.addAll(flow.exceptional[index])
        }
        return seen
    }
    if (mute in reachable(0, cast)) return null
    val after = reachable(mute, -1)
    val other = reachable(0, mute)
    val call = after.singleOrNull {
        it !in other && it + 2 < code.size && code[it].opcode == Opcode.INVOKE_VIRTUAL &&
            code[it].getReference<MethodReference>()?.returnType == returnType &&
            code[it + 1].opcode == Opcode.MOVE_RESULT_OBJECT && code[it + 2].opcode == Opcode.RETURN_OBJECT
    } ?: return null
    val answer = code[call + 1].namedRegisters().single()
    if (chat == answer || chat > 15 || answer > 15 || code[call + 2].namedRegisters().single() != answer ||
        isBranchTarget(call + 1) || isBranchTarget(call + 2) || reachable(cast + 1, call + 2).any {
            code[it].opcode.setsRegister() && code[it].namedRegisters().firstOrNull() == chat &&
                call in reachable(it, -1)
        }
    ) return null
    return call + 2 to chat
}

/** The two hold menus build their own lists. Insert on each loop's exit label so branching reaches the hook. */
internal fun prepareUnreadCounts(row: MutableMethod, menu: MutableMethod): () -> Unit {
    val (at, chat) = row.conversationAnswer() ?: throw PatchException("Inbox: no conversation unread result")
    val answer = row.implementation!!.instructions[at].namedRegisters().single()
    val body = menu.implementation ?: throw PatchException("Inbox: no hold menu body")
    val code = body.instructions
    val activity = body.registerCount - 4
    val session = activity + 1
    val popover = code.indices.singleOrNull { i ->
        val call = code[i].getReference<MethodReference>()
        call?.definingClass == "Ljava/util/Collections;" && call.name == "singletonList" &&
            code.getOrNull(i + 2)?.getReference<MethodReference>()?.definingClass ==
            "Lcom/ss/android/ugc/aweme/notice/api/helper/IInboxLongPressMenuPopoverHelper;"
    } ?: throw PatchException("Inbox: expected one popover row list")
    val sheet = code.indices.singleOrNull { i ->
        val call = code[i].getReference<MethodReference>()
        call != null && call.parameterTypes.map { it.toString() } == listOf(MENU_LIST) &&
            call.returnType == "V" && code.getOrNull(i + 1)?.getReference<MethodReference>()?.returnType == ACTION_SHEET
    } ?: throw PatchException("Inbox: expected one action sheet row list")
    if (popover >= sheet || activity < 0 || session > 15 || (0 until sheet).any {
            code[it].opcode.setsRegister() && code[it].namedRegisters().firstOrNull() in activity..session
        }
    ) throw PatchException("Inbox: hold menu no longer keeps its activity and session")
    val popRows = code[popover].namedRegisters().single()
    val sheetRows = code[sheet].namedRegisters().last()
    if (popRows > 15 || sheetRows > 15) throw PatchException("Inbox: row list needs a low register")

    return {
        row.addInstructions(at, """
            invoke-static {v$answer, v$chat}, $UNREAD_COUNTS->rowUnread(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;
            move-result-object v$answer
            check-cast v$answer, ${row.returnType}
        """.trimIndent())
        val args = "(${MENU_LIST}Ljava/lang/Object;Ljava/lang/Object;)V"
        menu.addInstructionsAtControlFlowLabel(
            sheet, "invoke-static {v$sheetRows, v$session, v$activity}, $UNREAD_COUNTS->addActionRow$args",
        )
        menu.addInstructionsAtControlFlowLabel(
            popover, "invoke-static {v$popRows, v$session, v$activity}, $UNREAD_COUNTS->addPopoverRow$args",
        )
    }
}
