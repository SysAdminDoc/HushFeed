/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.patches.tiktok.interaction.feedbookmark

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.addInstruction
import app.morphe.util.addInstructionsAtControlFlowLabel
import app.morphe.util.findInstructionIndicesReversedOrThrow
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patches.tiktok.misc.settings.configurableBytecodePatch as bytecodePatch
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import app.morphe.patches.tiktok.misc.settings.SettingsStatusLoadFingerprint
import app.morphe.patches.tiktok.misc.settings.settingsPatch
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val VIDEO_FAVORITE_ASSEM_DESCRIPTOR =
    "Lcom/ss/android/ugc/aweme/feed/favorite/VideoFavoriteAssem;"
private const val FEATURE_CONTROLS_DESCRIPTOR =
    "Lapp/morphe/extension/tiktok/featurecontrols/FeatureControls;"

private fun Instruction.showsFavoriteRoot() =
    opcode == Opcode.INVOKE_STATIC && getReference<MethodReference>()?.let {
        it.parameterTypes.map(CharSequence::toString) == listOf("I", "Landroid/widget/LinearLayout;") &&
            it.returnType == "V"
    } == true

internal object FeedFavoriteStateFingerprint : Fingerprint(
    definingClass = VIDEO_FAVORITE_ASSEM_DESCRIPTOR,
    returnType = "V",
    strings = listOf("VideoFavoriteAssem showFavoriteState "),
    custom = { method, _ ->
        method.parameterTypes.size == 1 &&
            (method.implementation?.instructions?.count { it.showsFavoriteRoot() } ?: 0) in 1..2
    },
)

@Suppress("unused")
val hideFeedSaveButtonPatch = bytecodePatch(
    name = "Hide feed save button",
    description = "Removes the Favorites button from the right side of the feed, for a cleaner " +
        "screen. Starts off. Turn it on in Hushfeed settings > Feed screen.",
    default = true,
) {
    category("Feed")
    dependsOn(settingsPatch, sharedExtensionPatch)
    compatibleWith(*AppCompatibilities.tiktok())

    execute {
        SettingsStatusLoadFingerprint.method.addInstruction(
            0,
            "invoke-static {}, " +
                "Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableHideFeedSaveButton()V",
        )

        FeedFavoriteStateFingerprint.method.hideFeedSaveButton()
    }
}

/** 48.4.2 can draw from cached views or look them up again. Both paths show the same root. */
internal fun MutableMethod.hideFeedSaveButton() {
    findInstructionIndicesReversedOrThrow { showsFavoriteRoot() }.forEach { index ->
        val visibility = getInstruction<FiveRegisterInstruction>(index).registerC
        addInstructionsAtControlFlowLabel(
            index,
            """
                invoke-static {v$visibility}, $FEATURE_CONTROLS_DESCRIPTOR->hideFeedSaveButtonVisibility(I)I
                move-result v$visibility
            """,
        )
    }
}
