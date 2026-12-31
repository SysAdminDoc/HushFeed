/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.navigation

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patches.tiktok.interaction.feedtoolbar.LiteTopBarIconFingerprint
import app.morphe.patches.tiktok.shared.requireLocals
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsAtControlFlowLabel
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.WideLiteralInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

internal const val LITE_SEARCH_TAB = "Lapp/morphe/extension/tiktok/navigation/LiteSearchTab;"
private const val SEARCH_TAB_PATCH = "Feed tab navigation on TikTok Lite"
private const val LITE_HOME_PAGE = "Lcom/ss/android/ugc/aweme/main/homepage/fragment/MainPageFragment;"
private const val FAMILY_PAIRING = "Lcom/ss/android/ugc/tiktok/pns/family/pairing/api/IFamilyPairingService;"
private const val CLICK_LISTENER = "Landroid/view/View\$OnClickListener;"
private const val STRING = "Ljava/lang/String;"

/**
 * TikTok Lite's magnifier (`LX/LF8;` on 47.8.2, #860): the small maker of the top bar item named
 * search, which carries the icon Lite draws for it.
 */
internal fun isLiteMagnifier(method: Method, item: String): Boolean {
    if (method.name != "invoke" || method.parameterTypes.isNotEmpty()) return false
    val code = method.implementation?.instructions?.toList() ?: return false
    val first = code.firstOrNull()?.takeIf { it.opcode == Opcode.NEW_INSTANCE } ?: return false
    return first.getReference<TypeReference>()?.type == item &&
        code.getOrNull(1)?.getReference<StringReference>()?.string == "search"
}

/** The icon in [method], the first number it loads that's too wide to be anything but a resource. */
internal fun liteMagnifierIcon(method: Method): Int =
    method.implementation!!.instructions.firstOrNull { it.opcode == Opcode.CONST }
        ?.let { (it as WideLiteralInstruction).wideLiteral.toInt() }
        ?: throw PatchException("$SEARCH_TAB_PATCH: the top bar's magnifier has no icon.")

/**
 * What the magnifier's tap does (`MainFragment.LLILZ` on 47.8.2). It first asks whether Family
 * Pairing turned search off for the account, and shows that instead of the search page when it did.
 */
internal object LiteTopBarTapFingerprint : Fingerprint(
    definingClass = "Lcom/ss/android/ugc/aweme/main/homepage/fragment/MainFragment;",
    returnType = "V",
    strings = listOf("search", "press_start_time", "searchTransfer"),
)

/** The two calls behind that question: the one that hands over the service, and the service's answer. */
internal fun liteSearchOffCalls(tap: Method): Pair<String, String> {
    val calls = tap.implementation!!.instructions.mapNotNull { instruction ->
        instruction.getReference<MethodReference>()?.let { instruction.opcode to it }
    }
    val service = calls.firstOrNull { (opcode, call) -> opcode == Opcode.INVOKE_STATIC && call.returnType == FAMILY_PAIRING }
    val answer = calls.firstOrNull { (opcode, call) ->
        opcode == Opcode.INVOKE_INTERFACE && call.definingClass == FAMILY_PAIRING && call.returnType == "Z" &&
            call.parameterTypes.isEmpty()
    }
    if (service == null || answer == null) {
        throw PatchException("$SEARCH_TAB_PATCH: the magnifier no longer asks whether search is off.")
    }
    return service.second.toString() to answer.second.toString()
}

/** The view of one bottom tab (`LX/Kwi;` on 47.8.2), which the home page takes with every change of tab. */
internal fun liteBottomTabView(page: ClassDef): String = page.methods.filter { method ->
    method.returnType == "Z" && method.parameterTypes.size == 4 &&
        method.parameterTypes.drop(2).map(CharSequence::toString) ==
        listOf("Ljava/util/Map;", "Lkotlin/jvm/functions/Function0;")
}.map { it.parameterTypes[1].toString() }.distinct().singleOrNull()
    ?: throw PatchException("$SEARCH_TAB_PATCH: the home page no longer takes a tab the same way.")

private fun Instruction.calls(owner: String?, name: String, parameters: List<String>) =
    getReference<MethodReference>()?.let { call ->
        (owner == null || call.definingClass == owner) && call.name == name &&
            call.parameterTypes.map(CharSequence::toString) == parameters
    } == true

private fun Method.isStatic() = AccessFlags.STATIC.isSet(accessFlags)

/** Where the tab view writes a name from its resources, with the tab in its first parameter. */
internal fun isLiteTabNamer(method: Method): Boolean = !method.isStatic() && method.returnType == "V" &&
    method.parameterTypes.size == 3 && method.parameterTypes.drop(1).map(CharSequence::toString) == listOf("Z", "I") &&
    method.implementation?.instructions?.any { it.calls("Landroid/widget/TextView;", "setText", listOf("I")) } == true

/** Where the tab view draws a tab's icon, with the tab in its second parameter. */
internal fun isLiteTabDrawer(method: Method): Boolean = method.isStatic() && method.returnType == "V" &&
    method.parameterTypes.size == 4 && method.parameterTypes.drop(2).map(CharSequence::toString) == listOf("Z", "I") &&
    method.implementation?.instructions?.any { it.calls(null, "setIconRes", listOf("I")) } == true

/** The one String a tab keeps: its tag. */
internal fun liteTabTag(item: ClassDef): String {
    val fields = item.fields.filter { it.type == STRING && !AccessFlags.STATIC.isSet(it.accessFlags) }
    val field = fields.singleOrNull()
        ?: throw PatchException("$SEARCH_TAB_PATCH: a bottom tab keeps ${fields.size} strings, not just its tag.")
    return "${field.definingClass}->${field.name}:$STRING"
}

/**
 * Hands the name to the extension once Lite has written it. Both of Lite's ways of writing one, a
 * resource and a text, come back together on the call right after, and the register the next
 * instruction loads is free there.
 */
internal fun MutableMethod.nameLiteSearchTab(tag: String) {
    val code = implementation!!.instructions.toList()
    val write = code.indexOfFirst { it.calls("Landroid/widget/TextView;", "setText", listOf("I")) }
    val label = (code[write] as FiveRegisterInstruction).registerC
    val tab = implementation!!.registerCount - 3
    val look = code.getOrNull(write + 1) as? FiveRegisterInstruction
    val next = code.getOrNull(write + 2) as? TwoRegisterInstruction
    if (look == null || look.opcode != Opcode.INVOKE_STATIC || look.registerC != label ||
        next == null || next.opcode != Opcode.IGET_OBJECT || next.registerB != tab ||
        next.registerA == label || next.registerA == tab || tab > 15
    ) {
        throw PatchException("$SEARCH_TAB_PATCH: a bottom tab's name is no longer written the same way.")
    }
    addInstructionsAtControlFlowLabel(
        write + 1,
        """
            iget-object v${next.registerA}, v$tab, $tag
            invoke-static { v$label, v${next.registerA} }, $LITE_SEARCH_TAB->name(Landroid/widget/TextView;$STRING)V
        """,
    )
}

/** Lite's icon goes through the extension right before it's drawn, with the magnifier beside it. */
internal fun MutableMethod.drawLiteSearchTab(tag: String, magnifier: Int) {
    val code = implementation!!.instructions.toList()
    val draw = code.indexOfFirst { it.calls(null, "setIconRes", listOf("I")) }
    val icon = (code[draw] as FiveRegisterInstruction).registerD
    val tab = implementation!!.registerCount - 3
    // The locals nothing has written by then are free: Lite only loads the alpha into them after.
    val free = (0 until implementation!!.registerCount - 4).filter { it != icon }
    if (free.size < 2 || tab > 15 || icon >= implementation!!.registerCount - 4) {
        throw PatchException("$SEARCH_TAB_PATCH: no room beside a bottom tab's icon.")
    }
    addInstructionsAtControlFlowLabel(
        draw,
        """
            iget-object v${free[0]}, v$tab, $tag
            const v${free[1]}, $magnifier
            invoke-static { v$icon, v${free[1]}, v${free[0]} }, $LITE_SEARCH_TAB->icon(II$STRING)I
            move-result v$icon
        """,
    )
}

/** A tap on a bottom tab goes past the extension first, and ends there when that opened search. */
internal fun MutableMethod.tapLiteSearchTab() {
    requireLocals(SEARCH_TAB_PATCH, 1)
    addInstructionsWithLabels(
        0,
        """
            invoke-static/range { p1 .. p1 }, $LITE_SEARCH_TAB->opens(Landroid/view/View;)Z
            move-result v0
            if-eqz v0, :lite
            return-void
        """,
        ExternalLabel("lite", getInstruction(0)),
    )
}

/** Whether [owner] listens for taps on a bottom tab: it keeps the tab's [view] and the [item] it's made from. */
internal fun listensForLiteTab(owner: ClassDef, view: String, item: String): Boolean =
    CLICK_LISTENER in owner.interfaces && owner.fields.map { it.type }.containsAll(listOf(view, item))

/** Finds everything the Search tab needs before it writes to any of it. */
internal fun hookLiteSearchTab() {
    val topBarItem = LiteTopBarIconFingerprint.classDef.type
    val magnifiers = Fingerprint(custom = { method, _ -> isLiteMagnifier(method, topBarItem) }).matchAllOrNull().orEmpty()
    val magnifier = magnifiers.singleOrNull()
        ?: throw PatchException("$SEARCH_TAB_PATCH: expected one magnifier in the top bar, found ${magnifiers.size}.")
    val icon = liteMagnifierIcon(magnifier.method)
    val (service, answer) = liteSearchOffCalls(LiteTopBarTapFingerprint.method)

    val view = liteBottomTabView(classDefBy(LITE_HOME_PAGE))
    val tabView = mutableClassDefBy(view)
    val namer = tabView.methods.filter { isLiteTabNamer(it) }.singleOrNull()
        ?: throw PatchException("$SEARCH_TAB_PATCH: $view no longer names its tab in one place.")
    val item = namer.parameterTypes[0].toString()
    val drawer = tabView.methods.filter { isLiteTabDrawer(it) && it.parameterTypes[1].toString() == item }.singleOrNull()
        ?: throw PatchException("$SEARCH_TAB_PATCH: $view no longer draws its tab in one place.")
    val tag = liteTabTag(classDefBy(item))
    val taps = Fingerprint(
        name = "onClick",
        returnType = "V",
        parameters = listOf("Landroid/view/View;"),
        custom = { _, owner -> listensForLiteTab(owner, view, item) },
    ).matchAllOrNull().orEmpty()
    val tap = taps.singleOrNull()
        ?: throw PatchException("$SEARCH_TAB_PATCH: expected one listener for a bottom tab, found ${taps.size}.")

    mutableClassDefBy(LITE_SEARCH_TAB).methods.single { it.name == "searchIsOff" }.addInstructions(
        0,
        """
            invoke-static {}, $service
            move-result-object v0
            invoke-interface { v0 }, $answer
            move-result v0
            return v0
        """,
    )
    namer.nameLiteSearchTab(tag)
    drawer.drawLiteSearchTab(tag, icon)
    tap.method.tapLiteSearchTab()
}
