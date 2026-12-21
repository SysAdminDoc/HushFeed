/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.captions

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patches.tiktok.misc.optimizer.isBranchTarget
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsAtControlFlowLabel
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val TOOLS = "Lapp/morphe/extension/tiktok/captions/CaptionTools;"

internal object CaptionTrackFilterFingerprint : Fingerprint(
    returnType = "V", parameters = listOf("L", "Z"),
    strings = listOf("stale_target_lang_hidden", "burned_in_dup_hidden"),
)

/** Both filters jump to HIDDEN instead of taking the user's caption choice. Record the distinction. */
internal fun MutableMethod.noteFilteredCaption(state: String) {
    fun missing(): Nothing = throw PatchException("Subtitle tools: cannot distinguish unavailable caption tracks.")
    val code = implementation!!.instructions
    val at = code.indices.singleOrNull { i ->
        if (code[i].opcode != Opcode.IF_NEZ || code.getOrNull(i + 1)?.opcode != Opcode.IF_NEZ ||
            code.getOrNull(i + 2)?.opcode != Opcode.IGET_OBJECT ||
            code[i + 2].getReference<FieldReference>()?.type != state) return@singleOrNull false
        val hidden = (code[i] as BuilderOffsetInstruction).target.location.index
        hidden == (code[i + 1] as BuilderOffsetInstruction).target.location.index &&
            code[hidden].getReference<FieldReference>()?.let { it.type == state && it.name == "HIDDEN" } == true
    } ?: missing()
    val filter = (code[at] as OneRegisterInstruction).registerA
    val stale = (code[at + 1] as OneRegisterInstruction).registerA
    val check = (0 until at).singleOrNull { i ->
        code[i].opcode == Opcode.INVOKE_STATIC && code[i + 1].opcode == Opcode.MOVE_RESULT &&
            (code[i + 1] as OneRegisterInstruction).registerA == filter &&
            code[i].getReference<MethodReference>()?.parameterTypes?.firstOrNull()?.toString() ==
                "Lcom/ss/android/ugc/aweme/feed/model/Aweme;"
    } ?: missing()
    val video = (code[check] as FiveRegisterInstruction).registerC
    if (maxOf(video, filter, stale) > 15 || (check + 2 until at).any { i ->
            code[i].opcode.setsRegister() && (code[i] as? OneRegisterInstruction)?.registerA in setOf(video, filter)
        }) missing()
    addInstructionsAtControlFlowLabel(at, """
        invoke-static { v$video, v$filter, v$stale }, $TOOLS->onTrackFiltered(Ljava/lang/Object;II)V
    """)
}

/**
 * TikTok stores its own visibility choice, then switches on a local copy to draw the cue.
 * Override just that copy. The ordinal's result register is free until the very next call.
 */
internal fun MutableMethod.hookAutoCaptions() {
    fun missing(): Nothing = throw PatchException("Subtitle tools: no local caption state switch in $definingClass->$name.")
    val body = implementation ?: missing()
    val code = body.instructions
    val p0 = body.registerCount - 5
    val state = parameterTypes[1].toString()
    if (!AccessFlags.PUBLIC.isSet(accessFlags) || AccessFlags.STATIC.isSet(accessFlags) ||
        !parameterTypes.last().toString().startsWith("L")) missing()
    val store = code.indices.singleOrNull { i ->
        code[i].opcode == Opcode.IPUT_OBJECT && code[i].getReference<FieldReference>()?.let {
            it.type == state && it.definingClass == definingClass
        } == true
    } ?: missing()
    val draw = store + 2
    val saved = code[store] as TwoRegisterInstruction
    val local = saved.registerA
    val call = code.getOrNull(draw) as? FiveRegisterInstruction ?: missing()
    val result = code.getOrNull(draw + 1) as? OneRegisterInstruction ?: missing()
    val scratch = result.registerA
    if (saved.registerB != p0 || local >= p0 || scratch >= p0 || local == scratch ||
        code[store + 1].opcode != Opcode.SGET_OBJECT || code[store + 1].getReference<FieldReference>()?.type != "[I" ||
        (code[store + 1] as OneRegisterInstruction).registerA in setOf(local, scratch) ||
        call.opcode != Opcode.INVOKE_VIRTUAL || call.registerC != local || call.registerCount != 1 ||
        call.getReference<MethodReference>()?.name != "ordinal" || result.opcode != Opcode.MOVE_RESULT ||
        isBranchTarget(draw)) missing()
    addInstructionsWithLabels(
        draw,
        """
            invoke-static/range { p0 .. p3 }, $TOOLS->expandForSound(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/Object;Ljava/lang/String;)Z
            move-result v$scratch
            if-eqz v$scratch, :native_caption
            sget-object v$local, $state->EXPANDED:$state
        """,
        ExternalLabel("native_caption", getInstruction(draw)),
    )
}

/** A volume change can occur halfway through a cue. Replay it with the same state and edit hint. */
internal fun MutableMethod.replayCaption(render: MutableMethod) {
    val parameters = render.parameterTypes.map { it.toString() }
    addInstructions(0, """
        check-cast p0, ${render.definingClass}
        check-cast p2, ${parameters[1]}
        check-cast p4, ${parameters[3]}
        invoke-virtual/range { p0 .. p4 }, ${render.definingClass}->${render.name}(${parameters.joinToString("")})V
        return-void
    """)
}
