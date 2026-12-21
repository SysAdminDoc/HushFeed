/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.privacy

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.shared.requireLocals
import app.morphe.util.addInstructions
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private const val VIEWERS = "Lcom/ss/android/ugc/profile/business/ci/viewer/"
internal const val PROFILE_VIEWER_CELL = VIEWERS + "ui/ProfileViewerCell;"
internal const val PROFILE_VIEWER_INFO = VIEWERS + "api/ProfileViewerInfo;"

internal object ViewerCellBindFingerprint : Fingerprint(
    definingClass = PROFILE_VIEWER_CELL,
    name = "onBindItemView",
    returnType = "V",
    custom = { method, _ ->
        !AccessFlags.STATIC.isSet(method.accessFlags) && method.parameterTypes.size == 1 &&
            method.parameterTypes.single().toString().startsWith("L")
    },
)

/** The response has both sections and a flat list. Each ends up in this one cell. */
internal fun MutableMethod.hookProfileViewHistory(info: ClassDef) {
    fun missing(): Nothing = throw PatchException("Account cleanup: the profile visitor row changed.")
    requireLocals("Account cleanup", 4)
    val code = implementation!!.instructions.toList()
    val row = code.firstOrNull { it.opcode == Opcode.CHECK_CAST }
        ?.getReference<TypeReference>()?.type ?: missing()
    val fields = code.filter { it.opcode == Opcode.IGET_OBJECT }.mapNotNull { it.getReference<FieldReference>() }
    val visit = fields.firstOrNull { it.definingClass == row && it.type == PROFILE_VIEWER_INFO } ?: missing()
    val item = fields.firstOrNull { it.name == "itemView" && it.type == "Landroid/view/View;" } ?: missing()
    if (info.instanceFields.none { it.name == "lastViewTime" && it.type == "J" && AccessFlags.PUBLIC.isSet(it.accessFlags) }) {
        missing()
    }

    addInstructions(
        0,
        """
            move-object/from16 v0, p0
            iget-object v0, v0, $item
            move-object/from16 v3, p1
            check-cast v3, $row
            iget-object v3, v3, $visit
            iget-wide v1, v3, $PROFILE_VIEWER_INFO->lastViewTime:J
            invoke-static { v0, v1, v2 }, Lapp/morphe/extension/tiktok/privacy/ProfileViewHistory;->bind(Landroid/view/View;J)V
        """,
    )
}
