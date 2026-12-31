/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.feedfilter

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.interaction.feedtext.LiteAuthorSizeSite
import app.morphe.patches.tiktok.interaction.feedtext.planLiteAuthorSize
import app.morphe.patches.tiktok.interaction.publishdate.liteAuthorRow
import app.morphe.patches.tiktok.interaction.videooverlays.LiteFeedCellFingerprint
import app.morphe.patches.tiktok.interaction.videooverlays.liteFeedCellSite
import app.morphe.patches.tiktok.interaction.videooverlays.liteFeedCells
import app.morphe.util.addInstruction
import app.morphe.util.addInstructions

internal const val LITE_BLOCK_SOUND = "Lapp/morphe/extension/tiktok/blockauthor/LiteBlockSound;"
private const val LITE_BLOCK_SOUND_WHAT = "Block sound on TikTok Lite"

/** Where the author row's bind hands its name view and video over at its entry. */
internal class LiteBlockSoundBind(val row: LiteAuthorSizeSite, val video: Int, val scratch: Int)

/**
 * The author row's bind at its entry: the row is the bind's receiver and the video its only
 * parameter, the register right above the receiver. The name view goes through a register Lite
 * hasn't written yet. Throws before anything is written when something jumps to the entry.
 */
internal fun planLiteBlockSoundBind(method: MutableMethod): LiteBlockSoundBind {
    val row = planLiteAuthorSize(method)
    val video = row.self + 1
    if (video > 15) throw PatchException("$LITE_BLOCK_SOUND_WHAT: the author row's video is out of reach.")
    if (method.implementation!!.instructions.first().location.labels.isNotEmpty()) {
        throw PatchException("$LITE_BLOCK_SOUND_WHAT: something jumps back to the start of the author row's bind.")
    }
    val scratch = (0..15).first { it != row.self && it != video }
    return LiteBlockSoundBind(row, video, scratch)
}

/** Tells the extension which cell's video the row binds, before Lite reuses any register. */
internal fun MutableMethod.hookLiteBlockSoundBind(site: LiteBlockSoundBind) = addInstructions(
    0,
    """
        iget-object v${site.scratch}, v${site.row.self}, ${site.row.name}
        invoke-static { v${site.scratch}, v${site.video} }, $LITE_BLOCK_SOUND->bind(Landroid/view/View;Ljava/lang/Object;)V
    """,
)

/** Hands each feed cell's root to the extension right after the cell sets up its zoom. */
internal fun MutableMethod.hookLiteBlockSoundCell() {
    val site = liteFeedCellSite(this)
        ?: throw PatchException("$LITE_BLOCK_SOUND_WHAT: $definingClass no longer sets up its zoomable root.")
    addInstruction(
        site.index + 1,
        "invoke-static/range {v${site.frame} .. v${site.frame}}, $LITE_BLOCK_SOUND->install(Landroid/view/View;)V",
    )
}

/** The long press on each cell's music disc, and the video each cell's author row binds. */
internal fun installLiteBlockSound() {
    val cells = liteFeedCells(LiteFeedCellFingerprint.matchAllOrNull().orEmpty().map { it.method })
    val row = liteAuthorRow()
    val bind = planLiteBlockSoundBind(row)
    cells.forEach { cell ->
        if (liteFeedCellSite(cell) == null) {
            throw PatchException("$LITE_BLOCK_SOUND_WHAT: ${cell.definingClass} no longer sets up its zoomable root.")
        }
    }
    cells.forEach { it.hookLiteBlockSoundCell() }
    row.hookLiteBlockSoundBind(bind)
}
