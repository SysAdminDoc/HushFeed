/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.gesture

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patches.tiktok.shared.requireLocals
import app.morphe.util.addInstructionsWithLabels
import com.android.tools.smali.dexlib2.Opcode

private const val LITE_GESTURE_EXTENSION = "Lapp/morphe/extension/tiktok/interaction/GestureActions;"
private const val LITE_MOTION_EVENT = "Landroid/view/MotionEvent;"
private const val LITE_FLOAT = "Ljava/lang/Float;"

/** The feed double tap listeners TikTok Lite 47.8.2 has: two, each over its own like interface. */
internal const val LITE_DOUBLE_TAP_LISTENERS = 2

/**
 * A feed double tap in TikTok Lite (#631). Lite has none of TikTok's `handleDoubleClick` routes: a
 * GestureDetector listener reads where the tap landed and hands it to the feed's like, an
 * interface call taking the two coordinates as Floats, which draws the heart and likes the
 * video. Lite 47.8.2 has two such listeners, and both answer true.
 */
internal object LiteDoubleTapFingerprint : Fingerprint(
    name = "onDoubleTap",
    returnType = "Z",
    parameters = listOf(LITE_MOTION_EVENT),
    filters = listOf(
        methodCall(definingClass = LITE_MOTION_EVENT, name = "getX", returnType = "F"),
        methodCall(definingClass = LITE_MOTION_EVENT, name = "getY", returnType = "F"),
        methodCall(opcode = Opcode.INVOKE_INTERFACE, parameters = listOf(LITE_FLOAT, LITE_FLOAT), returnType = "V"),
    ),
    custom = { _, classDef -> "Landroid/view/GestureDetector\$OnDoubleTapListener;" in classDef.interfaces },
)

/**
 * Asks the extension first: a double tap set to do nothing is swallowed, answering true as Lite
 * does for one it handled, so the like and its heart never happen.
 */
internal fun MutableMethod.hookLiteDoubleTap() {
    requireLocals("Double tap on TikTok Lite", 1)
    addInstructionsWithLabels(
        0,
        """
            invoke-static {}, $LITE_GESTURE_EXTENSION->liteDoubleTapTaken()Z
            move-result v0
            if-eqz v0, :original
            const/4 v0, 0x1
            return v0
        """,
        ExternalLabel("original", getInstruction(0)),
    )
}

/** Each of Lite's feed double tap listeners, or the patch fails by name. */
internal fun liteDoubleTapListeners(found: List<MutableMethod>): List<MutableMethod> {
    if (found.size != LITE_DOUBLE_TAP_LISTENERS) {
        throw PatchException(
            "Double tap on TikTok Lite: expected $LITE_DOUBLE_TAP_LISTENERS feed double tap listeners, found ${found.size}.",
        )
    }
    return found
}
