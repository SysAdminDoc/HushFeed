/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.patches.tiktok.interaction.quality

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.packageMetadata
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.addInstruction
import app.morphe.util.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patches.tiktok.misc.settings.configurableBytecodePatch as bytecodePatch
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import app.morphe.patches.tiktok.misc.settings.SettingsStatusLoadFingerprint
import app.morphe.patches.tiktok.misc.settings.isTikTokLite
import app.morphe.patches.tiktok.misc.settings.settingsPatch
import app.morphe.util.addInstructionsAtControlFlowLabel
import app.morphe.util.findInstructionIndicesReversedOrThrow
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

private const val EXTENSION = "Lapp/morphe/extension/tiktok/playback/PlaybackQuality;"
private const val LIST = "Ljava/util/List;"
private const val STRING = "Ljava/lang/String;"
private const val PLAYER_MODEL = "Lcom/ss/android/ugc/playerkit/simapicommon/model/"
internal const val LITE_SIM_VIDEO = "${PLAYER_MODEL}SimVideo;"
internal const val LITE_SIM_VIDEO_URL_MODEL = "${PLAYER_MODEL}SimVideoUrlModel;"

internal class QualityGetter(owner: String, getter: String, result: String) : Fingerprint(
    definingClass = "Lcom/ss/android/ugc/aweme/feed/model/$owner;",
    name = getter, parameters = emptyList(), returnType = result,
)

/** One feed model getter whose answer goes through an extension callback of the same type. */
internal data class GearGetter(val owner: String, val getter: String, val type: String, val callback: String) {
    val fingerprint get() = QualityGetter(owner, getter, type)
}

/**
 * The feed model getters TikTok Lite (#860) still has by name. Lite has no model map or model
 * object getters, and no setVideoModelObject, so those stay TikTok's.
 */
internal val LITE_GEAR_GETTERS = listOf(
    GearGetter("Video", "getBitRate", LIST, "filterVideoGears"),
    GearGetter("Video", "getVideoModelStr", STRING, "filterVideoModelJson"),
    GearGetter("VideoUrlModel", "getBitRate", LIST, "filterDashGears"),
    GearGetter("VideoUrlModel", "getDashVideoModelStr", STRING, "filterDashVideoModelJson"),
)

/**
 * TikTok Lite's SimVideoUrlModel.setBitRate under R8's name (#860): the model's one (List)V
 * method, which stores the list in `bitRate` before anything else. It's the same door into the
 * player's gear list as TikTok's named setter, and every converter goes through it.
 */
internal object LiteUrlModelGearSetterFingerprint : Fingerprint(
    definingClass = LITE_SIM_VIDEO_URL_MODEL,
    returnType = "V",
    parameters = listOf(LIST),
    custom = { method, _ ->
        val first = method.implementation?.instructions?.firstOrNull()
        val field = (first as? ReferenceInstruction)?.reference as? FieldReference
        first?.opcode == Opcode.IPUT_OBJECT && field?.definingClass == LITE_SIM_VIDEO_URL_MODEL &&
            field.name == "bitRate" && field.type == LIST
    },
)

/**
 * TikTok Lite's SimVideo has no gear setter: its converters write `bitRate` straight. The player
 * reads it back through this getter (R8 named) when it prepares a video, so the getter's answer
 * is filtered the way TikTok's setter's argument is.
 */
internal object LiteSimVideoGearGetterFingerprint : Fingerprint(
    definingClass = LITE_SIM_VIDEO,
    returnType = LIST,
    parameters = emptyList(),
    filters = listOf(fieldAccess(definingClass = LITE_SIM_VIDEO, name = "bitRate", type = LIST, opcode = Opcode.IGET_OBJECT)),
)

internal object ColdStartDecodeFingerprint : Fingerprint(
    name = "updateDecodeTypeWhenPlay",
    returnType = "V",
    strings = listOf("play index:%s, forceSoftDecodeNum:%s, needUpdate:%s"),
)

/** TikTok Lite's copy of the startup decode check (#860), which R8 renamed. */
internal object LiteColdStartDecodeFingerprint : Fingerprint(
    returnType = "V",
    strings = listOf("play index:%s, forceSoftDecodeNum:%s, needUpdate:%s"),
)

private const val SOFTWARE_FOR_EVERYTHING = "player_global_force_soft_decode"

/** The two numbers TikTok's server sends for the decoder, by format, and the callback each goes through. */
private val DECODER_PICKS = mapOf("bytevc1DecodeType" to "hevcDecoder", "h264DecodeType" to "avcDecoder")

/**
 * Where TikTok's player options are filled in, on TikTok and on Lite alike. Option 17 is the
 * decoder for ByteVC1 (TikTok's HEVC) and 16 the one for H.264, and the player reads both back
 * for every video. They come from a list of old phones in the app, and for every other phone from
 * the server's PlayerTypeAbConfig, unless the server asks for software on everything first.
 */
internal object PlayerDecoderFingerprint : Fingerprint(
    strings = listOf(SOFTWARE_FOR_EVERYTHING, "player_enable_hw_dec_fix_list_decode"),
    custom = { method, _ -> method.implementation?.instructions?.any { it.decoderPick() != null } == true },
)

/** The callback for the server's decoder number this instruction reads, or null for anything else. */
private fun Instruction.decoderPick(): String? {
    if (opcode != Opcode.IGET) return null
    val field = (this as ReferenceInstruction).reference as FieldReference
    return DECODER_PICKS[field.name].takeIf { field.definingClass.endsWith("/PlayerTypeAbConfig;") }
}

/** TikTok writes the spare zero between the count and the comparison as const/4. */
internal val STARTUP_DECODE_FILLERS = setOf(Opcode.CONST_4)

/** TikTok Lite writes it as const/16, into a register above v15. */
internal val LITE_STARTUP_DECODE_FILLERS = setOf(Opcode.CONST_4, Opcode.CONST_16)

/** Each object the getter returns goes through [callback], which takes and gives back [type]. */
internal fun MutableMethod.filterEachReturn(type: String, callback: String) {
    findInstructionIndicesReversedOrThrow { opcode == Opcode.RETURN_OBJECT }.forEach { index ->
        val register = getInstruction<OneRegisterInstruction>(index).registerA
        addInstructionsAtControlFlowLabel(index, """
            invoke-static/range { v$register .. v$register }, $EXTENSION->$callback($type)$type
            move-result-object v$register
        """)
    }
}

/** The setter's list goes through [callback] before the setter does anything with it. */
internal fun MutableMethod.filterSetterList(callback: String) = addInstructions(0, """
    invoke-static/range { p1 .. p1 }, $EXTENSION->$callback($LIST)$LIST
    move-result-object p1
""")

/**
 * The first comparison checks play index >= cold_start_force_soft_decode_num_tt. The same
 * count is read again for logging. Only change what the comparison sees, leaving the player's
 * codec checks and playback fallback alone.
 */
internal fun MutableMethod.hookStartupDecode(fillers: Set<Opcode> = STARTUP_DECODE_FILLERS) {
    val code = implementation!!.instructions.toList()
    val index = code.indices.singleOrNull { i ->
        if (i < 3 || code[i].opcode != Opcode.IF_GE || code[i - 1].opcode !in fillers ||
            code[i - 2].opcode != Opcode.MOVE_RESULT) return@singleOrNull false
        val comparison = code[i] as TwoRegisterInstruction
        val number = (code[i - 3] as? ReferenceInstruction)?.reference as? MethodReference
        number?.definingClass == "Ljava/lang/Number;" && number.name == "intValue" &&
            (code[i - 2] as OneRegisterInstruction).registerA == comparison.registerB &&
            (code[i - 1] as OneRegisterInstruction).registerA != comparison.registerB
    } ?: throw PatchException("Playback quality: the startup software decoder comparison moved.")
    val comparison = code[index] as TwoRegisterInstruction
    val play = comparison.registerA
    val limit = comparison.registerB
    addInstructionsAtControlFlowLabel(index, """
        invoke-static {v$play, v$limit}, $EXTENSION->startupSoftwareLimit(II)I
        move-result v$limit
    """)
}

/**
 * Both decoder numbers, and the switch that skips them, go through the extension on their way to
 * the player. Lite first copies the server's answer into a second config, and those reads stay.
 */
internal fun MutableMethod.hookDecoderPicks() {
    val code = implementation!!.instructions.toList()
    val everything = code.indices.singleOrNull { i ->
        ((code[i] as? ReferenceInstruction)?.reference as? StringReference)?.string == SOFTWARE_FOR_EVERYTHING
    }?.let { it + 2 }?.takeIf { code[it].opcode == Opcode.MOVE_RESULT }
        ?: throw PatchException("Playback quality: TikTok's software for every video switch moved.")
    val picks = code.indices.mapNotNull { i ->
        code[i].decoderPick()?.takeIf { code[i + 1].opcode != Opcode.IPUT }?.let { i to it }
    }
    val missing = DECODER_PICKS.values - picks.map { it.second }.toSet()
    if (missing.isNotEmpty()) throw PatchException("Playback quality: the player no longer reads $missing.")
    (picks + (everything to "softwareForEverything")).sortedByDescending { it.first }.forEach { (index, callback) ->
        val instruction = code[index]
        val register = (instruction as? TwoRegisterInstruction)?.registerA
            ?: (instruction as OneRegisterInstruction).registerA
        addInstructions(index + 1, """
            invoke-static/range { v$register .. v$register }, $EXTENSION->$callback(I)I
            move-result v$register
        """)
    }
}

@Suppress("unused")
val playbackQualityPatch = bytecodePatch(
    name = "Playback quality",
    description = "Lets you choose the video quality, like highest, lowest or 720p, and set a " +
        "lower quality for mobile data to use less data. Starts off. Pick a quality in Hushfeed " +
        "settings > Playback.",
) {
    category("Playback")
    compatibleWith(*AppCompatibilities.tiktokAndLite())
    dependsOn(settingsPatch, sharedExtensionPatch)
    execute {
        if (isTikTokLite(packageMetadata.packageName)) {
            // TikTok Lite (#860): the same callbacks on the getters Lite has by name, and on the
            // player kit's two gear lists under R8's names.
            LITE_GEAR_GETTERS.forEach { it.fingerprint.method.filterEachReturn(it.type, it.callback) }
            LiteUrlModelGearSetterFingerprint.method.filterSetterList("filterPlayerUrlModelGears")
            LiteSimVideoGearGetterFingerprint.method.filterEachReturn(LIST, "filterPlayerVideoGears")
            LiteColdStartDecodeFingerprint.method.hookStartupDecode(LITE_STARTUP_DECODE_FILLERS)
            PlayerDecoderFingerprint.method.hookDecoderPicks()
            hookLiteCommentWarmUp()
            SettingsStatusLoadFingerprint.method.addInstruction(0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enablePlaybackQuality()V")
            return@execute
        }
        listOf("Video", "VideoUrlModel").forEach { owner ->
            val prefix = if (owner == "Video") "getVideoModel" else "getDashVideoModel"
            // Each getter has its own entry point so Hook status can name the one that handed
            // back a string or a list no gear can be chosen out of. A single shared callback
            // could only say that some getter did.
            val json = if (owner == "Video") "filterVideoModelJson" else "filterDashVideoModelJson"
            val gears = if (owner == "Video") "filterVideoGears" else "filterDashGears"
            listOf(
                Triple("getBitRate", "Ljava/util/List;", gears),
                Triple(prefix + "Str", "Ljava/lang/String;", json),
                Triple(prefix + "Map", "Ljava/util/Map;", "filterMap"),
            ).plus(if (owner == "Video") listOf(Triple("getVideoModelObject", "Ljava/lang/Object;", "cacheModel")) else emptyList())
                .forEach { (getter, type, callback) ->
                QualityGetter(owner, getter, type).method.filterEachReturn(type, callback)
            }
        }
        // The player never reads those getters. All four converters that build the player kit's
        // SimVideo and SimVideoUrlModel copy getRawBitRate, the list left whole below for downloads
        // and native DASH reconstruction, and the player's bitrate selectors choose out of what
        // the setter stored. So the gear picked above was reported and never played (issue #3).
        // The setter is the one door into the player's list whichever converter came through it,
        // and it carries this name and shape on all four retained builds.
        mapOf("SimVideo" to "filterPlayerVideoGears", "SimVideoUrlModel" to "filterPlayerUrlModelGears")
            .forEach { (owner, callback) ->
                Fingerprint(
                    definingClass = "$PLAYER_MODEL$owner;",
                    name = "setBitRate", parameters = listOf(LIST), returnType = "V",
                ).method.filterSetterList(callback)
            }
        // Keep raw gears intact so the native JSON/map cache and downloads retain every variant.
        Fingerprint(
            definingClass = "Lcom/ss/android/ugc/aweme/feed/model/Video;", name = "setVideoModelObject",
            parameters = listOf("Ljava/lang/Object;"), returnType = "V",
        ).method.addInstructions(0, """
            invoke-static/range { p1 .. p1 }, $EXTENSION->cacheModel(Ljava/lang/Object;)Ljava/lang/Object;
            move-result-object p1
        """)
        ColdStartDecodeFingerprint.method.hookStartupDecode()
        PlayerDecoderFingerprint.method.hookDecoderPicks()
        SettingsStatusLoadFingerprint.method.addInstruction(0,
            "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enablePlaybackQuality()V")
    }
}
