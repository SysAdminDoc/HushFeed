/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.commenttools

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patches.tiktok.misc.optimizer.isBranchTarget
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.getReference
import app.morphe.util.registersUsed
import app.morphe.util.writeRegister
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

internal const val ONE_COMMENTER_DESCRIPTOR = "Lapp/morphe/extension/tiktok/comment/OneCommenter;"
internal const val LIST_ADAPTER = "Lcom/bytedance/ies/powerlist/PowerAdapter;"
internal const val LIST_PAGE_LOADER = "Lcom/bytedance/ies/powerlist/page/PowerPageLoader;"

private fun Method.code(): List<Instruction> = implementation?.instructions?.toList() ?: emptyList()

/**
 * The Runnable TikTok's list adapter posts for every row it binds. It carries the page loader, the
 * row's place and how many rows there are, and loads the next page when the row is near the end.
 */
internal fun ClassDef.pageLoadType(): String? = methods.flatMap { it.code() }
    .mapNotNull { it.getReference<MethodReference>() }
    .filter {
        it.name == "<init>" &&
            it.parameterTypes.map(CharSequence::toString) == listOf(LIST_PAGE_LOADER, "I", "I")
    }
    .map { it.definingClass }.distinct().singleOrNull()

/** The page loader's own load of the next page, told from the previous one by the Next it reports. */
internal fun ClassDef.nextPageName(): String? = methods.filter { method ->
    method.returnType == "V" &&
        method.parameterTypes.map(CharSequence::toString) == listOf("Ljava/lang/Object;") &&
        method.code().any { it.opcode == Opcode.SGET_OBJECT && it.getReference<FieldReference>()?.name == "Next" }
}.map { it.name }.singleOrNull()

/** Where a bound row loads the next page: the call, and a register nothing reads any more. */
internal class NextPageCall(val index: Int, val register: Int)

/**
 * The call in the Runnable's method. It sits right behind the check that there is a next page, so
 * the register that check read is free, and nothing follows it but the return.
 */
internal fun Method.nextPageCall(nextPage: String): NextPageCall? {
    if (returnType != "V" || parameterTypes.isNotEmpty()) return null
    val code = code()
    val at = code.withIndex().filter { (_, instruction) ->
        instruction.getReference<MethodReference>()?.let {
            it.definingClass == LIST_PAGE_LOADER && it.name == nextPage &&
                it.parameterTypes.map(CharSequence::toString) == listOf("Ljava/lang/Object;")
        } == true
    }.map { it.index }.singleOrNull() ?: return null
    if (at < 1 || code.getOrNull(at + 1)?.opcode != Opcode.RETURN_VOID || isBranchTarget(at)) return null
    val check = code[at - 1]
    if (check.opcode != Opcode.IF_EQZ) return null
    val register = (check as OneRegisterInstruction).registerA
    val self = implementation!!.registerCount - 1
    if (register == self || register in code[at].registersUsed || code.any { it.writeRegister == self }) return null
    return NextPageCall(at, register)
}

/**
 * Leaves the next page of a narrowed comment section for the reader to ask for (#763). Every list
 * of TikTok's loads pages here, so the extension answers yes only for that one.
 */
internal fun MutableMethod.holdNextPage(call: NextPageCall) {
    addInstructionsWithLabels(
        call.index,
        """
            invoke-static/range { p0 .. p0 }, $ONE_COMMENTER_DESCRIPTOR->holdsNextPage(Ljava/lang/Object;)Z
            move-result v${call.register}
            if-nez v${call.register}, :held
        """,
        ExternalLabel("held", implementation!!.instructions.elementAt(call.index + 1)),
    )
}

/** Finds the place before anything is written, the way every Comment tools hook does. */
internal fun resolveNextPageHold(
    adapter: ClassDef?,
    loader: ClassDef?,
    methodsOf: (String) -> Iterable<MutableMethod>,
): CommentToolsWrite {
    val load = adapter?.pageLoadType()
        ?: throw PatchException("Comment tools: the list adapter no longer posts its page load.")
    val next = loader?.nextPageName()
        ?: throw PatchException("Comment tools: the page loader no longer has one next page.")
    val (method, call) = methodsOf(load).mapNotNull { method -> method.nextPageCall(next)?.let { method to it } }
        .singleOrNull() ?: throw PatchException("Comment tools: could not find where a row loads the next page.")
    return { method.holdNextPage(call) }
}
