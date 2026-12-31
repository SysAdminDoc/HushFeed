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
import app.morphe.util.addInstructions
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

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

private const val LINEAR_LAYOUT = "Landroid/widget/LinearLayout;"
private const val BOTTOM_COMMENT_MODEL =
    "Lcom/ss/android/ugc/aweme/main/homepage/fragment/view/viewmodel/BottomCommentViewModel;"

/**
 * The constructor of the Add comment bar at the foot of a video opened in TikTok Lite (#860,
 * `LX/DVK;` on 47.8.2), a row that keeps the model Lite left named. The opened video's page, the
 * one a chat opens and the page a repost opens all inflate this one view.
 */
internal object LiteCommentBarFingerprint : Fingerprint(
    name = "<init>",
    returnType = "V",
    parameters = listOf("Landroid/content/Context;", "Landroid/util/AttributeSet;"),
    custom = { _, classDef ->
        classDef.superclass == LINEAR_LAYOUT && classDef.fields.any { it.type == BOTTOM_COMMENT_MODEL }
    },
)

/** Where the bar's constructor has called its superclass, the first place the bar can be handed over. */
internal fun liteCommentBarBuilt(method: Method): Int {
    val calls = method.implementation!!.instructions.toList().withIndex().filter { (_, instruction) ->
        instruction.opcode == Opcode.INVOKE_DIRECT && instruction.getReference<MethodReference>()?.let {
            it.definingClass == LINEAR_LAYOUT && it.name == "<init>"
        } == true
    }
    val call = calls.singleOrNull()
        ?: throw PatchException("Hide video overlays on TikTok Lite: the comment bar calls its superclass ${calls.size} times.")
    return call.index + 1
}

/** Hands the comment bar to the extension as it's made. The bar is in its parameter register throughout. */
internal fun MutableMethod.hookLiteCommentBar() {
    addInstruction(
        liteCommentBarBuilt(this),
        "invoke-static/range { p0 .. p0 }, $LITE_OVERLAYS_EXTENSION->commentBar(Landroid/view/View;)V",
    )
}

/** The experiment behind Save and Favorites in Lite's right column (`LX/Hed;` on 47.8.2, #860). */
internal const val LITE_SAVE_KEY = "feed_cache_by_user_exp_v2"

/** The class's one reader of the experiment's number; its yes-or-no questions all start from it. */
internal fun isLiteSaveMode(method: Method, @Suppress("UNUSED_PARAMETER") owner: ClassDef): Boolean =
    AccessFlags.STATIC.isSet(method.accessFlags) && method.parameterTypes.isEmpty() && method.returnType == "I"

/** Every number the reader returns goes through the extension on its way out. */
internal fun MutableMethod.hookLiteSaveMode() {
    val returns = implementation!!.instructions.withIndex().filter { it.value.opcode == Opcode.RETURN }.map { it.index }
    val index = returns.singleOrNull()
        ?: throw PatchException("Hide video overlays on TikTok Lite: Save's place is returned ${returns.size} times.")
    val mode = (implementation!!.instructions[index] as OneRegisterInstruction).registerA
    addInstructions(
        index,
        """
            invoke-static/range { v$mode .. v$mode }, $LITE_OVERLAYS_EXTENSION->saveMode(I)I
            move-result v$mode
        """,
    )
}
