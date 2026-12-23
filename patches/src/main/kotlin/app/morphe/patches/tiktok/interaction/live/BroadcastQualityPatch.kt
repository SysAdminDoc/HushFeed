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
private const val AUGUR = "Lcom/ss/lyrax/adaptive/strategy_center/augur"
internal const val AUGUR_PICTURE_COMMAND = "$AUGUR/command/AugurUpdateFpsResolutionCommand;"
internal const val AUGUR_SIMULCAST_COMMAND = "$AUGUR/command/AugurSimulcastCommand;"
internal const val AUGUR_GUEST_COMMAND = "$AUGUR/command/AugurUpdateLinkMicPerformanceParamsCommand;"
internal const val AUGUR_RESPONSE = "$AUGUR/AugurCommandResponse;"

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
 * Where the LIVE rule engine's commands run. Each has a name and a map of values, and the ones
 * named here carry a new picture size and frame rate. The last two run with guests in the LIVE.
 */
internal object BroadcastCommandFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("L", HASH_MAP, HASH_MAP, STRING),
    strings = listOf(
        "updateFPSAndResolution", "updateGameFPSAndResolution", "updateDualDeviceFPSAndResolution",
        "updateSimulcast", "updateLinkMicPerformanceParams",
    ),
)

/**
 * The newer rule engine's picture commands, the last two for a LIVE with guests. TikTok's servers
 * say which engine a LIVE gets, and these never reach the one above. The commands' own classes and
 * their fields keep their names.
 */
internal object AugurPictureFingerprint : Fingerprint(
    name = "updateFPSAndResolution",
    returnType = AUGUR_RESPONSE,
    parameters = listOf(AUGUR_PICTURE_COMMAND),
    custom = { method, _ -> method.implementation != null },
)

internal object AugurGamePictureFingerprint : Fingerprint(
    name = "updateGameFPSAndResolution",
    returnType = AUGUR_RESPONSE,
    parameters = listOf(AUGUR_PICTURE_COMMAND),
    custom = { method, _ -> method.implementation != null },
)

internal object AugurSimulcastFingerprint : Fingerprint(
    name = "updateSimulcast",
    returnType = AUGUR_RESPONSE,
    parameters = listOf(AUGUR_SIMULCAST_COMMAND),
    custom = { method, _ -> method.implementation != null },
)

internal object AugurGuestPictureFingerprint : Fingerprint(
    name = "updateLinkMicPerformanceParams",
    returnType = AUGUR_RESPONSE,
    parameters = listOf(AUGUR_GUEST_COMMAND),
    custom = { method, _ -> method.implementation != null },
)

/**
 * Where each of those keeps its picture's width, height and frame rate, and the size of the step
 * next to it: the camera's, or for the guests' command the encoder's.
 */
internal val AUGUR_PICTURE_FIELDS = mapOf(
    AUGUR_PICTURE_COMMAND to listOf("width", "height", "fps", "capWidth", "capHeight"),
    AUGUR_SIMULCAST_COMMAND to listOf("effectWidth", "effectHeight", "effectFps", "cameraWidth", "cameraHeight"),
    AUGUR_GUEST_COMMAND to listOf("effectWidth", "effectHeight", "fps", "encodeWidth", "encodeHeight"),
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

/**
 * Asks the extension about the newer engine's command first. One that lowers the picture gets the
 * blank response TikTok gives a command nothing was there to run.
 */
internal fun MutableMethod.turnDownAugurPicture() {
    requireLocals(PATCH, 5)
    val command = parameterTypes.single().toString()
    val (width, height, frames, otherWidth, otherHeight) = AUGUR_PICTURE_FIELDS.getValue(command)
    addInstructionsWithLabels(
        0,
        """
            move-object/from16 v0, p1
            iget v1, v0, $command->$width:I
            iget v2, v0, $command->$height:I
            iget v3, v0, $command->$frames:I
            iget v4, v0, $command->$otherWidth:I
            iget v0, v0, $command->$otherHeight:I
            invoke-static { v1, v2, v3, v4, v0 }, $BROADCAST_QUALITY->lowers(IIIII)Z
            move-result v0
            if-eqz v0, :run
            new-instance v0, $AUGUR_RESPONSE
            invoke-direct { v0 }, $AUGUR_RESPONSE-><init>()V
            return-object v0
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
        AugurPictureFingerprint.method.turnDownAugurPicture()
        AugurGamePictureFingerprint.method.turnDownAugurPicture()
        AugurSimulcastFingerprint.method.turnDownAugurPicture()
        AugurGuestPictureFingerprint.method.turnDownAugurPicture()
        BroadcastBitrateFingerprint.method.holdBitrateRange()

        SettingsStatusLoadFingerprint.method.addInstruction(
            0,
            "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableBroadcastQuality()V",
        )
    }
}
