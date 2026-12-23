/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.gesture

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patches.tiktok.shared.requireLocals
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

internal const val HOLD_MENU_EXTENSION = "Lapp/morphe/extension/tiktok/interaction/HoldMenu;"
private const val AWEME = "Lcom/ss/android/ugc/aweme/feed/model/Aweme;"

/** What TikTok hands the builder of a held video's menu: the page, its context, the video and the page's name. */
internal val HOLD_MENU_ARGUMENTS =
    listOf("Landroidx/fragment/app/Fragment;", "Landroid/content/Context;", AWEME, "Ljava/lang/String;")

/**
 * TikTok's service method that builds the menu a held video opens. It kept its name, and all it
 * does is ask the obfuscated builder the feed asks too, so the menu's own class is what that
 * builder gives back.
 */
internal object HoldMenuServiceFingerprint : Fingerprint(
    definingClass = "Lcom/ss/android/ugc/aweme/services/BusinessComponentServiceImpl;",
    name = "newOptionsDialog",
    returnType = "Landroid/app/Dialog;",
    parameters = HOLD_MENU_ARGUMENTS,
)

/** The class of the menu [HoldMenuServiceFingerprint]'s method gets from TikTok's builder. */
internal fun Method.holdMenuType(): String {
    val built = implementation?.instructions?.toList().orEmpty().filter { it.opcode == Opcode.INVOKE_STATIC }
        .mapNotNull { it.getReference<MethodReference>() }
        .filter { it.parameterTypes.map(CharSequence::toString) == HOLD_MENU_ARGUMENTS }
    return built.singleOrNull()?.returnType
        ?: throw PatchException("Long-press controls: $definingClass->$name asks ${built.size} menu builders, not one.")
}

/** The menu's own show(), which every page that opens it ends in. */
internal fun ClassDef.holdMenuShow(): Method =
    methods.singleOrNull { it.name == "show" && it.returnType == "V" && it.parameterTypes.isEmpty() && it.implementation != null }
        ?: throw PatchException("Long-press controls: the hold menu $type has no show() of its own.")

/**
 * Shows a held video's menu once (#782, #330). TikTok sends a hold out as an event and every
 * listener opens the menu, and the home page's listener is made again with the page's view while
 * only the newest one is ever taken off, so a hold there could open two menus on top of each
 * other. The extension turns the second down while the first is still up.
 */
internal fun MutableMethod.showHoldMenuOnce() {
    requireLocals("Long-press controls", 1)
    addInstructionsWithLabels(0, """
        invoke-static/range { p0 .. p0 }, $HOLD_MENU_EXTENSION->alreadyOpen(Landroid/app/Dialog;)Z
        move-result v0
        if-eqz v0, :show
        return-void
    """, ExternalLabel("show", getInstruction(0)))
}
