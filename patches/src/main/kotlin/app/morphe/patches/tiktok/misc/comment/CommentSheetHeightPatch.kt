/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.comment

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.string
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patches.tiktok.misc.settings.configurableBytecodePatch as bytecodePatch
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.interaction.feedtoolbar.ShrinkVideoSearchIconVisibilityFingerprint
import app.morphe.patches.tiktok.interaction.videooverlays.CommentSheetShrinkFingerprint
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import app.morphe.patches.tiktok.misc.settings.SettingsStatusLoadFingerprint
import app.morphe.patches.tiktok.misc.settings.settingsPatch
import app.morphe.patches.tiktok.shared.guardAtEntry
import app.morphe.util.addInstruction
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsAtControlFlowLabel
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.getFreeRegisterProvider
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val PATCH = "Open the comments at full height"
private const val EXTENSION = "Lapp/morphe/extension/tiktok/comment/CommentSheetHeight;"
private const val CONTEXT = "Landroid/content/Context;"

/** 0.68f and 0.73f, the two fixed shares of the screen TikTok's sheet modes 1 and 2 give it. */
private const val SHARE_68 = 0x3f2e147b
private const val SHARE_73 = 0x3f3ae148

private fun Method.loadsLiteral(value: Int) = implementation?.instructions?.any {
    (it.opcode == Opcode.CONST || it.opcode == Opcode.CONST_HIGH16) &&
        (it as NarrowLiteralInstruction).narrowLiteral == value
} == true

private fun Method.isStaticContextToInt() =
    AccessFlags.STATIC.isSet(accessFlags) && returnType == "I" &&
        parameterTypes.map(CharSequence::toString) == listOf(CONTEXT)

/**
 * The comment sheet's height in pixels (`LX/0FRY;->LIZ(Context)I` on 47.4.3). It reads the
 * sheet's mode from TikTok's server config and turns it into 68 or 73 percent of the content
 * view's height, a ratio from the config, or a fixed height from TikTok's resources. 48.4.2
 * takes a UI scale before the context and moves the cache out to its callers.
 */
internal object CommentSheetHeightFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
    returnType = "I",
    // Both calls are in the method; naming them lets the patcher read only the classes that make
    // them before the literals are looked at.
    filters = listOf(
        methodCall(definingClass = "Landroid/view/View;", name = "findViewById"),
        methodCall(definingClass = "Landroid/content/res/Resources;", name = "getDimension"),
    ),
    custom = { method, _ ->
        (method.isStaticContextToInt() || method.parameterTypes.map(CharSequence::toString) == listOf("F", CONTEXT)) &&
            method.loadsLiteral(SHARE_68) && method.loadsLiteral(SHARE_73)
    },
)

/**
 * Where the comment sheet sizes its panel (`DefaultCommentPageContainerFragment.gq1(IZ)V` on
 * 47.4.3). It asks the config for the mode, and when the mode is above 0 it sets the panel's
 * height from the method above and lets the list fill it by weight. A mode of 0 takes a fixed
 * height instead and never asks. On 48.0.2 the (IZ)V (`rw0`) only stores its two arguments and
 * hands the sizing to `MX(Configuration)V`, which `onConfigurationChanged` calls too, so the
 * sizing is looked for in either shape. 48.2.3 has both again (`nw0(IZ)V` and `nZ(Configuration)V`)
 * plus a large-screen `rZ(Configuration)V`, so the patch reads all of them ([commentPanels]).
 */
internal object CommentPanelSizeFingerprint : Fingerprint(
    definingClass = "Lcom/ss/android/ugc/aweme/commentv2/commentpage/commonvideo/DefaultCommentPageContainerFragment;",
    returnType = "V",
    filters = listOf(fieldAccess(definingClass = "Landroid/widget/LinearLayout\$LayoutParams;", name = "weight")),
    custom = { method, _ -> method.parameterTypes.map(CharSequence::toString) in PANEL_SIZE_PARAMETERS },
)

private val PANEL_SIZE_PARAMETERS = setOf(listOf("I", "Z"), listOf("Landroid/content/res/Configuration;"))

/**
 * The panel's class. Several of its methods match [CommentPanelSizeFingerprint] by design, so this asks
 * for the one class they share rather than one method's class, which a strict (--validate) run refuses.
 */
internal fun commentPanelClass(): MutableClass = CommentPanelSizeFingerprint.matchAllClasses(range = 1..1).single()

/** Every method of the panel's class with [CommentPanelSizeFingerprint]'s shape: 48.4.2 has three. */
internal fun <M : Method> commentPanels(methods: Iterable<M>): List<M> = methods.filter { method ->
    method.returnType == "V" && method.parameterTypes.map(CharSequence::toString) in PANEL_SIZE_PARAMETERS &&
        method.implementation?.instructions?.any {
            it.getReference<FieldReference>()?.let { field ->
                field.definingClass == "Landroid/widget/LinearLayout\$LayoutParams;" && field.name == "weight"
            } == true
        } == true
}

/**
 * The sheet's second sizing pass (`DefaultCommentPageContainerFragment.YX()V` on 47.5.3). It runs
 * when the sheet has no comment source or opens with the video's description on top, the first
 * video after a cold start among them, and sets the same panel to 68 or 73 percent of the screen
 * after the method above gave it the full height (#261). The only method in the class that loads
 * the 68 percent share.
 */
internal object CommentPanelResizeFingerprint : Fingerprint(
    definingClass = "Lcom/ss/android/ugc/aweme/commentv2/commentpage/commonvideo/DefaultCommentPageContainerFragment;",
    returnType = "V",
    parameters = listOf(),
    filters = listOf(fieldAccess(definingClass = "Landroid/widget/FrameLayout\$LayoutParams;", name = "height")),
    custom = { method, _ -> method.loadsLiteral(SHARE_68) },
)

/**
 * TikTok's comment input check (`LX/0FD7;->LIZ(LX/0FDd;)V` on 47.5.3). Once the sheet is up it
 * looks at the panel again, and a panel taller than its limit goes back to 68 or 73 percent of
 * the screen, logged as "height was set to". That is the two thirds the first video after a cold
 * start still opened at once the two passes above gave the full height (#261).
 */
internal object CommentInputCheckFingerprint : Fingerprint(
    returnType = "V",
    filters = listOf(
        string("height was set to "),
        fieldAccess(definingClass = "Landroid/view/ViewGroup\$LayoutParams;", name = "height"),
    ),
    custom = { method, _ -> method.loadsLiteral(SHARE_68) },
)

private fun List<Instruction>.paramsBefore(index: Int) = subList(0, index).indexOfLast {
    it.opcode == Opcode.INVOKE_VIRTUAL && it.getReference<MethodReference>()?.name == "getLayoutParams"
}

/** Where [method] writes [paramsClass]'s height, each with the register of the view whose params it is. */
internal fun panelHeightWrites(method: Method, paramsClass: String): List<Triple<Int, Int, Int>> {
    val instructions = method.implementation!!.instructions.toList()
    return instructions.withIndex().filter { (_, instruction) ->
        instruction.opcode == Opcode.IPUT &&
            instruction.getReference<FieldReference>()?.let {
                it.definingClass == paramsClass && it.name == "height"
            } == true
    }.map { (index, instruction) ->
        val paramsCall = instructions.paramsBefore(index)
        if (paramsCall < 0) throw PatchException("$PATCH: ${method.definingClass}->${method.name} writes a height on no view")
        Triple(
            index,
            (instruction as TwoRegisterInstruction).registerA,
            (instructions[paramsCall] as FiveRegisterInstruction).registerC,
        )
    }
}

/** The other static `(Context)I` in the height method's class: the content view's full height. */
internal fun fullHeightSibling(classDef: ClassDef, height: Method): Method {
    val siblings = classDef.methods.filter {
        it.isStaticContextToInt() && it.name != height.name && !it.loadsLiteral(SHARE_68)
    }
    return siblings.singleOrNull()
        ?: throw PatchException("$PATCH: ${classDef.type} has ${siblings.size} full height methods, not one")
}

/**
 * Where [panel] gets the sheet mode's answer: the move after its call to [mode] (up to 48.1.3), or
 * on 48.2.3, which inlined that call, the move after the lazy value's `Number.intValue()` (a static
 * lazy read, its value, the cast to Number, the unboxing), the first one ahead of the panel's
 * weight. Null when neither is there.
 */
internal fun panelModeRead(panel: Method, mode: MethodReference): Int? {
    val code = panel.implementation?.instructions?.toList() ?: return null
    fun calls(index: Int, wanted: (MethodReference) -> Boolean) = code.getOrNull(index)?.getReference<MethodReference>()?.let(wanted) == true
    val call = code.indices.firstOrNull { at ->
        code[at].opcode == Opcode.INVOKE_STATIC && calls(at) {
            it.definingClass == mode.definingClass && it.name == mode.name && it.parameterTypes.isEmpty() && it.returnType == "I"
        }
    }
    if (call != null) return (call + 1).takeIf { code.getOrNull(it)?.opcode == Opcode.MOVE_RESULT }
    val weight = code.indexOfFirst { it.getReference<FieldReference>()?.name == "weight" }.takeIf { it >= 0 } ?: code.size
    return (4 until weight - 1).firstOrNull { at ->
        code[at].opcode == Opcode.INVOKE_VIRTUAL && calls(at) { it.definingClass == "Ljava/lang/Number;" && it.name == "intValue" && it.returnType == "I" } &&
            code[at + 1].opcode == Opcode.MOVE_RESULT &&
            code[at - 1].opcode == Opcode.CHECK_CAST &&
            code[at - 2].opcode == Opcode.MOVE_RESULT_OBJECT &&
            code[at - 3].opcode == Opcode.INVOKE_INTERFACE && calls(at - 3) { it.name == "getValue" && it.parameterTypes.isEmpty() } &&
            code[at - 4].opcode == Opcode.SGET_OBJECT
    }?.let { it + 1 }
}

private const val CONTEXT_SOURCE_KT = "Lcom/ss/android/ugc/aweme/comment/model/CommentContextSourceKt;"
private const val AWEME = "Lcom/ss/android/ugc/aweme/feed/model/Aweme;"

private fun MethodReference.isStaticFlagCall() = parameterTypes.isEmpty() && returnType == "Z"

/**
 * The header anchor flag [panel] tests after the mode (TikTok 48.4.2): the panel takes its fill
 * branch, where the list fills the panel by weight and the panel gets the height asked for, only
 * when this flag is set, or when TikTok's expand button experiment (a static `()Z`) answers yes for
 * a sheet that isn't the title panel. Otherwise the list keeps a fixed 430 dp and the panel wraps
 * it, so a taller sheet left blank space under the comment box. The flag is the register of the
 * `if-nez` right before that experiment's call, ahead of the first `isFromTitlePanel`. Null when
 * the panel has no such test after [modeRead], or something writes the register in between.
 */
internal fun panelAnchorFlag(panel: Method, modeRead: Int): Int? {
    val code = panel.implementation?.instructions?.toList() ?: return null
    val titlePanel = code.indexOfFirst {
        it.getReference<MethodReference>()?.let { call -> call.definingClass == CONTEXT_SOURCE_KT && call.name == "isFromTitlePanel" } == true
    }
    if (titlePanel <= modeRead + 1) return null
    val test = (titlePanel - 2 downTo modeRead + 1).firstOrNull { at ->
        code[at].opcode == Opcode.IF_NEZ && code[at + 1].opcode == Opcode.INVOKE_STATIC &&
            code[at + 1].getReference<MethodReference>()?.isStaticFlagCall() == true
    } ?: return null
    val flag = (code[test] as OneRegisterInstruction).registerA
    val written = code.subList(modeRead + 1, test).any {
        it.opcode.setsRegister() && (it as? OneRegisterInstruction)?.registerA == flag
    }
    return if (written) null else flag
}

/**
 * The two fields the `(IZ)V` panel sizing stores its arguments in first thing (`LLLLIL` and
 * `LLLLIILLL` on 48.2.3): the int, then the header anchor flag. Null when it stores neither.
 */
internal fun panelSizingFields(sizing: Method): Pair<FieldReference, FieldReference>? {
    val body = sizing.implementation ?: return null
    val code = body.instructions.take(4)
    val int = body.registerCount - 2
    val flag = body.registerCount - 1
    fun stored(opcode: Opcode, register: Int) = code.firstOrNull {
        it.opcode == opcode && (it as TwoRegisterInstruction).registerA == register &&
            it.getReference<FieldReference>()?.definingClass == sizing.definingClass
    }?.getReference<FieldReference>()
    return stored(Opcode.IPUT, int)?.let { value -> stored(Opcode.IPUT_BOOLEAN, flag)?.let { value to it } }
}

/**
 * The sheet's bind of a video (`fZ(LX/0CEt;Aweme)V` on 48.4.2): it calls its super first, and under
 * TikTok's expand button experiment it runs the `(IZ)V` panel sizing again. TikTok sizes the panel
 * when the sheet's video changes, so without that experiment a height switched on in settings only
 * showed after a restart. Null when the class has no single such method.
 */
internal fun <M : Method> panelBind(methods: Iterable<M>, sizing: Method): M? = methods.singleOrNull { method ->
    val code = method.implementation?.instructions?.toList().orEmpty()
    method.returnType == "V" && method.parameterTypes.lastOrNull()?.toString() == AWEME &&
        code.firstOrNull()?.let { it.opcode == Opcode.INVOKE_SUPER && it.getReference<MethodReference>()?.name == method.name } == true &&
        code.any { it.panelSizingCall(sizing) != null }
}

/** This instruction's call of [sizing], or null. */
internal fun Instruction.panelSizingCall(sizing: Method): MethodReference? =
    getReference<MethodReference>()?.takeIf {
        it.name == sizing.name && it.returnType == "V" && it.parameterTypes.map(CharSequence::toString) == listOf("I", "Z")
    }

/**
 * Swaps each panel height [writes] puts on a view's layout params for the extension's answer,
 * last first so the earlier indexes still hold. The second sizing pass writes its share over the
 * full height and the input check shrinks it again later on (#261), so their writes get it, and so
 * do the panel sizing's own (48.4.2).
 */
internal fun MutableMethod.keepPanelHeight(writes: List<Triple<Int, Int, Int>>) {
    if (writes.isEmpty()) throw PatchException("$PATCH: $definingClass->$name writes no panel height")
    for ((index, heightRegister, panelRegister) in writes.sortedByDescending { it.first }) {
        if (heightRegister > 15 || panelRegister > 15) {
            throw PatchException("$PATCH: $definingClass->$name panel registers out of reach")
        }
        addInstructions(
            index,
            """
                invoke-static {v$panelRegister, v$heightRegister}, $EXTENSION->panelHeight(Landroid/view/View;I)I
                move-result v$heightRegister
            """,
        )
    }
}

/**
 * Hooks one panel sizing method that reads the sheet mode at [modeRead]. The panel only asks for
 * the tall height when the mode is above 0 (exactly 1 on 48.4.2), so the mode is lifted while the
 * sheet is sized here; the register is the method's own scratch, written again before anything
 * else reads it. 48.2.1 also fills the panel with the list only when the header anchor flag is set
 * or the account has TikTok's expand button. Without either the list kept a fixed 430 dp and the
 * comment box sat over a blank strip once the sheet was taller, so the flag reads set too, and the
 * panel heights the method writes after the mode get the room in the same pass.
 */
internal fun MutableMethod.sizePanelHere(modeRead: Int) {
    val register = (implementation!!.instructions.elementAt(modeRead) as OneRegisterInstruction).registerA
    val flag = panelAnchorFlag(this, modeRead)
    if (flag != null) {
        val writes = panelHeightWrites(this, "Landroid/widget/FrameLayout\$LayoutParams;").filter { it.first > modeRead }
        val landings = implementation!!.instructions.mapNotNull { (it as? BuilderOffsetInstruction)?.target?.location?.index }
        if (writes.isEmpty() || writes.any { it.first in landings } || modeRead + 1 in landings) {
            throw PatchException("$PATCH: $definingClass->$name sizes its panel some other way")
        }
        keepPanelHeight(writes)
    } else {
        println("[$PATCH] $name has no header anchor flag on this build.")
    }
    val lift = if (flag == null) "" else """
        invoke-static/range {v$flag .. v$flag}, $EXTENSION->fillsPanel(I)I
        move-result v$flag
    """
    addInstructions(
        modeRead + 1,
        """
            invoke-static {v$register}, $EXTENSION->heightMode(I)I
            move-result v$register
        """ + lift,
    )
}

/**
 * Has the sheet's bind run the `(IZ)V` panel [sizing] again, with the arguments the sizing stored,
 * while the sheet is sized here and once after, right after the bind's call to its super. The two
 * locals it borrows are written again before the bind reads them.
 */
internal fun MutableMethod.resizePanelOnBind(sizing: Method) {
    val (value, anchor) = panelSizingFields(sizing)
        ?: throw PatchException("$PATCH: ${sizing.name} keeps no arguments to size the panel with again")
    val call = implementation!!.instructions.firstNotNullOf { it.panelSizingCall(sizing) }
    val parameterWords = parameterTypes.sumOf { if (it.toString() == "J" || it.toString() == "D") 2 else 1 }
    if (implementation!!.registerCount - parameterWords - 1 < 2) {
        throw PatchException("$PATCH: $name has no two locals for the sizing's arguments")
    }
    addInstructionsWithLabels(
        1,
        """
            invoke-static {}, $EXTENSION->resizeOnBind()Z
            move-result v0
            if-eqz v0, :tiktok
            iget v0, p0, ${value.definingClass}->${value.name}:I
            iget-boolean v1, p0, ${anchor.definingClass}->${anchor.name}:Z
            invoke-virtual {p0, v0, v1}, ${call.definingClass}->${call.name}(IZ)V
        """,
        ExternalLabel("tiktok", getInstruction(1)),
    )
}

/** The no-argument `()I` the height method calls first: the sheet's mode from TikTok's config. */
internal fun sheetModeCall(height: Method): MethodReference =
    height.implementation?.instructions?.firstNotNullOfOrNull { instruction ->
        if (instruction.opcode != Opcode.INVOKE_STATIC) return@firstNotNullOfOrNull null
        instruction.getReference<MethodReference>()?.takeIf { it.parameterTypes.isEmpty() && it.returnType == "I" }
    } ?: throw PatchException("$PATCH: ${height.definingClass}->${height.name} asks for no sheet mode")

internal fun sizeSheetHeight(height: MutableMethod, sibling: Method, panels: List<MutableMethod>) {
    if (height.isStaticContextToInt()) {
        // Switched on, the height is the sibling's, worked out fresh each time, so the cached
        // share is neither read nor written and switching off again gives TikTok's height back.
        // The sibling's answer can take in the status bar, so it is trimmed to the room between
        // the window's system bars before the sheet gets it (#261). With a height picked in
        // Comment sheet height instead, the same hooks hand back that share of the room (#666):
        // the extension decides, so nothing in the injected code changes.
        height.guardAtEntry(
            PATCH,
            "invoke-static {}, $EXTENSION->openAtFullHeight()Z",
            """
                invoke-static {p0}, ${sibling.definingClass}->${sibling.name}($CONTEXT)I
                move-result v0
                invoke-static {p0, v0}, $EXTENSION->belowStatusBar(${CONTEXT}I)I
                move-result v0
                return v0
            """,
        )
        return
    }

    // On 48.4.2 both the large-screen panel and the comment parser cache the result of
    // (float, Context)I. Changing it there would stick after switching off, and a warm cache
    // would skip our hook. The panel gets its layout params after the two paths join, before
    // comparing the requested height to the current one and choosing either height write.
    val panel = panels.singleOrNull { method ->
        method.implementation!!.instructions.any { it.getReference<MethodReference>() == height }
    } ?: throw PatchException("$PATCH: no unique panel calls ${height.name}")
    val writes = panelHeightWrites(panel, "Landroid/widget/FrameLayout\$LayoutParams;")
    val (pixels, view) = writes.map { it.second to it.third }.distinct().singleOrNull()
        ?: throw PatchException("$PATCH: ${panel.name} has no common panel height")
    val code = panel.implementation!!.instructions.toList()
    panel.addInstructionsAtControlFlowLabel(
        code.paramsBefore(writes.first().first),
        """
            invoke-static {v$view, v$pixels}, $EXTENSION->panelHeight(Landroid/view/View;I)I
            move-result v$pixels
        """,
    )
}

/** Where the comments' report to the player has its new shrink options, and the register they're in. */
internal class ShrinkOptionsSite(val index: Int, val options: Int, val type: String)

/**
 * The comments tell the player on every step how much of the sheet shows, with shrink options they
 * make right there with TikTok's defaults (`LX/1QvS;->LLLII(FF)V` on 48.3.3). The site is right
 * after the options are made.
 */
internal fun shrinkOptionsSite(report: Method): ShrinkOptionsSite {
    fun fail(): Nothing = throw PatchException("$PATCH: the comments no longer make the video's shrink options")
    val instructions = report.implementation?.instructions?.toList() ?: fail()
    val at = instructions.indices.singleOrNull { index ->
        instructions[index].opcode == Opcode.INVOKE_DIRECT && instructions[index].getReference<MethodReference>()?.let {
            it.name == "<init>" && it.parameterTypes.isEmpty()
        } == true
    } ?: fail()
    val options = (instructions[at] as FiveRegisterInstruction).registerC
    if (options > 15) fail()
    return ShrinkOptionsSite(at + 1, options, instructions[at].getReference<MethodReference>()!!.definingClass)
}

/**
 * Keeps a wide video's sides on screen above a sheet that's shorter than TikTok's. The video is
 * grown to the height of the room over the sheet, and only the options' one number, the least room
 * to leave beside it, holds it to the width of the screen. The comments leave that number out.
 */
internal fun MutableMethod.keepPictureSides(options: MutableClass) {
    val site = shrinkOptionsSite(this)
    val sides = options.fields.singleOrNull { it.type == "I" && !AccessFlags.STATIC.isSet(it.accessFlags) }
        ?: throw PatchException("$PATCH: the video's shrink options no longer hold one number")
    val value = getFreeRegisterProvider(site.index, 1, listOf(site.options)).getFreeRegister4Bit()
    // It's written from outside its class here, which a final field doesn't allow.
    sides.accessFlags = sides.accessFlags and AccessFlags.FINAL.value.inv()
    val field = "${sides.definingClass}->${sides.name}:I"
    addInstructions(
        site.index,
        """
            iget v$value, v${site.options}, $field
            invoke-static {v$value}, $EXTENSION->sideSpace(I)I
            move-result v$value
            iput v$value, v${site.options}, $field
        """,
    )
}

/**
 * One step of a landscape video going up over the comments, told by the log each way of showing one
 * writes (`LX/1V5m;` and `LX/1V5l;->LJFF(FFZLX/0NJn;)V` on 48.4.2, and an older pair without the
 * options). None of them reads the room to leave beside the video.
 */
internal class LandscapeShrinkFingerprint(log: String) : Fingerprint(
    isStatic = false,
    returnType = "V",
    filters = listOf(string(log)),
    custom = { method, _ ->
        method.parameterTypes.take(3).map(CharSequence::toString) == listOf("F", "F", "Z") && growsPastSite(method) != null
    },
)

internal val landscapeShrinks = listOf("landscape ", "fakelandscape ").map(::LandscapeShrinkFingerprint)

/** The flag's read and the register it's in: the last of the class's own flags before the scale is held to 1. */
internal fun growsPastSite(step: Method): Pair<Int, Int>? {
    val instructions = step.implementation?.instructions?.toList() ?: return null
    val hold = instructions.indices.singleOrNull { index ->
        instructions[index].opcode == Opcode.INVOKE_STATIC && instructions[index].getReference<MethodReference>()?.let {
            it.returnType == "F" && it.parameterTypes.map(CharSequence::toString) == listOf("F", "F", "F")
        } == true
    } ?: return null
    val read = (hold - 1 downTo maxOf(0, hold - 6)).firstOrNull {
        instructions[it].opcode == Opcode.IGET_BOOLEAN &&
            instructions[it].getReference<FieldReference>()?.definingClass == step.definingClass
    } ?: return null
    return read to (instructions[read] as TwoRegisterInstruction).registerA
}

/** Lets the extension turn the flag off, which holds the video to the size it plays at. */
internal fun MutableMethod.keepLandscapeSides() {
    val (read, flag) = growsPastSite(this)
        ?: throw PatchException("$PATCH: $definingClass->$name no longer holds the video's scale")
    addInstructions(
        read + 1,
        """
            invoke-static/range { v$flag .. v$flag }, $EXTENSION->growsPastTheSides(Z)Z
            move-result v$flag
        """,
    )
}

@Suppress("unused")
val commentSheetHeightPatch = bytecodePatch(
    name = "Open the comments at full height",
    description = "Opens the comment sheet at the full height of the screen instead of part " +
        "way up, or at a height you pick from 40 to 90 percent of it. Starts off. Turn it on in " +
        "Hushfeed settings > Comments.",
) {
    category("Comments")
    dependsOn(settingsPatch, sharedExtensionPatch)

    compatibleWith(*AppCompatibilities.tiktok())

    execute {
        val height = CommentSheetHeightFingerprint.method
        val sibling = fullHeightSibling(CommentSheetHeightFingerprint.classDef, height)
        val mode = sheetModeCall(height)
        val panelClass = commentPanelClass()
        val sizingMethods = commentPanels(panelClass.methods)
        sizeSheetHeight(height, sibling, sizingMethods)

        // Lift the mode for both the bind and configuration paths. The large-screen path
        // above already fills the panel by weight and has no mode to lift.
        val panels = sizingMethods
            .mapNotNull { panel -> panelModeRead(panel, mode)?.let { panel to it } }
        if (panels.isEmpty()) {
            throw PatchException("$PATCH: no panel in ${panelClass.type} reads the sheet mode")
        }
        for ((panel, modeRead) in panels) panel.sizePanelHere(modeRead)

        // TikTok runs the (IZ)V sizing again from the sheet's bind of a video only under its expand
        // button experiment, so a height switched on in settings showed after a restart.
        val sizing = panels.map { it.first }.singleOrNull { it.parameterTypes.map(CharSequence::toString) == listOf("I", "Z") }
        val bind = sizing?.let { panelBind(panelClass.methods, it) }
        if (sizing == null || bind == null) {
            println("[$PATCH] No sheet bind that sizes the panel on this build.")
        } else {
            bind.resizePanelOnBind(sizing)
        }

        val resize = CommentPanelResizeFingerprint.method
        resize.keepPanelHeight(panelHeightWrites(resize, "Landroid/widget/FrameLayout\$LayoutParams;").take(1))
        val inputCheck = CommentInputCheckFingerprint.method
        inputCheck.keepPanelHeight(panelHeightWrites(inputCheck, "Landroid/view/ViewGroup\$LayoutParams;"))

        val report = CommentSheetShrinkFingerprint.methodOrNull
        if (report == null) {
            println("[$PATCH] The comments don't move the video on this build.")
        } else {
            report.keepPictureSides(mutableClassDefBy(shrinkOptionsSite(report).type))
            val landscape = landscapeShrinks.flatMap { it.matchAllOrNull().orEmpty() }.map { it.method }
                .distinctBy { it.definingClass + it.name }
            if (landscape.isEmpty()) println("[$PATCH] Landscape videos don't go up over the comments on this build.")
            landscape.forEach { it.keepLandscapeSides() }
        }

        // TikTok lays a search icon over the shrunken video while comments are open. At full
        // height there is no video above the sheet, so the icon sat on its close button (#435).
        // Its show-or-hide method takes the answer in p1; Hide feed search button hooks the same
        // spot, and the two chain.
        val searchIcon = ShrinkVideoSearchIconVisibilityFingerprint.methodOrNull
        if (searchIcon == null) {
            println("[$PATCH] No search icon over the comments video on this build.")
        } else {
            searchIcon.addInstructions(
                0,
                """
                    invoke-static {p1}, $EXTENSION->searchIconShown(I)I
                    move-result p1
                """,
            )
        }

        SettingsStatusLoadFingerprint.method.addInstruction(
            0,
            "invoke-static {}, " +
                "Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableCommentsFullHeight()V",
        )
    }
}
