/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.videooverlays

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.addInstruction
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference

private const val LITE_OVERLAYS_EXTENSION = "Lapp/morphe/extension/tiktok/feed/LiteFeedOverlays;"

/** The zoomable frame at the root of each TikTok Lite feed cell, the one class here R8 left named. */
internal const val LITE_ZOOM_LAYOUT = "Lcom/ss/android/ugc/aweme/main/homepage/widget/ZoomLayout;"

/** TikTok Lite 47.8.2's feed cells: one for videos, one for photo posts (#628). */
internal const val LITE_FEED_CELLS = 2

/**
 * The constructor of a TikTok Lite feed cell (#628). Each finds its views under the root it
 * inflated, then, when that root is the zoomable frame, hands the frame the view it zooms.
 * Lite 47.8.2 has two, the video cell and the photo cell.
 */
internal object LiteFeedCellFingerprint : Fingerprint(
    name = "<init>",
    returnType = "V",
    filters = listOf(
        fieldAccess(opcode = Opcode.IPUT_OBJECT, definingClass = LITE_ZOOM_LAYOUT, type = "Landroid/view/View;"),
    ),
)

/** Where the cell gives its root, the zoomable frame, the view it zooms: the frame is in [frame] there. */
internal class LiteFeedCellSite(val index: Int, val frame: Int)

internal fun liteFeedCellSite(method: Method): LiteFeedCellSite? {
    val instructions = method.implementation?.instructions?.toList() ?: return null
    val sites = instructions.withIndex().filter { (_, instruction) ->
        val field = instruction.getReference<FieldReference>()
        instruction.opcode == Opcode.IPUT_OBJECT && field?.definingClass == LITE_ZOOM_LAYOUT &&
            field.type == "Landroid/view/View;"
    }
    val site = sites.singleOrNull() ?: return null
    return LiteFeedCellSite(site.index, (site.value as TwoRegisterInstruction).registerB)
}

/**
 * Hands the cell's root to the extension right after the cell sets up its zoom, while the frame
 * is still in its register. The extension keeps the cell's hidden views away from then on.
 */
internal fun MutableMethod.hookLiteFeedCell() {
    val site = liteFeedCellSite(this)
        ?: throw PatchException("Hide video overlays on TikTok Lite: $definingClass no longer sets up its zoomable root.")
    addInstruction(
        site.index + 1,
        "invoke-static/range {v${site.frame} .. v${site.frame}}, $LITE_OVERLAYS_EXTENSION->install(Landroid/view/View;)V",
    )
}

/** Each of Lite's feed cells, or the patch fails by name. */
internal fun liteFeedCells(found: List<MutableMethod>): List<MutableMethod> {
    if (found.size != LITE_FEED_CELLS) {
        throw PatchException(
            "Hide video overlays on TikTok Lite: expected $LITE_FEED_CELLS feed cells, found ${found.size}.",
        )
    }
    return found
}
