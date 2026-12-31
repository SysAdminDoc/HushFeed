/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.videooverlays

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.addInstructions
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val COMMENTS_MOVED =
    "Lapp/morphe/extension/tiktok/feed/SeeThroughStatusBar;->commentsMoved(FF)V"

/**
 * The feed cell's step of the comments sliding (`gp(FFLX/0NJn;)V` on 48.4.2): how much of the sheet
 * shows and how tall it is. It has the video's own way of shrinking put the picture there.
 */
internal object CommentsSlideFingerprint : Fingerprint(
    definingClass = "Lcom/ss/android/ugc/feed/platform/cell/shrink/VideoShrinkComponent;",
    returnType = "V",
    parameters = listOf("F", "F", "L"),
    custom = { method, _ -> picturePlacedAt(method) >= 0 },
)

/** Where [method] has the picture put above the sheet, or -1 without the one call that does. */
internal fun picturePlacedAt(method: Method): Int {
    val code = method.implementation?.instructions?.toList() ?: return -1
    val places = code.indices.filter {
        val call = code[it].takeIf { step -> step.opcode == Opcode.INVOKE_VIRTUAL }?.getReference<MethodReference>()
        call != null && call.returnType == "V" && call.parameterTypes.map(Any::toString).let { types ->
            types.size == 4 && types.take(3) == listOf("F", "F", "Z") && types[3].startsWith("L")
        }
    }
    return places.singleOrNull() ?: -1
}

/**
 * Tells the extension about each step right after TikTok has put the picture there (#777), with the
 * two heights it was given, so a picture grown under the status bar goes down from its grown size
 * and comes back to it. TikTok's own step starts and ends at the size it laid the video out in, and
 * the picture jumped from one to the other.
 */
internal fun MutableMethod.tellCommentsMoved() {
    val at = picturePlacedAt(this)
    if (at < 0) throw PatchException("The comments no longer put the video above them in one place")
    val call = implementation!!.instructions.toList()[at] as FiveRegisterInstruction
    addInstructions(at + 1, "invoke-static { v${call.registerD}, v${call.registerE} }, $COMMENTS_MOVED")
}
