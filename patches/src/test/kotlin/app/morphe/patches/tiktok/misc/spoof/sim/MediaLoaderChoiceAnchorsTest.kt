package app.morphe.patches.tiktok.misc.spoof.sim

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * #415: with SIM spoof on, every picture that failed on the reporter's phone was in the media
 * loader TikTok's server turns on for some phones. On every declared build the flag it reads for
 * each picture goes through the extension right before TikTok branches on it, and when the answer
 * is no TikTok returns no fetcher, which is its own way to the regular network stack.
 */
class MediaLoaderChoiceAnchorsTest {
    private fun classes(apk: java.io.File): Map<String, ClassDef> {
        val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
        return container.dexEntryNames.asSequence()
            .flatMap { container.getEntry(it)!!.dexFile.classes.asSequence() }
            .associateBy { it.type }
    }

    @Test
    fun `each declared build asks the extension before a picture takes the media loader`() {
        Fixtures.forEachDeclared { apk ->
            val classes = classes(apk)
            val choice = planMediaLoaderChoice { classes[it] }
            assertNotNull("${apk.name}: the choice", choice)
            val found = choice!!.method
            val method = MutableClass(classes.getValue(found.definingClass)).methods.single {
                it.name == found.name && it.parameterTypes.isEmpty() && it.returnType == found.returnType
            }
            val original = method.implementation!!.instructions.map { it.opcode }.filter { it != Opcode.NOP }
            method.writeMediaLoaderChoice(choice)

            val code = method.implementation!!.instructions.toList()
            val flag = (code[choice.flagIndex] as OneRegisterInstruction).registerA
            val call = (code[choice.flagIndex + 1] as ReferenceInstruction).reference as MethodReference
            assertEquals("${apk.name}: through the extension", MEDIA_LOADER_ALLOWED,
                "${call.definingClass}->${call.name}(${call.parameterTypes.joinToString("")})${call.returnType}")
            assertEquals("${apk.name}: its answer replaces the flag", listOf(Opcode.MOVE_RESULT to flag, Opcode.IF_EQZ to flag),
                code.subList(choice.flagIndex + 2, choice.flagIndex + 4).map { it.opcode to (it as OneRegisterInstruction).registerA })
            // "No" has to end in TikTok's own null, the answer it gives with the flag off.
            val end = code.takeLast(2)
            assertEquals("${apk.name}: no fetcher", listOf(Opcode.CONST_4, Opcode.RETURN_OBJECT), end.map { it.opcode })
            assertEquals("${apk.name}: nothing else moves", original, code.map { it.opcode }.filter { it != Opcode.NOP }
                .toMutableList().apply { repeat(2) { removeAt(choice.flagIndex + 1) } })
            assertEquals(apk.name, emptyList<BridgeTypeFlow.Problem>(), BridgeTypeFlow.check(method))
        }
    }

    @Test
    fun `TikTok Lite has no media loader for pictures`() {
        val classes = classes(Fixtures.liteApk())
        assertNull(planMediaLoaderChoice { classes[it] })
    }
}
