/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.feedtext

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.packageMetadata
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import app.morphe.patches.tiktok.misc.optimizer.isBranchTarget
import app.morphe.patches.tiktok.misc.settings.isTikTokLite
import app.morphe.util.addInstructions
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference

internal const val TEXT_LINE_HEIGHT = "Lapp/morphe/extension/tiktok/feed/TextLineHeight;"
private const val TUX_TEXT_VIEW = "Lcom/bytedance/tux/input/TuxTextView;"

/** TikTok's text view as a text goes in. It wraps the text in a span that fixes the line's height. */
internal object TuxSetTextFingerprint : Fingerprint(
    definingClass = TUX_TEXT_VIEW,
    name = "setText",
    returnType = "V",
    parameters = listOf("Ljava/lang/CharSequence;", "Landroid/widget/TextView\$BufferType;"),
)

/** Where the method reads its line height: the view's register and the one the height lands in. */
internal data class LineHeightRead(val index: Int, val view: Int, val height: Int)

/** The first whole number it reads of itself, and it goes straight into "is there one at all". */
internal fun MutableMethod.lineHeightRead(): LineHeightRead {
    val code = implementation!!.instructions.toList()
    val at = code.indexOfFirst {
        val field = it.getReference<FieldReference>()
        it.opcode == Opcode.IGET && field?.definingClass == TUX_TEXT_VIEW && field.type == "I"
    }
    val read = code.getOrNull(at) as? TwoRegisterInstruction
        ?: throw PatchException("Text line height: TikTok's text view reads no height")
    val check = code.drop(at + 1).take(4).firstOrNull { it.opcode == Opcode.IF_LEZ }
    if ((check as? OneRegisterInstruction)?.registerA != read.registerA || isBranchTarget(at + 1) ||
        read.registerA > 15 || read.registerB > 15) {
        throw PatchException("Text line height: TikTok's text view uses its height another way")
    }
    return LineHeightRead(at, read.registerB, read.registerA)
}

internal fun MutableMethod.scaleLineHeight() {
    val read = lineHeightRead()
    addInstructions(read.index + 1, """
        invoke-static { v${read.view}, v${read.height} }, $TEXT_LINE_HEIGHT->of(Landroid/widget/TextView;I)I
        move-result v${read.height}
    """)
}

/** For every patch that makes one of TikTok's texts bigger. TikTok Lite's text views don't do this. */
internal val textLineHeightPatch = bytecodePatch {
    dependsOn(sharedExtensionPatch)
    execute {
        if (isTikTokLite(packageMetadata.packageName)) return@execute
        TuxSetTextFingerprint.method.scaleLineHeight()
    }
}
