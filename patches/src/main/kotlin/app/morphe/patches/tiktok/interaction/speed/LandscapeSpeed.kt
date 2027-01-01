/*
 * Copyright 2027 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.speed

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patches.tiktok.misc.optimizer.isBranchTarget
import app.morphe.util.addInstruction
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.getReference
import app.morphe.util.implementationOrPatchException
import app.morphe.util.singleOrPatchException
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val SPEEDS = "Lapp/morphe/extension/tiktok/speed/PlaybackSpeedPatch;"
private const val VIDEO = "Lcom/ss/android/ugc/aweme/feed/model/Aweme;"
private const val TEXT = "Ljava/lang/String;"
private const val LANDSCAPE = "Lcom/ss/android/ugc/aweme/feed/landscape/"
internal const val LANDSCAPE_PLAYER = "${LANDSCAPE}component/LandscapeFeedPlayerComponent;"

/**
 * The landscape player has its own speed menu (#732), which sets the player's speed itself and never
 * reaches [PlaybackSpeedSelectionBoundaryFingerprint]. What it does pass through is this report,
 * with the video, the source and the speed picked. A hold there reports as well, under another source.
 */
internal object LandscapeSpeedReportFingerprint : Fingerprint(
    returnType = "V",
    strings = listOf("change_video_speed", "prev_speed_mode", "speedup_duration"),
    custom = { method, _ ->
        AccessFlags.STATIC.isSet(method.accessFlags) &&
            method.parameterTypes.take(5).map(CharSequence::toString) == listOf(VIDEO, TEXT, TEXT, "F", "F")
    },
)

/** The landscape speed menu opening. */
internal object LandscapeSpeedMenuFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf(),
    strings = listOf("click_landscape_screen_button", "click_video_speed"),
    custom = { _, classDef -> classDef.type.startsWith(LANDSCAPE) },
)

/** What the menu is marked with as it opens: its list of speeds, its marker and the player's own speed. */
internal class LandscapeSpeedMark(
    private val menu: Method,
    private val speeds: String,
    private val mark: String,
    private val player: MethodReference,
    private val speed: MethodReference,
) {
    /**
     * TikTok marks 1x on every new video and ignores a tap on the marked row, so a video playing at
     * a kept speed could never be put back to 1x there.
     */
    fun install(into: MutableMethod) = into.addInstructionsWithLabels(
        0,
        """
            invoke-static {}, $player
            move-result-object v0
            invoke-interface {v0}, $speed
            move-result v0
            sget-object v1, $speeds
            invoke-static {v1, v0}, $SPEEDS->landscapeMenuRow(Ljava/lang/Object;F)I
            move-result v0
            if-ltz v0, :opens
            invoke-virtual {p0, v0}, $mark
        """,
        ExternalLabel("opens", into.getInstruction(0)),
    )

    init {
        val code = menu.implementationOrPatchException("Playback speed")
        // At the top every local is free: two below the menu itself.
        if (code.registerCount !in 3..16 || AccessFlags.STATIC.isSet(menu.accessFlags) || menu.isBranchTarget(0)) {
            throw PatchException("Playback speed: the landscape speed menu's opening has no room for the mark.")
        }
    }
}

/** [player] is the landscape player component, whose speed setter reads the old speed first. */
internal fun landscapeSpeedMark(owner: ClassDef, menu: Method, player: ClassDef): LandscapeSpeedMark {
    val speeds = owner.fields.filter { AccessFlags.STATIC.isSet(it.accessFlags) && it.type == "Ljava/util/List;" }
        .singleOrPatchException("Playback speed: the landscape menu's speeds")
    val mark = owner.methods.filter {
        it.returnType == "V" && it.parameterTypes.map(CharSequence::toString) == listOf("I") &&
            !AccessFlags.STATIC.isSet(it.accessFlags) && !AccessFlags.PRIVATE.isSet(it.accessFlags)
    }.singleOrPatchException("Playback speed: the landscape menu's marker")
    val calls = player.methods.filter {
        it.returnType == "F" && it.parameterTypes.map(CharSequence::toString) == listOf("F") && it.implementation != null
    }.singleOrPatchException("Playback speed: the landscape player's speed setter")
        .implementation!!.instructions.toList()
    val manager = calls[0].takeIf { it.opcode == Opcode.INVOKE_STATIC }?.getReference<MethodReference>()
        ?.takeIf { it.parameterTypes.isEmpty() }
    val speed = calls[2].takeIf { it.opcode == Opcode.INVOKE_INTERFACE }?.getReference<MethodReference>()
        ?.takeIf { it.parameterTypes.isEmpty() && it.returnType == "F" && it.definingClass == manager?.returnType }
    if (manager == null || speed == null) {
        throw PatchException("Playback speed: the landscape player no longer reads its speed first.")
    }
    return LandscapeSpeedMark(
        menu,
        "${owner.type}->${speeds.name}:${speeds.type}",
        "${owner.type}->${mark.name}(I)V",
        manager,
        speed,
    )
}

/** Hands the landscape menu's pick to the extension, before the report's own null check on the video. */
internal fun MutableMethod.reportLandscapePicks() = addInstruction(
    0,
    "invoke-static/range {p0 .. p3}, $SPEEDS->onLandscapeReport($VIDEO$TEXT${TEXT}F)V",
)
