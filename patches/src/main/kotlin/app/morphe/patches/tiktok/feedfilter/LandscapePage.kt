/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.feedfilter

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.misc.optimizer.isBranchTarget
import app.morphe.util.addInstructions
import app.morphe.util.getReference
import app.morphe.util.implementationOrPatchException
import app.morphe.util.numberOfParameterRegisters
import app.morphe.util.singleOrPatchException
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

internal const val LANDSCAPE_FEED_MODEL =
    "Lcom/ss/android/ugc/aweme/feed/landscape/viewmodels/LandscapeFYPViewModel;"
private const val PAGE = "Lcom/ss/android/ugc/aweme/feed/model/FeedItemList;"
private const val VIDEO = "Lcom/ss/android/ugc/aweme/feed/model/Aweme;"

/** The landscape player's request for its next page. Its cursor is a long, the bridge's an Object. */
internal fun Method.loadsLandscapePage() =
    name == "onLoadMore" && implementation != null && parameterTypes.firstOrNull()?.toString() == "J"

/**
 * Hands the page to the feed filter as it leaves the response, before anything reads its videos,
 * with the video the player was opened on. The next instruction loads a constant, so the register
 * it sets is free until then.
 */
internal fun MutableMethod.filterLandscapePage(model: ClassDef) {
    val opened = model.fields.filter { it.type == VIDEO }
        .singleOrPatchException("Feed filter: the landscape player's opened video")
    val code = implementationOrPatchException("Feed filter").instructions.toList()
    val at = code.indices.filter {
        code[it].opcode == Opcode.CHECK_CAST && code[it].getReference<TypeReference>()?.type == PAGE
    }.singleOrPatchException("Feed filter: the landscape player's page")
    val page = (code[at] as OneRegisterInstruction).registerA
    val next = code[at + 1]
    val free = (next as? OneRegisterInstruction)?.registerA ?: page
    val self = implementation!!.registerCount - numberOfParameterRegisters
    if (next.opcode != Opcode.CONST_4 || free == page || maxOf(page, free, self) > 15 || isBranchTarget(at + 1)) {
        throw PatchException("Feed filter: the landscape player reads its page in a new way")
    }
    addInstructions(
        at + 1,
        """
            iget-object v$free, v$self, ${opened.definingClass}->${opened.name}:$VIDEO
            invoke-static {v$page, v$free}, Lapp/morphe/extension/tiktok/feedfilter/FeedItemsFilter;->filterLandscapePage($PAGE$VIDEO)V
        """,
    )
}
