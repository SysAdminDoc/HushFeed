/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.feedtext

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.interaction.publishdate.liteAuthorRow
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsAtControlFlowLabel
import app.morphe.util.findMutableMethodOf
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

internal const val LITE_FEED_TEXT = "Lapp/morphe/extension/tiktok/feed/LiteFeedTextSize;"
private const val LITE_TEXT_WHAT = "Feed text sizes on TikTok Lite"
private const val TEXT_VIEW = "Landroid/widget/TextView;"
private const val TEXT_PAINT = "Landroid/text/TextPaint;"
private const val TEXT_LAYOUT = "Landroid/text/Layout;"

/**
 * TikTok Lite's caption bind on its feed cell's description (`LX/G4I;->LJJZ(Aweme)V` on 47.8.2,
 * #860), the one Lite's video cell uses unless its server turns on new_video_desc_view. It caps
 * the caption's length on the caption view (a plain text view, `setMaxSize` kept its name), then
 * stores the size its hashtags and mentions get, 14 or 15 sp, before it builds and folds the text.
 */
internal object LiteCaptionBindFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf(AWEME),
    strings = listOf("VideoDescView"),
    filters = listOf(
        methodCall(name = "setMaxSize", parameters = listOf("I"), returnType = "V"),
        fieldAccess(opcode = Opcode.IPUT, type = "F"),
    ),
)

/** Where Lite stores its caption's link size: the float in [value], the caption view in [view]. */
internal class LiteCaptionSizeSite(val index: Int, val value: Int, val view: Int)

/**
 * Each place Lite's caption bind stores the size of the caption's links on the caption view, the
 * class whose `setMaxSize` the bind calls. Lite 47.8.2 stores it on both of its branches.
 * Throws before anything is written when there aren't exactly two, when they store different
 * fields, when something jumps straight to one, or when a register is out of a plain call's reach.
 */
internal fun planLiteCaptionSize(method: MutableMethod): List<LiteCaptionSizeSite> {
    val code = method.implementation!!.instructions.toList()
    val views = code.mapNotNull { instruction ->
        instruction.getReference<MethodReference>()?.takeIf {
            it.name == "setMaxSize" && it.parameterTypes.map(CharSequence::toString) == listOf("I") && it.returnType == "V"
        }?.definingClass
    }.distinct()
    val view = views.singleOrNull()
        ?: throw PatchException("$LITE_TEXT_WHAT: expected Lite's caption bind to cap one caption view, found ${views.size}.")
    val writes = code.withIndex().filter { (_, instruction) ->
        instruction.opcode == Opcode.IPUT && instruction.getReference<FieldReference>()?.let {
            it.definingClass == view && it.type == "F"
        } == true
    }
    if (writes.size != 2 || writes.map { it.value.getReference<FieldReference>().toString() }.distinct().size != 1) {
        throw PatchException("$LITE_TEXT_WHAT: expected Lite's caption to store its link size twice, found ${writes.size}.")
    }
    return writes.map { (index, instruction) ->
        val store = instruction as TwoRegisterInstruction
        if (method.implementation!!.instructions[index].location.labels.isNotEmpty()) {
            throw PatchException("$LITE_TEXT_WHAT: something jumps straight to where Lite stores its caption's link size.")
        }
        if (store.registerA > 15 || store.registerB > 15) {
            throw PatchException("$LITE_TEXT_WHAT: Lite's caption link size is out of reach.")
        }
        LiteCaptionSizeSite(index, store.registerA, store.registerB)
    }
}

/**
 * Runs each stored link size through the extension with the caption view, which sizes the view
 * and answers the size for the links, before Lite stores it. Last site first, so the first one's
 * index still holds.
 */
internal fun MutableMethod.hookLiteCaptionSize(sites: List<LiteCaptionSizeSite>) {
    sites.sortedByDescending { it.index }.forEach { site ->
        addInstructions(
            site.index,
            """
                invoke-static { v${site.view}, v${site.value} }, $LITE_FEED_TEXT->caption(${TEXT_VIEW}F)F
                move-result v${site.value}
            """,
        )
    }
}

/**
 * The text views of Lite's author row: [name], the one the row gives its font, and [date], the
 * other one it writes text into. [self] holds the row, and [scratch] two registers the hook may
 * use at a return.
 */
internal class LiteAuthorSizeSite(
    val name: FieldReference,
    val date: FieldReference,
    val self: Int,
    val scratch: Pair<Int, Int>,
)

private fun Instruction.writes(register: Int): Boolean {
    if (!opcode.setsRegister()) return false
    val destination = (this as? OneRegisterInstruction)?.registerA ?: return false
    return destination == register || (opcode.setsWideRegister() && destination + 1 == register)
}

private fun Instruction.receiver(): Int? = (this as? FiveRegisterInstruction)?.takeIf { it.registerCount > 0 }?.registerC

/**
 * Finds the row's name and date views by what the bind does with them: the name is the one view
 * of the row's own that gets Lite's font, and the date the only other one that gets text. Each
 * view is the row's field read into the call's receiver last before the call.
 */
internal fun planLiteAuthorSize(method: MutableMethod): LiteAuthorSizeSite {
    val code = method.implementation!!.instructions.toList()
    fun fieldInto(index: Int, register: Int): FieldReference? {
        for (back in index - 1 downTo 0) {
            val instruction = code[back]
            if (!instruction.writes(register)) continue
            if (instruction.opcode != Opcode.IGET_OBJECT) return null
            return instruction.getReference<FieldReference>()?.takeIf { it.definingClass == method.definingClass }
        }
        return null
    }
    fun viewsGiven(name: String, parameters: List<String>): List<FieldReference> = code.indices.mapNotNull { index ->
        val call = code[index].getReference<MethodReference>() ?: return@mapNotNull null
        if (code[index].opcode != Opcode.INVOKE_VIRTUAL || call.name != name ||
            call.parameterTypes.map(CharSequence::toString) != parameters
        ) return@mapNotNull null
        code[index].receiver()?.let { fieldInto(index, it) }
    }.distinctBy { it.toString() }
    val fonts = viewsGiven("setTuxFont", listOf("I"))
    val name = fonts.singleOrNull()
        ?: throw PatchException("$LITE_TEXT_WHAT: expected Lite's author row to give one name view its font, found ${fonts.size}.")
    val texts = viewsGiven("setText", listOf("Ljava/lang/CharSequence;"))
    if (texts.none { it.toString() == name.toString() }) {
        throw PatchException("$LITE_TEXT_WHAT: Lite's author row no longer writes the name it gives its font.")
    }
    val dates = texts.filter { it.toString() != name.toString() }
    val date = dates.singleOrNull()
        ?: throw PatchException("$LITE_TEXT_WHAT: expected one date view beside Lite's author name, found ${dates.size}.")

    if (AccessFlags.STATIC.isSet(method.accessFlags)) throw PatchException("$LITE_TEXT_WHAT: Lite's author row bind is static.")
    val parameterWords = method.parameterTypes.sumOf { if (it.toString() == "J" || it.toString() == "D") 2L else 1L }.toInt()
    val self = method.implementation!!.registerCount - parameterWords - 1
    if (code.any { it.writes(self) }) throw PatchException("$LITE_TEXT_WHAT: Lite's author row writes over its own row.")
    if (self > 15) throw PatchException("$LITE_TEXT_WHAT: Lite's author row is out of reach.")
    val free = (0..15).filter { it != self }.take(2)
    return LiteAuthorSizeSite(name, date, self, free[0] to free[1])
}

/** Sizes the name and the date at every return of the bind, after Lite has written and styled both. */
internal fun MutableMethod.hookLiteAuthorSize(site: LiteAuthorSizeSite) {
    val returns = implementation!!.instructions.withIndex().filter { it.value.opcode == Opcode.RETURN_VOID }.map { it.index }
    if (returns.isEmpty()) throw PatchException("$LITE_TEXT_WHAT: Lite's author row never returns.")
    val (a, b) = site.scratch
    returns.sortedDescending().forEach { index ->
        addInstructionsAtControlFlowLabel(
            index,
            """
                iget-object v$a, v${site.self}, ${site.name}
                iget-object v$b, v${site.self}, ${site.date}
                invoke-static { v$a, v$b }, $LITE_FEED_TEXT->authorRow($TEXT_VIEW$TEXT_VIEW)V
            """,
        )
    }
}

/** Lite's one caption bind, or the patch fails by name. */
internal fun liteCaptionBind(): MutableMethod {
    val found = LiteCaptionBindFingerprint.matchAllOrNull().orEmpty().map { it.method }
    return found.singleOrNull()
        ?: throw PatchException("$LITE_TEXT_WHAT: expected one caption bind in TikTok Lite, found ${found.size}.")
}

/**
 * TikTok Lite's photo post caption (`LX/DDs;->LCCII` on 47.8.2, #860): it measures the More label
 * beside the folded text, then lays the whole text and the folded one out with a builder of
 * Lite's, and answers the pair. The view only draws the finished lines, so there's no text view
 * to size. Lite's video cell takes this route too once its server turns on new_video_desc_view.
 */
internal object LitePhotoCaptionFingerprint : Fingerprint(
    returnType = "Lkotlin/Pair;",
    parameters = listOf("L", "Lcom/bytedance/tux/input/TuxTextView;", "F"),
    filters = listOf(
        methodCall(name = "measureText", parameters = listOf("Ljava/lang/String;"), returnType = "F"),
        methodCall(parameters = listOf(), returnType = TEXT_LAYOUT),
    ),
)

/** A call that gives a text paint one of Lite's fonts, its size included: the paint is in [paint]. */
internal class LitePaintFont(val index: Int, val paint: Int)

/** Each place [method] gives one of Lite's own text paints a font by number. */
internal fun litePaintFonts(method: Method, isTextPaint: (String) -> Boolean): List<LitePaintFont> =
    method.implementation!!.instructions.toList().withIndex().mapNotNull { (index, instruction) ->
        if (instruction.opcode != Opcode.INVOKE_VIRTUAL) return@mapNotNull null
        val call = instruction.getReference<MethodReference>() ?: return@mapNotNull null
        if (call.returnType != "V" || call.parameterTypes.map(CharSequence::toString) != listOf("I") ||
            !isTextPaint(call.definingClass)
        ) return@mapNotNull null
        LitePaintFont(index, (instruction as FiveRegisterInstruction).registerC)
    }

/** The builder class Lite's photo caption lays its text out with. */
internal fun litePhotoTextBuilder(fold: Method): String {
    val builders = fold.implementation!!.instructions.mapNotNull { it.getReference<MethodReference>() }
        .filter { it.returnType == TEXT_LAYOUT && it.parameterTypes.isEmpty() }
        .map { it.definingClass }.distinct()
    return builders.singleOrNull()
        ?: throw PatchException("$LITE_TEXT_WHAT: expected one text builder in Lite's photo caption, found $builders.")
}

/** The builder's one method that gives its paint the font and builds the lines. */
internal fun litePhotoTextBuild(builder: ClassDef, isTextPaint: (String) -> Boolean): Method {
    val builds = builder.methods.filter {
        it.returnType == TEXT_LAYOUT && it.parameterTypes.isEmpty() && it.implementation != null &&
            litePaintFonts(it, isTextPaint).isNotEmpty()
    }
    return builds.singleOrNull()
        ?: throw PatchException("$LITE_TEXT_WHAT: expected one method to lay out Lite's photo caption, found ${builds.size}.")
}

/** The builder reads the height for its lines right after it sets the font: the read's index and register. */
internal fun litePhotoLineHeight(build: Method, font: LitePaintFont): Pair<Int, Int> {
    val code = build.implementation!!.instructions.toList()
    val index = (font.index + 1..font.index + 3).firstOrNull {
        code.getOrNull(it)?.opcode == Opcode.IGET && code[it].getReference<FieldReference>()?.type == "I"
    } ?: throw PatchException("$LITE_TEXT_WHAT: Lite's photo caption no longer reads its line height after its font.")
    val height = (code[index] as TwoRegisterInstruction).registerA
    if (height > 15 || font.paint > 15 || height == font.paint) {
        throw PatchException("$LITE_TEXT_WHAT: Lite's photo caption line height is out of reach.")
    }
    return index to height
}

/** Sizes the paint after each font the caption gives it, last first, so Lite's own measuring fits. */
internal fun MutableMethod.hookLitePhotoFonts(fonts: List<LitePaintFont>) {
    fonts.sortedByDescending { it.index }.forEach { font ->
        addInstructions(
            font.index + 1,
            "invoke-static/range { v${font.paint} .. v${font.paint} }, $LITE_FEED_TEXT->photoFont(${TEXT_PAINT})V",
        )
    }
}

/** Sizes the paint the lines are built with, and grows their height with it. */
internal fun MutableMethod.hookLitePhotoBuild(font: LitePaintFont) {
    val (index, height) = litePhotoLineHeight(this, font)
    addInstructions(
        index + 1,
        """
            invoke-static { v${font.paint}, v$height }, $LITE_FEED_TEXT->photoCaption(${TEXT_PAINT}I)I
            move-result v$height
        """,
    )
}

/** Lite's photo caption gives its paint a font twice: for the whole text and for the folded one. */
internal const val LITE_PHOTO_FONTS = 2

/** Resolves every one of Lite's views before writing any hook. */
internal fun installLiteFeedText() {
    val caption = liteCaptionBind()
    val row = liteAuthorRow()
    val captionSites = planLiteCaptionSize(caption)
    val authorSite = planLiteAuthorSize(row)
    val isTextPaint = { type: String -> classDefByOrNull(type)?.superclass == TEXT_PAINT }
    val fold = LitePhotoCaptionFingerprint.method
    val fonts = litePaintFonts(fold, isTextPaint)
    if (fonts.size != LITE_PHOTO_FONTS) {
        throw PatchException("$LITE_TEXT_WHAT: expected $LITE_PHOTO_FONTS fonts in Lite's photo caption, found ${fonts.size}.")
    }
    val builder = mutableClassDefBy(litePhotoTextBuilder(fold))
    val build = builder.findMutableMethodOf(litePhotoTextBuild(builder, isTextPaint))
    val buildFont = litePaintFonts(build, isTextPaint).single()
    litePhotoLineHeight(build, buildFont)

    caption.hookLiteCaptionSize(captionSites)
    row.hookLiteAuthorSize(authorSite)
    fold.hookLitePhotoFonts(fonts)
    build.hookLitePhotoBuild(buildFont)
}
