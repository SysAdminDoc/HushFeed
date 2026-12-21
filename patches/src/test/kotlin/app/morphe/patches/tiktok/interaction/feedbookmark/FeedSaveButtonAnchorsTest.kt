package app.morphe.patches.tiktok.interaction.feedbookmark

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Test

class FeedSaveButtonAnchorsTest {
    @Test fun `every feed bookmark root uses the visibility switch on each rendering path`() {
        for (apk in Fixtures.apks()) {
            val container = Fixtures.dexContainer(apk)
            val assem = container.dexEntryNames.asSequence()
                .flatMap { container.getEntry(it)!!.dexFile.classes.asSequence() }
                .single { it.type == "Lcom/ss/android/ugc/aweme/feed/favorite/VideoFavoriteAssem;" }
            val state = MutableMethod(assem.methods.single { FeedFavoriteStateFingerprint.takes(it, assem) })
            state.hideFeedSaveButton()
            val code = state.implementation!!.instructions
            val roots = code.indices.filter { index ->
                code[index].getReference<MethodReference>()?.parameterTypes?.map(CharSequence::toString) ==
                    listOf("I", "Landroid/widget/LinearLayout;")
            }
            assertEquals(if (Fixtures.versionOf(apk) == "48.3.2") 2 else 1, roots.size)
            for (root in roots) {
                val visibility = (code[root] as FiveRegisterInstruction).registerC
                assertEquals(Opcode.MOVE_RESULT, code[root - 1].opcode)
                assertEquals(visibility, (code[root - 1] as OneRegisterInstruction).registerA)
                assertEquals(visibility, (code[root - 2] as FiveRegisterInstruction).registerC)
                assertEquals("hideFeedSaveButtonVisibility", code[root - 2].getReference<MethodReference>()?.name)
            }
        }
    }
}
