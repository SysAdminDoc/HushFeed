/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.commenttools

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.feedfilter.branchTarget
import app.morphe.util.addInstructions
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private const val ARROW_KEY = "comment_share_expose_revamp"

/** [after] is where the menu has dropped the row, [row] still holds it and [slot] is what the menu reads. */
internal data class HeldRepostSite(val after: Int, val row: Int, val slot: Int, val type: String)

/**
 * Where the comment menu lets go of the Repost row it built (#866). It builds the row, then asks
 * whether comments have a share arrow (48.4.2 `LX/0NlN;->LIZ`, comment_share_expose_revamp at 1 or
 * more). On yes it clears the share rows, since the arrow's panel has them; on no it moves the
 * built row into the slot it lists from. Null when the menu isn't that shape.
 */
internal fun Method.heldRepostSite(classOf: (String) -> ClassDef?): HeldRepostSite? {
    val code = implementation?.instructions?.toList() ?: return null
    val asked = code.indices.filter { at ->
        code[at].opcode == Opcode.INVOKE_STATIC && code[at].getReference<MethodReference>()?.let { ask ->
            ask.returnType == "Z" && ask.parameterTypes.isEmpty() && classOf(ask.definingClass)?.methods?.any { method ->
                method.name == ask.name && method.parameterTypes.isEmpty() &&
                    method.implementation?.instructions?.any { it.getReference<StringReference>()?.string == ARROW_KEY } == true
            } == true
        } == true
    }.singleOrNull() ?: return null
    if (code.getOrNull(asked + 1)?.opcode != Opcode.MOVE_RESULT ||
        code.getOrNull(asked + 2)?.opcode != Opcode.IF_EQZ || code.getOrNull(asked + 3)?.opcode != Opcode.IF_EQZ) return null
    val kept = code.branchTarget(asked + 2) ?: return null
    if (code.branchTarget(asked + 3) != kept || code[kept].opcode != Opcode.MOVE_OBJECT_FROM16) return null
    val move = code[kept] as TwoRegisterInstruction
    var after = asked + 4
    while (after < code.size && code[after].opcode == Opcode.MOVE_OBJECT_FROM16 &&
        (code[after] as TwoRegisterInstruction).registerB == move.registerA) after++
    if (after == asked + 4 || code.getOrNull(kept + 1)?.opcode?.name?.startsWith("goto") != true ||
        code.branchTarget(kept + 1) != after) return null
    // The row the slot takes on no is the one made for "repost".
    val named = code.indices.filter { code[it].getReference<StringReference>()?.string == "repost" }.singleOrNull() ?: return null
    val made = (named downTo maxOf(0, named - 3)).firstOrNull { code[it].opcode == Opcode.NEW_INSTANCE } ?: return null
    if ((code[made] as OneRegisterInstruction).registerA != move.registerB) return null
    return HeldRepostSite(after, move.registerB, move.registerA, code[made].getReference<TypeReference>()!!.type)
}

internal fun MutableMethod.resolveHeldRepostRow(classOf: (String) -> ClassDef?): CommentToolsWrite {
    val missing = { PatchException("Comment tools: the comment menu no longer drops its Repost row for the share arrow") }
    heldRepostSite(classOf) ?: throw missing()
    return {
        val site = heldRepostSite(classOf) ?: throw missing()
        addInstructions(site.after, """
            invoke-static/range { v${site.row} .. v${site.row} }, $COMMENT_REPOSTS_DESCRIPTOR->heldRow(Ljava/lang/Object;)Ljava/lang/Object;
            move-result-object v${site.slot}
            check-cast v${site.slot}, ${site.type}
        """)
    }
}
