/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.spoof.sim

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.addInstructions
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

/** TikTok's security SDK, whose classes keep this package and get short names inside it. */
internal const val SECURITY_SDK_PACKAGE = "Lcs/bd/"

internal const val SIM_SPOOF_DESCRIPTOR = "Lapp/morphe/extension/tiktok/spoof/sim/SpoofSimPatch;"

private const val TELEPHONY_MANAGER_TYPE = "Landroid/telephony/TelephonyManager;"
private const val STRING_TYPE = "Ljava/lang/String;"
private const val OBJECT_TYPE = "Ljava/lang/Object;"

private fun Instruction.stringConstant() = getReference<StringReference>()?.string

/**
 * Whether [reference] reads the phone's network code: TelephonyManager's own getter, or one of
 * TikTok's static privacy wrappers around it (`LX/037F;->LLII` on 48.3.2), which takes the manager
 * first and whose body calls that getter.
 */
private fun readsNetworkOperator(reference: MethodReference, classOf: (String) -> ClassDef?): Boolean {
    if (reference.returnType != STRING_TYPE) return false
    if (reference.definingClass == TELEPHONY_MANAGER_TYPE) return reference.name == "getNetworkOperator"
    if (reference.parameterTypes.firstOrNull()?.toString() != TELEPHONY_MANAGER_TYPE) return false
    val wrapper = classOf(reference.definingClass)?.methods?.singleOrNull {
        it.name == reference.name && it.returnType == STRING_TYPE &&
            it.parameterTypes.map { type -> type.toString() } == reference.parameterTypes.map { type -> type.toString() }
    } ?: return false
    return wrapper.implementation?.instructions?.any { instruction ->
        instruction.getReference<MethodReference>()?.let {
            it.definingClass == TELEPHONY_MANAGER_TYPE && it.name == "getNetworkOperator"
        } == true
    } == true
}

private val READ_CALLS = setOf(
    Opcode.INVOKE_STATIC, Opcode.INVOKE_STATIC_RANGE, Opcode.INVOKE_VIRTUAL, Opcode.INVOKE_VIRTUAL_RANGE,
)

/** The index of the one network code read in [instructions], or null when there's none or more than one. */
private fun networkOperatorRead(instructions: List<Instruction>, classOf: (String) -> ClassDef?): Int? =
    instructions.indices.filter { index ->
        instructions[index].opcode in READ_CALLS &&
            instructions[index].getReference<MethodReference>()?.let { readsNetworkOperator(it, classOf) } == true
    }.singleOrNull()

/**
 * The shape of the security SDK's network code collector (`Lcs/bd/o/h1;->LIZ` on 48.2.3): it takes
 * a long, a String and an Object and answers an Object, asks the context for the "phone" service,
 * reads the network code once and hands it back as "MCC/MNC".
 */
private fun isSecurityOperatorCollector(method: Method, classOf: (String) -> ClassDef?): Boolean {
    if (method.returnType != OBJECT_TYPE) return false
    if (method.parameterTypes.map { it.toString() } != listOf("J", STRING_TYPE, OBJECT_TYPE)) return false
    val instructions = method.implementation?.instructions?.toList() ?: return false
    if (instructions.none { it.stringConstant() == "phone" } || instructions.none { it.stringConstant() == "/" }) {
        return false
    }
    val read = networkOperatorRead(instructions, classOf) ?: return false
    return instructions.getOrNull(read + 1)?.opcode == Opcode.MOVE_RESULT_OBJECT
}

/**
 * #612: TikTok's security SDK reads the phone's network code for the device report it signs
 * requests with, and SIM spoof's getter hands it the preset. The puzzle request goes out with the
 * phone's own SIM, so the two disagreed and a solved puzzle came straight back. Finds the SDK's
 * collector before anything is written: null when the build has none (TikTok Lite), and a patch
 * failure by name when more than one fits.
 */
internal fun planSecurityOperatorHook(classes: Sequence<ClassDef>, classOf: (String) -> ClassDef?): Method? {
    val found = classes.filter { it.type.startsWith(SECURITY_SDK_PACKAGE) }
        .flatMap { it.methods.asSequence() }
        .filter { isSecurityOperatorCollector(it, classOf) }
        .toList()
    if (found.size > 1) {
        throw PatchException("SIM spoof: expected one security check network code read, found ${found.size}")
    }
    return found.singleOrNull()
}

/**
 * Hands the network code the collector read to the extension, right after it's read and after the
 * preset SIM spoof's own getter hook put there, so the report carries the phone's own network.
 * Worked out on the method as it is now, since SIM spoof's other hooks may have moved its code.
 */
internal fun MutableMethod.writeSecurityOperatorHook(classOf: (String) -> ClassDef?) {
    val instructions = implementation?.instructions?.toList()
        ?: throw PatchException("SIM spoof: the security check network code collector has no code")
    val read = networkOperatorRead(instructions, classOf)
        ?: throw PatchException("SIM spoof: the security check network code read is gone")
    val move = instructions.getOrNull(read + 1)
    if (move?.opcode != Opcode.MOVE_RESULT_OBJECT) {
        throw PatchException("SIM spoof: the security check network code isn't kept in a register")
    }
    val register = (move as OneRegisterInstruction).registerA
    var at = read + 2
    // SIM spoof's own getter hook on a direct read: a call into the extension and its result.
    while (instructions.getOrNull(at)?.getReference<MethodReference>()?.definingClass == SIM_SPOOF_DESCRIPTOR &&
        instructions.getOrNull(at + 1)?.opcode == Opcode.MOVE_RESULT_OBJECT
    ) {
        at += 2
    }
    val next = instructions.getOrNull(at)
        ?: throw PatchException("SIM spoof: the security check network code collector ends at its read")
    if (next.location.labels.isNotEmpty()) {
        throw PatchException("SIM spoof: something jumps to right after the security check network code read")
    }
    addInstructions(
        at,
        """
            invoke-static/range { v$register .. v$register }, $SIM_SPOOF_DESCRIPTOR->securityCheckOperator(Ljava/lang/String;)Ljava/lang/String;
            move-result-object v$register
        """,
    )
}
