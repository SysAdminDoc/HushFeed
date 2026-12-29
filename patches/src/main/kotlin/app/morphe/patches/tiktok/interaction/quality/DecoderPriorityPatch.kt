/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.quality

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import app.morphe.patches.tiktok.misc.settings.SettingsStatusLoadFingerprint
import app.morphe.patches.tiktok.misc.settings.configurableBytecodePatch as bytecodePatch
import app.morphe.patches.tiktok.misc.settings.settingsPatch
import app.morphe.util.addInstruction
import app.morphe.util.addInstructionsAtControlFlowLabel
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

private const val DECODER_PRIORITY = "Lapp/morphe/extension/tiktok/playback/DecoderPriority;"

/** TikTok's Java wrapper around Android's decoder. The native player sets up video and sound here. */
internal object ConfigureDecoderFingerprint : Fingerprint(
    definingClass = "Lcom/ss/ttm/player/AJMediaCodec;",
    name = "configure",
    returnType = "I",
    strings = listOf("priority"),
)

/**
 * TikTok sets the priority only when a player option asks for it. The call goes right after that
 * branch, where both paths meet, so a format without a priority gets one too.
 */
internal fun MutableMethod.hookDecoderPriority() {
    val code = implementation!!.instructions.toList()
    // A plain invoke only: its object register fits the one-register call below, and a range
    // form would otherwise end in a cast failure instead of this message.
    val index = code.indices.singleOrNull { i ->
        i > 0 && code[i - 1].getReference<StringReference>()?.string == "priority" &&
            code[i] is FiveRegisterInstruction &&
            code[i].getReference<MethodReference>()?.toString() ==
            "Landroid/media/MediaFormat;->setInteger(Ljava/lang/String;I)V"
    } ?: throw PatchException("Decode videos at low priority: the video decoder's priority moved.")
    val format = (code[index] as FiveRegisterInstruction).registerC
    addInstructionsAtControlFlowLabel(index + 1, """
        invoke-static { v$format }, $DECODER_PRIORITY->setDecoderPriority(Landroid/media/MediaFormat;)V
    """)
}

@Suppress("unused")
val decoderPriorityPatch = bytecodePatch(
    name = "Decode videos at low priority",
    description = "Opens your phone's video decoder without real-time priority. Try it if videos " +
        "keep freezing for a moment on a phone with a new Snapdragon chip. Starts off. Turn it on " +
        "in Hushfeed settings > Playback.",
) {
    category("Playback")
    compatibleWith(*AppCompatibilities.tiktok())
    dependsOn(settingsPatch, sharedExtensionPatch)
    execute {
        ConfigureDecoderFingerprint.method.hookDecoderPriority()
        SettingsStatusLoadFingerprint.method.addInstruction(0,
            "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableDecoderPriority()V")
    }
}
