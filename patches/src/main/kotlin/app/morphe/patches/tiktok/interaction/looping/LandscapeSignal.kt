/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.looping

import app.morphe.patches.tiktok.misc.optimizer.isBranchTarget
import app.morphe.util.addInstruction
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference

internal const val LANDSCAPE_SIGNAL = "Lapp/morphe/extension/tiktok/interaction/LandscapeSignal;"
private const val STATUS_ROW = "Lcom/ss/android/ugc/aweme/feed/landscape/cell/assem/top/TopStatusBarAssem;"
private const val ICON = "Lcom/bytedance/tux/icon/TuxIconView;"

/** The status row keeps its signal icon first, then the charging mark on its battery. */
internal fun landscapeSignalHook(lookup: (String) -> ClassDef): LandscapeHook {
    val method = lookup(STATUS_ROW).methods.single {
        it.name == "onViewCreated" && it.parameterTypes.map(CharSequence::toString) == listOf("Landroid/view/View;")
    }
    val code = method.implementation!!.instructions.toList()
    val at = code.indices.filter {
        val field = code[it].getReference<FieldReference>()
        code[it].opcode == Opcode.IPUT_OBJECT && field?.definingClass == STATUS_ROW && field.type == ICON
    }.also { check(it.size == 2) { "Full screen signal: ${it.size} icons in the status row." } }.first()
    val icon = (code[at] as TwoRegisterInstruction).registerA
    check(!method.isBranchTarget(at + 1))
    return LandscapeHook(method) {
        it.addInstruction(at + 1, "invoke-static {v$icon}, $LANDSCAPE_SIGNAL->icon(Landroid/widget/ImageView;)V")
    }
}
