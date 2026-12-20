/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.commenttools

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.misc.comment.STICKER_PANEL_VIEW_MODEL
import app.morphe.util.addInstructions
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

internal const val STICKER_FILTER = "Lapp/morphe/extension/tiktok/comment/StickerFilter;"
private const val POPULAR_RESPONSE = "Lcom/ss/android/ugc/aweme/im/sticker/api/model/PopularStickerListResponseV2;"

/** The final pass that flattens panel sections into tabs, before the lazy and immediate paths split. */
internal object StickerTabListFingerprint : Fingerprint(
    definingClass = STICKER_PANEL_VIEW_MODEL,
    returnType = "V",
    parameters = emptyList(),
    filters = listOf(
        methodCall(definingClass = "Ljava/util/List;", name = "iterator"),
        methodCall(definingClass = "Ljava/util/LinkedHashMap;", name = "get"),
        methodCall(definingClass = "Ljava/util/ArrayList;", name = "addAll"),
    ),
)

/** This repository alone reads both the popular response and the tab's cache timestamp. */
internal object PopularStickerPageFingerprint : Fingerprint(
    strings = listOf("key_pop_sticker_tab_fetch_time"),
    filters = listOf(methodCall(definingClass = POPULAR_RESPONSE, name = "getStickerList")),
)

private fun changed(what: String): Nothing = throw PatchException("Comment tools: missing $what for trending stickers")

internal fun MutableMethod.resolveStickerTabs(): CommentToolsWrite {
    val code = implementation!!.instructions
    val index = code.indexOfFirst { it.getReference<MethodReference>()?.name == "iterator" }
    val register = (code.getOrNull(index) as? FiveRegisterInstruction)?.registerC ?: changed("tab iterator")
    val read = code.getOrNull(index - 1)
    if (read?.opcode != Opcode.IGET_OBJECT || read.getReference<FieldReference>()?.type != "Ljava/util/List;" ||
        (read as TwoRegisterInstruction).registerA != register
    ) changed("panel list")
    return {
        addInstructions(index, """
            invoke-static/range { v$register .. v$register }, $STICKER_FILTER->panelTabs(Ljava/util/List;)Ljava/util/List;
            move-result-object v$register
        """)
    }
}

/**
 * The network and disk paths build the same (List, nextCursor, hasMore) page. Read the request
 * cursor instead of nextCursor so a new first page replaces, rather than extends, an old list.
 * A failed request returns a null page before the hook, leaving the last known IDs alone.
 */
internal fun MutableMethod.resolveTrendingStickers(siblings: Iterable<MutableMethod>): CommentToolsWrite {
    val code = implementation!!.instructions
    val list = code.indexOfFirst {
        it.getReference<MethodReference>()?.let { call ->
            call.definingClass == POPULAR_RESPONSE && call.name == "getStickerList"
        } == true
    }
    val ctor = list + 6
    val page = code.getOrNull(ctor)?.getReference<MethodReference>() ?: changed("network page")
    val args = code[ctor] as? FiveRegisterInstruction ?: changed("network arguments")
    val cursor = code.getOrNull(ctor + 3)
    if (list < 0 || code[ctor].opcode != Opcode.INVOKE_DIRECT || page.name != "<init>" ||
        page.parameterTypes.map { it.toString() } != listOf("Ljava/util/List;", "I", "Z") ||
        code[list + 1].opcode != Opcode.MOVE_RESULT_OBJECT ||
        (code[list + 1] as OneRegisterInstruction).registerA != args.registerD ||
        code[list + 2].getReference<MethodReference>()?.name != "getCursor" ||
        code[list + 4].getReference<MethodReference>()?.name != "getHasMore" ||
        cursor?.opcode != Opcode.IF_NEZ || code[ctor + 2].opcode != Opcode.IF_EQZ ||
        (code[ctor + 2] as OneRegisterInstruction).registerA != args.registerD
    ) changed("network list and cursor")
    val request = (cursor as OneRegisterInstruction).registerA

    val disk = siblings.singleOrNull { method ->
        method.implementation?.instructions?.any {
            it.opcode == Opcode.IGET && it.getReference<FieldReference>()?.name == "requestCursor"
        } == true
    } ?: changed("disk cache reader")
    val cached = disk.implementation!!.instructions
    val index = cached.indexOfFirst { it.getReference<MethodReference>() == page }
    val key = cached.getOrNull(index - 7) as? TwoRegisterInstruction ?: changed("disk cursor")
    val items = cached[index - 3] as? TwoRegisterInstruction ?: changed("disk list")
    val keyField = key.getReference<FieldReference>() ?: changed("disk cursor field")
    val itemsField = items.getReference<FieldReference>() ?: changed("disk list field")
    if (keyField.name != "requestCursor" || keyField.type != "I" || itemsField.name != "stickers" ||
        itemsField.type != "Ljava/util/ArrayList;" || itemsField.definingClass != keyField.definingClass ||
        key.registerB != items.registerB || key.registerA == items.registerA ||
        cached[index - 6].opcode != Opcode.INVOKE_STATIC ||
        cached[index - 5].opcode != Opcode.MOVE_RESULT_OBJECT || cached[index - 4].opcode != Opcode.NEW_INSTANCE ||
        (index - 5..index - 4).any { (cached[it] as OneRegisterInstruction).registerA == key.registerA } ||
        request > 15 || key.registerA > 15 || items.registerA > 15
    ) changed("page registers")
    return {
        addInstructions(ctor + 1,
            "invoke-static { v${args.registerD}, v$request }, $STICKER_FILTER->trendingPage(Ljava/util/List;I)V")
        disk.addInstructions(index - 2,
            "invoke-static { v${items.registerA}, v${key.registerA} }, $STICKER_FILTER->trendingPage(Ljava/util/List;I)V")
    }
}
