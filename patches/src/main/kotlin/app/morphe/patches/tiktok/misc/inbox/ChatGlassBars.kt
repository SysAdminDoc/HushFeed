/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.shared.LazyAbGateSearch
import app.morphe.patches.tiktok.shared.resolveLazyAbGate
import app.morphe.util.addInstruction
import app.morphe.util.addInstructions
import app.morphe.util.getMutableMethod
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

/*
 * Glass behind a chat's title bar and message box (#866). TikTok 48.4.2 already carries layouts
 * where the messages scroll under both, each behind its own server test, with a plain view under
 * the bar that it fills with a fade of the chat's color. Both tests ask Hushfeed's switch after
 * their own answer, and both of those views are handed over so the fade can become glass. The
 * title bar's layout asks the switch once more, where TikTok wants a wallpaper in the chat.
 */

internal const val CHAT_GLASS_EXTENSION = "Lapp/morphe/extension/tiktok/feed/ChatGlass;"
internal const val CHAT_ROOT_FRAGMENT =
    "Lcom/ss/android/ugc/aweme/im/sdk/chat/ui/singleactivity/BaseChatRootFragment;"
internal const val CHAT_TITLE_FLOATS_KEY = "im_chat_top_penetration"
internal const val CHAT_BOX_FLOATS_KEY = "im_chat_bottom_penetration"

private const val WHAT = "Glass title bar and message box"
private const val VIEW = "Landroid/view/View;"
private const val CONTEXT = "Landroid/content/Context;"
private const val LAYOUT_PARAMS = "Landroid/view/ViewGroup\$LayoutParams;"

/** The title bar's test: its lazy value and nothing else. */
internal fun isChatTitleGate(method: Method) = method.returnType == "Z" && method.parameterTypes.none() &&
    method.ownAnswer() >= 0

/** Where a test has its own lazy answer as a boolean: the one move-result after booleanValue(), or -1. */
internal fun Method.ownAnswer(): Int {
    val code = implementation?.instructions?.toList() ?: return -1
    val read = code.indices.singleOrNull {
        code[it].getReference<MethodReference>()?.toString() == "Ljava/lang/Boolean;->booleanValue()Z"
    } ?: return -1
    return if (code.getOrNull(read + 1)?.opcode == Opcode.MOVE_RESULT) read + 1 else -1
}

/** Passes that answer through the switch, and leaves TikTok's own conditions after it alone. */
internal fun MutableMethod.floatChatBar() {
    val at = ownAnswer()
    if (at < 0) throw PatchException("$WHAT: $definingClass->$name no longer reads one lazy answer")
    val answer = (implementation!!.instructions.elementAt(at) as OneRegisterInstruction).registerA
    addInstructions(
        at + 1,
        """
            invoke-static/range { v$answer .. v$answer }, $CHAT_GLASS_EXTENSION->floats(Z)Z
            move-result v$answer
        """,
    )
}

/** Where the title bar's layout asks the view under it for its size, and that view's register. */
internal fun Method.titleScrimSite(): Pair<Int, Int>? {
    val code = implementation?.instructions?.toList() ?: return null
    val ask = code.indexOfFirst { it.getReference<MethodReference>()?.toString() == "$VIEW->getLayoutParams()$LAYOUT_PARAMS" }
    if (ask < 1) return null
    val view = (code[ask] as FiveRegisterInstruction).registerC
    // Only a build with the view has something to size.
    val check = code[ask - 1]
    if (check.opcode != Opcode.IF_EQZ || (check as OneRegisterInstruction).registerA != view) return null
    val params = code.getOrNull(ask + 1)?.takeIf { it.opcode == Opcode.MOVE_RESULT_OBJECT } ?: return null
    val sized = code.drop(ask + 2).take(6).any {
        it.opcode == Opcode.IPUT && it.getReference<FieldReference>()?.toString() == "$LAYOUT_PARAMS->height:I" &&
            (it as TwoRegisterInstruction).registerB == (params as OneRegisterInstruction).registerA
    }
    return if (sized) ask to view else null
}

/** The one static layout pass that asks [gate] and then sizes the view under the title bar. */
internal class ChatTitleLayoutFingerprint(gate: Method) : Fingerprint(
    isStatic = true,
    returnType = "V",
    filters = listOf(methodCall(definingClass = gate.definingClass, name = gate.name)),
    custom = { method, _ -> method.titleScrimSite() != null },
)

/**
 * Where the title bar's layout has read whether the chat has a wallpaper, and that answer's
 * register. TikTok floats the title bar over a wallpaper alone, and most chats have none.
 */
internal fun Method.titleWallpaperSite(): Pair<Int, Int>? {
    val code = implementation?.instructions?.toList() ?: return null
    val read = code.indices.singleOrNull { code[it].opcode == Opcode.IGET_BOOLEAN } ?: return null
    val answer = (code[read] as TwoRegisterInstruction).registerA
    val check = code.getOrNull(read + 1)?.takeIf { it.opcode == Opcode.IF_EQZ } ?: return null
    return if ((check as OneRegisterInstruction).registerA == answer) read to answer else null
}

internal fun MutableMethod.followTitleScrim() {
    val (at, view) = titleScrimSite() ?: throw PatchException("$WHAT: the title bar's layout changed")
    val (read, answer) = titleWallpaperSite()?.takeIf { it.first < at }
        ?: throw PatchException("$WHAT: the title bar no longer asks for a wallpaper first")
    addInstruction(at, "invoke-static/range { v$view .. v$view }, $CHAT_GLASS_EXTENSION->titleScrim($VIEW)V")
    addInstructions(
        read + 1,
        """
            invoke-static/range { v$answer .. v$answer }, $CHAT_GLASS_EXTENSION->floats(Z)Z
            move-result v$answer
        """,
    )
}

private fun Method.staticCalls(returnType: String, vararg parameters: String): List<MethodReference> =
    implementation?.instructions?.toList().orEmpty().filter {
        it.opcode == Opcode.INVOKE_STATIC || it.opcode == Opcode.INVOKE_STATIC_RANGE
    }.mapNotNull { it.getReference<MethodReference>() }.filter {
        it.returnType == returnType && it.parameterTypes.map(CharSequence::toString) == parameters.toList()
    }

/** What a chat's onViewCreated calls to lay the messages out under its message box. */
internal fun Method.chatBoxLayout(): MethodReference? = staticCalls("V", CONTEXT, VIEW, "Z", "Z", "Z").singleOrNull()

/** The test that layout asks first. */
internal fun Method.chatBoxGate(): MethodReference? = staticCalls("Z", "Z", "Z", "Z").singleOrNull()

/** Whether [gate]'s lazy answer is the message box's test. */
internal fun readsChatBoxKey(gate: Method, classOf: (String) -> ClassDef?): Boolean {
    val holder = gate.implementation?.instructions?.firstOrNull { it.opcode == Opcode.SGET_OBJECT }
        ?.getReference<FieldReference>()?.definingClass ?: return false
    val clinit = classOf(holder)?.methods?.firstOrNull { it.name == "<clinit>" } ?: return false
    return gate.ownAnswer() >= 0 && LazyAbGateSearch(classOf).readsSettingsKey(clinit, CHAT_BOX_FLOATS_KEY)
}

/** Where the layout has filled the view under the message box, and that view's register. */
internal fun Method.boxScrimSite(): Pair<Int, Int>? {
    val code = implementation?.instructions?.toList() ?: return null
    val fill = code.indices.singleOrNull { index ->
        code[index].opcode == Opcode.INVOKE_STATIC && code[index].getReference<MethodReference>()?.let {
            it.definingClass == definingClass && it.returnType == "V" &&
                it.parameterTypes.map(CharSequence::toString) == listOf(CONTEXT, VIEW, "Z")
        } == true
    } ?: return null
    return fill to (code[fill] as FiveRegisterInstruction).registerD
}

internal fun MutableMethod.followBoxScrim() {
    val (at, view) = boxScrimSite() ?: throw PatchException("$WHAT: the message box's layout changed")
    addInstruction(at + 1, "invoke-static/range { v$view .. v$view }, $CHAT_GLASS_EXTENSION->boxScrim($VIEW)V")
}

/** All four methods, found and checked before any of them is edited. */
internal class ChatGlassHooks(
    private val titleGate: MutableMethod,
    private val titleLayout: MutableMethod,
    private val boxGate: MutableMethod,
    private val boxLayout: MutableMethod,
) {
    fun install() {
        titleGate.floatChatBar()
        titleLayout.followTitleScrim()
        boxGate.floatChatBar()
        boxLayout.followBoxScrim()
    }
}

internal fun chatGlassHooks(): ChatGlassHooks {
    val titleGate = resolveLazyAbGate(WHAT, CHAT_TITLE_FLOATS_KEY) { method, _ -> isChatTitleGate(method) }
    val titleLayout = ChatTitleLayoutFingerprint(titleGate).method
    val opened = mutableClassDefBy(CHAT_ROOT_FRAGMENT).methods.singleOrNull { it.name == "onViewCreated" }
    val boxLayout = opened?.chatBoxLayout()?.getMutableMethod()
        ?: throw PatchException("$WHAT: a chat no longer lays its message box out as it opens")
    if (boxLayout.boxScrimSite() == null) throw PatchException("$WHAT: the message box's layout changed")
    val boxGate = boxLayout.chatBoxGate()?.getMutableMethod()?.takeIf { readsChatBoxKey(it, ::classDefByOrNull) }
        ?: throw PatchException("$WHAT: the message box's layout no longer asks \"$CHAT_BOX_FLOATS_KEY\"")
    return ChatGlassHooks(titleGate, titleLayout, boxGate, boxLayout)
}
