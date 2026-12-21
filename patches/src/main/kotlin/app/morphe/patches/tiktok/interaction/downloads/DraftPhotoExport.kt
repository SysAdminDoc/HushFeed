/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.downloads

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.addInstructions
import app.morphe.util.getFreeRegisterProvider
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val DRAFT = "Lcom/ss/android/ugc/aweme/draft/model/AwemeDraft;"
private const val EDIT = "Lcom/ss/android/ugc/aweme/shortvideo/edit/VideoPublishEditModel;"
private const val EXPORT = "Lapp/morphe/extension/tiktok/download/DraftPhotoExport;"

internal object DraftStoreFingerprint : Fingerprint(
    returnType = DRAFT,
    parameters = listOf(EDIT, "Ljava/lang/String;"),
    strings = listOf("convertToDraft ; from : "),
)

internal object DraftRestoreFingerprint : Fingerprint(
    classFingerprint = DraftStoreFingerprint,
    returnType = EDIT,
    parameters = listOf(DRAFT, "Z"),
    strings = listOf("convertFromDraft"),
)

private object ImageGroupCompileFingerprint : Fingerprint(
    strings = listOf("ImageGroupWaveCompileTask start image size = "),
)

internal object DraftPhotoCompileFingerprint : Fingerprint(
    classFingerprint = ImageGroupCompileFingerprint,
    returnType = "Z",
    parameters = listOf(),
    filters = listOf(
        fieldAccess(definingClass = "Lcom/ss/android/ugc/aweme/shortvideo/publish/PublishModel;", name = "isEditSave"),
        fieldAccess(definingClass = "Lcom/ss/android/ugc/aweme/creative/model/edit/EditSaveLocalModel;", name = "compileWatermark"),
    ),
)

/** Recover the renamed fields from the reverse conversion. Never assume the current viewer owns a draft. */
internal fun MutableMethod.rememberDraftOwner(store: Method) {
    val writes = store.implementation!!.instructions.toList()
    val uid = writes.indices.single { writes[it].getReference<MethodReference>()?.name == "getCurrentUserID" }
    val status = writes.indices.single { writes[it].getReference<FieldReference>()?.name == "isPublishedDraft" }
    fun storedField(at: Int, type: String, opcode: Opcode): FieldReference {
        val write = writes[at] as TwoRegisterInstruction
        val field = checkNotNull(write.getReference<FieldReference>())
        check(write.opcode == opcode && field.definingClass == DRAFT && field.type == type)
        check(write.registerA == (writes[at - 1] as OneRegisterInstruction).registerA)
        return field
    }
    check(writes[uid + 1].opcode == Opcode.MOVE_RESULT_OBJECT && writes[status].opcode == Opcode.IGET_BOOLEAN)
    val ownerField = storedField(uid + 2, "Ljava/lang/String;", Opcode.IPUT_OBJECT)
    val publishedField = storedField(status + 1, "Z", Opcode.IPUT_BOOLEAN)

    val code = implementation!!.instructions
    val put = code.indices.single { code[it].opcode == Opcode.IPUT_OBJECT &&
        code[it].getReference<FieldReference>()?.name == "draftEditTransferModel" }
    val init = code[put - 1] as FiveRegisterInstruction
    check(init.opcode == Opcode.INVOKE_DIRECT && init.getReference<MethodReference>()?.definingClass ==
        "Lcom/ss/android/ugc/aweme/draft/model/DraftEditTransferModel;")
    val key = init.registerD
    val source = code[put - 5] as FiveRegisterInstruction
    check(source.getReference<MethodReference>()?.definingClass == DRAFT &&
        source.getReference<MethodReference>()?.returnType == "Ljava/lang/String;" &&
        code[put - 4].opcode == Opcode.MOVE_RESULT_OBJECT &&
        (code[put - 4] as OneRegisterInstruction).registerA == key)
    val draft = source.registerC
    val registers = getFreeRegisterProvider(put + 1, 2, key, draft)
    val owner = registers.getFreeRegister()
    val published = registers.getFreeRegister()
    check(owner <= 15 && published <= 15)
    addInstructions(
        put + 1,
        """
            iget-object v$owner, v$draft, $ownerField
            iget-boolean v$published, v$draft, $publishedField
            invoke-static {v$key, v$owner, v$published}, $EXPORT->restore(Ljava/lang/String;Ljava/lang/String;Z)V
        """,
    )
}

/** Change only this read inside isEditSave. The publisher and the draft's stored flags stay intact. */
internal fun MutableMethod.selectDraftPhotoWatermark() {
    val code = implementation!!.instructions
    val at = code.indices.single { code[it].getReference<FieldReference>()?.name == "compileWatermark" }
    val creative = code[at - 2] as TwoRegisterInstruction
    val local = code[at - 1] as TwoRegisterInstruction
    val mark = code[at] as TwoRegisterInstruction
    val edit = creative.registerB
    check(creative.getReference<FieldReference>()?.definingClass == EDIT &&
        creative.getReference<FieldReference>()?.name == "creativeModel" &&
        local.getReference<FieldReference>()?.name == "editSaveLocalModel" &&
        creative.registerA == local.registerB && local.registerA == mark.registerB)
    check(mark.opcode == Opcode.IGET_BOOLEAN && code[at + 1].opcode == Opcode.XOR_INT_LIT8 &&
        edit != creative.registerA && edit != local.registerA && edit != mark.registerA)
    addInstructions(
        at + 1,
        """
            invoke-static {v$edit, v${mark.registerA}}, $EXPORT->watermark(Ljava/lang/Object;Z)Z
            move-result v${mark.registerA}
        """,
    )
}
