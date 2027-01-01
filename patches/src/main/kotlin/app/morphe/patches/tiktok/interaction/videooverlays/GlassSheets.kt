/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.videooverlays

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.misc.navigation.branchTargets
import app.morphe.patches.tiktok.misc.commenttools.VIDEO_SHRINK_ABILITY
import app.morphe.patches.tiktok.misc.inbox.IN_APP_ALERT_LAYOUT
import app.morphe.patches.tiktok.shared.returnBooleanWhenOn
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsAtControlFlowLabel
import app.morphe.util.addInstruction
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ThreeRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

/** The rounded card of a TUX dialog. */
internal const val TUX_CARD = "Lcom/bytedance/tux/widget/RadiusLayout;"
/** Every TUX sheet's base: the share sheet, a video's long-press menu and the rest. */
internal const val TUX_BASE_SHEET = "Lcom/bytedance/tux/sheet/BaseSheet;"
/** The comment sheet's base fragment, which the feed's and an opened video's both extend. */
internal const val COMMENT_PAGE_BASE =
    "Lcom/ss/android/ugc/aweme/commentv2/commentpage/commonvideo/BaseCommentPageContainerFragment;"
/** The profile's three-line menu as a side bar. */
internal const val SIDEBAR_MENU_PAGE = "Lcom/ss/android/ugc/aweme/sidebar/profile/ProfileSidebarPageFragment;"
/** The same menu as the server-built page some accounts get. */
internal const val PROFILE_PAGE_MENU = "Lcom/ss/android/ugc/profile/business/profile/menu/ProfilePageMenuFragment;"
internal const val GLASS_SHEETS_EXTENSION = "Lapp/morphe/extension/tiktok/feed/GlassSheets;"
internal const val CAPTION_TOGGLE_EXTENSION = "Lapp/morphe/extension/tiktok/feed/CommentCaptionToggle;"

private const val VIEW = "Landroid/view/View;"
private const val BUNDLE = "Landroid/os/Bundle;"
private const val DIALOG = "Landroid/app/Dialog;"

private fun Method.takesExactly(name: String, vararg parameters: String) =
    this.name == name && returnType == "V" && parameterTypes.map { it.toString() } == parameters.toList()

internal fun isSheetStart(method: Method) = method.takesExactly("onStart")
internal fun isViewCreated(method: Method) = method.takesExactly("onViewCreated", VIEW, BUNDLE)
internal fun isNodeShow(method: Method) = method.takesExactly("onNodeShow", BUNDLE)
internal fun isNodeHide(method: Method) = method.takesExactly("onNodeHide", BUNDLE)

/**
 * Where BaseSheet.onStart holds its dialog: the move-result-object after its first getDialog(),
 * with the instruction after it free of branches landing on it, or -1.
 */
internal fun tuxSheetDialogIndex(method: Method): Int {
    val instructions = method.implementation?.instructions?.toList() ?: return -1
    val call = instructions.indexOfFirst { instruction ->
        instruction.opcode == Opcode.INVOKE_VIRTUAL && instruction.getReference<MethodReference>()?.let {
            it.name == "getDialog" && it.parameterTypes.isEmpty() && it.returnType == DIALOG
        } == true
    }
    if (call < 0 || call + 2 >= instructions.size) return -1
    if (instructions[call + 1].opcode != Opcode.MOVE_RESULT_OBJECT) return -1
    if (call + 2 in method.branchTargets()) return -1
    return call + 1
}

/** Hands the dialog BaseSheet.onStart just read to the extension, null check and all left to it. */
internal fun MutableMethod.hookTuxSheetStart(patch: String) {
    val at = tuxSheetDialogIndex(this)
    if (at < 0) throw PatchException("$patch: $definingClass.onStart no longer reads its dialog the way it did.")
    val dialog = (implementation!!.instructions.elementAt(at) as OneRegisterInstruction).registerA
    addInstruction(
        at + 1,
        "invoke-static/range { v$dialog .. v$dialog }, $GLASS_SHEETS_EXTENSION->tuxSheetShown($DIALOG)V",
    )
}

/** The comment listener from BaseListFragmentPanel, before other panels share the shrink ability. */
internal object CommentSheetShrinkFingerprint : Fingerprint(
    isStatic = false,
    returnType = "V",
    parameters = listOf("F", "F"),
    strings = listOf("shrink ability is null as it has been recycled."),
    custom = { method, _ ->
        val shown = (method.implementation?.registerCount ?: 0) - 2
        method.implementation?.instructions?.any { instruction ->
            val call = instruction as? FiveRegisterInstruction
            val target = instruction.getReference<MethodReference>()
            instruction.opcode == Opcode.INVOKE_INTERFACE && call != null && call.registerCount == 4 &&
                call.registerD == shown && call.registerE == shown + 1 &&
                target?.definingClass == VIDEO_SHRINK_ABILITY && target.returnType == "V" &&
                target.parameterTypes.take(2).map { it.toString() } == listOf("F", "F")
        } == true
    },
)

internal fun MutableMethod.hookCommentSheetShrink() = addInstructions(
    0,
    """
        invoke-static/range {p1 .. p1}, $GLASS_SHEETS_EXTENSION->commentShown(F)F
        move-result p1
    """,
)

/** The comment sheet's view, before TikTok's own onViewCreated touches it. */
internal fun MutableMethod.hookCommentSheetCreated() = addInstruction(
    0,
    "invoke-static/range { p1 .. p1 }, $GLASS_SHEETS_EXTENSION->commentSheetCreated($VIEW)V",
)

/** The comments' caption row as its layout inflates it (#792). */
internal fun isCaptionRowConstructor(method: Method) =
    method.takesExactly("<init>", "Landroid/content/Context;", "Landroid/util/AttributeSet;")

/**
 * Where the caption row's constructor has the view that holds "more" or "Hide" and its box: its one
 * setLayoutDirection call, on the LinearLayout it kept in a field right before, with nothing
 * branching to the instruction after it, or -1.
 */
internal fun captionToggleIndex(method: Method): Int {
    val code = method.implementation?.instructions?.toList() ?: return -1
    val at = code.indices.singleOrNull { index ->
        code[index].opcode == Opcode.INVOKE_VIRTUAL && code[index].getReference<MethodReference>()?.let {
            it.name == "setLayoutDirection" && it.returnType == "V" &&
                it.parameterTypes.map { type -> type.toString() } == listOf("I")
        } == true
    } ?: return -1
    val view = (code[at] as FiveRegisterInstruction).registerC
    val kept = code.subList(maxOf(0, at - 3), at).any { instruction ->
        instruction.opcode == Opcode.IPUT_OBJECT && (instruction as TwoRegisterInstruction).registerA == view &&
            instruction.getReference<FieldReference>()?.type == "Landroid/widget/LinearLayout;"
    }
    return if (kept && at + 1 !in method.branchTargets()) at else -1
}

/** Hands that view to the extension, which keeps its box off a see-through comment sheet. */
internal fun MutableMethod.hookCaptionToggle(patch: String) {
    val at = captionToggleIndex(this)
    if (at < 0) throw PatchException("$patch: the comments' caption row no longer sets up \"more\" the way it did.")
    val view = (implementation!!.instructions.elementAt(at) as FiveRegisterInstruction).registerC
    addInstruction(
        at + 1,
        "invoke-static/range { v$view .. v$view }, $CAPTION_TOGGLE_EXTENSION->toggleCreated($VIEW)V",
    )
}

/** A menu page and its view, before TikTok's own onViewCreated. */
internal fun MutableMethod.hookMenuPageCreated() = addInstruction(
    0,
    "invoke-static/range { p0 .. p1 }, $GLASS_SHEETS_EXTENSION->menuPageCreated(Ljava/lang/Object;$VIEW)V",
)

internal fun MutableMethod.hookMenuPageShown() = addInstruction(
    0,
    "invoke-static/range { p0 .. p0 }, $GLASS_SHEETS_EXTENSION->menuPageShown(Ljava/lang/Object;)V",
)

internal fun MutableMethod.hookMenuPageHidden() = addInstruction(
    0,
    "invoke-static/range { p0 .. p0 }, $GLASS_SHEETS_EXTENSION->menuPageHidden(Ljava/lang/Object;)V",
)

/** One sheet's hooks, found and checked: the extension's marker for it and the edit that puts them in. */
internal class GlassSheetHook(val marker: String, val apply: () -> Unit)

private const val MONITOR = "Lcom/ss/android/ugc/aweme/PopupMonitorServiceImpl;"
private const val PHOTOS = "Lcom/ss/android/ugc/aweme/ui/feed/subphoto/holders/PhotosViewHolderV3;"
private const val IMAGE = "Landroid/graphics/Bitmap;"
private const val INBOX_MENU =
    "Lcom/ss/android/ugc/aweme/inbox/widget/multi/longclick/IInboxLongPressMenuPopoverHelperImpl;"
private const val MOVING_MENU = "Lcom/ss/android/ugc/aweme/im/longpress/MovingLongPressFactoryImpl;"
private const val HELD_BUBBLE = "Lcom/ss/android/ugc/aweme/im/longpress/LongPressBubbleAnimUtil;"
private const val RECYCLER = "Landroidx/recyclerview/widget/RecyclerView;"
private const val RECT = "Landroid/graphics/RectF;"
private const val HELD_DIM = "$GLASS_SHEETS_EXTENSION->heldDim(F)F"

internal object InlineMessageMenuFingerprint : Fingerprint(
    returnType = "V",
    strings = listOf("popup: updatePosition skipped, popup already hidden"),
    parameters = listOf(
        VIEW, "Z",
        "Lcom/ss/android/ugc/aweme/im/sdk/chat/data/model/LongPressConfig\$MovingLongPressPanelConfig;",
        "Lcom/ss/android/ugc/aweme/im/sdk/chat/data/model/LongPressConfig\$LegacyConfig;",
    ),
)

/** Only the Inbox popover helper and the chat's moving menu pass their popup to this hook. */
internal fun MutableMethod.hookMessagePopup(): Int {
    val code = implementation?.instructions ?: return 0
    var count = 0
    for (i in code.indices.reversed()) {
        val insn = code[i] as? FiveRegisterInstruction ?: continue
        val call = insn.getReference<MethodReference>() ?: continue
        if (insn.opcode == Opcode.INVOKE_INTERFACE && call.name == "show" && call.parameterTypes.isEmpty() ||
            insn.opcode == Opcode.INVOKE_VIRTUAL && call.name == "showAtLocation" &&
            call.parameterTypes == listOf(VIEW, "I", "I", "I")
        ) {
            if (call.returnType != "V") continue
            val popup = insn.registerC
            addInstruction(i + 1,
                "invoke-static/range {v$popup .. v$popup}, $GLASS_SHEETS_EXTENSION->popupShown(Ljava/lang/Object;)V")
            count++
        }
    }
    return count
}

/**
 * The held message, on the branch where TikTok leaves it in the chat's list and animates it there
 * (#866). On the other one it shows a copy of the message in the menu's own window, over the blur
 * already, and never gets here.
 */
internal fun MutableMethod.hookHeldMessage(): Int {
    val code = implementation?.instructions ?: return 0
    val at = code.indices.filter {
        val call = code[it].getReference<MethodReference>()
        code[it].opcode == Opcode.INVOKE_INTERFACE && call?.definingClass == HELD_BUBBLE &&
            call.returnType == "V" && call.parameterTypes.map(CharSequence::toString) == listOf(VIEW)
    }
    for (i in at.reversed()) {
        val held = (code[i] as FiveRegisterInstruction).registerD
        addInstruction(i, "invoke-static/range {v$held .. v$held}, $GLASS_SHEETS_EXTENSION->messageHeld($VIEW)V")
    }
    return at.size
}

/** The menu's own cover over the chat's bars, or over all of it: the one dim its opening animation reads. */
internal fun MutableMethod.hookHeldMenuDim(): Int {
    val code = implementation?.instructions ?: return 0
    val at = code.indices.filter { code[it].opcode == Opcode.IGET && code[it].getReference<FieldReference>()?.type == "F" }
    if (at.size != 1) return 0
    val dim = (code[at.single()] as TwoRegisterInstruction).registerA
    addInstructions(at.single() + 1, """
        invoke-static/range { v$dim .. v$dim }, $HELD_DIM
        move-result v$dim
    """.trimIndent())
    return 1
}

/** The chat list's cover over every message but the held one, animated between the two dims it puts in an array. */
internal fun MutableMethod.hookHeldListDim(): Int {
    val code = implementation?.instructions ?: return 0
    val at = code.indices.filter { code[it].opcode == Opcode.APUT }
    if (at.size != 2) return 0
    for (i in at.reversed()) {
        val dim = (code[i] as ThreeRegisterInstruction).registerA
        addInstructions(i, """
            invoke-static/range { v$dim .. v$dim }, $HELD_DIM
            move-result v$dim
        """.trimIndent())
    }
    return 2
}

/**
 * The photo holder's method that says where its picture is in the window: of the three that answer
 * a rectangle, the one another of them asks.
 */
internal fun photoPictureMethod(holder: ClassDef): String? {
    val rects = holder.methods.filter { it.returnType == RECT && it.parameterTypes.isEmpty() }
    return rects.firstNotNullOfOrNull { method ->
        method.implementation?.instructions?.firstNotNullOfOrNull { instruction ->
            instruction.getReference<MethodReference>()
                ?.takeIf { it.definingClass == holder.type && it.returnType == RECT && it.name != method.name }?.name
        }
    }
}

/** TUX confirms blocking through a dialog wrapper. Both show overloads report that wrapper
 * and pass their own Dialog to a static show call. Leave cancellation and every listener alone. */
internal fun MutableMethod.hookAlertDialog(): Int {
    val code = implementation?.instructions ?: return 0
    if (code.none {
            val call = it.getReference<MethodReference>()
            call?.definingClass == MONITOR && call.parameterTypes == listOf(definingClass)
        }) return 0
    val index = code.indexOfLast {
        val call = it.getReference<MethodReference>()
        it.opcode == Opcode.INVOKE_STATIC && call?.returnType == "V" && call.parameterTypes == listOf(DIALOG)
    }
    if (index < 0) return 0
    val dialog = (code[index] as FiveRegisterInstruction).registerC
    addInstruction(index + 1,
        "invoke-static/range {v$dialog .. v$dialog}, $GLASS_SHEETS_EXTENSION->tuxSheetShown($DIALOG)V")
    return 1
}

/**
 * The card's answer to "drop this change?", asked with the change's name. TikTok 48.4.2 locks the
 * look of its newest dialogs once they're painted, and dropped the glass with everything else.
 */
internal fun isCardLock(method: Method) = method.returnType == "Z" &&
    method.parameterTypes.map { it.toString() } == listOf("Ljava/lang/String;") && !method.isStatic() &&
    method.implementation?.instructions?.firstOrNull()?.let {
        it.opcode == Opcode.IGET_BOOLEAN && it.getReference<FieldReference>()?.definingClass == method.definingClass
    } == true

private fun Method.isStatic() = AccessFlags.STATIC.isSet(accessFlags)

/** Lets a background Hushfeed is putting on the card through its lock, and nothing else. */
internal fun MutableMethod.letGlassOnCard() =
    returnBooleanWhenOn("Glass sheets and menus", "$GLASS_SHEETS_EXTENSION->dressing()Z", false)

/** The separate banner, TUX warning, photo holder and two long-press implementations are
 * independent. Builds without one keep the existing comment and share sheet hooks. */
internal fun hookAdditionalGlass(inlineMenu: MutableMethod?, lookup: (String) -> MutableClass?) {
    lookup(IN_APP_ALERT_LAYOUT)?.methods?.singleOrNull {
        it.name == "<init>" && it.parameterTypes ==
            listOf("Landroid/content/Context;", "Landroid/util/AttributeSet;", "I")
    }?.apply {
        val code = implementation?.instructions ?: return@apply
        val end = code.indexOfLast { it.opcode == Opcode.RETURN_VOID }
        if (end >= 0) addInstructionsAtControlFlowLabel(end,
            "invoke-static/range {p0 .. p0}, $GLASS_SHEETS_EXTENSION->notificationCreated($VIEW)V")
    }

    lookup(INBOX_MENU)?.methods?.forEach { it.hookMessagePopup() }
    lookup(MOVING_MENU)?.methods?.singleOrNull {
        it.parameterTypes.lastOrNull() == "Ljava/lang/Enum;" && it.returnType.startsWith("LX/")
    }?.returnType?.let { type ->
        lookup(type)?.methods?.forEach { method ->
            if (method.hookMessagePopup() == 0) return@forEach
            method.hookHeldMessage()
            // The menu's view, the one class here that holds the helper dimming the list.
            val views = method.implementation?.instructions.orEmpty().filter { it.opcode == Opcode.CHECK_CAST }
                .mapNotNull { it.getReference<TypeReference>()?.type }.distinct()
            for (menu in views.mapNotNull(lookup)) {
                val helper = menu.methods.singleOrNull { it.name == "getMessageLongPressDecorationHelper" } ?: continue
                menu.methods.filter { it.returnType == "Landroid/animation/AnimatorSet;" && it.parameterTypes.isEmpty() }
                    .forEach { it.hookHeldMenuDim() }
                lookup(helper.returnType)?.methods?.singleOrNull {
                    it.returnType == "V" && it.parameterTypes.map(CharSequence::toString) == listOf(RECYCLER, VIEW, VIEW)
                }?.hookHeldListDim()
            }
        }
    }
    inlineMenu?.addInstruction(0,
        "invoke-static/range {p0 .. p1}, $GLASS_SHEETS_EXTENSION->messageMenuShown($VIEW$VIEW)V")

    // The monitor's typed overload identifies the obfuscated TUX DialogInterface implementation.
    lookup(MONITOR)?.methods?.mapNotNull { it.parameterTypes.singleOrNull()?.toString() }
        ?.filter { it.startsWith("LX/") }?.distinct()?.forEach { type ->
            lookup(type)?.takeIf { "Landroid/content/DialogInterface;" in it.interfaces }
                ?.methods?.forEach { it.hookAlertDialog() }
        }

    lookup(TUX_CARD)?.methods?.singleOrNull(::isCardLock)?.letGlassOnCard()

    val holder = lookup(PHOTOS) ?: return
    val page = holder.fields.singleOrNull { it.type == VIEW } ?: return
    holder.methods.singleOrNull {
        it.returnType == "V" && it.parameterTypes ==
            listOf(IMAGE, "Z", "Lcom/ss/android/ugc/aweme/model/SlidesImageLoadParams;")
    }?.apply {
        if ((implementation?.registerCount ?: 0) < 5) return@apply
        // TikTok runs this setter for every slide it binds, nearly always with no bitmap: the
        // picture is loaded into the page's own image view later. The local is free at entry and
        // the original instructions still get all four parameters.
        addInstructions(0, """
            move-object/from16 v0, p0
            iget-object v0, v0, $PHOTOS->${page.name}:$VIEW
            invoke-static {v0}, $GLASS_SHEETS_EXTENSION->photoBound($VIEW)V
        """.trimIndent())
        // Where the picture is on the page, for a square one the blur has to go on under (#866).
        val picture = photoPictureMethod(holder) ?: return@apply
        addInstructions(3, """
            const-string v0, "$picture"
            invoke-static {v0}, $GLASS_SHEETS_EXTENSION->photoPictureFrom(Ljava/lang/String;)V
            move-object/from16 v0, p0
            invoke-static {v0}, $GLASS_SHEETS_EXTENSION->photoHeldBy(Ljava/lang/Object;)V
        """.trimIndent())
    }
}

/**
 * Glass sheets and menus (#549). Each sheet's hooks are found on their own, before anything is
 * changed: one this build lacks is left out with a note (or fails the patch on a declared build,
 * where GlassSheetsAnchorsTest holds them all), that sheet stays as TikTok draws it, and the
 * extension reports it missing once the switch is on.
 */
internal fun resolveGlassSheets(
    patch: String,
    declared: Boolean,
    lookup: (String) -> MutableClass?,
): List<GlassSheetHook> {
    val found = mutableListOf<GlassSheetHook>()
    fun place(what: String, marker: String, resolve: () -> () -> Unit) {
        try {
            found += GlassSheetHook(marker, resolve())
        } catch (problem: Exception) {
            if (declared) throw problem
            println("[$patch] Left out glass on the $what: ${problem.message}")
        }
    }
    fun MutableClass.only(what: String, test: (Method) -> Boolean): MutableMethod =
        methods.singleOrNull(test) ?: throw PatchException("$patch: $type has no one $what.")
    fun owner(type: String) = lookup(type) ?: throw PatchException("$patch: $type is missing.")

    place("TUX sheets", "tuxSheetHooked") {
        val start = owner(TUX_BASE_SHEET).only("onStart", ::isSheetStart)
        if (tuxSheetDialogIndex(start) < 0) {
            throw PatchException("$patch: $TUX_BASE_SHEET.onStart no longer reads its dialog the way it did.")
        }
        val hook: () -> Unit = { start.hookTuxSheetStart(patch) }
        hook
    }
    place("comment sheet", "commentSheetHooked") {
        val created = owner(COMMENT_PAGE_BASE).only("onViewCreated", ::isViewCreated)
        val hook: () -> Unit = { created.hookCommentSheetCreated() }
        hook
    }
    for ((type, marker) in listOf(SIDEBAR_MENU_PAGE to "sidebarMenuHooked", PROFILE_PAGE_MENU to "pageMenuHooked")) {
        place("profile menu $type", marker) {
            val page = owner(type)
            // All three or none, so a page is never glassed with no way to know it closed.
            val created = page.only("onViewCreated", ::isViewCreated)
            val shown = page.only("onNodeShow", ::isNodeShow)
            val hidden = page.only("onNodeHide", ::isNodeHide)
            val hook: () -> Unit = {
                created.hookMenuPageCreated()
                shown.hookMenuPageShown()
                hidden.hookMenuPageHidden()
            }
            hook
        }
    }
    return found
}
