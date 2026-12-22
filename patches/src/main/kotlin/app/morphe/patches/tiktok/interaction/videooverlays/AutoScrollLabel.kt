/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.videooverlays

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.interaction.looping.INDICATOR_BASE
import app.morphe.util.addInstructions
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference

internal const val AUTO_SCROLL_LABEL = "Lapp/morphe/extension/tiktok/feed/AutoScrollLabel;"

/** The Auto scroll button's text, icon and the pill under them, as TikTok's class keeps them. */
internal val AUTO_SCROLL_PARTS = setOf(
    "Lcom/bytedance/tux/input/TuxTextView;",
    "Lcom/bytedance/tux/icon/TuxIconView;",
    "Landroid/view/View;",
)

/** Where the button's class finds its views. The tablet's round button calls it too. */
internal fun ClassDef.isAutoScrollLabel(method: Method) = type == INDICATOR_BASE &&
    method.name == "onViewCreated" && method.returnType == "V" &&
    method.parameterTypes.map(CharSequence::toString) == listOf("Landroid/view/View;")

/** Where [method] keeps each part, in the order it finds them. */
internal fun autoScrollParts(method: Method): List<Int> {
    val code = method.implementation?.instructions?.toList() ?: emptyList()
    val kept = code.indices.filter { index ->
        code[index].opcode == Opcode.IPUT_OBJECT &&
            code[index].getReference<FieldReference>()!!.let {
                it.definingClass == INDICATOR_BASE && it.type in AUTO_SCROLL_PARTS
            }
    }
    val types = kept.map { code[it].getReference<FieldReference>()!!.type }
    if (types.size != AUTO_SCROLL_PARTS.size || types.toSet() != AUTO_SCROLL_PARTS) {
        throw PatchException("Auto scroll button: found $types for its text, icon and pill.")
    }
    return kept
}

/** Hands the button's three parts to the extension, which paints them with the black controls. */
internal fun MutableMethod.hookAutoScrollLabel() {
    val code = implementation!!.instructions.toList()
    for (index in autoScrollParts(this).asReversed()) {
        val part = (code[index] as TwoRegisterInstruction).registerA
        addInstructions(
            index + 1,
            "invoke-static/range {v$part .. v$part}, $AUTO_SCROLL_LABEL->part(Landroid/view/View;)V",
        )
    }
}
