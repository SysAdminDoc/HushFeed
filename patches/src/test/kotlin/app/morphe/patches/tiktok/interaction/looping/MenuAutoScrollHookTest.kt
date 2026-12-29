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
 * #732 point 21: both hold menus' Auto scroll rows hand For You's state to the extension right
 * before they compare that state with STOP, on every declared build. The share-style row
 * (`1H8T.LJIJI` on 48.4.2) and the list-style row with a switch (`1H8S.LIZIZ`), which is the one
 * the S22's For You hold shows and which the first hook never reached.
 */
class MenuAutoScrollHookTest {
    @Test
    fun `the share-style row's state goes to the extension just before its STOP compare`() {
        Fixtures.forEachDeclared { apk -> checkHook(apk, "share-style row") { it.isShareRowClick() } }
    }

    @Test
    fun `the list-style row's switch hands its state over too`() {
        Fixtures.forEachDeclared { apk -> checkHook(apk, "list-style row") { it.isListRowClick() } }
    }

    private fun checkHook(apk: java.io.File, what: String, row: (Method) -> Boolean) {
        val version = Fixtures.versionOf(apk)
        val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
        val rows = container.dexEntryNames.flatMap { container.getEntry(it)!!.dexFile.classes }
            .flatMap { it.methods }
            .filter(row)
        assertEquals("$version: hold menu Auto scroll $what methods", 1, rows.size)
        val method = MutableMethod(rows.single())
        val before = method.implementation!!.instructions.toList()
        // The state enum's name moves with the build; the row's own STOP load names it.
        val state = before.firstNotNullOf { instruction ->
            ((instruction as? ReferenceInstruction)?.reference as? FieldReference)
                ?.takeIf { it.name == "AUTO_SCROLL_STATE_STOP" }?.definingClass
        }
        method.reportMenuAutoScroll(state)
        val after = method.implementation!!.instructions.toList()
        assertEquals("$version: one call added to the $what", before.size + 1, after.size)

        val call = after.indexOfFirst {
            ((it as? ReferenceInstruction)?.reference as? MethodReference)?.name == "menuAutoScroll"
        }
        val target = (after[call] as ReferenceInstruction).reference as MethodReference
        assertEquals("Lapp/morphe/extension/tiktok/interaction/AutoAdvance;", target.definingClass)
        assertEquals(listOf("Ljava/lang/Object;"), target.parameterTypes.map(CharSequence::toString))
        val compare = after[call + 1]
        assertEquals("$version: the $what's compare follows the call",
            true, compare.opcode == Opcode.IF_NE || compare.opcode == Opcode.IF_EQ)
        compare as TwoRegisterInstruction
        // The list-style row loads its enter method between the STOP load and the compare.
        var load = call - 1
        while (after[load].opcode == Opcode.CONST_STRING) load--
        val stop = after[load]
        assertEquals(Opcode.SGET_OBJECT, stop.opcode)
        assertEquals("AUTO_SCROLL_STATE_STOP", ((stop as ReferenceInstruction).reference as FieldReference).name)
        val handed = (after[call] as RegisterRangeInstruction).startRegister
        val stopRegister = (stop as OneRegisterInstruction).registerA
        assertEquals("$version: the state, not STOP, is handed over from the $what",
            listOf(compare.registerA, compare.registerB).single { it != stopRegister }, handed)
    }

    private companion object {
        fun Method.strings() = implementation?.instructions?.mapNotNull {
            ((it as? ReferenceInstruction)?.reference as? StringReference)?.string
        } ?: emptyList()

        fun Method.isShareRowClick() = returnType == "V" &&
            parameterTypes.map(CharSequence::toString) == listOf(
                "Lcom/ss/android/ugc/aweme/share/base/model/BaseSharePackage;", "Landroid/content/Context;",
            ) && "turn_on_auto_scroll" in strings()

        fun Method.isListRowClick() = returnType == "V" &&
            parameterTypes.map(CharSequence::toString) == listOf("Landroid/view/View;") &&
            strings().let { "turn_on_auto_scroll" in it && "long_press" in it }
    }
}
