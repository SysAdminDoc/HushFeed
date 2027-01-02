/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.resume

import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.interaction.gesture.LANDSCAPE_CELL
import app.morphe.util.addInstruction
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val VIEW = "Lcom/bytedance/lighten/loader/SmartImageView;"
private const val COVERS = "Lapp/morphe/extension/tiktok/playback/VideoCovers;"
private const val COMPONENT = "Lcom/ss/android/ugc/feed/platform/cell/component/cover/VideoCoverComponent"

/** The two cover components of the upright feed, and the landscape player's cell, which keeps
 * its own cover and shows it on every video it selects until the first frame (#732). */
internal val VIDEO_COVER_OWNERS = listOf("$COMPONENT;", "${COMPONENT}Temp;", LANDSCAPE_CELL)

/**
 * All three send the visibility first and the image second. Watch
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
