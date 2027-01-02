/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Follows kveld9's TikTok patch notes for the chat title bar and the sticker banner.
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.util.addInstruction
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

/*
 * The chat screen's clutter, hidden one switch at a time. The title bar, the
 * gesture dispatcher and the classes that suggest stickers keep their real names on 48.4.2.
 * Their methods don't, so each is found by what it takes and reads.
 */

private const val CHAT_TITLE_BAR_EXTENSION = "Lapp/morphe/extension/tiktok/inbox/ChatTitleBar;"
private const val TUX_ICON_VIEW = "Lcom/bytedance/tux/icon/TuxIconView;"

/** The right end of the title bar on a single chat, where the call button holder is created. */
internal object ChatTitleBarRightBindFingerprint : Fingerprint(
    definingClass = "/BaseSingleChatTitleBarRightAssem;",
    name = "onViewCreated",
    returnType = "V",
    parameters = listOf("Landroid/view/View;"),
)

private const val CHAT_SESSION = "Lcom/ss/android/ugc/aweme/im/chatroom/api/model/SessionInfo;"

/**
 * The shared test after im_stacked_display_for_public_shared_videos in both the message list
 * builder and its animator. A no keeps the original rows without editing a message (#727).
 */
internal object ChatPostStackFingerprint : Fingerprint(
    isStatic = true,
    returnType = "Z",
    parameters = listOf(CHAT_SESSION),
    filters = listOf(
        methodCall(definingClass = CHAT_SESSION, name = "isSingleChat"),
        methodCall(definingClass = CHAT_SESSION, name = "isReportPage"),
        methodCall(definingClass = CHAT_SESSION, name = "isPreviewMode"),
    ),
)

/**
 * Whether a chat goes without the banner of stickers TikTok suggests (#886). True for message
 * requests, blocked people and the like, and when the chat's server config leaves
 * PRE_SHOWN_STICKER out. The footer asks it before it fetches the stickers, so a yes means the
 * banner's message is never put in the list. The list protocol that held the banner up to 47.x
 * only strips that message now when there is nothing to show, so it has to stay on.
 */
internal object ChatStickerBannerSkipFingerprint : Fingerprint(
    definingClass = "/MessageListFooterViewModel;",
    returnType = "Z",
    parameters = emptyList(),
    filters = listOf(
        methodCall(definingClass = CHAT_SESSION, name = "isMessageRequest"),
        fieldAccess(name = "PRE_SHOWN_STICKER"),
    ),
)

/**
 * The stickers and emoji TikTok suggests from what's in a chat's message box (#886). Every text
 * change comes through here, and it feeds the popup and the strip above the box alike.
 */
internal object ChatTypingStickersFingerprint : Fingerprint(
    definingClass = "/SuggestedEmojiAssem;",
    returnType = "V",
    parameters = listOf("Ljava/lang/CharSequence;"),
)

/**
 * The stickers TikTok offers as an answer to a sticker (#886). Its boolean is true when the
 * keyboard opened on a reply, and false when the sticker's own reply button was tapped.
 */
internal object ChatReplyStickersFingerprint : Fingerprint(
    definingClass = "/ReplyToStickerRecommendationViewModel;",
    isStatic = true,
    returnType = "V",
    strings = listOf("open_keyboard", "sticker_reply_button"),
)

private const val INBOX_CONTROLS_EXTENSION = "Lapp/morphe/extension/tiktok/inbox/InboxControls;"

/** Answers the banner's check with yes while sticker suggestions are hidden. */
internal fun MutableMethod.hideChatStickerBanner() {
    addInstructionsWithLabels(
        0,
        """
            invoke-static {}, $INBOX_CONTROLS_EXTENSION->hideChatStickerBanner()Z
            move-result v0
            if-eqz v0, :tiktok_check
            return v0
        """,
        ExternalLabel("tiktok_check", getInstruction(0)),
    )
}

/** Leaves before TikTok looks for stickers that match the text. */
internal fun MutableMethod.hideChatTypingStickers() {
    addInstructionsWithLabels(
        0,
        """
            invoke-static {}, $INBOX_CONTROLS_EXTENSION->hideChatTypingStickers()Z
            move-result v0
            if-eqz v0, :tiktok_suggestions
            return-void
        """,
        ExternalLabel("tiktok_suggestions", getInstruction(0)),
    )
}

/** Leaves before TikTok fetches stickers for a reply whose keyboard opened. */
internal fun MutableMethod.hideChatReplyStickers() {
    val types = parameterTypes.map(CharSequence::toString)
    val opened = types.indexOf("Z")
    if (!AccessFlags.STATIC.isSet(accessFlags) || types.count { it == "Z" } != 1 || types.any { it == "J" || it == "D" }) {
        throw PatchException("Hide inbox items: $definingClass->$name no longer says which way a sticker reply opened.")
    }
    addInstructionsWithLabels(
        0,
        """
            invoke-static/range {p$opened .. p$opened}, $INBOX_CONTROLS_EXTENSION->hideChatReplyStickers(I)Z
            move-result v0
            if-eqz v0, :tiktok_suggestions
            return-void
        """,
        ExternalLabel("tiktok_suggestions", getInstruction(0)),
    )
}

private const val CHAT_GESTURES_EXTENSION = "Lapp/morphe/extension/tiktok/inbox/ChatGestures;"

/**
 * The message cell's gesture dispatcher: an instance method of the chat's skeleton layout that
 * takes the gesture as its last argument, an enum of SINGLE_TAP, DOUBLE_TAP, LONG_PRESS and
 * SWIPE, and switches on its ordinal. DOUBLE_TAP adds the pending heart reaction (logged as
 * "double_click") and SWIPE starts a reply (and stores "key_has_swipe_for_reply").
 * ChatDeclutterAnchorsTest maps each name to its branch on every declared build.
 */
internal object ChatMessageGestureFingerprint : Fingerprint(
    definingClass = "/SkeletonLayoutAssembler;",
    returnType = "V",
    strings = listOf("double_click", "key_has_swipe_for_reply"),
)

/**
 * The dispatcher's gesture register (its last parameter), or a reason it can't be hooked: the
 * method has to be an instance method on four arguments with the gesture object last, a local
 * below the parameters for the extension's answer, and the gesture has to fit a four-bit call.
 * 48.0.2's XJ takes the cell's view, the message, a position and the gesture; 47.9.3's aB2 took
 * three arguments, with no view or position.
 */
internal fun chatGestureRegister(method: Method): Int {
    val code = method.implementation
        ?: throw PatchException("Hide inbox items: the chat gesture dispatcher has no code.")
    val parameters = method.parameterTypes.map(CharSequence::toString)
    if (AccessFlags.STATIC.isSet(method.accessFlags) || parameters.size != 4 || !parameters.last().startsWith("L")) {
        throw PatchException("Hide inbox items: ${method.definingClass}->${method.name} no longer takes the gesture last on an instance.")
    }
    val parameterRegisters = 1 + parameters.sumOf { if (it == "J" || it == "D") 2 else 1 }
    val gesture = code.registerCount - 1
    if (gesture > 15 || code.registerCount <= parameterRegisters) {
        throw PatchException("Hide inbox items: the chat gesture dispatcher's registers don't fit the check.")
    }
    return gesture
}

/**
 * Returns from the dispatcher before it acts on a gesture the extension says to skip. v0 is a
 * local, written here before the original code ever reads it.
 */
internal fun MutableMethod.skipChatGestures(gesture: Int) {
    addInstructionsWithLabels(
        0,
        """
            invoke-static { v$gesture }, $CHAT_GESTURES_EXTENSION->skip(Ljava/lang/Enum;)Z
            move-result v0
            if-eqz v0, :dispatch
            return-void
        """,
        ExternalLabel("dispatch", getInstruction(0)),
    )
}

/**
 * Since 48.3.2 the title bar stores Starred directly. The two call icons belong to a holder
 * constructed with the root view and a callback, then stored on the title bar. Follow the
 * constructor call and its receiver into the store so a different pair of icons can't match.
 */
internal fun MutableMethod.callButtonConstructor(): MethodReference {
    val code = implementation!!.instructions.toList()
    return code.indices.mapNotNull { index ->
        val call = code[index] as? FiveRegisterInstruction ?: return@mapNotNull null
        if (call.opcode != Opcode.INVOKE_DIRECT || call.registerCount != 3) return@mapNotNull null
        val constructor = call.getReference<MethodReference>() ?: return@mapNotNull null
        val args = constructor.parameterTypes.map { it.toString() }
        if (constructor.name != "<init>" || args.size != 2 || args.first() != "Landroid/view/View;" ||
            !args.last().startsWith("L")) return@mapNotNull null
        val store = code.getOrNull(index + 1) ?: return@mapNotNull null
        if (store.opcode != Opcode.IPUT_OBJECT || (store as OneRegisterInstruction).registerA != call.registerC) {
            return@mapNotNull null
        }
        val field = store.getReference<FieldReference>() ?: return@mapNotNull null
        constructor.takeIf { field.definingClass == definingClass && field.type == it.definingClass }
    }.singleOrNull() ?: throw PatchException("Hide inbox items: the chat call button holder moved.")
}

/** Only stores of icons in the holder's own fields count. */
internal fun MutableMethod.callButtonStores(): List<Int> {
    val code = implementation ?: return emptyList()
    return code.instructions.withIndex().filter { (_, instruction) ->
        instruction.opcode == Opcode.IPUT_OBJECT &&
            instruction.getReference<FieldReference>()?.let {
                it.type == TUX_ICON_VIEW && it.definingClass == definingClass
            } == true
    }.map { it.index }
}

/**
 * Hands each call button to the extension as it is stored. Exactly two stores are expected,
 * and anything else stops the patch rather than hiding a guess.
 */
internal fun MutableMethod.hideCallButtonsAtBind() {
    val stores = callButtonStores()
    if (stores.size != EXPECTED_CALL_BUTTONS) {
        throw PatchException(
            "Hide inbox items: the chat call button holder stores ${stores.size} icon views in " +
                "$definingClass->$name, not $EXPECTED_CALL_BUTTONS; the call buttons moved.",
        )
    }
    // Later stores first, so each index is still where it was when the earlier ones go in.
    stores.sortedDescending().forEach { index ->
        val source = (implementation!!.instructions.elementAt(index) as OneRegisterInstruction).registerA
        addInstruction(
            index,
            "invoke-static/range {v$source .. v$source}, " +
                "$CHAT_TITLE_BAR_EXTENSION->hideCallButton(Landroid/view/View;)V",
        )
    }
}

/** More is the only icon bound here by its typed listener, immediately after its label. */
internal fun MutableMethod.bindStreakCard() {
    val code = implementation!!.instructions.toList()
    val index = code.indices.singleOrNull { index ->
        val tap = code[index] as? FiveRegisterInstruction ?: return@singleOrNull false
        if (tap.opcode != Opcode.INVOKE_STATIC || tap.registerCount != 2) return@singleOrNull false
        val method = tap.getReference<MethodReference>() ?: return@singleOrNull false
        method.returnType == "V" && method.parameterTypes.map { it.toString() } ==
            listOf(TUX_ICON_VIEW, "Landroid/view/View\$OnClickListener;") &&
            code.take(index).takeLast(5).any {
                it is FiveRegisterInstruction && it.registerC == tap.registerC &&
                    it.getReference<MethodReference>()?.name == "setContentDescription"
            }
    } ?: throw PatchException("Hide inbox items: the chat details button moved.")
    val icon = (code[index] as FiveRegisterInstruction).registerC
    addInstruction(index + 1, "invoke-static/range {v$icon .. v$icon}, " +
        "$CHAT_TITLE_BAR_EXTENSION->bindDetails(Landroid/view/View;)V")
}

internal const val EXPECTED_CALL_BUTTONS = 2

private const val CHAT_TIPS_EXTENSION = "Lapp/morphe/extension/tiktok/inbox/ChatTips;"
internal const val FAKE_MSG_PROTOCOL =
    "Lcom/ss/android/ugc/aweme/im/messagelist/api/fake/message/protocol/FakeMsgProtocol;"
internal const val CHAT_TIP_INTERCEPTED_LOG = "can't insert msg, it's intercepted"

/**
 * Where a chat puts one of TikTok's own notes among the messages (#681): the new emoji game
 * invite, the hint to keep chatting to unlock a Streak, the nudge to turn on message
 * notifications. Each note is a FakeMsgProtocol whose class keeps its name. The method asks the
 * note's provider whether something intercepts it and, when it does, logs
 * [CHAT_TIP_INTERCEPTED_LOG] and inserts nothing, which is the one place that log is written.
 */
internal object ChatTipInsertFingerprint : Fingerprint(
    strings = listOf(CHAT_TIP_INTERCEPTED_LOG),
    custom = { method, _ -> method.parameterTypes.any { it.toString() == FAKE_MSG_PROTOCOL } },
)

/**
 * The index of TikTok's own intercept test: the `if-eqz` on the result of the boolean interface
 * call nearest before [CHAT_TIP_INTERCEPTED_LOG]. Its fall-through is the intercepted branch.
 */
internal fun chatTipInterceptBranch(method: Method): Int {
    val code = method.implementation?.instructions?.toList()
        ?: throw PatchException("Hide inbox items: the chat's note insert has no code.")
    val logged = code.indexOfFirst { it.getReference<StringReference>()?.string == CHAT_TIP_INTERCEPTED_LOG }
    val result = (logged - 1 downTo 1).firstOrNull { index ->
        code[index].opcode == Opcode.MOVE_RESULT && code[index - 1].opcode == Opcode.INVOKE_INTERFACE &&
            code[index - 1].getReference<MethodReference>()?.returnType == "Z"
    } ?: throw PatchException("Hide inbox items: the chat's note insert no longer asks whether a note is intercepted.")
    val branch = code[result + 1]
    val answer = (code[result] as OneRegisterInstruction).registerA
    if (branch.opcode != Opcode.IF_EQZ || (branch as OneRegisterInstruction).registerA != answer || answer > 15) {
        throw PatchException("Hide inbox items: the chat's note insert no longer branches on its intercept answer.")
    }
    return result + 1
}

/**
 * The note's FakeMsgProtocol parameter as a p register, named from the parameter types (`this`
 * takes p0 on an instance method, a long or a double two registers).
 */
internal fun chatTipProtocolParameter(method: Method): String {
    val parameters = method.parameterTypes.map(CharSequence::toString)
    val position = parameters.indexOf(FAKE_MSG_PROTOCOL)
    if (position < 0) throw PatchException("Hide inbox items: the chat's note insert no longer takes the note.")
    val width = { type: String -> if (type == "J" || type == "D") 2 else 1 }
    val self = if (AccessFlags.STATIC.isSet(method.accessFlags)) 0 else 1
    return "p" + (self + parameters.take(position).sumOf(width))
}

/**
 * Lets the extension call a note intercepted when TikTok's own provider didn't. A note TikTok
 * already intercepts skips the call. Otherwise the answer register takes the extension's answer,
 * and TikTok's branch then logs the note as intercepted and inserts nothing, as it does for its own.
 */
internal fun MutableMethod.hideChatTips() {
    val branch = chatTipInterceptBranch(this)
    val answer = (getInstruction(branch) as OneRegisterInstruction).registerA
    val protocol = chatTipProtocolParameter(this)
    addInstructionsWithLabels(
        branch,
        """
            if-nez v$answer, :tiktok_check
            invoke-static/range { $protocol .. $protocol }, $CHAT_TIPS_EXTENSION->hide(Ljava/lang/Object;)I
            move-result v$answer
        """,
        ExternalLabel("tiktok_check", getInstruction(branch)),
    )
}

private const val CHAT_SESSION_INFO = "Lcom/ss/android/ugc/aweme/im/chatroom/api/model/SessionInfo;"
private const val CHAT_CHECK_MESSAGE = "Lcom/ss/android/ugc/aweme/im/sdk/chat/data/model/CheckMessage;"

/**
 * Where a chat writes a hint about stickers under a message (#681): make your own avatar, turn a
 * photo or a video into a sticker. The notice line's helper takes the finished text and which
 * hint it is, asks TikTok's frequency limit and shows it. The line's other texts, like a message
 * that couldn't be sent, never come through here.
 */
internal object ChatStickerHintFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("Landroid/text/Spannable;", "L"),
    custom = { _, classDef ->
        val types = classDef.fields.map { it.type }
        CHAT_SESSION_INFO in types && CHAT_CHECK_MESSAGE in types
    },
)

/** Leaves the line under the message empty, as its row did before asking for the hint. */
internal fun MutableMethod.hideStickerHints() {
    addInstructionsWithLabels(
        0,
        """
            invoke-static {}, $CHAT_TIPS_EXTENSION->hideStickerHint()Z
            move-result v0
            if-eqz v0, :tiktok_hint
            return-void
        """,
        ExternalLabel("tiktok_hint", getInstruction(0)),
    )
}

/**
 * The row of shortcuts above a chat's message box (#681): Share post, Saved replies, a wave, a
 * sticker and the like. The chat's action bar slot builds its view here.
 */
internal object ChatActionBarViewCreatedFingerprint : Fingerprint(
    definingClass = "Lcom/ss/android/ugc/aweme/im/actionbar/serviceimpl/ActionBarUIAssem;",
    name = "onViewCreated",
    returnType = "V",
    parameters = listOf("Landroid/view/View;"),
)

/** Hands the action bar's view to the extension before the slot fills it. */
internal fun MutableMethod.hideChatActionBar() {
    addInstruction(
        0,
        "invoke-static/range {p1 .. p1}, Lapp/morphe/extension/tiktok/inbox/ChatActionBar;->hide(Landroid/view/View;)V",
    )
}
