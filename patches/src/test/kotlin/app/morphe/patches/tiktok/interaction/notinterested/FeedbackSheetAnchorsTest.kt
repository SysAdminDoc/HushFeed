/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.notinterested

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import org.junit.Assert.*
import org.junit.Test

class FeedbackSheetAnchorsTest {
    @Test fun `both panel paths and both submit bridges keep the selected post and parameters`() {
        Fixtures.forEachDeclared { apk ->
            val dex = Fixtures.dexContainer(apk)
            val hits = mutableListOf<String>()
            for (entry in dex.dexEntryNames) {
                val file = dex.getEntry(entry)!!.dexFile
                if (file.stringReferences.none { ref -> ref.string == "pns_wtv_share_feedback_url" ||
                        ref.string == "m_dislike_with_reason" || feedbackBridges.any { it.first == ref.string }
                    }) continue
                for (owner in file.classes) for (method in owner.methods) {
                    if (FeedbackSheet.takes(method, owner) || FeedbackSheetFromToast.takes(method, owner)) {
                        val code = MutableMethod(method).apply { bindFeedbackPost() }.implementation!!.instructions
                        val at = code.indexOfFirst { it.getReference<MethodReference>()?.name == "feedbackPost" }
                        assertEquals(Opcode.SPUT_OBJECT, code[at - 1].opcode)
                        assertEquals((code[at - 1] as OneRegisterInstruction).registerA,
                            (code[at] as RegisterRangeInstruction).startRegister)
                        hits += "post"
                    }
                    if (owner.type to method.name !in feedbackBridges) continue
                    val code = MutableMethod(method).apply { bindFeedbackSubmit() }.implementation!!.instructions
                    val at = code.indexOfFirst { it.getReference<MethodReference>()?.name == "feedback" }
                    val call = code[at] as FiveRegisterInstruction
                    assertEquals("eventName", code[at - 6].getReference<StringReference>()!!.string)
                    assertEquals("params", code[at - 3].getReference<StringReference>()!!.string)
                    assertEquals((code[at - 4] as OneRegisterInstruction).registerA, call.registerC)
                    assertEquals((code[at - 1] as OneRegisterInstruction).registerA, call.registerD)
                    hits += "submit"
                }
            }
            assertEquals(listOf("post", "post", "submit", "submit"), hits.sorted())
        }
    }
}
