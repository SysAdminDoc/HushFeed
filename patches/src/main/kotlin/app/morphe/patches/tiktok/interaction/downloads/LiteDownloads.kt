/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.downloads

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.misc.settings.SettingsStatusLoadFingerprint
import app.morphe.util.addInstruction
import app.morphe.util.addInstructions
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference

private const val LITE_DOWNLOADS_AWEME = "Lcom/ss/android/ugc/aweme/feed/model/Aweme;"
private const val LITE_DOWNLOADS_SHARE = "Lcom/ss/android/ugc/aweme/feed/model/AwemeACLShare;"
private const val LITE_DOWNLOADS_READERS = "Lcom/ss/android/ugc/aweme/gsonopt/OptJsonAdapterFor"
private const val LITE_DOWNLOADS_WHAT = "Downloads in TikTok Lite"

/** The extension call each reader makes with the permissions it read, right before keeping them. */
internal const val LITE_DOWNLOADS_OPEN =
    "Lapp/morphe/extension/tiktok/download/DownloadsPatch;->openLiteDownloads($LITE_DOWNLOADS_SHARE)V"

/**
 * TikTok Lite's generated JSON readers that keep a video's share and download permissions (#588),
 * on 47.8.2 the one for a video and the one for a story collection. Each reads one field per call
 * and stores what it read for `aweme_acl` on the video straight away. Lite reads those entries'
 * fields itself, where TikTok asks getters the full app's patch answers, so the entries are set
 * as they arrive instead.
 */
internal object LiteAclReaderFingerprint : Fingerprint(
    returnType = "Z",
    parameters = listOf("Ljava/lang/String;", "Ljava/lang/Object;", "L"),
    filters = listOf(
        fieldAccess(
            opcode = Opcode.IPUT_OBJECT,
            definingClass = LITE_DOWNLOADS_AWEME,
            name = "awemeACLShareInfo",
            type = LITE_DOWNLOADS_SHARE,
        ),
    ),
    custom = { method, _ -> method.definingClass.startsWith(LITE_DOWNLOADS_READERS) },
)

/**
 * Where [method] keeps the permissions on the video: the index of each store. Throws before
 * anything is written when there's none, or when something jumps straight to one (the call in
 * front of it would be skipped).
 */
internal fun planLiteAclStores(method: MutableMethod): List<Int> {
    val implementation = method.implementation
        ?: throw PatchException("$LITE_DOWNLOADS_WHAT: ${method.definingClass} has no code.")
    val stores = implementation.instructions.withIndex().filter { (_, instruction) ->
        instruction.opcode == Opcode.IPUT_OBJECT && instruction.getReference<FieldReference>()?.let {
            it.definingClass == LITE_DOWNLOADS_AWEME && it.name == "awemeACLShareInfo" && it.type == LITE_DOWNLOADS_SHARE
        } == true
    }.map { it.index }
    if (stores.isEmpty()) {
        throw PatchException("$LITE_DOWNLOADS_WHAT: ${method.definingClass} no longer keeps a video's permissions.")
    }
    if (stores.any { implementation.instructions[it].location.labels.isNotEmpty() }) {
        throw PatchException("$LITE_DOWNLOADS_WHAT: something in ${method.definingClass} jumps straight to where it keeps them.")
    }
    return stores
}

/** The extension gets the permissions each store in [stores] is about to keep, in its own register. */
internal fun MutableMethod.openLiteDownloadsAt(stores: List<Int>) {
    // Highest first, so each insert leaves the stores still to come where they were.
    for (store in stores.sortedDescending()) {
        val permissions = getInstruction<TwoRegisterInstruction>(store).registerA
        addInstructions(store, "invoke-static/range { v$permissions .. v$permissions }, $LITE_DOWNLOADS_OPEN")
    }
}

/**
 * Downloads in TikTok Lite (#588): every reader of a video's permissions hands them to the
 * extension, which opens the download entries, and the Downloads page offers Remove watermark.
 * Every reader is planned before any is written.
 */
internal fun openDownloadsOnLite() {
    val readers = LiteAclReaderFingerprint.matchAllOrNull().orEmpty().map { it.method }
    if (readers.isEmpty()) {
        throw PatchException("$LITE_DOWNLOADS_WHAT: found none of Lite's readers of a video's permissions.")
    }
    readers.map { it to planLiteAclStores(it) }.forEach { (reader, stores) -> reader.openLiteDownloadsAt(stores) }
    SettingsStatusLoadFingerprint.method.addInstruction(
        0,
        "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableLiteDownloads()V",
    )
}
