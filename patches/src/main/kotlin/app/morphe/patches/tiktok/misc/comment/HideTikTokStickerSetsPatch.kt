/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.comment

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import app.morphe.patches.tiktok.misc.settings.configurableBytecodePatch as bytecodePatch
import app.morphe.patches.tiktok.misc.settings.registerForBuildDetails
import app.morphe.patches.tiktok.misc.settings.settingsPatch
import app.morphe.util.addInstructions
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

internal const val STICKER_SETS_EXTENSION = "Lapp/morphe/extension/tiktok/comment/StickerSets;"
internal const val STICKER_PANEL_VIEW_MODEL = "Lcom/ss/android/ugc/aweme/viewmodel/StickerPanelAssemViewModel;"
internal const val STICKER_SET_INFO = "Lcom/ss/android/ugc/aweme/im/sticker/api/model/StickerSetInfo;"

/**
 * The sticker panel's curated sets section (#640): StickerPanelAssemViewModel's method taking the
 * curated sets and a flag and returning the section's cells, one per StickerSetInfo it casts
 * (hb3 on TikTok 48.1.3). The panel's collector splits the account's sets into curated and other
 * sets and hands it only the curated ones, which hold the sets you made, the ones you added and
 * TikTok's own. TikTok Lite 47.8.2's panel has no curated sets section.
 */
internal fun Method.isCuratedSetCells(): Boolean =
    definingClass == STICKER_PANEL_VIEW_MODEL &&
        !AccessFlags.STATIC.isSet(accessFlags) &&
        returnType == "Ljava/util/List;" &&
        parameterTypes.map { it.toString() } == listOf("Ljava/util/List;", "Z") &&
        implementation?.instructions?.any {
            it.opcode == Opcode.CHECK_CAST && it.getReference<TypeReference>()?.type == STICKER_SET_INFO
        } == true

internal object StickerPanelCuratedCellsFingerprint : Fingerprint(
    definingClass = STICKER_PANEL_VIEW_MODEL,
    returnType = "Ljava/util/List;",
    parameters = listOf("Ljava/util/List;", "Z"),
    custom = { method, _ -> method.isCuratedSetCells() },
)

/**
 * Hands the curated sets to the extension at the method's entry and puts its answer back in the
 * same parameter, so the cells are built only for the sets it keeps. The list is read before
 * the method's own code runs, and the list it returns has the parameter's type.
 */
internal fun MutableMethod.filterCuratedSets() {
    val implementation = implementation
        ?: throw PatchException("Hide TikTok's sticker sets: the curated sets section has no code")
    val parameterWords = parameterTypes.sumOf { if (it.toString() == "J" || it.toString() == "D") 2 else 1 }
    val sets = implementation.registerCount - parameterWords
    if (sets > 255) {
        throw PatchException("Hide TikTok's sticker sets: the sets list is in v$sets, past move-result-object's reach")
    }
    addInstructions(
        0,
        """
            invoke-static/range { v$sets .. v$sets }, $STICKER_SETS_EXTENSION->panelSets(Ljava/util/List;)Ljava/util/List;
            move-result-object v$sets
        """,
    )
}

@Suppress("unused")
val hideTikTokStickerSetsPatch = bytecodePatch(
    name = "Hide TikTok's sticker sets",
    description = "Hides the sticker sets TikTok puts in the sticker panel in comments " +
        "and chats, the ones you can't remove. Sets you made or added stay. Starts off. Turn it on in " +
        "Hushfeed settings > Comments.",
    default = true,
) {
    category("Comments")
    dependsOn(settingsPatch, sharedExtensionPatch)
    compatibleWith(*AppCompatibilities.tiktok())

    execute {
        StickerPanelCuratedCellsFingerprint.method.filterCuratedSets()
        registerForBuildDetails("enableHideTikTokStickerSets")
    }
}
