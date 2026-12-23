/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.looping

import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.util.RegisterLiveness
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.getReference
import app.morphe.util.implementationOrPatchException
import app.morphe.util.singleOrPatchException
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

internal const val VIDEO_PAGER = "Lcom/ss/android/ugc/aweme/common/widget/VerticalViewPager;"
internal const val AUTO_TURN = "Lapp/morphe/extension/tiktok/interaction/AutoTurn;"
private const val SCROLLER = "Landroid/widget/Scroller;"

private fun Instruction.startsSlide() = getReference<MethodReference>()?.let {
    it.definingClass == SCROLLER && it.name == "startScroll" && it.parameterTypes.size == 5
} == true

/** The pager's note that auto scroll is turning the page, by the name of its one setter. */
internal fun ClassDef.autoPlayMark(): FieldReference =
    methods.single { it.name == "setIsTriggerByAutoPlay" }.implementation!!.instructions
        .filter { it.opcode == Opcode.IPUT_BOOLEAN }.mapNotNull { it.getReference<FieldReference>() }
        .singleOrPatchException("Auto advance: the pager's auto scroll mark")

/** The one method that slides the pager to a page, and reads that mark to pick the time it takes. */
internal fun ClassDef.pageSlide(mark: FieldReference): Method = methods.filter { method ->
    val code = method.implementation?.instructions?.toList() ?: return@filter false
    code.any(Instruction::startsSlide) &&
        code.any { it.opcode == Opcode.IGET_BOOLEAN && it.getReference<FieldReference>() == mark }
}.singleOrPatchException("Auto advance: the pager's slide")

/**
 * Lets the extension pick the scroller as the slide starts. The read of the pager's scroller is a
 * branch target, so the hook goes in after it, where every path passes.
 */
internal fun MutableMethod.chooseSlide(mark: FieldReference) {
    val code = implementationOrPatchException("Auto advance").instructions.toList()
    val start = code.indices.filter { code[it].startsSlide() }.singleOrPatchException("Auto advance: slide start")
    val holder = when (val call = code[start]) {
        is RegisterRangeInstruction -> call.startRegister
        is FiveRegisterInstruction -> call.registerC
        else -> throw PatchException("Auto advance: the slide starts in a new way")
    }
    val at = (start - 1 downTo maxOf(0, start - 4)).firstOrNull {
        code[it].opcode == Opcode.IGET_OBJECT && code[it].getReference<FieldReference>()?.type == SCROLLER &&
            (code[it] as TwoRegisterInstruction).registerA == holder
    } ?: throw PatchException("Auto advance: the slide's scroller isn't read where it starts")
    val field = code[at].getReference<FieldReference>()!!
    val pager = (code[at] as TwoRegisterInstruction).registerB
    val live = RegisterLiveness.of(this).liveInto(at + 1)
    val free = (0..15).firstOrNull { it != holder && it != pager && it !in live }
        ?: throw PatchException("Auto advance: no free register where the slide starts")
    if (maxOf(holder, pager) > 15 || pager == holder) {
        throw PatchException("Auto advance: the slide's scroller is in v$holder and the pager in v$pager")
    }
    addInstructions(
        at + 1,
        """
            iget-boolean v$free, v$pager, ${mark.definingClass}->${mark.name}:Z
            invoke-static {v$pager, v$holder, v$free}, $AUTO_TURN->scroller(Landroid/view/View;${SCROLLER}Z)$SCROLLER
            move-result-object v$holder
            iput-object v$holder, v$pager, ${field.definingClass}->${field.name}:$SCROLLER
        """,
    )
}

/**
 * The pager's choice of the page to turn to as a finger lets go, from the page on screen, how far
 * past it the pager is, the finger's speed and how far it went.
 */
internal fun ClassDef.pageAfterRelease(): Method = methods.filter { method ->
    method.implementation != null && method.returnType == "I" &&
        method.parameterTypes.map(Any::toString) == listOf("I", "F", "I", "I")
}.singleOrPatchException("Slower swipes: the page a finger lets go on")

/**
 * Lets the extension move that page and offset for a finger that caught a slowed slide, so a second
 * swipe counts from the page the first one was going to (#799). TikTok's own rules then pick.
 */
internal fun MutableMethod.startReleaseFromHeading() {
    if (implementationOrPatchException("Slower swipes").registerCount < 7) {
        throw PatchException("Slower swipes: no free registers where a finger lets go")
    }
    addInstructionsWithLabels(
        0,
        """
            invoke-static/range {p0 .. p4}, $AUTO_TURN->letGoAt(Landroid/view/View;IFII)F
            move-result v0
            const/4 v1, 0x0
            cmpg-float v1, v0, v1
            if-ltz v1, :tiktok
            float-to-int p1, v0
            int-to-float v1, p1
            sub-float p2, v0, v1
        """,
        ExternalLabel("tiktok", getInstruction(0)),
    )
}
