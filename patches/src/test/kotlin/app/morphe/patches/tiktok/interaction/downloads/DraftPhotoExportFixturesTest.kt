/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.downloads

import app.morphe.Fixtures
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DraftPhotoExportFixturesTest {
    @Test fun `the editor restores the saved owner and only the local photo branch consults it`() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk)
            val classes = container.dexEntryNames.flatMap { entry ->
                val dex = container.getEntry(entry)!!.dexFile
                if (dex.stringReferences.any { it.string == "convertFromDraft" ||
                    it.string.startsWith("ImageGroupWaveCompileTask start image size") })
                    dex.classes.toList() else emptyList()
            }
            fun match(fp: Fingerprint) = classes.flatMap { c ->
                c.methods.filter { m ->
                    val candidate = when (fp) {
                        DraftStoreFingerprint -> m.returnType.endsWith("/AwemeDraft;")
                        DraftRestoreFingerprint -> m.returnType.endsWith("/VideoPublishEditModel;")
                        else -> m.returnType == "Z" && m.parameterTypes.isEmpty()
                    }
                    candidate && fp.takes(m, c)
                }
            }.also { assertEquals("${apk.name} ${fp.javaClass.simpleName} matches", 1, it.size) }.single()
            val store = match(DraftStoreFingerprint)
            val writes = store.implementation!!.instructions.toList()
            val account = writes.indexOfFirst { it.getReference<MethodReference>()?.name == "getCurrentUserID" }
            val published = writes.indexOfFirst { it.getReference<FieldReference>()?.name == "isPublishedDraft" }
            val restore = MutableMethod(match(DraftRestoreFingerprint)).apply { rememberDraftOwner(store) }
            val code = restore.implementation!!.instructions
            val bind = code.indices.single { code[it].getReference<MethodReference>()?.name == "restore" }
            val args = code[bind] as FiveRegisterInstruction
            assertEquals(Opcode.INVOKE_STATIC, args.opcode)
            assertEquals("draftEditTransferModel", code[bind - 3].getReference<FieldReference>()?.name)
            assertEquals((code[bind - 4] as FiveRegisterInstruction).registerD, args.registerC)
            assertEquals(writes[account + 2].getReference<FieldReference>(), code[bind - 2].getReference<FieldReference>())
            assertEquals(writes[published + 1].getReference<FieldReference>(), code[bind - 1].getReference<FieldReference>())
            assertEquals(args.registerD, (code[bind - 2] as TwoRegisterInstruction).registerA)
            assertEquals(args.registerE, (code[bind - 1] as TwoRegisterInstruction).registerA)

            val gate = MutableMethod(match(DraftPhotoCompileFingerprint)).apply { selectDraftPhotoWatermark() }
            val body = gate.implementation!!.instructions
            val hook = body.indices.single { body[it].getReference<MethodReference>()?.name == "watermark" }
            val call = body[hook] as FiveRegisterInstruction
            assertEquals(Opcode.INVOKE_STATIC, call.opcode)
            val branch = body.indexOfFirst { it.getReference<FieldReference>()?.name == "isEditSave" }
            assertTrue(branch >= 0 && body.subList(branch, hook).any { it.opcode == Opcode.IF_EQZ })
            assertEquals("creativeModel", body[hook - 3].getReference<FieldReference>()?.name)
            assertEquals((body[hook - 3] as TwoRegisterInstruction).registerB, call.registerC)
            assertEquals("compileWatermark", body[hook - 1].getReference<FieldReference>()?.name)
            assertEquals((body[hook - 1] as TwoRegisterInstruction).registerA, call.registerD)
            assertEquals(Opcode.MOVE_RESULT, body[hook + 1].opcode)
            assertEquals(call.registerD, (body[hook + 1] as OneRegisterInstruction).registerA)
            assertEquals(Opcode.XOR_INT_LIT8, body[hook + 2].opcode)
            assertEquals(Opcode.RETURN, body[hook + 3].opcode)
            assertTrue(body.none { it.opcode == Opcode.IPUT_BOOLEAN })
        }
    }
}
