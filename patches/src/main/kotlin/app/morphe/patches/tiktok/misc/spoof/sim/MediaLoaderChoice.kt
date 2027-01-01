/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.spoof.sim

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.addInstructions
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

internal const val MEDIA_LOADER_ALLOWED =
    "Lapp/morphe/extension/tiktok/spoof/sim/NetworkStackSim;->mediaLoader(Z)Z"
private const val IMAGE_HOOKS = "Lcom/ss/android/ttf/tasks/image/InitImageHookImpl;"
private const val MEDIA_IMAGE_CLIENT = "Lcom/ss/mediakit/image/MIOImageClient;"

/** Where TikTok reads its server's answer to "may the media loader fetch pictures". */
internal class MediaLoaderChoice(val method: Method, val flagIndex: Int)

/**
 * #415: for each picture Fresco asks TikTok's image hooks for a fetcher. They read one flag the
 * server sets, hand back the fetcher built on the video player's media loader when it's on, and
 * nothing when it's off, which sends the picture through the regular network stack. This finds
 * that flag read: the method without parameters that branches on a flag and then makes the one
 * fetcher holding a media loader client. Null when the app has no such hooks (TikTok Lite).
 */
internal fun planMediaLoaderChoice(classOf: (String) -> ClassDef?): MediaLoaderChoice? {
    val hooks = classOf(IMAGE_HOOKS) ?: return null
    val choices = hooks.methods.mapNotNull { method ->
        if (method.parameterTypes.isNotEmpty() || AccessFlags.STATIC.isSet(method.accessFlags)) return@mapNotNull null
        val code = MutableMethodImplementation(method.implementation ?: return@mapNotNull null).instructions
        val flag = code.indexOfFirst { it.opcode == Opcode.SGET_BOOLEAN }
        if (flag < 0 || flag + 2 >= code.size || code[flag + 1].opcode != Opcode.IF_EQZ) return@mapNotNull null
        if ((code[flag] as OneRegisterInstruction).registerA != (code[flag + 1] as OneRegisterInstruction).registerA) {
            return@mapNotNull null
        }
        val made = code[flag + 2].takeIf { it.opcode == Opcode.NEW_INSTANCE }?.getReference<TypeReference>()?.type
        val fetcher = made?.let(classOf) ?: return@mapNotNull null
        // Anything jumping to the branch would skip the answer, so it can't be this one.
        if (fetcher.fields.none { it.type == MEDIA_IMAGE_CLIENT } || code[flag + 1].location.labels.isNotEmpty()) null
        else MediaLoaderChoice(method, flag)
    }
    return choices.singleOrNull()
        ?: throw PatchException("SIM spoof: expected one place that picks TikTok's media loader for pictures, found ${choices.size}")
}

/** Passes the flag through the extension before TikTok branches on it. */
internal fun MutableMethod.writeMediaLoaderChoice(choice: MediaLoaderChoice) {
    val flag = (implementation!!.instructions.elementAt(choice.flagIndex) as OneRegisterInstruction).registerA
    addInstructions(
        choice.flagIndex + 1,
        """
            invoke-static/range { v$flag .. v$flag }, $MEDIA_LOADER_ALLOWED
            move-result v$flag
        """,
    )
}
