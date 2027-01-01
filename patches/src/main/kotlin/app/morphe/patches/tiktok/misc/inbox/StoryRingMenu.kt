/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

/*
 * The menu a held story ring opens in the stories tray (#866). TikTok's servers pick one of two
 * for an account. One is a TUX dialog whose rows one lambda adds, all of them mutes. The other is a
 * small popup at the ring, built from a list of row objects, with a single mute. A row to the
 * profile goes in ahead of the mutes in both.
 */

internal const val STORY_RING_HOLD = "Lcom/ss/android/ugc/aweme/skylight/SkylightCellLongClickAbilityImpl;"
private const val STORY_RING_MENU_EXTENSION = "Lapp/morphe/extension/tiktok/inbox/StoryRingMenu;"
private const val USER = "Lcom/ss/android/ugc/aweme/profile/model/User;"
private const val CONTEXT = "Landroid/content/Context;"
private const val FUNCTION = "Lkotlin/jvm/functions/Function1;"
private const val CHARS = "Ljava/lang/CharSequence;"
private const val OBJECT = "Ljava/lang/Object;"

/** What the row needs from TikTok's lambda: the call that adds a row, the account and the screen. */
internal class StoryRingRows(val add: MethodReference, val user: FieldReference, val context: FieldReference)

internal fun storyRingRows(method: Method, owner: ClassDef): StoryRingRows? {
    if (method.name != "invoke" || method.returnType != OBJECT || method.parameterTypes.singleOrNull()?.toString() != OBJECT) return null
    if (owner.fields.none { it.type == STORY_RING_HOLD }) return null
    val user = owner.fields.singleOrNull { it.type == USER } ?: return null
    val context = owner.fields.singleOrNull { it.type == CONTEXT } ?: return null
    val code = method.implementation?.instructions?.toList() ?: return null
    // The list of rows comes in as the one argument, cast before anything else.
    val first = code.firstOrNull()?.takeIf { it.opcode == Opcode.CHECK_CAST } ?: return null
    val argument = method.implementation!!.registerCount - 1
    if ((first as OneRegisterInstruction).registerA != argument || argument > 15 || argument < 4) return null
    val rows = first.getReference<TypeReference>()?.type
    val add = code.mapNotNull { it.getReference<MethodReference>() }.filter {
        it.definingClass == rows && it.returnType == "V" &&
            it.parameterTypes.map(CharSequence::toString) == listOf("I", CHARS, FUNCTION)
    }.distinctBy { it.toString() }.singleOrNull() ?: return null
    return StoryRingRows(add, user, context)
}

internal object StoryRingMenuFingerprint : Fingerprint(
    name = "invoke",
    returnType = OBJECT,
    parameters = listOf(OBJECT),
    custom = { method, owner -> storyRingRows(method, owner) != null },
)

/** Adds the row before TikTok's own, the way it adds one: 2 is the style of a plain row. */
internal fun MutableMethod.addVisitProfileRow(owner: ClassDef) {
    val rows = storyRingRows(this, owner) ?: throw PatchException("the menu of a held story ring no longer adds its rows the way it did")
    addInstructionsWithLabels(
        1,
        """
            iget-object v0, p0, ${rows.context}
            iget-object v1, p0, ${rows.user}
            invoke-static { v0, v1 }, $STORY_RING_MENU_EXTENSION->profileRow($CONTEXT$OBJECT)$CHARS
            move-result-object v2
            if-eqz v2, :mutes
            invoke-static { v0, v1 }, $STORY_RING_MENU_EXTENSION->profileAction($CONTEXT$OBJECT)$OBJECT
            move-result-object v0
            check-cast v0, $FUNCTION
            const/4 v1, 0x2
            invoke-virtual { p1, v1, v2, v0 }, ${rows.add}
        """,
        ExternalLabel("mutes", getInstruction(1)),
    )
}

private const val VIEW = "Landroid/view/View;"
private const val LIST = "Ljava/util/List;"
private const val ACTION = "Lkotlin/jvm/functions/Function0;"
private val POPUP = listOf(VIEW, "Ljava/lang/String;", "I", ACTION, ACTION)
private val POPUP_ROW = listOf(CHARS, ACTION, "I", FUNCTION, "I", FUNCTION, "I", "Z", "Z", ACTION)

private fun Method.parameters() = parameterTypes.map(CharSequence::toString)

/** Where a held ring opens its menu. It has the account, which the popup's builder isn't given. */
internal object StoryRingHoldFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf(VIEW, USER, "Ljava/util/Set;", "Ljava/util/Map;"),
    custom = { method, owner -> owner.type == STORY_RING_HOLD && ringPopupCall(method) >= 0 },
)

/** Builds the popup from its one row. */
internal object StoryRingPopupFingerprint : Fingerprint(
    returnType = "V",
    parameters = POPUP,
    custom = { method, owner -> owner.type == STORY_RING_HOLD && ringPopupRows(method) >= 0 },
)

private fun ringPopupCall(method: Method) = method.implementation?.instructions?.indexOfFirst {
    it.getReference<MethodReference>()?.run {
        definingClass == STORY_RING_HOLD && parameterTypes.map(CharSequence::toString) == POPUP
    } == true
} ?: -1

/** The call that gives the popup its groups of rows, the only one in the builder that takes a list alone. */
internal fun ringPopupRows(method: Method) = method.implementation?.instructions?.indexOfFirst {
    it.opcode == Opcode.INVOKE_VIRTUAL && it.getReference<MethodReference>()?.run {
        returnType == "V" && parameterTypes.map(CharSequence::toString) == listOf(LIST)
    } == true
} ?: -1

/** Whether [row] is made the way StoryRingMenu.popupRow makes one. */
internal fun isRingPopupRow(row: ClassDef) =
    row.methods.filter { it.name == "<init>" && it.parameterTypes.size == POPUP_ROW.size }.singleOrNull()?.parameters() == POPUP_ROW

/** The class of the popup's rows: the first object the builder makes with words and an action. */
internal fun ringPopupRowType(method: Method) = method.implementation?.instructions?.firstNotNullOfOrNull {
    it.getReference<MethodReference>()?.takeIf { made ->
        made.name == "<init>" && made.parameterTypes.take(2).map(CharSequence::toString) == POPUP_ROW.take(2)
    }?.definingClass
}

/** Notes the held ring's account before the popup opens. */
internal fun MutableMethod.noteHeldStoryRing() {
    addInstruction(
        ringPopupCall(this),
        "invoke-static/range { p1 .. p2 }, $STORY_RING_MENU_EXTENSION->holding($VIEW$OBJECT)V",
    )
}

/** Puts the row ahead of the popup's own. */
internal fun MutableMethod.addVisitProfilePopupRow() {
    val index = ringPopupRows(this)
    val list = getInstruction<FiveRegisterInstruction>(index).registerD
    addInstructions(
        index,
        """
            invoke-static { v$list }, $STORY_RING_MENU_EXTENSION->popupRows($LIST)$LIST
            move-result-object v$list
        """,
    )
}

/** Both menus, found before either is changed. */
internal class StoryRingMenuHooks(
    private val sheet: MutableMethod,
    private val sheetClass: ClassDef,
    private val hold: MutableMethod,
    private val popup: MutableMethod,
) {
    fun install() {
        sheet.addVisitProfileRow(sheetClass)
        hold.noteHeldStoryRing()
        popup.addVisitProfilePopupRow()
    }
}
