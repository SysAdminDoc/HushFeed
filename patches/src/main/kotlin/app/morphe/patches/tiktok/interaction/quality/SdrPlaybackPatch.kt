/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.quality

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.packageMetadata
import app.morphe.patches.tiktok.misc.theme.declaredVersions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patches.tiktok.misc.settings.configurableBytecodePatch as bytecodePatch
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.interaction.gesture.playerLayerPatch
import app.morphe.patches.tiktok.misc.absettings.hookAppAbIntBoundary
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import app.morphe.patches.tiktok.misc.settings.SettingsStatusLoadFingerprint
import app.morphe.patches.tiktok.misc.settings.settingsPatch
import app.morphe.util.addInstruction
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsAtControlFlowLabel
import app.morphe.util.findInstructionIndicesReversedOrThrow
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction

private const val SDR = "Lapp/morphe/extension/tiktok/playback/SdrPlayback;"
private const val PLAYER_MODELS = "Lcom/ss/android/ugc/playerkit/simapicommon/model/"

/**
 * TikTok's own answer to "turn HDR off": the accessibility switch keva_is_hdr_off, read only while
 * its experiment is on. The player keeps the SDR gears when this says yes.
 */
internal object ForceHdrOffFingerprint : Fingerprint(
    definingClass = "Lcom/ss/android/ugc/aweme/video/simplayer/PlayerConfigImpl;",
    name = "isForceHdrOff",
    parameters = emptyList(),
    returnType = "Z",
)

/** The one door into the gear list the player kit's SimVideo carries. */
internal object SimVideoSetBitRateFingerprint : Fingerprint(
    definingClass = "${PLAYER_MODELS}SimVideo;",
    name = "setBitRate",
    parameters = listOf("Ljava/util/List;"),
    returnType = "V",
)

/** The one door into the gear list the player's bitrate selectors choose from. */
internal object SimVideoUrlModelSetBitRateFingerprint : Fingerprint(
    definingClass = "${PLAYER_MODELS}SimVideoUrlModel;",
    name = "setBitRate",
    parameters = listOf("Ljava/util/List;"),
    returnType = "V",
)

/**
 * The doors into the adaptive (DASH) models the native engine reads whole and switches gears
 * inside, HDR entries included (#575): two on the player's url model, two on its video.
 */
internal class AdaptiveModelSetterFingerprint(owner: String, setter: String, type: String) : Fingerprint(
    definingClass = "$PLAYER_MODELS$owner;",
    name = setter,
    parameters = listOf(type),
    returnType = "V",
)

internal val adaptiveModelSetters = listOf(
    AdaptiveModelSetterFingerprint("SimVideoUrlModel", "setDashVideoModelMap", "Ljava/util/Map;"),
    AdaptiveModelSetterFingerprint("SimVideoUrlModel", "setDashVideoModelStr", "Ljava/lang/String;"),
    AdaptiveModelSetterFingerprint("SimVideo", "setVideoModelMap", "Ljava/util/Map;"),
    AdaptiveModelSetterFingerprint("SimVideo", "setVideoModelStr", "Ljava/lang/String;"),
)

@Suppress("unused")
val sdrPlaybackPatch = bytecodePatch(
    name = "Play SDR instead of HDR",
    description = "Plays the normal version of HDR videos, so your screen doesn't suddenly " +
        "jump to full brightness. Starts off. Turn it on in Hushfeed settings > Playback.",
    default = true,
) {
    category("Playback")
    compatibleWith(*AppCompatibilities.tiktok())
    // Player layers hands each layer the player hangs to SdrPlayback.holdLayer (#575).
    dependsOn(settingsPatch, sharedExtensionPatch, playerLayerPatch)
    execute {
        val declared = packageMetadata.versionName in declaredVersions()
        val textures = videoTextures.mapNotNull { if (declared) it.method else it.methodOrNull }
        ForceHdrOffFingerprint.method.apply {
            findInstructionIndicesReversedOrThrow { opcode == Opcode.RETURN }.forEach { index ->
                val register = getInstruction<OneRegisterInstruction>(index).registerA
                addInstructionsAtControlFlowLabel(index, """
                    invoke-static/range { v$register .. v$register }, $SDR->forceHdrOff(Z)Z
                    move-result v$register
                """)
            }
        }
        // TikTok's own SDR filter only runs while its experiment is on, so the gear lists are
        // filtered here too. Playback quality's hooks on the same setters drop HDR gears first
        // when the switch is on, so the two agree whichever runs first.
        mapOf(
            SimVideoSetBitRateFingerprint to "filterPlayerVideoGears",
            SimVideoUrlModelSetBitRateFingerprint to "filterPlayerUrlModelGears",
        ).forEach { (fingerprint, callback) ->
            fingerprint.method.addInstructions(0, """
                invoke-static/range { p1 .. p1 }, $SDR->$callback(Ljava/util/List;)Ljava/util/List;
                move-result-object p1
            """)
        }
        // An adaptive video's gear list is empty and the engine picks out of the model instead,
        // so each model loses its HDR entries on the way in too.
        adaptiveModelSetters.forEach { fingerprint ->
            val type = fingerprint.method.parameterTypes.single().toString()
            val callback = if (type == "Ljava/util/Map;") "filterModelMap" else "filterModelJson"
            fingerprint.method.addInstructions(0, """
                invoke-static/range { p1 .. p1 }, $SDR->$callback($type)$type
                move-result-object p1
            """)
        }
        // A stream with no HDR mark (Dolby Vision, HDR10+) can't be told from an SDR one, and the
        // player layer hook's headroom doesn't reach the child layer its frames are queued on. So
        // the App AB ints that pick the player's view are answered for a TextureView, which the
        // window draws and Android 13 and later tone map to SDR (#575). The decoder stays as
        // TikTok sets it up: asking it for SDR output broke the picture on some phones (#624, #633).
        hookAppAbIntBoundary(SDR, "videoSurfaceGate")
        if (textures.size == videoTextures.size) {
            textures.forEach { it.bindVideoTexture() }
            SettingsStatusLoadFingerprint.method.addInstruction(0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableVideoGrayscale()V")
        }
        SettingsStatusLoadFingerprint.method.addInstruction(0,
            "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableSdrPlayback()V")
    }
}
