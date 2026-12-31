/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.commenttools

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.interaction.captionextras.TRANSLATION_ROW
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the labels and See translation above comments (#784) hold on to, on the fixtures. */
class CaptionRowLineAnchorsTest {
    private fun classes(apk: java.io.File): Map<String, ClassDef> {
        val dex = Fixtures.dexContainer(apk, Opcodes.getDefault())
        return dex.dexEntryNames.flatMap { dex.getEntry(it)!!.dexFile.classes }.associateBy { it.type }
    }

    @Test
    fun `the feed's translation row gives its bind, its state and both asks`() {
        Fixtures.forEachDeclared { apk ->
            val byType = classes(apk)
            val row = byType.getValue(TRANSLATION_ROW)
            val native = captionLineNative(row) { byType[it] }
            assertTrue(AccessFlags.PUBLIC.isSet(row.accessFlags))
            assertNotEquals("both asks are one method", native.translate.name, native.original.name)
            val how = byType.getValue(native.how)
            val states = byType.getValue(native.state.returnType)
            for (owner in listOf(how, states)) {
                assertTrue("${owner.type} can't be read from the extension", AccessFlags.PUBLIC.isSet(owner.accessFlags))
            }
            // See original asks the view model to go back: its first boolean is the one that says so.
            assertTrue(native.original.implementation!!.instructions.any {
                it.getReference<MethodReference>()?.definingClass?.endsWith("TranslationStatusViewModel;") == true
            })
            val names = states.staticFields.map { it.name }
            assertTrue("$names", names.containsAll(listOf("ORIGINAL", "TRANSLATED")))

            val hooked = MutableMethod(native.bind)
            hooked.handOverFeedTranslationRow()
            assertHandsOver(hooked, "feedRow", 2)
        }
    }

    @Test
    fun `the caption row hands over all it's bound with, first`() {
        Fixtures.forEachDeclared { apk ->
            val (_, bind) = classes(apk).values.flatMap { owner -> owner.methods.map { owner to it } }
                .single { (owner, method) -> CaptionRowViewBindFingerprint.takes(method, owner) }
            val hooked = MutableMethod(bind)
            hooked.resolveCaptionRowTranslation()()
            hooked.resolveCaptionRowLine()()
            assertHandsOver(hooked, "bound", 4)
            assertEquals(
                "the row's own video goes to the line before the translated copy replaces it",
                "captionAweme",
                hooked.implementation!!.instructions.toList()[1].getReference<MethodReference>()!!.name,
            )
        }
    }

    private fun assertHandsOver(hooked: Method, name: String, count: Int) {
        val first = hooked.implementation!!.instructions.first()
        assertEquals(Opcode.INVOKE_STATIC_RANGE, first.opcode)
        val call = first.getReference<MethodReference>()!!
        assertEquals(CAPTION_ROW_LINE_CLASS_DESCRIPTOR, call.definingClass)
        assertEquals(name, call.name)
        val parameters = hooked.parameterTypes.sumOf { if (it.toString() == "J" || it.toString() == "D") 2 else 1.toInt() } + 1
        val range = first as RegisterRangeInstruction
        assertEquals(hooked.implementation!!.registerCount - parameters, range.startRegister)
        assertEquals(count, range.registerCount)
    }
}
