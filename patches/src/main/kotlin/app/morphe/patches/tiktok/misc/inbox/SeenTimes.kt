/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patches.tiktok.misc.optimizer.isBranchTarget
import app.morphe.util.addInstruction
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

internal const val SEEN_TIMES = "Lapp/morphe/extension/tiktok/inbox/SeenTimes;"

private const val CONVERSATION = "Lcom/bytedance/im/core/conversation/core/model/Conversation;"
private const val RESPONSE_BODY = "Lcom/bytedance/im/core/proto/ResponseBody;"

/** TikTok's handler for "somebody read this chat", pushed the moment they do. */
internal object ReadPushFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("I", RESPONSE_BODY),
    strings = listOf("NewMarkReadMsgNotifyHandler"),
)

/** A method of the cache of how far each person has read, the one that names it in the log. */
internal object ReadReceiptCacheFingerprint : Fingerprint(
    returnType = "Lkotlin/Unit;",
    parameters = listOf("Ljava/util/List;"),
    strings = listOf("ReadReceiptDataCache"),
)

/** The constructor of the part of a chat's row that writes "Sent", "Seen 2h ago" and the like. */
internal object SeenLineFingerprint : Fingerprint(
    name = "<init>",
    parameters = listOf(),
    strings = listOf("ChatListReadStatusDecorator", "read_status_decorator"),
)

/**
 * Where the cache takes a new place in: the person, how far they've read and the chat, answering
 * whether that was further than before. Both the push and TikTok's catching up end here.
 */
internal fun readRecordIn(cache: ClassDef): Method? = cache.methods.singleOrNull {
    !AccessFlags.STATIC.isSet(it.accessFlags) && it.returnType == "Z" && it.implementation != null &&
        it.parameterTypes.map(CharSequence::toString) == listOf("J", "J", "Ljava/lang/String;")
}

/**
 * The branch that writes "Seen 2h ago" from the last message's send time.
 *
 * [at] is TikTok's read of the clock there, [created] the send time it's about to take from it,
 * [row] the parameter holding the chat's row and [conversation] the row's field for the chat.
 * [free] holds nothing at that point, [text] is where the line goes and [print] the instruction
 * every branch goes on to with its line in [text].
 */
internal data class SeenLine(
    val at: Int,
    val created: Int,
    val row: Int,
    val conversation: FieldReference,
    val free: Int,
    val text: Int,
    val print: Int,
)

internal fun Method.seenLine(): SeenLine? {
    if (AccessFlags.STATIC.isSet(accessFlags) || parameterTypes.size != 4) return null
    val body = implementation ?: return null
    val code = body.instructions.toList()

    // The chat out of the row, read once before anything else happens to the row's register.
    val chat = code.indices.firstOrNull { index ->
        code[index].opcode == Opcode.IGET_OBJECT && code[index].getReference<FieldReference>()?.type == "Ljava/lang/Object;" &&
            code.getOrNull(index + 1)?.let {
                it.opcode == Opcode.INSTANCE_OF && it.getReference<TypeReference>()?.type == CONVERSATION
            } == true
    } ?: return null
    val conversation = code[chat].getReference<FieldReference>()!!
    val holder = (code[chat] as TwoRegisterInstruction).registerB
    val move = code.getOrNull(chat - 1) as? TwoRegisterInstruction ?: return null
    if (code[chat - 1].opcode !in MOVES || move.registerA != holder) return null
    val row = move.registerB
    if (row != body.registerCount - 4 + 1 || conversation.definingClass != parameterTypes[1].toString()) return null
    if (code.any { it.setsObject(row) }) return null

    // The clock, then the send time taken from it: "Sent" and the rest hand both to a formatter.
    val at = code.indices.singleOrNull { index ->
        val now = code.getOrNull(index + 1) as? OneRegisterInstruction ?: return@singleOrNull false
        val age = code.getOrNull(index + 2)
        code[index].getReference<MethodReference>()?.let { it.definingClass == "Ljava/lang/System;" && it.name == "currentTimeMillis" } == true &&
            code[index + 1].opcode == Opcode.MOVE_RESULT_WIDE &&
            age?.opcode == Opcode.SUB_LONG_2ADDR && (age as TwoRegisterInstruction).registerA == now.registerA
    } ?: return null
    if (isBranchTarget(at)) return null
    val created = (code[at + 2] as TwoRegisterInstruction).registerB
    val sent = code.take(at).indexOfLast { it.opcode == Opcode.MOVE_RESULT_WIDE && (it as OneRegisterInstruction).registerA == created }
    if (code.getOrNull(sent - 1)?.getReference<MethodReference>()?.name != "getCreatedAt") return null
    // The test right before it is done with its register. 48.4.2 tests v16 there, past the hook's
    // 4-bit call, so the hook borrows the clock's register instead: the stock path writes it right
    // after the hook and the print block never reads it.
    if (code[at - 1].opcode != Opcode.IF_EQZ) return null
    val tested = (code[at - 1] as OneRegisterInstruction).registerA
    val free = if (tested <= 15) tested else (code[at + 1] as OneRegisterInstruction).registerA

    val put = code.indices.firstOrNull { it > at && code[it].opcode == Opcode.IPUT_OBJECT &&
        code[it].getReference<FieldReference>()?.type == "Ljava/lang/CharSequence;" } ?: return null
    val text = (code[put] as TwoRegisterInstruction).registerA
    val last = (at until put).lastOrNull { code[it].opcode in MOVES && (code[it] as TwoRegisterInstruction).registerA == text }
        ?: return null
    if (listOf(created + 1, free, text).any { it > 15 } || free == created || free == created + 1 || free == text) return null
    return SeenLine(at, created, row, conversation, free, text, last + 1)
}

private val MOVES = setOf(Opcode.MOVE_OBJECT, Opcode.MOVE_OBJECT_FROM16, Opcode.MOVE_OBJECT_16)

/** Whether this writes [register], a wide write to the one below it included. */
private fun Instruction.setsObject(register: Int): Boolean {
    if (this !is OneRegisterInstruction || !opcode.setsRegister()) return false
    return registerA == register || opcode.setsWideRegister() && registerA + 1 == register
}

/**
 * Asks [SEEN_TIMES] for the line first. Its line goes where TikTok's own would. With none, TikTok's
 * code goes on from the send time the extension hands back: the real one with the switch off, or 0
 * for a plain "Seen".
 */
internal fun MutableMethod.showSeenTime(patch: String) {
    val line = seenLine() ?: throw PatchException("$patch: $definingClass->$name doesn't write the Seen line the way this fits.")
    addInstructionsWithLabels(
        line.at,
        """
            move-object/from16 v${line.free}, v${line.row}
            iget-object v${line.free}, v${line.free}, ${line.conversation}
            invoke-static { v${line.free} }, $SEEN_TIMES->text(Ljava/lang/Object;)Ljava/lang/CharSequence;
            move-result-object v${line.free}
            if-eqz v${line.free}, :morphe_seen_stock
            move-object v${line.text}, v${line.free}
            goto/16 :morphe_seen_print
            :morphe_seen_stock
            invoke-static { v${line.created}, v${line.created + 1} }, $SEEN_TIMES->sentAt(J)J
            move-result-wide v${line.created}
        """,
        ExternalLabel("morphe_seen_print", getInstruction(line.print)),
    )
}

/**
 * What makes the label under a message in an open chat, out of the words another part has ready for
 * it. "Seen" in a chat with one person is one of those, told apart by the label's kind.
 */
internal object ChatLabelFingerprint : Fingerprint(
    returnType = "L",
    parameters = listOf("Ljava/util/List;", "L", "I"),
    custom = { method, _ -> method.chatLabel() != null },
)

/** The row that holds nothing but the word "Seen", which TikTok shows instead of the label on some phones. */
internal object ChatSeenRowFingerprint : Fingerprint(
    definingClass = "Lcom/ss/android/ugc/aweme/im/sdk/chat/ui/slots/SingleChatMessageStatusReusedSkeletonUIContent;",
    returnType = "V",
    parameters = listOf("L", "Ljava/lang/Object;"),
    custom = { method, _ -> method.chatSeenRow() != null },
)

/** [at] is where the label's [words] are ready, with its [kind] and the [message] it goes under still around. */
internal data class ChatLabel(val at: Int, val words: Int, val kind: Int, val message: Int)

internal fun Method.chatLabel(): ChatLabel? {
    if (AccessFlags.STATIC.isSet(accessFlags) || parameterTypes.size != 3) return null
    val body = implementation ?: return null
    val code = body.instructions.toList()
    fun calls(index: Int, owner: String, name: String) = code.getOrNull(index)?.getReference<MethodReference>()
        ?.let { it.definingClass == owner && it.name == name } == true

    val cast = code.indices.singleOrNull {
        code[it].opcode == Opcode.CHECK_CAST && code[it].getReference<TypeReference>()?.type == "Ljava/lang/CharSequence;" &&
            calls(it - 2, "Lkotlin/jvm/functions/Function0;", "invoke")
    } ?: return null
    // The kind comes out of a pair with the words' maker, and is cast to its own type.
    val pair = code.indices.singleOrNull { calls(it, "Lkotlin/Pair;", "getFirst") } ?: return null
    if (pair + 2 >= cast || code[pair + 2].opcode != Opcode.CHECK_CAST) return null
    val kind = (code[pair + 2] as OneRegisterInstruction).registerA
    val words = (code[cast] as OneRegisterInstruction).registerA
    // This, the messages, the message and its place.
    val message = body.registerCount - 2
    if (code.indices.none { calls(it, parameterTypes[1].toString(), "getUuid") }) return null
    if (code.take(cast + 1).any { it.setsObject(message) } || code.subList(pair + 3, cast + 1).any { it.setsObject(kind) }) return null
    if (listOf(words, kind, message).any { it > 15 } || words == kind || isBranchTarget(cast + 1)) return null
    return ChatLabel(cast + 1, words, kind, message)
}

/** [at] is where the row's [view] is about to be shown, under [message]. */
internal data class ChatSeenRow(val at: Int, val view: Int, val message: Int)

internal fun Method.chatSeenRow(): ChatSeenRow? {
    if (AccessFlags.STATIC.isSet(accessFlags) || parameterTypes.size != 2) return null
    val body = implementation ?: return null
    val code = body.instructions.toList()
    // A flag says whether this is the message, and the row is shown when it is.
    val shown = code.indices.firstOrNull { index ->
        code[index].opcode == Opcode.IGET_BOOLEAN && code.getOrNull(index + 1)?.opcode == Opcode.IF_EQZ &&
            code.getOrNull(index + 2)?.getReference<MethodReference>()?.let {
                it.name == "getContainerView" && it.returnType == "Landroid/view/View;"
            } == true && code.getOrNull(index + 3)?.opcode == Opcode.MOVE_RESULT_OBJECT
    } ?: return null
    val at = shown + 4
    val view = (code[shown + 3] as OneRegisterInstruction).registerA
    val message = body.registerCount - 2
    if (code.take(at).any { it.setsObject(message) } || view > 15 || message > 15 || isBranchTarget(at)) return null
    return ChatSeenRow(at, view, message)
}

/** Hands [SEEN_TIMES] the label's words, which come back with the time in them when there is one. */
internal fun MutableMethod.timeChatLabel(patch: String) {
    val label = chatLabel() ?: throw PatchException("$patch: $definingClass->$name doesn't make a chat's label the way this fits.")
    addInstructions(
        label.at,
        """
            invoke-static { v${label.message}, v${label.kind}, v${label.words} }, $SEEN_TIMES->chatLabel(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/CharSequence;)Ljava/lang/CharSequence;
            move-result-object v${label.words}
        """,
    )
}

/** Shows [SEEN_TIMES] the row each time it goes under a message. */
internal fun MutableMethod.timeChatSeenRow(patch: String) {
    val row = chatSeenRow() ?: throw PatchException("$patch: $definingClass->$name doesn't show a chat's Seen the way this fits.")
    addInstruction(row.at, "invoke-static { v${row.view}, v${row.message} }, $SEEN_TIMES->chatRow(Landroid/view/View;Ljava/lang/Object;)V")
}

/** Both ways an open chat says a message was seen, found before anything is written. */
internal class SeenInChatHooks(val label: MutableMethod, val row: MutableMethod)

internal fun seenInChatHooks() = SeenInChatHooks(ChatLabelFingerprint.method, ChatSeenRowFingerprint.method)

internal fun SeenInChatHooks.install(patch: String) {
    label.timeChatLabel(patch)
    row.timeChatSeenRow(patch)
}

/** Tells [SEEN_TIMES] about a push before TikTok reads it, so the time is the push's own. */
internal fun MutableMethod.noteReadPush() {
    val body = implementation!!.registerCount - 1
    addInstruction(0, "invoke-static/range { v$body .. v$body }, $SEEN_TIMES->pushed(Ljava/lang/Object;)V")
}

/** Tells [SEEN_TIMES] about each place TikTok's cache is handed. */
internal fun MutableMethod.noteReadRecord() {
    val first = implementation!!.registerCount - 5
    addInstruction(0, "invoke-static/range { v$first .. v${first + 4} }, $SEEN_TIMES->learned(JJLjava/lang/String;)V")
}

/** The three methods, found before anything is written. */
internal class SeenTimeHooks(val line: MutableMethod, val push: MutableMethod, val record: MutableMethod)

internal fun seenTimeHooks(patch: String): SeenTimeHooks {
    val line = mutableClassDefBy(SeenLineFingerprint.method.definingClass).methods.singleOrNull { it.seenLine() != null }
        ?: throw PatchException("$patch: the part of a chat's row that writes Seen changed.")
    val cache = mutableClassDefBy(ReadReceiptCacheFingerprint.method.definingClass)
    val record = readRecordIn(cache)?.let { found -> cache.methods.single { it.name == found.name && it.parameterTypes == found.parameterTypes } }
        ?: throw PatchException("$patch: the cache of how far people have read changed.")
    return SeenTimeHooks(line, ReadPushFingerprint.method, record)
}

internal fun SeenTimeHooks.install(patch: String) {
    line.showSeenTime(patch)
    push.noteReadPush()
    record.noteReadRecord()
}
