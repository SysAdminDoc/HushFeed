/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.captionextras

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.misc.optimizer.isBranchTarget
import app.morphe.util.RegisterLiveness
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsAtControlFlowLabel
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.findMutableMethodOf
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

internal const val CAPTION_HASHTAGS = "Lapp/morphe/extension/tiktok/feed/CaptionHashtags;"
internal const val PHOTO_CAPTION = "Lcom/ss/android/ugc/aweme/ui/view/PostModeDescriptionComponent;"
private const val CHARS = "Ljava/lang/CharSequence;"
private const val LIST = "Ljava/util/List;"
private const val LAYOUT = "Landroid/text/Layout;"
private const val BUILDER = "Landroid/text/SpannableStringBuilder;"

private fun refuse(why: String): Nothing = throw PatchException("Hide caption extras: $why")

private fun Method.body() = implementation?.instructions?.toList().orEmpty()

private fun Method.takes() = parameterTypes.map(CharSequence::toString)

/** Hands the finished caption over on every way out, so what TikTok measures has no hashtags in it. */
internal fun MutableMethod.dropCaptionHashtags() {
    val returns = body().indices.filter { body()[it].opcode == Opcode.RETURN_OBJECT }
    if (returns.isEmpty()) refuse("$definingClass->$name returns no caption")
    returns.asReversed().forEach { index ->
        val text = (body()[index] as OneRegisterInstruction).registerA
        addInstructionsAtControlFlowLabel(
            index,
            """
                invoke-static/range { v$text .. v$text }, $CAPTION_HASHTAGS->captionText($CHARS)$CHARS
                move-result-object v$text
            """,
        )
    }
}

/**
 * The method that lays a feed caption out folded and whole (0Ado.LIZLLL on 48.3.3), a static one
 * that takes its own class first. The class holds the whole text and the short one TikTok folds it to.
 */
internal fun Method.isCaptionFolding(): Boolean =
    AccessFlags.STATIC.isSet(accessFlags) && takes().size == 5 && takes()[0] == definingClass &&
        takes().drop(2) == listOf(LAYOUT, LIST, "I")

internal object CaptionFoldingFingerprint : Fingerprint(
    strings = listOf("\u2026"),
    custom = { method, _ -> method.isCaptionFolding() },
)

/**
 * Puts a feed caption into the reader's language (08qZ.LJJLIIIJJIZ on 48.3.3). On some accounts the
 * translation goes into the folding as TikTok's server sent it, past the method that finishes a caption.
 */
internal object TranslatedCaptionFingerprint : Fingerprint(
    returnType = "V",
    strings = listOf(" switch to translated; translated data: "),
)

/** Where that method hands its texts to [folded], the class that folds a caption, with their registers. */
internal fun Method.unfinishedTexts(folded: String): List<Pair<Int, Int>> = body().withIndex().mapNotNull { (index, it) ->
    val made = it.getReference<MethodReference>()
    val field = it.getReference<FieldReference>()
    when {
        it.opcode == Opcode.INVOKE_DIRECT && made?.definingClass == folded && made.name == "<init>" &&
            made.parameterTypes.map(CharSequence::toString) == listOf(CHARS) -> index to (it as FiveRegisterInstruction).registerD
        it.opcode == Opcode.IPUT_OBJECT && field?.definingClass == folded && field.type == CHARS ->
            index to (it as TwoRegisterInstruction).registerA
        else -> null
    }
}

internal fun MutableMethod.dropTranslatedHashtags(folded: String) {
    unfinishedTexts(folded).asReversed().forEach { (index, text) ->
        addInstructionsAtControlFlowLabel(
            index,
            """
                invoke-static/range { v$text .. v$text }, $CAPTION_HASHTAGS->captionText($CHARS)$CHARS
                move-result-object v$text
            """,
        )
    }
}

/** The field with the whole caption and the one with its short text. */
internal data class FoldedCaption(val whole: FieldReference, val short: FieldReference)

/** The constructor stores the whole text. The folding copies the short one before it adds the dots. */
internal fun foldedCaption(owner: ClassDef, folding: Method): FoldedCaption {
    fun FieldReference.isText() = definingClass == owner.type && type == CHARS
    val whole = owner.methods.filter { it.name == "<init>" }.flatMap { made ->
        made.body().filter { it.opcode == Opcode.IPUT_OBJECT }
            .mapNotNull { it.getReference<FieldReference>() }.filter { it.isText() }
    }.distinctBy { it.name }.singleOrNull() ?: refuse("${owner.type} doesn't keep one caption")
    val short = folding.body().zipWithNext().mapNotNull { (read, call) ->
        val made = call.getReference<MethodReference>()
        if (read.opcode != Opcode.IGET_OBJECT || made?.name != "<init>" || made.definingClass != BUILDER) return@mapNotNull null
        read.getReference<FieldReference>()?.takeIf { it.isText() }
    }.distinctBy { it.name }.singleOrNull() ?: refuse("${owner.type} doesn't copy one short caption")
    if (short.name == whole.name) refuse("${owner.type} folds the whole caption")
    val field = owner.fields.single { it.name == short.name && it.type == CHARS }
    if (AccessFlags.FINAL.isSet(field.accessFlags)) refuse("${owner.type}'s short caption can't change")
    return FoldedCaption(whole, short)
}

/** The short text loses its hashtags too, and goes when they were all it left out. */
internal fun MutableMethod.dropShortCaptionHashtags(text: FoldedCaption) {
    val owner = implementation!!.registerCount - parameterTypes.size
    if (owner < 3) refuse("$definingClass->$name has no room for the short caption")
    addInstructions(
        0,
        """
            move-object/from16 v0, v$owner
            iget-object v1, v0, ${text.whole}
            iget-object v2, v0, ${text.short}
            invoke-static { v1, v2 }, $CAPTION_HASHTAGS->shortCaption($CHARS$CHARS)$CHARS
            move-result-object v1
            iput-object v1, v0, ${text.short}
        """,
    )
}

/**
 * The feed caption's own view (07lf on 48.3.3) draws one set of lines and measures itself from them,
 * reading their height through a hidden getHeight.
 */
internal object CaptionViewMeasureFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("I", "I"),
    strings = listOf("getHeight"),
    custom = { method, _ -> method.name == "onMeasure" && method.captionLines() != null },
)

/** Right past the check that the view has lines, and their register. */
internal fun Method.captionLines(): Pair<Int, Int>? {
    val body = body()
    val read = body.indices.filter { index ->
        body[index].opcode == Opcode.IGET_OBJECT && body[index].getReference<FieldReference>()?.type == LAYOUT &&
            body.getOrNull(index + 1)?.let {
                it.opcode == Opcode.IF_EQZ &&
                    (it as OneRegisterInstruction).registerA == (body[index] as TwoRegisterInstruction).registerA
            } == true
    }.singleOrNull() ?: return null
    return read + 2 to (body[read] as TwoRegisterInstruction).registerA
}

/** A register below 16 that nothing reads from [index] on. */
private fun Method.unread(index: Int, vararg taken: Int): Int {
    val read = RegisterLiveness.of(this).liveInto(index)
    val locals = implementation!!.registerCount - parameterTypes.size - if (AccessFlags.STATIC.isSet(accessFlags)) 0 else 1
    return (0 until minOf(locals, 16)).firstOrNull { it !in read && it !in taken }
        ?: refuse("$definingClass->$name has no free register at $index")
}

/** Lines with nothing left in them take no room, the way a video without a caption has it. */
internal fun MutableMethod.collapseEmptyCaption() {
    val (index, lines) = captionLines() ?: refuse("$definingClass->$name no longer measures its lines")
    val view = implementation!!.registerCount - 3
    val none = unread(index, lines)
    if (view > 15 || isBranchTarget(index)) refuse("$definingClass->$name can't leave its measuring early")
    addInstructionsWithLabels(
        index,
        """
            invoke-static { v$lines }, $CAPTION_HASHTAGS->hidesCaption($LAYOUT)Z
            move-result v$none
            if-eqz v$none, :morphe_caption_kept
            const/4 v$none, 0x0
            invoke-virtual { v$view, v$none, v$none }, $definingClass->setMeasuredDimension(II)V
            return-void
            :morphe_caption_kept
            nop
        """,
    )
}

/** Where a photo post's caption stores its links, the links' register and its text's. */
internal data class PhotoCaption(val index: Int, val links: Int, val text: Int)

/**
 * A photo post writes its caption in one method (PostModeDescriptionComponent.LJIIL on 48.3.3). It
 * keeps the links as a list of offsets, and right after it asks whether the text is empty.
 */
internal fun Method.photoCaption(): PhotoCaption? {
    if (returnType != "V") return null
    val body = body()
    val store = body.indices.filter {
        body[it].opcode == Opcode.IPUT_OBJECT &&
            body[it].getReference<FieldReference>()?.let { field -> field.definingClass == definingClass && field.type == LIST } == true
    }.singleOrNull() ?: return null
    val empty = body.drop(store).firstOrNull {
        val call = it.getReference<MethodReference>()
        call?.definingClass == "Landroid/text/TextUtils;" && call.name == "isEmpty"
    } as? FiveRegisterInstruction ?: return null
    return PhotoCaption(store, (body[store] as TwoRegisterInstruction).registerA, empty.registerC)
}

internal fun photoCaptionMethod(component: ClassDef): Method =
    component.methods.filter { it.photoCaption() != null }.singleOrNull()
        ?: refuse("$PHOTO_CAPTION doesn't write its caption in one method")

/** The text and its links change together, before TikTok looks at either. */
internal fun MutableMethod.dropPhotoHashtags() {
    val (index, links, text) = photoCaption() ?: refuse("$definingClass->$name no longer keeps a photo post's links")
    val moved = unread(index, links, text)
    if (links > 15 || text > 15) refuse("$definingClass->$name keeps the caption out of reach")
    addInstructionsAtControlFlowLabel(
        index,
        """
            invoke-static { v$text, v$links }, $CAPTION_HASHTAGS->photoLinks($CHARS$LIST)$LIST
            move-result-object v$moved
            invoke-static { v$text, v$links }, $CAPTION_HASHTAGS->photoText($CHARS$LIST)$CHARS
            move-result-object v$text
            move-object v$links, v$moved
        """,
    )
}

/** Finds all five places before the first write. */
internal fun resolveCaptionHashtags(finish: MutableMethod): () -> Unit {
    val folding = CaptionFoldingFingerprint.method
    val text = foldedCaption(mutableClassDefBy(folding.definingClass), folding)
    val translated = TranslatedCaptionFingerprint.method
    if (translated.unfinishedTexts(folding.definingClass).isEmpty()) {
        refuse("${translated.definingClass}->${translated.name} no longer folds a translated caption")
    }
    val measure = CaptionViewMeasureFingerprint.method
    val component = classDefByOrNull(PHOTO_CAPTION) ?: refuse("$PHOTO_CAPTION is not in the app")
    val photo = mutableClassDefBy(PHOTO_CAPTION).findMutableMethodOf(photoCaptionMethod(component))
    return {
        finish.dropCaptionHashtags()
        folding.dropShortCaptionHashtags(text)
        translated.dropTranslatedHashtags(folding.definingClass)
        measure.collapseEmptyCaption()
        photo.dropPhotoHashtags()
    }
}
