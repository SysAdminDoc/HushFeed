/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.shared.guardAtEntry
import app.morphe.patches.tiktok.shared.requireLocals
import app.morphe.util.addInstruction
import app.morphe.util.addInstructions
import app.morphe.util.getReference
import app.morphe.util.replaceInstruction
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val PET = "Lapp/morphe/extension/tiktok/inbox/StreakPet;"
private const val ACTION = "Lcom/ss/android/ugc/aweme/im/chatroom/api/actionbar/ActionBarButtonConf;"
private const val ACTION_TYPE = "Lcom/ss/android/ugc/aweme/im/chatroom/api/actionbar/ActionBarButtonType;"
private const val PANEL_ITEM = "Lcom/ss/android/ugc/aweme/im/strategy/businessconfig/PlusPanelItemState;"
private const val PANEL_TYPE = "Lcom/ss/android/ugc/aweme/im/pluspanel/api/PlusPanelItemType;"

internal object PetWidgetFingerprint : Fingerprint(
    definingClass = "Lcom/ss/android/ugc/aweme/im/streak/impl/pet/assem/StreakPetWidgetAssem;",
    name = "onViewCreated",
    isStatic = false,
    parameters = listOf("Landroid/view/View;"),
    returnType = "V",
)

/** The pet has its own frame. Leave the child's visibility, size and touch listener alone. */
internal fun MutableMethod.hidePetWidget() {
    addInstruction(0, "invoke-static/range {p1 .. p1}, $PET->onWidgetCreated(Landroid/view/View;)V")
}

internal object PetActionFingerprint : Fingerprint(
    definingClass = "Lcom/ss/android/ugc/aweme/im/sdk/chat/ui/base/assems/actionbar/SocialActionBarDataFetchAssem;",
    parameters = listOf(ACTION),
    isStatic = false,
    returnType = "L",
    filters = listOf(methodCall(definingClass = ACTION, name = "isShow")),
)

/** The action bar maps one button to a cell, or null for a button it doesn't show. */
internal fun MutableMethod.hidePetAction() {
    requireLocals("Notification controls", 2)
    guardAtEntry(
        "Notification controls",
        """
            move-object/from16 v0, p1
            iget-object v0, v0, $ACTION->type:Ljava/lang/Integer;
            sget-object v1, $ACTION_TYPE->STREAK_PET:$ACTION_TYPE
            invoke-virtual {v1}, $ACTION_TYPE->getValue()I
            move-result v1
            invoke-static {v0, v1}, $PET->hideAction(Ljava/lang/Integer;I)Z
        """.trimIndent(),
        """
            const/4 v0, 0x0
            return-object v0
        """,
    )
}

internal object PetPageFingerprint : Fingerprint(
    definingClass = "Lcom/ss/android/ugc/aweme/im/pluspanel/impl/ui/grid/PlusPanelGridPageCell;",
    name = "onBindItemView",
    isStatic = false,
    returnType = "V",
    filters = listOf(methodCall(definingClass = "Ljava/util/ArrayList;", name = "add")),
)

/**
 * The + panel constructs each cell with the original state in the next register, then adds
 * it to a fresh page list. The next iteration replaces the state and puts hasNext() in v0.
 * Keep the list, cell and state registers distinct from that scratch register.
 */
private fun petShortcutAdd(method: Method): Int {
    val code = method.implementation!!.instructions.toList()
    val addresses = code.runningFold(0) { address, instruction -> address + instruction.codeUnits }
    return code.indices.singleOrNull { i ->
        val add = code[i] as? FiveRegisterInstruction ?: return@singleOrNull false
        if (add.opcode != Opcode.INVOKE_VIRTUAL ||
            add.getReference<MethodReference>()?.toString() != "Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z"
        ) return@singleOrNull false
        val ctor = code.getOrNull(i - 1) as? RegisterRangeInstruction ?: return@singleOrNull false
        val target = ctor.getReference<MethodReference>() ?: return@singleOrNull false
        val next = code.getOrNull(i + 1) as? TwoRegisterInstruction ?: return@singleOrNull false
        val back = code.getOrNull(i + 2) as? OffsetInstruction ?: return@singleOrNull false
        val head = addresses.indexOf(addresses[i + 2] + back.codeOffset)
        val iterator = code.getOrNull(head) as? FiveRegisterInstruction ?: return@singleOrNull false
        val result = code.getOrNull(head + 1) as? OneRegisterInstruction ?: return@singleOrNull false
        val scratch = setOf(0, add.registerD + 1)
        ctor.opcode == Opcode.INVOKE_DIRECT_RANGE && target.name == "<init>" &&
            target.parameterTypes.firstOrNull()?.toString() == PANEL_ITEM &&
            ctor.startRegister == add.registerD && add.registerD in 1..14 &&
            add.registerC != 0 && add.registerC !in add.registerD..add.registerD + 1 &&
            next.opcode == Opcode.MOVE && next.registerB !in scratch && back.opcode == Opcode.GOTO &&
            iterator.getReference<MethodReference>()?.toString() == "Ljava/util/Iterator;->hasNext()Z" &&
            iterator.registerC !in scratch && result.opcode == Opcode.MOVE_RESULT && result.registerA == 0
    } ?: throw PatchException("Notification controls: the chat + panel no longer builds one shortcut at a time.")
}

internal fun MutableMethod.filterPetShortcut() {
    val index = petShortcutAdd(this)
    val add = implementation!!.instructions[index] as FiveRegisterInstruction
    val state = add.registerD + 1
    replaceInstruction(
        index,
        "invoke-static {v${add.registerC}, v${add.registerD}, v$state, v0}, " +
            "$PET->addShortcut(Ljava/util/List;Ljava/lang/Object;II)V",
    )
    addInstructions(
        index,
        """
            sget-object v0, $PANEL_TYPE->STREAK_PET:$PANEL_TYPE
            invoke-virtual {v0}, $PANEL_TYPE->getValue()I
            move-result v0
            iget v$state, v$state, $PANEL_ITEM->type:I
        """,
    )
}
