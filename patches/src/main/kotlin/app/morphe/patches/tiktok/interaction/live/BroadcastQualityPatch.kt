/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.live

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import app.morphe.patches.tiktok.misc.settings.SettingsStatusLoadFingerprint
import app.morphe.patches.tiktok.misc.settings.configurableBytecodePatch as bytecodePatch
import app.morphe.patches.tiktok.misc.settings.settingsPatch
import app.morphe.patches.tiktok.shared.requireLocals
import app.morphe.util.addInstruction
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsAtControlFlowLabel
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.getReference
import app.morphe.util.implementationOrPatchException
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private const val PATCH = "Keep your LIVE's quality up"
internal const val BROADCAST_QUALITY = "Lapp/morphe/extension/tiktok/live/BroadcastQuality;"
private const val STRING = "Ljava/lang/String;"
private const val HASH_MAP = "Ljava/util/HashMap;"

/**
 * The LIVE stream's builder taking the server's encoder settings, one JSON text whose PushBase part
 * holds the picture's size, its frame rate and the bitrate with its lowest and highest values.
 * TikTok's own LIVE test settings rewrite the same keys in the same text on their way here.
 */
internal object BroadcastSettingsFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf(STRING),
    strings = listOf("mixOnClient", "Don't have a mixOnClient params"),
)

/**
 * Where the LIVE rule engine's commands run. Each has a name and a map of values, and the three
 * named here carry a new picture size and frame rate.
 */
internal object BroadcastCommandFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("L", HASH_MAP, HASH_MAP, STRING),
    strings = listOf("updateFPSAndResolution", "updateGameFPSAndResolution", "updateDualDeviceFPSAndResolution"),
)

/**
 * The bitrate range the encoder is moved to while a LIVE runs, as starting, lowest and highest, or
 * null when it's to stay as it is. Guests, the picture's size and the start settings each ask for a
 * range of their own, and this picks one.
 */
internal object BroadcastBitrateFingerprint : Fingerprint(
    returnType = "[I",
    parameters = listOf(),
    strings = listOf("getBitrateRangeForUpdate"),
)

/** Hands the start settings to the extension before the builder reads them. */
internal fun MutableMethod.holdStartSettings() {
    addInstructions(
        0,
        """
            invoke-static/range { p1 .. p1 }, $BROADCAST_QUALITY->settings($STRING)$STRING
            move-result-object p1
        """,
    )
}

/** Asks the extension about each command first, and leaves one that lowers the picture undone. */
internal fun MutableMethod.turnDownLowerPicture() {
    requireLocals(PATCH, 1)
    val command = parameterTypes.first().toString()
    val getter = implementationOrPatchException(PATCH).instructions.first().getReference<MethodReference>()
        ?.takeIf { it.definingClass == command && it.returnType == STRING && it.parameterTypes.isEmpty() }
        ?: throw PatchException("$PATCH: $definingClass->$name no longer starts by reading its command's name.")
    addInstructionsWithLabels(
        0,
        """
            invoke-virtual/range { p1 .. p1 }, $getter
            move-result-object v0
            invoke-static { v0, p2 }, $BROADCAST_QUALITY->lowers(${STRING}Ljava/util/Map;)Z
            move-result v0
            if-eqz v0, :run
            return-void
        """,
        ExternalLabel("run", getInstruction(0)),
    )
}

/** Hands the finished range to the extension right before it goes back to the encoder. */
internal fun MutableMethod.holdBitrateRange() {
    val code = implementationOrPatchException(PATCH).instructions.toList()
    val made = code.indices.filter {
        code[it].opcode == Opcode.NEW_ARRAY && code[it].getReference<TypeReference>()?.type == "[I"
    }.singleOrNull() ?: throw PatchException("$PATCH: $definingClass->$name no longer makes one bitrate range.")
    val range = (code[made] as OneRegisterInstruction).registerA
    val back = (made until code.size).firstOrNull { code[it].opcode == Opcode.RETURN_OBJECT }
        ?.takeIf { (code[it] as OneRegisterInstruction).registerA == range }
        ?: throw PatchException("$PATCH: $definingClass->$name no longer returns the bitrate range it makes.")
    addInstructionsAtControlFlowLabel(back, "invoke-static/range { v$range .. v$range }, $BROADCAST_QUALITY->hold([I)V")
}

@Suppress("unused")
val broadcastQualityPatch = bytecodePatch(
    name = "Keep your LIVE's quality up",
    description = "Keeps a LIVE you broadcast from your phone at the quality it started with. TikTok makes the " +
        "picture smaller or rougher when your upload slows down or your phone works too hard. Needs a fast, " +
        "steady upload. Starts off. Turn it on in Hushfeed settings > App.",
) {
    category("Interface")
    dependsOn(settingsPatch, sharedExtensionPatch)

    compatibleWith(*AppCompatibilities.tiktok())

    execute {
        BroadcastSettingsFingerprint.method.holdStartSettings()
        BroadcastCommandFingerprint.method.turnDownLowerPicture()
        BroadcastBitrateFingerprint.method.holdBitrateRange()

        SettingsStatusLoadFingerprint.method.addInstruction(
            0,
            "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableBroadcastQuality()V",
        )
    }
}
