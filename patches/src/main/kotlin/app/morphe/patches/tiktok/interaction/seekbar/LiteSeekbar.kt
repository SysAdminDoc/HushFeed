/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.seekbar

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.addInstruction
import app.morphe.util.addInstructions
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

internal const val LITE_SEEKBAR = "Lapp/morphe/extension/tiktok/seekbar/LiteSeekbar;"
private const val LITE_SEEKBAR_WHAT = "Show the progress bar on TikTok Lite"
private const val LITE_BAR_AWEME = "Lcom/ss/android/ugc/aweme/feed/model/Aweme;"

/**
 * TikTok Lite's thin progress bar on its video cell (`LX/Fs7;` on 47.8.2, #860). The cell shows
 * the bar on a new video and again on the selected one, each time only while the video's show
 * type is 1 and the video wasn't opened from search, and sizes it to the video's length; the
 * cell's progress callback then moves it while it's visible. Both shows match, so the patch takes
 * every match.
 */
internal object LiteThinBarFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf(LITE_BAR_AWEME),
    strings = listOf("enter_from"),
    filters = listOf(
        fieldAccess(opcode = Opcode.IGET, definingClass = VIDEO_CONTROL_CLASS, name = SHOW_PROGRESS_BAR_FIELD, type = "I"),
        methodCall(definingClass = "Landroid/widget/ProgressBar;", name = "setMax"),
    ),
)

/** Where one show reads the video's show type: the read at [index], the type in [register]. */
internal class LiteThinBarSite(val index: Int, val register: Int)

private fun Instruction.readsShowType() = opcode == Opcode.IGET && getReference<FieldReference>()?.let {
    it.definingClass == VIDEO_CONTROL_CLASS && it.name == SHOW_PROGRESS_BAR_FIELD && it.type == "I"
} == true

/**
 * The show type read in one of Lite's thin bar shows. Throws before anything is written when the
 * show reads it more or less than once, when something jumps straight past the read, or when the
 * type sits out of a plain call's reach.
 */
internal fun planLiteThinBar(method: MutableMethod): LiteThinBarSite {
    val code = method.implementation!!.instructions.toList()
    val reads = code.withIndex().filter { it.value.readsShowType() }
    val read = reads.singleOrNull()
        ?: throw PatchException("$LITE_SEEKBAR_WHAT: expected the thin bar to read the show type once, found ${reads.size}.")
    if (read.index + 1 >= code.size || method.implementation!!.instructions[read.index + 1].location.labels.isNotEmpty()) {
        throw PatchException("$LITE_SEEKBAR_WHAT: something jumps past where the thin bar reads the show type.")
    }
    val register = (read.value as TwoRegisterInstruction).registerA
    if (register > 15) throw PatchException("$LITE_SEEKBAR_WHAT: the thin bar's show type is out of reach.")
    return LiteThinBarSite(read.index, register)
}

/** Hands the show type to the extension right after the read, before the show compares it with 1. */
internal fun MutableMethod.hookLiteThinBar(site: LiteThinBarSite) = addInstructions(
    site.index + 1,
    """
        invoke-static { v${site.register} }, $LITE_SEEKBAR->showType(I)I
        move-result v${site.register}
    """,
)

internal const val LITE_SEEKBAR_TIME = "Lapp/morphe/extension/tiktok/seekbar/LiteSeekbarTime;"
private const val PROGRESS_BAR = "Landroid/widget/ProgressBar;"

/**
 * TikTok Lite's video cell's progress callback (`LX/FEV;->onPlayProgressChange` on 47.8.2, #860).
 * While the thin bar is visible it sizes the bar to the player's length and moves it to where the
 * player is.
 */
internal object LiteThinBarProgressFingerprint : Fingerprint(
    name = "onPlayProgressChange",
    returnType = "V",
    parameters = listOf("Ljava/lang/String;", "J", "J"),
    filters = listOf(
        methodCall(definingClass = PROGRESS_BAR, name = "getProgress"),
        methodCall(definingClass = "Landroid/view/View;", name = "getVisibility"),
        methodCall(definingClass = PROGRESS_BAR, name = "setMax"),
        methodCall(definingClass = PROGRESS_BAR, name = "setProgress"),
    ),
)

/**
 * Where the progress callback has just moved the thin bar: the call at [index], the bar in [bar].
 * Throws when it moves a bar more or less than once, when something jumps straight past the call,
 * or when the bar sits out of a plain call's reach.
 */
internal fun planLiteThinBarTime(method: MutableMethod): LiteThinBarSite {
    val code = method.implementation!!.instructions.toList()
    val moves = code.withIndex().filter { (_, instruction) ->
        instruction.opcode == Opcode.INVOKE_VIRTUAL && instruction.getReference<MethodReference>()?.let {
            it.definingClass == PROGRESS_BAR && it.name == "setProgress"
        } == true
    }
    val move = moves.singleOrNull()
        ?: throw PatchException("$LITE_SEEKBAR_WHAT: expected the progress callback to move the thin bar once, found ${moves.size}.")
    if (move.index + 1 >= code.size || method.implementation!!.instructions[move.index + 1].location.labels.isNotEmpty()) {
        throw PatchException("$LITE_SEEKBAR_WHAT: something jumps past where the thin bar moves.")
    }
    val bar = (move.value as FiveRegisterInstruction).registerC
    if (bar > 15) throw PatchException("$LITE_SEEKBAR_WHAT: the thin bar is out of reach.")
    return LiteThinBarSite(move.index, bar)
}

/** Hands the bar to the time right after Lite moves it. */
internal fun MutableMethod.hookLiteThinBarTime(site: LiteThinBarSite) = addInstruction(
    site.index + 1,
    "invoke-static { v${site.register} }, $LITE_SEEKBAR_TIME->onProgress($PROGRESS_BAR)V",
)

/** Both of Lite's thin bar shows and its progress callback, each planned before any is hooked. */
internal fun installLiteSeekbar() {
    val shows = LiteThinBarFingerprint.matchAllOrNull().orEmpty().map { it.method }
    if (shows.size != 2 || shows.map { it.definingClass }.distinct().size != 1) {
        throw PatchException("$LITE_SEEKBAR_WHAT: expected the video cell's two thin bar shows, found ${shows.size}.")
    }
    val progress = LiteThinBarProgressFingerprint.matchAllOrNull().orEmpty().map { it.method }.singleOrNull()
        ?: throw PatchException("$LITE_SEEKBAR_WHAT: expected one progress callback for the thin bar.")
    val sites = shows.map { it to planLiteThinBar(it) }
    val timeSite = planLiteThinBarTime(progress)
    sites.forEach { (show, site) -> show.hookLiteThinBar(site) }
    progress.hookLiteThinBarTime(timeSite)
}
