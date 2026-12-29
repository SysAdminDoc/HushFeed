/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.looping

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.methodCall
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patches.tiktok.interaction.gesture.LANDSCAPE_CELL
import app.morphe.patches.tiktok.misc.optimizer.isBranchTarget
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.reference.FieldReference

internal const val LANDSCAPE_HOLD = "Lapp/morphe/extension/tiktok/interaction/LandscapeHoldMenu;"
private const val MOTION_EVENT = "Landroid/view/MotionEvent;"

/**
 * The landscape cell's gesture listener's long press (48.4.2 `LX/1Sij`), which plays the held video
 * at 2x and has no menu. Its double tap hands the event to handleDoubleClick like the feed's
 * listener does, and the landscape cell it holds is what tells the two apart (#732).
 */
internal object LandscapeLongPressFingerprint : Fingerprint(
    classFingerprint = Fingerprint(
        name = "onDoubleTap",
        parameters = listOf(MOTION_EVENT),
        returnType = "Z",
        filters = listOf(
            methodCall(name = "handleDoubleClick", parameters = listOf(MOTION_EVENT), returnType = "V"),
        ),
        custom = { _, classDef -> classDef.fields.any { it.type == LANDSCAPE_CELL } },
    ),
    name = "onLongPress",
    parameters = listOf(MOTION_EVENT),
    returnType = "V",
)

/**
 * A hold in the middle of a landscape video asks the extension first, which opens the hold menu
 * and takes the press, or leaves TikTok's 2x hold to run (#732). The release puts back the speed
 * the press saved on the cell, so a press the menu took skips it too: that speed was never saved.
 */
internal fun landscapeHoldHooks(listener: ClassDef, press: Method): List<LandscapeHook> {
    val cell = listener.fields.single { it.type == LANDSCAPE_CELL }
    val saved = press.implementation!!.instructions.filter { it.opcode == Opcode.IPUT }
        .mapNotNull { it.getReference<FieldReference>() }
        .filter { it.definingClass == LANDSCAPE_CELL && it.type == "F" }
        .distinct().singleOrNull()
        ?: throw IllegalStateException("Full screen hold menu: the long press no longer saves one speed on the cell")
    val release = listener.methods.singleOrNull { method ->
        method.name != "<init>" && method.returnType == "V" && method.parameterTypes.isEmpty() &&
            method.implementation?.instructions?.any {
                it.opcode == Opcode.IGET && it.getReference<FieldReference>() == saved
            } == true
    } ?: throw IllegalStateException("Full screen hold menu: no release puts back the speed the long press saved")
    return listOf(press to "press(Ljava/lang/Object;$MOTION_EVENT)Z", release to "release(Ljava/lang/Object;)Z")
        .map { (method, call) ->
            // The listener and the event sit in parameter registers, and v0 is free at the top.
            val registers = method.implementation!!.registerCount
            check(registers - method.parameterTypes.size - 1 >= 1 && registers <= 16 && !method.isBranchTarget(0)) {
                "Full screen hold menu: ${method.name} no longer has a free local at its top"
            }
            val args = if (method == press) "v0, p1" else "v0"
            LandscapeHook(method) {
                it.addInstructionsWithLabels(0, """
                    iget-object v0, p0, ${listener.type}->${cell.name}:$LANDSCAPE_CELL
                    invoke-static {$args}, $LANDSCAPE_HOLD->$call
                    move-result v0
                    if-eqz v0, :native
                    return-void
                """, ExternalLabel("native", it.getInstruction(0)))
            }
        }
}
