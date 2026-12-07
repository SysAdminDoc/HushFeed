/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.navigation

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.addInstructionsAtControlFlowLabel
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val LITE_TABS_EXTENSION = "Lapp/morphe/extension/tiktok/navigation/NavigationTabsFilter;"
private const val LITE_SHOP_TAB = "SHOP_MALL"

/**
 * TikTok Lite's list of top tabs (#629): the static getter that takes Shop out of the list the
 * server or the build's default gives, comparing each tab's tag with SHOP_MALL. Every top tab
 * Lite lays out comes through it.
 */
internal object LiteTopTabsFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
    returnType = "Ljava/util/List;",
    parameters = listOf(),
    strings = listOf(LITE_SHOP_TAB),
)

/** TikTok Lite's home page, which reads its bottom tab list when its view is made (#629). */
internal object LiteBottomTabsFingerprint : Fingerprint(
    definingClass = "Lcom/ss/android/ugc/aweme/main/homepage/fragment/MainPageFragment;",
    name = "onViewCreated",
    returnType = "V",
    parameters = listOf("Landroid/view/View;", "Landroid/os/Bundle;"),
    strings = listOf(LITE_SHOP_TAB),
)

/** The one String field [method] reads off its tab items: where Lite keeps a tab's tag. */
internal fun liteTopTabTagField(method: Method): String {
    val names = method.implementation!!.instructions
        .filter { it.opcode == Opcode.IGET_OBJECT }
        .mapNotNull { it.getReference<FieldReference>() }
        .filter { it.type == "Ljava/lang/String;" }
        .map { it.name }
        .toSet()
    return names.singleOrNull()
        ?: throw PatchException("Feed tab navigation on TikTok Lite: expected one tab tag read in the top tab list, found $names.")
}

/**
 * Every list the top tab getter answers goes through the filter on its way out, with the name
 * of the field the tag sits in. The register beside the returned one is free there.
 */
internal fun MutableMethod.filterLiteTopTabs() {
    val field = liteTopTabTagField(this)
    val returns = implementation!!.instructions.withIndex()
        .filter { it.value.opcode == Opcode.RETURN_OBJECT }
        .map { it.index to (it.value as OneRegisterInstruction).registerA }
    if (returns.isEmpty()) throw PatchException("Feed tab navigation on TikTok Lite: the top tab list never returns.")
    val registers = implementation!!.registerCount
    returns.asReversed().forEach { (index, list) ->
        val spare = (0 until minOf(registers, 16)).firstOrNull { it != list }
        if (spare == null || list >= 16) {
            throw PatchException("Feed tab navigation on TikTok Lite: no room beside the top tab list's return.")
        }
        addInstructionsAtControlFlowLabel(
            index,
            """
                const-string v$spare, "$field"
                invoke-static {v$list, v$spare}, $LITE_TABS_EXTENSION->filterLiteTopTabs(Ljava/util/List;Ljava/lang/String;)Ljava/util/List;
                move-result-object v$list
            """,
        )
    }
}

/**
 * Where the home page starts on its final bottom tab list: the walk over it that collects each
 * tab's tag for the static list of tag names, the last list walk before that list is stored.
 * [list] holds the tabs, [spare] is the iterator's register, written right after, and [field]
 * is the tag field the walk reads.
 */
internal class LiteBottomTabsSite(val index: Int, val list: Int, val spare: Int, val field: String)

internal fun liteBottomTabsSite(method: Method): LiteBottomTabsSite? {
    val instructions = method.implementation?.instructions?.toList() ?: return null
    val stored = instructions.indexOfFirst {
        it.opcode == Opcode.SPUT_OBJECT && it.getReference<FieldReference>()?.type == "Ljava/util/List;"
    }
    if (stored < 0) return null
    val walk = (stored - 1 downTo 0).firstOrNull { index ->
        val instruction = instructions[index]
        val callee = instruction.getReference<MethodReference>()
        instruction.opcode == Opcode.INVOKE_INTERFACE && callee?.name == "iterator" &&
            callee.definingClass == "Ljava/util/List;"
    } ?: return null
    val list = (instructions[walk] as FiveRegisterInstruction).registerC
    val result = instructions.getOrNull(walk + 1)
    if (result?.opcode != Opcode.MOVE_RESULT_OBJECT) return null
    val spare = (result as OneRegisterInstruction).registerA
    val fields = instructions.subList(walk, stored)
        .filter { it.opcode == Opcode.IGET_OBJECT }
        .mapNotNull { it.getReference<FieldReference>() }
        .filter { it.type == "Ljava/lang/String;" }
        .map { it.name }
        .toSet()
    val field = fields.singleOrNull() ?: return null
    if (spare == list || list >= 16 || spare >= 16) return null
    return LiteBottomTabsSite(walk, list, spare, field)
}

/** The bottom tab list goes through the filter before the home page lays out a tab for it. */
internal fun MutableMethod.filterLiteBottomTabs() {
    val site = liteBottomTabsSite(this)
        ?: throw PatchException("Feed tab navigation on TikTok Lite: the home page no longer walks its bottom tab list where it did.")
    addInstructionsAtControlFlowLabel(
        site.index,
        """
            const-string v${site.spare}, "${site.field}"
            invoke-static {v${site.list}, v${site.spare}}, $LITE_TABS_EXTENSION->filterLiteBottomTabs(Ljava/util/List;Ljava/lang/String;)Ljava/util/List;
            move-result-object v${site.list}
        """,
    )
}
