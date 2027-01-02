package app.morphe.patches.tiktok.interaction.resume

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.interaction.gesture.LANDSCAPE_CELL
import app.morphe.util.addInstructions
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoCoverHookTest {
    @Test fun visibilityChangesReportTheImageAfterTheHostUpdatesIt() {
        val method = MutableMethod(
            ImmutableMethod(
                "Lcom/example/Cover;", "show", emptyList(), "V", AccessFlags.PUBLIC.value,
                null, null, ImmutableMethodImplementation(12, emptyList(), null, null),
            ),
        )
        method.addInstructions(
            """
                invoke-static {v9, v0}, LX/a;->show(ILcom/bytedance/lighten/loader/SmartImageView;)V
                invoke-static {v4, v1}, LX/a;->other(ILandroid/view/View;)V
                invoke-static {v2, v3}, LX/a;->show(ILcom/bytedance/lighten/loader/SmartImageView;)V
                return-void
            """,
        )
        assertEquals(2, method.watchVideoCovers())
        val code = method.implementation!!.instructions
        assertEquals(listOf("show", "onVisibility", "other", "show", "onVisibility"),
            code.mapNotNull { it.getReference<MethodReference>()?.name })
        assertEquals(listOf(0, 3), code.filterIsInstance<RegisterRangeInstruction>().map { it.startRegister })
    }

    /** #732: every image the landscape cell shows or hides this way has to be its video cover. */
    @Test fun theLandscapePlayerOnlyReportsItsOwnCover() = Fixtures.forEachDeclared { apk ->
        val container = Fixtures.dexContainer(apk)
        val classes = container.dexEntryNames.asSequence().flatMap { container.getEntry(it)!!.dexFile.classes }
            .filter { it.type == LANDSCAPE_CELL || it.type == LANDSCAPE_PLAYER_PART }.associateBy { it.type }
        val cell = classes.getValue(LANDSCAPE_CELL)
        val part = classes.getValue(LANDSCAPE_PLAYER_PART).methods.filter { it.implementation != null }
        assertEquals("shown and hidden once each", 2, part.sumOf { MutableMethod(it).watchVideoCovers() })
        val images = mutableListOf<String>()
        for (method in cell.methods) {
            val code = method.implementation?.instructions?.toList() ?: continue
            val watched = MutableMethod(method).watchVideoCovers()
            val calls = code.indices.filter { i ->
                val call = code[i].getReference<MethodReference>()
                code[i].opcode == Opcode.INVOKE_STATIC && call?.returnType == "V" &&
                    call.parameterTypes.map(CharSequence::toString) ==
                    listOf("I", "Lcom/bytedance/lighten/loader/SmartImageView;")
            }
            assertEquals(calls.size, watched)
            for (i in calls) {
                val image = (code[i] as FiveRegisterInstruction).registerD
                images += code.take(i).last {
                    it.opcode == Opcode.IGET_OBJECT && (it as TwoRegisterInstruction).registerA == image
                }.getReference<FieldReference>()!!.name
            }
        }
        assertTrue(images.size >= 3)
        assertEquals(1, images.distinct().size)
    }
}
