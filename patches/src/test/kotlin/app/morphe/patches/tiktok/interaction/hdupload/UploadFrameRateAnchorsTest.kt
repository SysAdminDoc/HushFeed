package app.morphe.patches.tiktok.interaction.hdupload

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UploadFrameRateAnchorsTest {
    @Test fun bothEncodersPassTheSourceAndFinalSettingsBeforeReturning() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val imports = mutableListOf<Method>()
            val posts = mutableListOf<Method>()
            val setters = mutableListOf<Method>()
            for (entry in container.dexEntryNames) {
                for (type in container.getEntry(entry)!!.dexFile.classes) {
                    for (method in type.methods) {
                        if (type.type == ENCODE_SETTINGS && method.name == "setFps" &&
                            method.parameterTypes.joinToString("") == "I"
                        ) setters += method
                        if (method.returnType != ENCODE_SETTINGS || method.implementation == null) continue
                        if (ImportRateFingerprint.takes(method, type)) imports += method
                        if (PublishRateFingerprint.takes(method, type)) posts += method
                    }
                }
            }

            // VE's one-argument setter updates the target and clears the separate publish cap.
            val writes = setters.single().implementation!!.instructions
                .filter { it.opcode == Opcode.IPUT }
                .map { it.getReference<FieldReference>()!!.name }
            assertEquals(listOf("fps", "publishFps"), writes)
            checkHook(imports.single(), true, "preserveImportRate")
            checkHook(posts.single(), false, "preservePublishRate")
        }
    }

    private fun checkHook(original: Method, importing: Boolean, name: String) {
        val method = MutableMethod(original)
        val size = original.implementation!!.instructions.count()
        method.prepareRateHook(importing).invoke()
        val code = method.implementation!!.instructions.toList()
        assertEquals(size + 1, code.size)
        val exit = code.indices.single { code[it].opcode == Opcode.RETURN_OBJECT }
        val invoke = code[exit - 1]
        assertEquals(Opcode.INVOKE_STATIC, invoke.opcode)
        assertEquals(name, invoke.getReference<MethodReference>()!!.name)
        val args = invoke as FiveRegisterInstruction
        assertEquals(2, args.registerCount)
        assertEquals((code[exit] as OneRegisterInstruction).registerA, args.registerD)
        assertTrue(args.registerC != args.registerD)
        assertEquals(
            if (importing) original.implementation!!.registerCount - 1 else
                (code.first() as OneRegisterInstruction).registerA,
            args.registerC,
        )
    }
}
