/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.shared.requireLocals
import app.morphe.util.addInstruction
import app.morphe.util.addInstructions
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode

private const val INPUT = "Lcom/ss/android/ugc/aweme/im/chatroom/input/components/"

internal class ComposerControl(
    val owner: String,
    methodName: String,
    val callback: String,
    parameters: List<String> = listOf("Landroid/view/View;"),
) : Fingerprint(
    definingClass = owner,
    name = methodName,
    parameters = parameters,
    returnType = "V",
)

internal val composerControls = listOf(
    ComposerControl("${INPUT}misc/InputIconBtn;", "Rt", "icon"),
    ComposerControl("Lcom/ss/android/ugc/aweme/input/DynamicCameraInputBtnAssem;", "Rt", "camera"),
    ComposerControl("${INPUT}stickerbtn/InputEmojiButtonUIAssem;", "onViewCreated", "emoji"),
    ComposerControl("${INPUT}record/RecordBtnAssem;", "onViewCreated", "voice"),
    ComposerControl(
        "Lcom/ss/android/ugc/aweme/im/sdk/chat/feature/reaction/reactioncontainer/view/ReactionContainerFrameLayout;",
        "<init>", "reaction", listOf("Landroid/content/Context;", "Landroid/util/AttributeSet;", "I"),
    ),
    ComposerControl("LX/0Ore;", "LIZIZ", "effect", listOf("Lcom/bytedance/tux/button/TuxButton;", "LX/0VkM;")),
)

private const val COMPOSER = "Lapp/morphe/extension/tiktok/inbox/ChatComposer;"
private const val ICON_BASE = "Lcom/ss/android/ugc/aweme/im/marshal/UiStateViewAssem;"

/** The base's getter for the control's role (48.3.3's b8), read by the fingerprint and called by the hook. */
private const val ICON_ROLE = "r8"

// 48.4.2. Both AwemeCardAssem and the other card holder pass this implementation into the
// shared button binder. The binder also handles unrelated actions on the very same view.
internal object TryEffectButtonFingerprint : Fingerprint(
    definingClass = "LX/0aFu;",
    name = "LJIIIZ",
    parameters = listOf("Lcom/bytedance/tux/button/TuxButton;"),
    returnType = "V",
    strings = listOf("try_effect"),
)

internal object ComposerRoleFingerprint : Fingerprint(
    definingClass = ICON_BASE,
    name = ICON_ROLE,
    parameters = emptyList(),
    returnType = "Ljava/lang/String;",
)

internal fun MutableMethod.bindComposerControl(control: ComposerControl) {
    val code = implementation ?: throw PatchException("Hide inbox items: missing chat control body.")
    val callback = "$COMPOSER->${control.callback}"
    if (AccessFlags.STATIC.isSet(accessFlags) != (control.callback == "effect")) {
        throw PatchException("Hide inbox items: ${control.owner} changed its receiver.")
    }
    when (control.callback) {
        "icon", "effect" -> {
            requireLocals("Hide inbox items", 1)
            if (code.registerCount > 16) throw PatchException("Hide inbox items: chat control registers moved.")
            if (control.callback == "icon") {
                addInstructions(0, """
                    invoke-virtual {p0}, $ICON_BASE->$ICON_ROLE()Ljava/lang/String;
                    move-result-object v0
                    invoke-static {v0, p1}, $callback(Ljava/lang/String;Landroid/view/View;)V
                """)
            } else {
                addInstructions(0, """
                    instance-of v0, p1, LX/0aFu;
                    invoke-static {p0, v0}, $callback(Landroid/view/View;Z)V
                """)
            }
        }
        "reaction" -> {
            // The shorter constructor forwards to this one. Wait until super has initialized the view.
            val index = code.instructions.indexOfLast { it.opcode == Opcode.RETURN_VOID }
            if (index < 1) throw PatchException("Hide inbox items: the reaction tray constructor changed.")
            addInstruction(index, "invoke-static/range {p0 .. p0}, $callback(Landroid/view/View;)V")
        }
        else -> addInstruction(0, "invoke-static/range {p1 .. p1}, $callback(Landroid/view/View;)V")
    }
}
