/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.util

import app.morphe.patcher.extensions.InstructionExtensions.addInstruction as patcherAddInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions as patcherAddInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels as patcherAddInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction as patcherReplaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patcher.util.smali.toInstructions
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderInstruction
import com.android.tools.smali.dexlib2.iface.instruction.PayloadInstruction

/*
 * The patcher's inline smali, checked.
 *
 * morphe-patcher's smali compiler never reads its tree walker's error count, so an instruction
 * whose register doesn't fit its operand is left out of the output instead of refused: p0 in
 * `iget-object v0, p0, ...` or `invoke-static {p0}, ...` when the method has more than 16
 * registers. A dropped hook call is silent; the patch applies, the dex verifies and the hook
 * never runs (found by the Hushfacebook anchor audit, 2026-09-26). Patcher 2.9.0 writes such a
 * call in its range form, one for one, and moves any other such register through a temporary
 * one, which adds an instruction. These keep the patcher's
 * names and count what the compiler kept against the instruction lines the patch wrote, so a
 * drop or an added move stops the patch and names the method. Patches import these, never the patcher's own; a
 * contract test holds that.
 */

fun MutableMethod.addInstruction(index: Int, smali: String) =
    keepsEvery(smali, index) { patcherAddInstruction(index, smali) }

fun MutableMethod.addInstruction(smali: String) =
    keepsEvery(smali, implementation!!.instructions.size) { patcherAddInstruction(smali) }

fun MutableMethod.addInstructions(index: Int, smali: String) =
    keepsEvery(smali, index) { patcherAddInstructions(index, smali) }

fun MutableMethod.addInstructions(smali: String) =
    keepsEvery(smali, 0) { patcherAddInstructions(0, smali) }

fun MutableMethod.addInstructionsWithLabels(index: Int, smali: String, vararg externalLabels: ExternalLabel) =
    keepsEvery(smali, index) { patcherAddInstructionsWithLabels(index, smali, *externalLabels) }

fun MutableMethod.addInstructionsWithLabels(smali: String, vararg externalLabels: ExternalLabel) =
    keepsEvery(smali, 0) { patcherAddInstructionsWithLabels(0, smali, *externalLabels) }

/** Compile the full stream first: the single-instruction API can silently take just its first opcode. */
fun MutableMethod.replaceInstruction(index: Int, smali: String) {
    fun refused() = PatchException(
        "$definingClass->$name: expected one replacement at $index with ${implementation!!.registerCount} registers: $smali",
    )
    val written = try {
        smaliInstructionCount(smali, countNops = true)
    } catch (_: PatchException) {
        throw refused()
    }
    if (written != 1) throw refused()
    val replacement = try {
        smali.toInstructions(this).singleOrNull()
    } catch (_: IllegalStateException) {
        // Patcher can turn an invoke with high arguments into a range call. Let the checked
        // plural API try it on a copy, so a required staging move never changes the host.
        if (!smali.trimStart().startsWith("invoke-")) throw refused()
        val trial = cloneMutable()
        val code = trial.implementation!!.instructions
        val size = code.size
        trial.addInstructions(index, smali)
        if (code.size != size + 1) throw refused()
        code[index]
    } ?: throw refused()
    replaceInstruction(index, replacement)
}

/** A register can fit the opcode and still be outside this method's frame. */
private fun MutableMethod.checked(instruction: BuilderInstruction): BuilderInstruction {
    val size = implementation!!.registerCount
    val registers = instruction.namedRegisters()
    if (size !in 0..65535 || registers.withIndex().any { (position, register) ->
            register !in 0 until size || (register == size - 1 && instruction.opcode.wideWord(position))
        }
    ) {
        throw PatchException("$definingClass->$name: ${instruction.opcode} uses $registers with only $size registers")
    }
    return instruction
}

// Invokes already list both words. Field owners, array indices and shift distances are single words.
private fun Opcode.wideWord(position: Int): Boolean = when (this) {
    Opcode.RETURN_WIDE, Opcode.APUT_WIDE, Opcode.SPUT_WIDE, Opcode.IPUT_WIDE,
    Opcode.SPUT_WIDE_VOLATILE, Opcode.IPUT_WIDE_VOLATILE, Opcode.IPUT_WIDE_QUICK -> position == 0
    Opcode.CMPL_DOUBLE, Opcode.CMPG_DOUBLE, Opcode.CMP_LONG -> position > 0
    Opcode.DOUBLE_TO_FLOAT, Opcode.DOUBLE_TO_INT, Opcode.LONG_TO_FLOAT, Opcode.LONG_TO_INT -> position == 1
    Opcode.INT_TO_DOUBLE, Opcode.INT_TO_LONG, Opcode.FLOAT_TO_LONG, Opcode.FLOAT_TO_DOUBLE,
    Opcode.AGET_WIDE, Opcode.IGET_WIDE, Opcode.IGET_WIDE_VOLATILE, Opcode.IGET_WIDE_QUICK,
    Opcode.SHL_LONG_2ADDR, Opcode.SHR_LONG_2ADDR, Opcode.USHR_LONG_2ADDR -> position == 0
    Opcode.SHL_LONG, Opcode.SHR_LONG, Opcode.USHR_LONG -> position < 2
    else -> setsWideRegister()
}

fun MutableMethod.replaceInstruction(index: Int, instruction: BuilderInstruction) {
    if (instruction is PayloadInstruction) {
        throw PatchException("$definingClass->$name: cannot replace instruction $index with a payload table")
    }
    patcherReplaceInstruction(index, checked(instruction))
}

fun MutableMethod.addInstruction(index: Int, instruction: BuilderInstruction) =
    patcherAddInstruction(index, checked(instruction))

fun MutableMethod.addInstruction(instruction: BuilderInstruction) =
    patcherAddInstruction(checked(instruction))

fun MutableMethod.addInstructions(index: Int, instructions: List<BuilderInstruction>) =
    patcherAddInstructions(index, instructions.onEach { checked(it) })

fun MutableMethod.addInstructions(instructions: List<BuilderInstruction>) =
    patcherAddInstructions(instructions.onEach { checked(it) })

private inline fun MutableMethod.keepsEvery(smali: String, index: Int, add: () -> Unit) {
    val written = smaliInstructionCount(smali)
    val before = countedInstructions()
    val body = implementation!!
    // A nearby goto can widen on insertion. Its location stays the same even when the instruction changes.
    val previous = body.instructions.getOrNull(index - 1)?.location
    val next = body.instructions.getOrNull(index)?.location
    // When the compiler leaves out every instruction, the patcher asks the empty result for its
    // first one instead of saying why.
    val kept = try {
        add()
        countedInstructions() - before
    } catch (_: NoSuchElementException) {
        0
    }
    if (kept != written) {
        throw PatchException(
            "$definingClass->$name: the inline smali compiler kept $kept of $written instructions. " +
                "A register the operand can't hold (a p register above v15 in a 4-bit operand, " +
                "with ${implementation!!.registerCount} registers here) is the usual cause: " +
                smali.trim().lines().joinToString(" | ") { it.trim() },
        )
    }
    val code = implementation!!.instructions
    var remaining = kept
    // Branch widening can also realign a payload earlier in the method.
    val first = previous?.let { it.index + 1 } ?: 0
    var at = first
    while (remaining > 0 && at < code.size) {
        val instruction = code[at++]
        if (instruction.opcode == Opcode.NOP) continue
        try {
            checked(instruction)
        } catch (failure: PatchException) {
            // A rejected optional hook must not leave its out-of-frame instruction in the host.
            val end = next?.index ?: code.size
            for (i in end - 1 downTo first) body.removeInstruction(i)
            throw failure
        }
        remaining--
    }
}

/**
 * The method's instructions without its nops. dexlib2 keeps every switch and array payload on a
 * four-byte boundary by adding or taking away a nop before it whenever an insert moves it, so a
 * one-instruction hook in a method with a payload can leave the count where it was or raise it
 * by two (Disable telemetry, Playback speed, Region spoof and the browser guard on 47.0.3).
 */
private fun MutableMethod.countedInstructions() = implementation!!.instructions.count { it.opcode != Opcode.NOP }

/**
 * The instructions a snippet of inline smali names: every line but blanks, comments, labels, nops
 * (which [countedInstructions] leaves out) and the directives that only annotate. A payload directive (a switch or array table) compiles to
 * one instruction of its own, which no patch here writes, so one is refused rather than counted
 * wrong.
 */
internal fun smaliInstructionCount(smali: String, countNops: Boolean = false): Int {
    var count = 0
    for (raw in smali.lines()) {
        val line = raw.trim()
        if (line.isEmpty() || line.startsWith("#") || line.startsWith(":")) continue
        if (!countNops && (line == "nop" || line.startsWith("nop ") || line.startsWith("nop#"))) continue
        if (line.startsWith(".")) {
            if (PAYLOADS.any { line.startsWith(it) }) {
                throw PatchException("Inline smali with a payload table can't be counted: $line")
            }
            continue
        }
        count++
    }
    return count
}

private val PAYLOADS = listOf(".packed-switch", ".sparse-switch", ".array-data")
