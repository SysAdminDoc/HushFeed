/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.comment

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.string
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.misc.settings.configurableBytecodePatch as bytecodePatch
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.interaction.feedtoolbar.ShrinkVideoSearchIconVisibilityFingerprint
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import app.morphe.patches.tiktok.misc.settings.SettingsStatusLoadFingerprint
import app.morphe.patches.tiktok.misc.settings.settingsPatch
import app.morphe.patches.tiktok.shared.guardAtEntry
import app.morphe.util.addInstruction
import app.morphe.util.addInstructions
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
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
 * view's height, a ratio from the config, or a fixed height from TikTok's resources, and keeps
 * the answer in a static field. The two shares are named nowhere else.
 */
internal object CommentSheetHeightFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
    returnType = "I",
    parameters = listOf(CONTEXT),
    // Both calls are in the method; naming them lets the patcher read only the classes that make
    // them before the literals are looked at.
    filters = listOf(
        methodCall(definingClass = "Landroid/view/View;", name = "findViewById"),
        methodCall(definingClass = "Landroid/content/res/Resources;", name = "getDimension"),
    ),
    custom = { method, _ -> method.loadsLiteral(SHARE_68) && method.loadsLiteral(SHARE_73) },
)

/**
 * Where the comment sheet sizes its panel (`DefaultCommentPageContainerFragment.gq1(IZ)V` on
 * 47.4.3). It asks the config for the mode, and when the mode is above 0 it sets the panel's
 * height from the method above and lets the list fill it by weight. A mode of 0 takes a fixed
 * height instead and never asks. On 48.0.2 the (IZ)V (`rw0`) only stores its two arguments and
 * hands the sizing to `MX(Configuration)V`, which `onConfigurationChanged` calls too, so the
 * sizing is looked for in either shape. 48.2.1 has both again (`nw0(IZ)V` and `nZ(Configuration)V`)
 * plus a large-screen `rZ(Configuration)V`, so the patch reads all of them ([commentPanels]).
 */
internal object CommentPanelSizeFingerprint : Fingerprint(
    definingClass = "Lcom/ss/android/ugc/aweme/commentv2/commentpage/commonvideo/DefaultCommentPageContainerFragment;",
    returnType = "V",
    filters = listOf(fieldAccess(definingClass = "Landroid/widget/LinearLayout\$LayoutParams;", name = "weight")),
    custom = { method, _ -> method.parameterTypes.map(CharSequence::toString) in PANEL_SIZE_PARAMETERS },
)

private val PANEL_SIZE_PARAMETERS = setOf(listOf("I", "Z"), listOf("Landroid/content/res/Configuration;"))

/** Every method of the panel's class with [CommentPanelSizeFingerprint]'s shape: 48.2.1 has three. */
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

/** Where [method] writes [paramsClass]'s height, each with the register of the view whose params it is. */
internal fun panelHeightWrites(method: Method, paramsClass: String): List<Triple<Int, Int, Int>> {
    val instructions = method.implementation!!.instructions.toList()
    return instructions.withIndex().filter { (_, instruction) ->
        instruction.opcode == Opcode.IPUT &&
            instruction.getReference<FieldReference>()?.let {
                it.definingClass == paramsClass && it.name == "height"
            } == true
    }.map { (index, instruction) ->
        val paramsCall = instructions.subList(0, index).indexOfLast {
            it.opcode == Opcode.INVOKE_VIRTUAL && it.getReference<MethodReference>()?.name == "getLayoutParams"
        }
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

/** The no-argument `()I` the height method calls first: the sheet's mode from TikTok's config. */
/**
 * Where [panel] gets the sheet mode's answer: the move after its call to [mode] (up to 48.1.3), or
 * on 48.2.1, which inlined that call, the move after the lazy value's `Number.intValue()` (a static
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

internal fun sheetModeCall(height: Method): MethodReference =
    height.implementation?.instructions?.firstNotNullOfOrNull { instruction ->
        if (instruction.opcode != Opcode.INVOKE_STATIC) return@firstNotNullOfOrNull null
        instruction.getReference<MethodReference>()?.takeIf { it.parameterTypes.isEmpty() && it.returnType == "I" }
    } ?: throw PatchException("$PATCH: ${height.definingClass}->${height.name} asks for no sheet mode")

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

        // The panel only asks for that height when the mode is above 0 (exactly 1 on 48.2.1), so
        // the mode it reads is lifted while the switch is on. The register is the panel method's
        // own scratch, written again before anything else reads it. 48.2.1 sizes the panel in both
        // shapes, nw0(IZ)V and nZ(Configuration)V, each reading the mode, so every one that reads
        // it is lifted (its large-screen rZ(Configuration)V reads none and stays as it is).
        val panels = commentPanels(CommentPanelSizeFingerprint.classDef.methods)
            .mapNotNull { panel -> panelModeRead(panel, mode)?.let { panel to it } }
        if (panels.isEmpty()) {
            throw PatchException("$PATCH: ${CommentPanelSizeFingerprint.method.name} reads no sheet mode")
        }
        for ((panel, modeRead) in panels) {
            val register = (panel.implementation!!.instructions.elementAt(modeRead) as OneRegisterInstruction).registerA
            panel.addInstructions(
                modeRead + 1,
                """
                    invoke-static {v$register}, $EXTENSION->heightMode(I)I
                    move-result v$register
                """,
            )
        }

        // The second sizing pass writes its share over that height, so the height it writes is
        // swapped for the room between the system bars while the switch is on (#261). The panel
        // is the view whose layout params get the height.
        // The input check shrinks it again later on, so both of its writes get the same swap.
        // Writes are hooked last first so the earlier indexes still hold.
        fun keepPanelHeight(method: MutableMethod, writes: List<Triple<Int, Int, Int>>) {
            if (writes.isEmpty()) throw PatchException("$PATCH: ${method.definingClass}->${method.name} writes no panel height")
            for ((index, heightRegister, panelRegister) in writes.sortedByDescending { it.first }) {
                if (heightRegister > 15 || panelRegister > 15) {
                    throw PatchException("$PATCH: ${method.definingClass}->${method.name} panel registers out of reach")
                }
                method.addInstructions(
                    index,
                    """
                        invoke-static {v$panelRegister, v$heightRegister}, $EXTENSION->panelHeight(Landroid/view/View;I)I
                        move-result v$heightRegister
                    """,
                )
            }
        }
        val resize = CommentPanelResizeFingerprint.method
        keepPanelHeight(resize, panelHeightWrites(resize, "Landroid/widget/FrameLayout\$LayoutParams;").take(1))
        val inputCheck = CommentInputCheckFingerprint.method
        keepPanelHeight(inputCheck, panelHeightWrites(inputCheck, "Landroid/view/ViewGroup\$LayoutParams;"))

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
