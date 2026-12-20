/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.resume

import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.addInstruction
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val VIEW = "Lcom/bytedance/lighten/loader/SmartImageView;"
private const val COVERS = "Lapp/morphe/extension/tiktok/playback/VideoCovers;"

/**
 * Both full-screen cover components send the visibility first and the image second. Watch
 * the bind, ordinary playback, SurfaceView startup and first-frame hide through the same call.
 */
internal fun MutableMethod.watchVideoCovers(): Int {
    val code = implementation?.instructions ?: return 0
    var count = 0
    for (index in code.indices.reversed()) {
        val insn = code[index]
        if (insn.opcode != Opcode.INVOKE_STATIC) continue
        val target = insn.getReference<MethodReference>() ?: continue
        if (target.returnType != "V" || target.parameterTypes != listOf("I", VIEW)) continue
        val image = (insn as FiveRegisterInstruction).registerD
        addInstruction(index + 1,
            "invoke-static/range {v$image .. v$image}, $COVERS->onVisibility(Landroid/view/View;)V")
        count++
    }
    return count
}
