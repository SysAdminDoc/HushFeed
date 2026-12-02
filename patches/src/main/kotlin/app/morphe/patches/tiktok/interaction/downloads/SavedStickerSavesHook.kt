/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.downloads

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.misc.comment.STICKER_API
import app.morphe.patches.tiktok.misc.comment.isSavedStickersRead
import app.morphe.util.addInstructions
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableFieldReference
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference

internal const val SAVED_STICKER_SAVES = "Lapp/morphe/extension/tiktok/download/SavedStickerSaves;"
internal const val SAVED_STICKER_ITEM = "Lcom/ss/android/ugc/aweme/im/common/model/StickerItem;"
private const val SAVED_STICKER_OBJECT = "Ljava/lang/Object;"

/**
 * The add to Saved that every way of saving a sticker ends in (#597): BasicStickerRepository's
 * addFavouriteSticker (17P2 on TikTok 48.0.2), which puts the sticker at the top of the Saved list.
 * The server's add calls it once it went through, and so do Create and Photo to sticker. The
 * interface keeps the name. Of its other implementations, one hands the add on to the repository
 * and one is an empty stand-in, so the one that does the work calls no other add and has more than
 * a return.
 */
internal fun Method.isSavedStickerAdd(): Boolean {
    if (name != "addFavouriteSticker" || returnType != "V" ||
        parameterTypes.map { it.toString() } != listOf(SAVED_STICKER_ITEM) ||
        AccessFlags.STATIC.isSet(accessFlags) || AccessFlags.ABSTRACT.isSet(accessFlags)
    ) return false
    val instructions = implementation?.instructions?.toList() ?: return false
    return instructions.size > 1 && instructions.none {
        ((it as? ReferenceInstruction)?.reference as? MethodReference)?.name == "addFavouriteSticker"
    }
}

internal object SavedStickerAddFingerprint : Fingerprint(
    name = "addFavouriteSticker",
    returnType = "V",
    parameters = listOf(SAVED_STICKER_ITEM),
    custom = { method, _ -> method.isSavedStickerAdd() },
)

/** Hands the added sticker to the extension before the repository does anything with it. */
internal fun MutableMethod.addSavedStickerHook() {
    addInstructions(0, "invoke-static/range { p1 .. p1 }, $SAVED_STICKER_SAVES->onAdded(Ljava/lang/Object;)V")
}

/**
 * The end of TikTok's add to Saved (#597): the coroutine the sticker store helper runs once the
 * server took an add, whichever way it came (a comment's or a chat's Save sticker, the sticker
 * panel's own add). It reads the sticker back and hands it to the repository's add above, but a
 * comment's add reads none and the repository never hears of it, so the save hooks here. Its
 * class keeps the sticker it read, the sticker's id, and that id as text in the field read just
 * before the id for TikTok's "the text, else the number".
 */
internal class SavedStickerAddEnd(val sticker: FieldReference, val id: FieldReference, val textId: FieldReference)

private fun Instruction.fieldRead(): FieldReference? = (this as? ReferenceInstruction)?.reference as? FieldReference

/** The add's end in [method] of [classDef], or null for any other method. */
internal fun savedStickerAddEnd(method: Method, classDef: ClassDef): SavedStickerAddEnd? {
    if (method.name != "invokeSuspend" || method.returnType != SAVED_STICKER_OBJECT ||
        method.parameterTypes.map { it.toString() } != listOf(SAVED_STICKER_OBJECT) ||
        AccessFlags.STATIC.isSet(method.accessFlags)
    ) return null
    val code = method.implementation?.instructions?.toList() ?: return null
    val handsOn = code.any {
        it.opcode == Opcode.INVOKE_INTERFACE && ((it as ReferenceInstruction).reference as MethodReference).let { call ->
            call.name == "addFavouriteSticker" && call.parameterTypes.map { type -> type.toString() } == listOf(SAVED_STICKER_ITEM)
        }
    }
    if (!handsOn) return null
    val own = classDef.fields.filter { !AccessFlags.STATIC.isSet(it.accessFlags) }
    val sticker = own.singleOrNull { it.type == SAVED_STICKER_ITEM } ?: return null
    val id = own.singleOrNull { it.type == "J" } ?: return null
    for (index in 2 until code.size - 1) {
        val number = code[index]
        if (number.opcode != Opcode.IGET_WIDE || number.fieldRead()?.name != id.name) continue
        val text = code[index - 2].takeIf { it.opcode == Opcode.IGET_OBJECT }?.fieldRead() ?: continue
        val spelled = (code[index + 1] as? ReferenceInstruction)?.reference as? MethodReference ?: continue
        if (code[index - 1].opcode != Opcode.IF_NEZ || text.definingClass != classDef.type ||
            text.type != "Ljava/lang/String;" || spelled.definingClass != "Ljava/lang/String;" ||
            spelled.name != "valueOf" || spelled.parameterTypes.map { it.toString() } != listOf("J")
        ) continue
        return SavedStickerAddEnd(
            ImmutableFieldReference(classDef.type, sticker.name, sticker.type),
            ImmutableFieldReference(classDef.type, id.name, id.type),
            ImmutableFieldReference.of(text),
        )
    }
    return null
}

internal object SavedStickerAddEndFingerprint : Fingerprint(
    name = "invokeSuspend",
    returnType = SAVED_STICKER_OBJECT,
    parameters = listOf(SAVED_STICKER_OBJECT),
    custom = { method, classDef -> savedStickerAddEnd(method, classDef) != null },
)

/**
 * Hands the extension the sticker the add read back (or null), its id and its id as text, first
 * thing, where nothing of the method's own is held yet.
 */
internal fun MutableMethod.addSavedStickerAddEndHook(end: SavedStickerAddEnd) {
    val implementation = implementation ?: throw PatchException("Downloads: the add to Saved's end has no code")
    val parameters = 1 + parameterTypes.size
    if (implementation.registerCount - parameters < 4) {
        throw PatchException("Downloads: the add to Saved's end has too few registers for its hook")
    }
    addInstructions(0, """
        move-object/from16 v0, p0
        iget-object v1, v0, ${end.sticker.definingClass}->${end.sticker.name}:${end.sticker.type}
        iget-wide v2, v0, ${end.id.definingClass}->${end.id.name}:J
        iget-object v0, v0, ${end.textId.definingClass}->${end.textId.name}:Ljava/lang/String;
        invoke-static { v1, v2, v3, v0 }, $SAVED_STICKER_SAVES->onAddFinished(Ljava/lang/Object;JLjava/lang/String;)V
    """)
}

/** The sticker API's static getter and its saved stickers read, with the invoke the read takes. */
internal class SavedStickerRead(val getter: MethodReference, val read: MethodReference, val invoke: String) {
    val continuation: String get() = read.parameterTypes.last().toString()
}

private fun MethodReference.savedDescriptor() = "$definingClass->$name(${parameterTypes.joinToString("")})$returnType"

/**
 * The read SavedStickerSaves' bridge makes: StickerApiV2's im/sticker/favorites call (cursor,
 * count, in-house Tenor flag, source, continuation), through the getter Create stickers uses.
 */
internal fun savedStickerRead(apiGetter: Method, api: ClassDef): SavedStickerRead {
    if (api.type != STICKER_API) throw PatchException("Downloads: ${api.type} is not the sticker API")
    if (!AccessFlags.STATIC.isSet(apiGetter.accessFlags) || apiGetter.returnType != STICKER_API ||
        apiGetter.parameterTypes.isNotEmpty()
    ) throw PatchException("Downloads: the sticker API getter isn't a static getter")
    val reads = api.methods.filter { it.isSavedStickersRead() }
    if (reads.size != 1) throw PatchException("Downloads: the sticker API declares ${reads.size} saved sticker reads, expected 1")
    val read = reads.single()
    val invoke = if (AccessFlags.INTERFACE.isSet(api.accessFlags)) "invoke-interface" else "invoke-virtual"
    return SavedStickerRead(
        ImmutableMethodReference(apiGetter.definingClass, apiGetter.name, apiGetter.parameterTypes, apiGetter.returnType),
        ImmutableMethodReference(read.definingClass, read.name, read.parameterTypes, read.returnType),
        invoke,
    )
}

/** A bridge with [locals] registers of its own ahead of its parameters, a long taking two. */
private fun savedStickerBridge(name: String, parameters: List<String>, returnType: String, locals: Int, accessFlags: Int, smali: String) =
    MutableMethod(
        ImmutableMethod(
            SAVED_STICKER_SAVES, name, parameters.map { ImmutableMethodParameter(it, null, null) }, returnType, accessFlags,
            null, null,
            ImmutableMethodImplementation(locals + parameters.sumOf { if (it == "J" || it == "D") 2 else 1 }, emptyList(), null, null),
        ),
    ).apply { addInstructions(0, smali) }

/** The bodies SavedStickerSaves' two stubs get, by name. */
internal fun savedStickerBridges(
    read: SavedStickerRead,
    flagsFor: (String) -> Int = { AccessFlags.STATIC.value },
): List<MutableMethod> = listOf(
    // The API object, the cursor and count (two registers each), the flag TikTok's load more
    // passes, no source and the continuation, copied into one range of eight locals ahead of the
    // stub's five parameter registers.
    savedStickerBridge(
        "readSaved", listOf("J", "J", SAVED_STICKER_OBJECT), SAVED_STICKER_OBJECT, 8, flagsFor("readSaved"),
        """
            invoke-static { }, ${read.getter.savedDescriptor()}
            move-result-object v0
            move-wide/from16 v1, p0
            move-wide/from16 v3, p2
            const/4 v5, 0x1
            const/4 v6, 0x0
            move-object/from16 v7, p4
            check-cast v7, ${read.continuation}
            ${read.invoke}/range { v0 .. v7 }, ${read.read.savedDescriptor()}
            move-result-object v0
            return-object v0
        """,
    ),
    savedStickerBridge(
        "continuationType", listOf(), "Ljava/lang/Class;", 1, flagsFor("continuationType"),
        """
            const-class v0, ${read.continuation}
            return-object v0
        """,
    ),
)

/** Puts the bridges in place of SavedStickerSaves' stubs, each keeping its stub's flags as R8 left them. */
internal fun MutableClass.swapSavedStickerStubs(read: SavedStickerRead) {
    val stubs = savedStickerBridges(read).associate { shape ->
        val stub = methods.singleOrNull {
            it.name == shape.name && it.returnType == shape.returnType &&
                it.parameterTypes.map { type -> type.toString() } == shape.parameterTypes.map { type -> type.toString() }
        } ?: throw PatchException("Downloads: SavedStickerSaves has no ${shape.name} stub")
        if (!AccessFlags.STATIC.isSet(stub.accessFlags)) throw PatchException("Downloads: the ${shape.name} stub isn't static")
        shape.name to stub
    }
    for (bridge in savedStickerBridges(read) { name -> stubs.getValue(name).accessFlags }) {
        methods.remove(stubs.getValue(bridge.name))
        methods.add(bridge)
    }
}
