/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.shared.requireLocals
import app.morphe.patches.tiktok.shared.requireLowRegisters
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsAtControlFlowLabel
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

internal const val IN_APP_ALERT_CARD = "Lapp/morphe/extension/tiktok/inbox/InAppAlertCard;"
private const val ROUND_RECT = "Landroid/graphics/drawable/shapes/RoundRectShape;"

/** The in-app alert card's radius update, which logs under the background's own tag. */
internal object InAppAlertRadiusFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("F"),
    strings = listOf("InnerPushBackgroundDrawable"),
)

/** The card's background, built for the card it sits behind. */
internal object InAppAlertBackgroundFingerprint : Fingerprint(
    classFingerprint = InAppAlertRadiusFingerprint,
    name = "<init>",
    returnType = "V",
    parameters = listOf("Landroid/view/ViewGroup;"),
)

/** Where the background reads its color attribute and shapes its corners. */
internal data class AlertBackground(val colorAttribute: Int, val shapeIndex: Int, val radiusRegister: Int)

internal fun alertBackgroundOf(constructor: Method): AlertBackground? {
    val code = constructor.implementation?.instructions?.toList() ?: return null
    fun calls(match: (MethodReference) -> Boolean) = code.withIndex().filter { (_, instruction) ->
        instruction.opcode == Opcode.INVOKE_STATIC && instruction.getReference<MethodReference>()?.let(match) == true
    }
    val lookup = calls {
        it.returnType == "Ljava/lang/Integer;" &&
            it.parameterTypes.map(CharSequence::toString) == listOf("I", "Landroid/content/Context;")
    }.singleOrNull() ?: return null
    val shape = calls {
        it.returnType == ROUND_RECT && it.parameterTypes.map(CharSequence::toString) == listOf("F")
    }.singleOrNull() ?: return null
    val attributeRegister = (lookup.value as FiveRegisterInstruction).registerC
    val attribute = code.subList(0, lookup.index).lastOrNull {
        it is NarrowLiteralInstruction && (it as OneRegisterInstruction).registerA == attributeRegister
    } as? NarrowLiteralInstruction ?: return null
    return AlertBackground(
        attribute.narrowLiteral,
        shape.index,
        (shape.value as FiveRegisterInstruction).registerC,
    )
}

/**
 * Gives the in-app alert card the color its own text is themed for, and the corners TikTok's
 * menus and sheets have (#758). TikTok reads the card's color from whichever page is on top and
 * falls back to white, while the text reads it from the card, so a dark app could get
 * near-white text on a white card.
 */
internal fun themeAlertCard(patch: String, constructor: MutableMethod, radius: MutableMethod) {
    val background = alertBackgroundOf(constructor)
        ?: throw PatchException("$patch: the in-app alert card no longer reads one color and shapes one card.")
    constructor.requireLocals(patch, 1)
    constructor.requireLowRegisters(patch)
    radius.requireLowRegisters(patch)
    val returns = constructor.instructions.withIndex().filter { it.value.opcode == Opcode.RETURN_VOID }.map { it.index }
    for (index in returns.asReversed()) {
        constructor.addInstructionsAtControlFlowLabel(
            index,
            """
                const v0, ${background.colorAttribute}
                invoke-static { p0, p1, v0 }, $IN_APP_ALERT_CARD->paint(Landroid/graphics/drawable/LayerDrawable;Landroid/view/View;I)V
            """,
        )
    }
    val held = background.radiusRegister
    constructor.addInstructionsAtControlFlowLabel(
        background.shapeIndex,
        """
            invoke-static { v$held }, $IN_APP_ALERT_CARD->radius(F)F
            move-result v$held
        """,
    )
    radius.addInstructions(
        0,
        """
            invoke-static { p1 }, $IN_APP_ALERT_CARD->radius(F)F
            move-result p1
        """,
    )
}
