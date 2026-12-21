/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.quality

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.addInstruction
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

internal class VideoTexture(val holder: String, parameters: List<String>) : Fingerprint(
    definingClass = holder,
    name = "<init>",
    parameters = parameters,
    returnType = "V",
)

// 48.3.2. The feed factory creates either holder, search wraps an existing texture in
// the second constructor, and the reusable surface factory uses TextureViewHolder.
internal val videoTextures = listOf(
    VideoTexture("LX/0Bmf;", listOf("Landroid/view/ViewGroup;", "Z")),
    VideoTexture("LX/0Bmf;", listOf("LX/09z5;")),
    VideoTexture("LX/1RzN;", listOf("Landroid/view/ViewGroup;")),
    VideoTexture("Lcom/ss/android/ugc/aweme/simkit/impl/player/TextureViewHolder;", listOf("LX/1Tyt;", "Z")),
)

/** The receiver here is the actual video texture. No hook on generic TextureViews or their parents. */
internal fun MutableMethod.bindVideoTexture() {
    val code = implementation!!.instructions.toList()
    val index = code.indices.singleOrNull { index ->
        val call = code[index] as? FiveRegisterInstruction ?: return@singleOrNull false
        val target = call.getReference<MethodReference>() ?: return@singleOrNull false
        call.opcode == Opcode.INVOKE_VIRTUAL && call.registerCount == 2 &&
            target.name == "setSurfaceTextureListener" && target.returnType == "V" &&
            target.parameterTypes.singleOrNull()?.toString() == "Landroid/view/TextureView\$SurfaceTextureListener;"
    } ?: throw PatchException("The player texture listener moved in $definingClass.")
    val view = (code[index] as FiveRegisterInstruction).registerC
    addInstruction(index + 1, "invoke-static/range { v$view .. v$view }, " +
        "Lapp/morphe/extension/tiktok/playback/VideoGrayscale;->bind(Landroid/view/TextureView;)V")
}
