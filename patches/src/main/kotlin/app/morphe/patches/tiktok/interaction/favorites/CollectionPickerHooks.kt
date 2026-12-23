/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.favorites

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.util.addInstruction
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private const val PICKER = "Lapp/morphe/extension/tiktok/favorites/CollectionPicker;"

/** The list on Profile > Favorites > Collections. The class kept its name. */
internal const val COLLECTION_LIST =
    "Lcom/ss/android/ugc/aweme/favorites/business/collection/assem/CollectionListMainUIAssem;"
private const val COLLECTION_DETAIL =
    "Lcom/ss/android/ugc/aweme/favorites/business/collection/CollectionDetail;"

/**
 * Where the code filling that list asks it whether the list is yours, right before it builds an
 * empty collection and inserts it as the create row, or null when this method doesn't do that.
 * The list is asked the same thing for its lock icons and its paging, which keep their answer.
 */
internal fun Method.createRowCheck(): Int? {
    val code = implementation?.instructions?.toList() ?: return null
    fun call(i: Int) = code[i].getReference<MethodReference>()
    val insert = code.indices.firstOrNull {
        call(it)?.let { ref -> ref.name == "insertData" && ref.parameterTypes.joinToString("") == "Ljava/lang/Object;I" } == true
    } ?: return null
    val row = (0 until insert).lastOrNull {
        code[it].opcode == Opcode.NEW_INSTANCE && code[it].getReference<TypeReference>()?.type == COLLECTION_DETAIL
    } ?: return null
    return (0 until row).lastOrNull {
        val ref = call(it)
        ref?.definingClass == COLLECTION_LIST && ref.returnType == "Z" && ref.parameterTypes.isEmpty()
    }?.takeIf { code[it + 1].opcode == Opcode.MOVE_RESULT && code[it + 2].opcode == Opcode.IF_EQZ }
}

/** The method that fills the Collections list on your profile, create row first. */
internal object FillCollectionListFingerprint : Fingerprint(
    returnType = "Ljava/lang/Object;",
    strings = listOf("personal_homepage"),
    custom = { method, _ -> method.createRowCheck() != null },
)

/** Leaves the create row out of that list while `Hide Create new collection` is on (#783). */
internal fun MutableMethod.hookCreateRow() {
    val asked = createRowCheck() ?: throw PatchException("The Collections list on the profile changed")
    val answer = (implementation!!.instructions[asked + 1] as OneRegisterInstruction).registerA
    addInstructions(asked + 2, """
        invoke-static/range { v$answer .. v$answer }, $PICKER->createRow(I)I
        move-result v$answer
    """)
}

internal fun hookCollectionPicker(popup: MutableMethod, sheet: MutableMethod) {
    fun changed(): Nothing = throw PatchException("Unexpected quick collection picker layout")
    val code = popup.implementation!!.instructions
    fun call(i: Int) = code.getOrNull(i)?.getReference<MethodReference>()
    fun field(i: Int) = code.getOrNull(i)?.getReference<FieldReference>()
    fun literal(i: Int) = (code.getOrNull(i) as? NarrowLiteralInstruction)?.narrowLiteral

    // Both the pinned-collection check and the actual view loop take the same first three.
    val takes = code.indices.filter {
        val ref = call(it)
        ref?.returnType == "Ljava/util/List;" &&
            ref.parameterTypes.joinToString("") == "Ljava/lang/Iterable;I"
    }
    if (takes.size != 2 || literal(takes.first() - 1) != 3) changed()
    val first = code[takes.first()] as FiveRegisterInstruction
    if ((code[takes.last()] as FiveRegisterInstruction).registerD != first.registerD) changed()
    val threshold = code.indices.singleOrNull {
        literal(it) == 4 && call(it - 2)?.name == "size" && code[it + 1].opcode == Opcode.IF_LT
    } ?: changed()
    val compare = (code[threshold] as OneRegisterInstruction).registerA

    // The dialog constructor receives Create, choose, and More callbacks, in that order.
    // Follow the same More callback and dismiss cleanup without displaying the quick dialog.
    val listen = code.indices.singleOrNull { call(it)?.name == "setOnDismissListener" } ?: changed()
    val store = listen - 2
    val init = code.getOrNull(store - 1) as? RegisterRangeInstruction ?: changed()
    val args = call(store - 1)?.parameterTypes?.map { it.toString() } ?: changed()
    if (args.size != 8 || args[2] != args[4] || args[0] != "Landroid/content/Context;" ||
        code[store].opcode != Opcode.SPUT_OBJECT || code[store + 1].opcode != Opcode.SGET_OBJECT ||
        call(store - 1)?.name != "<init>" || call(store - 1)?.definingClass != field(store)?.type
    ) changed()
    val more = init.startRegister + 5
    val listener = field(store + 1) ?: changed()
    val listenCall = code[listen] as FiveRegisterInstruction
    val dialog = listenCall.registerC
    val scratch = listenCall.registerD
    val cleanup = (0 until store).singleOrNull {
        code[it].opcode == Opcode.SPUT_OBJECT && field(it) == field(store) &&
            code[it + 1].opcode == Opcode.SPUT_BOOLEAN
    } ?: changed()

    // One layout puts Create in the adapter. The other binds a header button on the sheet.
    val setup = sheet.implementation!!.instructions
    val button = setup.indices.singleOrNull {
        val ref = setup[it].getReference<MethodReference>()
        ref?.parameterTypes?.joinToString("") == "Landroid/view/View\$OnClickListener;Landroid/view/View;" &&
            setup[it - 1].getReference<MethodReference>()?.parameterTypes?.size == 3
    } ?: changed()
    val view = (setup[button] as FiveRegisterInstruction).registerD
    if (!(takes.first() < store && listen < threshold)) changed()

    popup.addInstructions(threshold + 1, """
        invoke-static {}, $PICKER->moreAt()I
        move-result v$compare
    """)
    popup.addInstructionsWithLabels(
        store,
        """
            invoke-static {}, $PICKER->openAll()Z
            move-result v$scratch
            if-eqz v$scratch, :quick_list
            invoke-interface/range {v$more .. v$more}, Lkotlin/jvm/functions/Function0;->invoke()Ljava/lang/Object;
            sget-object v$scratch, $listener
            invoke-interface {v$scratch, v$dialog}, Landroid/content/DialogInterface${'$'}OnDismissListener;->onDismiss(Landroid/content/DialogInterface;)V
            goto/16 :reset_picker
        """,
        ExternalLabel("quick_list", code[store]),
        ExternalLabel("reset_picker", code[cleanup]),
    )
    popup.addInstructions(takes.first(), """
        invoke-static {v${first.registerC}}, $PICKER->orderQuick(Ljava/util/List;)V
        invoke-static {}, $PICKER->count()I
        move-result v${first.registerD}
    """)
    sheet.addInstruction(button + 1, "invoke-static {v$view}, $PICKER->hideCreate(Landroid/view/View;)V")
}
