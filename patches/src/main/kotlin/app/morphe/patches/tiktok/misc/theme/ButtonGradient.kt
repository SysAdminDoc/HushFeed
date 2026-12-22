/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.theme

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.literal
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.addInstruction
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

// UIShapePrimary on 48.3.3, the fill of variant zero. Others share the same final setter.
private const val PRIMARY_FILL = 0x7f0603be
private const val DRAWABLE = "Landroid/graphics/drawable/Drawable;"

internal object ButtonVariantFingerprint : Fingerprint(
    name = "setButtonVariantInner",
    parameters = listOf("I"),
    returnType = "V",
    filters = listOf(literal(PRIMARY_FILL.toLong())),
    custom = { _, owner -> owner.superclass == "Lcom/bytedance/tux/input/TuxTextView;" },
)

/**
 * TuxButton rebuilds the background when the variant or enabled state changes. Hook only the
 * setter fed by the shape factory, leaving the earlier clear and the custom variant untouched.
 * The primary token stays live through the setter on the variant-zero branch.
 */
internal fun MutableMethod.hookButtonGradient() {
    val body = implementation!!
    val code = body.instructions.toList()
    val token = (code.singleOrNull {
        (it as? NarrowLiteralInstruction)?.narrowLiteral == PRIMARY_FILL
    } as? OneRegisterInstruction)?.registerA
    val bind = code.indices.singleOrNull { index ->
        val set = code[index] as? FiveRegisterInstruction ?: return@singleOrNull false
        val call = set.getReference<MethodReference>() ?: return@singleOrNull false
        if (index < 2 || set.opcode != Opcode.INVOKE_VIRTUAL || call.definingClass != definingClass ||
            call.name != "setBackground" || call.parameterTypes != listOf(DRAWABLE) ||
            set.registerC != body.registerCount - 2) return@singleOrNull false
        val result = code[index - 1]
        result.opcode == Opcode.MOVE_RESULT_OBJECT && (result as OneRegisterInstruction).registerA == set.registerD &&
            code[index - 2].getReference<MethodReference>()?.returnType == DRAWABLE
    }
    if (bind == null || token == null || body.registerCount > 16) {
        throw PatchException("Accent color: couldn't identify the primary button background.")
    }
    addInstruction(
        bind + 1,
        "invoke-static {p0, p1, v$token}, Lapp/morphe/extension/tiktok/theme/ButtonGradient;->apply(Landroid/view/View;II)V",
    )
}
