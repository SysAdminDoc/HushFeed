/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.favorites

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.util.addInstruction
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val PICKER = "Lapp/morphe/extension/tiktok/favorites/CollectionPicker;"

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
