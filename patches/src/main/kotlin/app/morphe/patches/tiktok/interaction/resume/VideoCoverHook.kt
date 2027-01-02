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

/** Holds the landscape player's cover instead of the cell once TikTok turns its newer parts on. */
internal const val LANDSCAPE_PLAYER_PART =
    "Lcom/ss/android/ugc/aweme/feed/landscape/cell/assem/LandscapeCellPlayerViewAssem;"

/** The two cover components of the upright feed, and the landscape player's cell and its newer
 * player part, which keep a cover of their own and show it until the first frame (#732). */
internal val VIDEO_COVER_OWNERS =
    listOf("$COMPONENT;", "${COMPONENT}Temp;", LANDSCAPE_CELL, LANDSCAPE_PLAYER_PART)

/**
 * They all send the visibility first and the image second. Watch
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
