/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.feedfilter

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.misc.optimizer.isBranchTarget
import app.morphe.util.addInstructions
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val EPISODE_LIST_BUTTONS =
    "Lapp/morphe/extension/tiktok/feedfilter/CardFilters;->episodeListButtons(I)I"

internal const val PINEDRAMA_BUTTONS =
    "Lcom/ss/android/ugc/aweme/drama/app/episodepanel/PineDramaDiversionCommonServiceImpl;"

/**
 * TikTok's answer to which buttons a mini drama's episode list shows (#463): it reads a number its
 * server sends and turns 1 and 2 into the layouts with the PineDrama button. Any other number is
 * the layout with Add to Favorites and the unlock button, the one the list had before PineDrama.
 */
internal object PineDramaButtonsFingerprint : Fingerprint(
    definingClass = PINEDRAMA_BUTTONS,
    returnType = "L",
    parameters = listOf(),
    filters = listOf(methodCall(definingClass = "Ljava/lang/Number;", name = "intValue")),
)

/** Hands the server's number to the extension before TikTok looks at it. */
internal fun MutableMethod.hookPineDramaButtons() {
    val code = implementation!!.instructions.toList()
    val reads = code.indices.filter {
        val call = code[it].getReference<MethodReference>()
        call?.definingClass == "Ljava/lang/Number;" && call.name == "intValue"
    }
    val number = reads.singleOrNull()?.let { code.getOrNull(it + 1) as? OneRegisterInstruction }
    if (number == null || code[reads.single() + 1].opcode != Opcode.MOVE_RESULT || number.registerA > 15 ||
        isBranchTarget(reads.single() + 2)) {
        throw PatchException("Feed filter: TikTok picks the episode list's buttons another way")
    }
    addInstructions(reads.single() + 2, """
        invoke-static { v${number.registerA} }, $EPISODE_LIST_BUTTONS
        move-result v${number.registerA}
    """)
}
