package app.morphe.patches.tiktok.interaction.looping

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * #732 point 21: the hold menu's Auto scroll row hands For You's state to the extension right
 * before it compares that state with STOP, on every declared build.
 */
class MenuAutoScrollHookTest {
    @Test
    fun `the row's state goes to the extension just before its STOP compare`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val rows = container.dexEntryNames.flatMap { container.getEntry(it)!!.dexFile.classes }
                .flatMap { it.methods }
                .filter { it.isMenuRowClick() }
            assertEquals("$version: hold menu Auto scroll rows", 1, rows.size)
            val method = MutableMethod(rows.single())
            val before = method.implementation!!.instructions.toList()
            // The state enum's name moves with the build; the row's own STOP load names it.
            val state = before.firstNotNullOf { instruction ->
                ((instruction as? ReferenceInstruction)?.reference as? FieldReference)
                    ?.takeIf { it.name == "AUTO_SCROLL_STATE_STOP" }?.definingClass
            }
            method.reportMenuAutoScroll(state)
            val after = method.implementation!!.instructions.toList()
            assertEquals("$version: one call added", before.size + 1, after.size)

            val call = after.indexOfFirst {
                ((it as? ReferenceInstruction)?.reference as? MethodReference)?.name == "menuAutoScroll"
            }
            val target = (after[call] as ReferenceInstruction).reference as MethodReference
            assertEquals("Lapp/morphe/extension/tiktok/interaction/AutoAdvance;", target.definingClass)
            assertEquals(listOf("Ljava/lang/Object;"), target.parameterTypes.map(CharSequence::toString))
            val stop = after[call - 1]
            assertEquals(Opcode.SGET_OBJECT, stop.opcode)
            assertEquals("AUTO_SCROLL_STATE_STOP", ((stop as ReferenceInstruction).reference as FieldReference).name)
            val compare = after[call + 1] as TwoRegisterInstruction
            val handed = (after[call] as RegisterRangeInstruction).startRegister
            val stopRegister = (stop as OneRegisterInstruction).registerA
            assertEquals("$version: the state, not STOP, is handed over",
                listOf(compare.registerA, compare.registerB).single { it != stopRegister }, handed)
        }
    }

    private companion object {
        fun Method.isMenuRowClick() = returnType == "V" &&
            parameterTypes.map(CharSequence::toString) == listOf(
                "Lcom/ss/android/ugc/aweme/share/base/model/BaseSharePackage;", "Landroid/content/Context;",
            ) &&
            implementation?.instructions?.any {
                ((it as? ReferenceInstruction)?.reference as? StringReference)?.string == "turn_on_auto_scroll"
            } == true
    }
}
