/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.hdupload

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.addInstructionsAtControlFlowLabel
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction

internal const val ENCODE_SETTINGS = "Lcom/ss/android/vesdk/VEVideoEncodeSettings;"
internal const val MODEL = "Lcom/ss/android/ugc/aweme/shortvideo/edit/VideoPublishEditModel;"
internal const val CUT = "Lcom/ss/android/ugc/aweme/shortvideo/cut/CutVideoCompileSettings;"

internal object ImportRateFingerprint : Fingerprint(
    returnType = ENCODE_SETTINGS,
    parameters = listOf(CUT),
)

internal object PublishRateFingerprint : Fingerprint(
    returnType = ENCODE_SETTINGS,
    strings = listOf("smart_compile_result", "reset smart external settings"),
    custom = { method, _ -> method.parameterTypes.firstOrNull()?.toString() == MODEL },
)

/** Validate both sites before the patch makes any writes. Neither needs a scratch register. */
internal fun MutableMethod.prepareRateHook(importing: Boolean): () -> Unit {
    fun changed(): Nothing = throw PatchException("Unexpected video encoder layout in $definingClass->$name")
    val body = implementation ?: changed()
    val code = body.instructions
    if (!AccessFlags.STATIC.isSet(accessFlags) || parameterTypes.any { it == "J" || it == "D" }) changed()
    val firstArg = body.registerCount - parameterTypes.size
    val exit = code.indices.singleOrNull { code[it].opcode == Opcode.RETURN_OBJECT } ?: changed()
    val output = (code[exit] as OneRegisterInstruction).registerA

    // The publish builder reuses p0, but keeps its initial low-register copy of the edit model.
    val source = if (importing) firstArg else {
        val copy = code.first() as? TwoRegisterInstruction ?: changed()
        if (copy.opcode != Opcode.MOVE_OBJECT_FROM16 || copy.registerB != firstArg) changed()
        copy.registerA
    }
    if (source == output || source !in 0..15 || output !in 0..15) changed()
    for (op in code.drop(if (importing) 0 else 1)) {
        if (!op.opcode.setsRegister()) continue
        val register = (op as? OneRegisterInstruction)?.registerA ?: changed()
        if (register == source || (op.opcode.setsWideRegister() && register + 1 == source)) changed()
    }
    val hook = if (importing) "preserveImportRate" else "preservePublishRate"
    return {
        addInstructionsAtControlFlowLabel(
            exit,
            "invoke-static {v$source, v$output}, $EXTENSION->$hook(Ljava/lang/Object;Ljava/lang/Object;)V",
        )
    }
}
