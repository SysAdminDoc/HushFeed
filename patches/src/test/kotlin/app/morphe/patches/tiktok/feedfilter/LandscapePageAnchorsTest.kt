package app.morphe.patches.tiktok.feedfilter

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Hide already seen videos meets the landscape player's pages before anything reads them (#732). */
class LandscapePageAnchorsTest {
    @Test
    fun `the landscape player's page meets the filter with the video it was opened on`() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk)
            val model = container.dexEntryNames.flatMap { container.getEntry(it)!!.dexFile.classes }
                .single { it.type == LANDSCAPE_FEED_MODEL }
            val stock = model.methods.single { it.loadsLandscapePage() }
            val patched = MutableMethod(stock)
            patched.filterLandscapePage(model)
            assertEquals(stock.implementation!!.registerCount, patched.implementation!!.registerCount)
            val code = patched.implementation!!.instructions.toList()
            val at = code.indexOfFirst { it.getReference<MethodReference>()?.name == "filterLandscapePage" }
            val call = code[at] as FiveRegisterInstruction

            // The page is the response's list, straight from its cast.
            assertEquals(Opcode.CHECK_CAST, code[at - 2].opcode)
            assertEquals(
                "Lcom/ss/android/ugc/aweme/feed/model/FeedItemList;",
                code[at - 2].getReference<TypeReference>()!!.type,
            )
            assertEquals((code[at - 2] as OneRegisterInstruction).registerA, call.registerC)

            // The other argument is the video the request itself names as the one to start from.
            val opened = code[at - 1] as TwoRegisterInstruction
            assertEquals(opened.registerA, call.registerD)
            val field = code[at - 1].getReference<FieldReference>()!!
            val requested = code.take(at - 2).single {
                it.opcode == Opcode.IGET_OBJECT && it.getReference<FieldReference>() == field
            } as TwoRegisterInstruction
            assertEquals("the view model is still in its register", requested.registerB, opened.registerB)

            // TikTok sets the borrowed register again before it reads it.
            assertTrue(code[at + 1].opcode == Opcode.CONST_4)
            assertEquals(opened.registerA, (code[at + 1] as OneRegisterInstruction).registerA)
        }
    }
}
