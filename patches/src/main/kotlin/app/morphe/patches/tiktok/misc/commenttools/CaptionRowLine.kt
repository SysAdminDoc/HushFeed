/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.commenttools

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.interaction.captionextras.TRANSLATION_ROW
import app.morphe.util.addInstructions
import app.morphe.util.cloneMutable
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

internal const val CAPTION_ROW_LINE_CLASS_DESCRIPTOR = "Lapp/morphe/extension/tiktok/comment/CaptionRowLine;"
private const val VIDEO_ITEM = "Lcom/ss/android/ugc/aweme/feed/model/VideoItemParams;"

private fun Method.takes() = parameterTypes.map(CharSequence::toString)
private fun Method.calls() = implementation?.instructions?.mapNotNull { it.getReference<MethodReference>() }.orEmpty()

/** What the feed's own translation row offers, off the ability it carries (#784). */
internal class CaptionLineNative(
    /** The row's bind to a video. */
    val bind: Method,
    /** Its state, one of INITIALIZED, ORIGINAL, TRANSLATING and TRANSLATED. */
    val state: Method,
    /** See translation and See original, both taking how it was asked. */
    val translate: Method,
    val original: Method,
    /** The enum that says how, with a CLICK. */
    val how: String,
)

/** Whether [this] is an enum with a value called [value]. */
private fun ClassDef.isEnumWith(value: String) =
    superclass == "Ljava/lang/Enum;" && staticFields.any { it.name == value && it.type == type }

/**
 * TikTok's translation row under a feed caption. Its class keeps its name and its members don't:
 * the bind takes the list's item and reads the video off it, the state is the one getter of an
 * enum with a TRANSLATED, and the two asks take an enum with a CLICK. See translation goes
 * through the row's own (how, again) call, and See original straight to the view model's, which
 * takes two booleans.
 */
internal fun captionLineNative(row: ClassDef, classOf: (String) -> ClassDef?): CaptionLineNative {
    fun <T> only(what: String, found: List<T>): T = found.singleOrNull()
        ?: throw PatchException("Comment tools: ${row.type} has ${found.size} candidates for its $what")
    val open = row.methods.filter { AccessFlags.PUBLIC.isSet(it.accessFlags) && !AccessFlags.STATIC.isSet(it.accessFlags) }
    val bind = only("bind", open.filter { method ->
        method.returnType == "V" && method.takes() == listOf("Ljava/lang/Object;") &&
            method.implementation?.instructions?.any {
                it.opcode == Opcode.CHECK_CAST && it.getReference<TypeReference>()?.type == VIDEO_ITEM
            } == true
    })
    val state = only("state", open.filter { method ->
        method.parameterTypes.isEmpty() && method.returnType.startsWith("L") &&
            classOf(method.returnType)?.isEnumWith("TRANSLATED") == true
    })
    val asks = open.filter { method ->
        method.returnType == "V" && method.takes().singleOrNull()?.let { classOf(it)?.isEnumWith("CLICK") } == true
    }
    val translate = only("See translation", asks.filter { method ->
        method.calls().any { it.definingClass == row.type && it.parameterTypes.map(CharSequence::toString) == method.takes() + "Z" }
    })
    val original = only("See original", asks.filter { method ->
        method.calls().any { it.definingClass != row.type && it.parameterTypes.map(CharSequence::toString) == method.takes() + "Z" + "Z" }
    })
    return CaptionLineNative(bind, state, translate, original, translate.takes().single())
}

internal fun Method.isSameMethodAs(other: Method) =
    name == other.name && returnType == other.returnType && takes() == other.takes()

/** Hands a feed translation row over as it binds. */
internal fun MutableMethod.handOverFeedTranslationRow() = addInstructions(
    0,
    "invoke-static/range { p0 .. p1 }, $CAPTION_ROW_LINE_CLASS_DESCRIPTOR->feedRow(Ljava/lang/Object;Ljava/lang/Object;)V",
)

/**
 * Hands the caption row over with everything it's bound with, before the caption is translated,
 * so the row can be bound the same way again. Its arguments sit in p0 to p3 in order.
 */
internal fun MutableMethod.resolveCaptionRowLine(): CommentToolsWrite {
    if (AccessFlags.STATIC.isSet(accessFlags) || parameterTypes.size != 3) {
        throw PatchException("Comment tools: $definingClass->$name no longer binds a video, its event params and a word.")
    }
    val method = this
    return {
        method.addInstructions(
            0,
            "invoke-static/range { p0 .. p3 }, $CAPTION_ROW_LINE_CLASS_DESCRIPTOR->" +
                "bound(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/String;)V",
        )
    }
}

/** Rewrites the extension's three calls on a feed translation row. */
internal fun installCaptionLineBridges(native: CaptionLineNative) {
    val extension = mutableClassDefBy(CAPTION_ROW_LINE_CLASS_DESCRIPTOR)
    fun rewrite(original: MutableMethod, body: String) {
        val method = original.cloneMutable(additionalRegisters = 2)
        method.addInstructions(0, body)
        extension.methods.remove(original)
        extension.methods.add(method)
    }
    fun ask(method: Method) = """
        check-cast p0, $TRANSLATION_ROW
        sget-object v0, ${native.how}->CLICK:${native.how}
        invoke-virtual { p0, v0 }, $TRANSLATION_ROW->${method.name}(${native.how})V
        return-void
    """
    rewrite(extension.methods.single { it.name == "nativeState" }, """
        check-cast p0, $TRANSLATION_ROW
        invoke-virtual { p0 }, $TRANSLATION_ROW->${native.state.name}()${native.state.returnType}
        move-result-object v0
        return-object v0
    """)
    rewrite(extension.methods.single { it.name == "nativeTranslate" }, ask(native.translate))
    rewrite(extension.methods.single { it.name == "nativeOriginal" }, ask(native.original))
}
