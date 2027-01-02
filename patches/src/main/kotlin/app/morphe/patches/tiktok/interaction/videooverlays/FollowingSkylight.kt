/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.videooverlays

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.addInstructions
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

internal const val SKYLIGHT_VIEW_MODEL = "Lcom/ss/android/ugc/aweme/base/vm/FeedSkylightContainerViewModel;"
private const val SKYLIGHT_CONTROLS = "Lapp/morphe/extension/tiktok/feed/FeedOverlayControls;"
internal const val SKYLIGHT_TOGGLE_LOG = "toggleSkylightListShowStatus: isShow: "

/**
 * The one place the Following tab's LIVE and stories row (TikTok's "skylight") opens or folds:
 * a static `(viewModel, isShow, enterMethod, needAnim, isRefresh, toggleCleanMode, String, mask)Z`
 * on the row's view model, called when the row's data arrives and from every swipe and clear
 * display toggle. The view model keeps its real name, the method is renamed on every build (Y23
 * on 47.5.3, H23 on 47.6.3, which also started returning a boolean, e53 on 47.7.2), and it logs its own isShow,
 * which nothing else in the class does.
 */
internal object FollowingSkylightToggleFingerprint : Fingerprint(
    definingClass = SKYLIGHT_VIEW_MODEL,
    returnType = "Z",
    parameters = listOf(SKYLIGHT_VIEW_MODEL, "Z", "Ljava/lang/String;", "Z", "Z", "Z", "Ljava/lang/String;", "I"),
    strings = listOf(SKYLIGHT_TOGGLE_LOG),
    custom = { method, _ -> isSkylightToggle(method) },
)

internal fun isSkylightToggle(method: Method): Boolean =
    AccessFlags.STATIC.isSet(method.accessFlags) && method.definingClass == SKYLIGHT_VIEW_MODEL &&
        method.returnType == "Z" && method.parameterTypes.map(CharSequence::toString) ==
        listOf(SKYLIGHT_VIEW_MODEL, "Z", "Ljava/lang/String;", "Z", "Z", "Z", "Ljava/lang/String;", "I")

/**
 * Hands the row, isShow (p1) and what asked for it (p2) to the Following row switches before the
 * toggle reads them. With `Hide the LIVE row on Following` on the row is always told to fold,
 * which is how TikTok leaves it when there is nothing to show, so no empty band stays behind, and
 * `Keep the story row closed on Following` tells it so only when TikTok opens it by itself (#732).
 * With both off isShow comes back as it went in. Straight-line on purpose: this runs on every
 * swipe (#264).
 */
internal fun MutableMethod.keepFollowingSkylightFolded(patch: String) {
    if (!AccessFlags.STATIC.isSet(accessFlags) ||
        parameterTypes.take(3).map(CharSequence::toString) != listOf(SKYLIGHT_VIEW_MODEL, "Z", "Ljava/lang/String;")
    ) {
        throw PatchException("$patch: $definingClass->$name no longer takes the row, isShow and how.")
    }
    addInstructions(
        0,
        """
            invoke-static {p0, p1, p2}, $SKYLIGHT_CONTROLS->skylightShown(Ljava/lang/Object;ZLjava/lang/String;)Z
            move-result p1
        """,
    )
}

/**
 * The row's own call that shows or hides the Stories button over it, `(show, animate)V`, which the
 * toggle makes when TikTok itself decides the row shouldn't open. Null when the toggle makes none
 * or more than one.
 */
internal fun skylightPillCall(toggle: Method): MethodReference? =
    toggle.implementation?.instructions
        ?.filter { it.opcode == Opcode.INVOKE_VIRTUAL }.orEmpty()
        .mapNotNull { it.getReference<MethodReference>() }
        .filter {
            it.definingClass == SKYLIGHT_VIEW_MODEL && it.returnType == "V" &&
                it.parameterTypes.map(CharSequence::toString) == listOf("Z", "Z")
        }
        .distinctBy { it.name }
        .singleOrNull()

/** Keeps the Stories button when TikTok hides it for an opening that was just refused (#732). */
internal fun MutableMethod.keepSkylightPill() = addInstructions(
    0,
    """
        invoke-static {p0, p1}, $SKYLIGHT_CONTROLS->skylightPillShown(Ljava/lang/Object;Z)Z
        move-result p1
    """,
)

/** Fills in the extension's call for showing that button: p1 is always 1 and p2 always 0. */
internal fun MutableMethod.callSkylightPill(pill: MethodReference) = addInstructions(
    0,
    """
        check-cast p0, $SKYLIGHT_VIEW_MODEL
        const/4 p1, 0x1
        const/4 p2, 0x0
        invoke-virtual {p0, p1, p2}, $SKYLIGHT_VIEW_MODEL->${pill.name}(ZZ)V
    """,
)
