package app.morphe.patches.tiktok.interaction.resume

import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.addInstructions
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import org.junit.Assert.assertEquals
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
}
