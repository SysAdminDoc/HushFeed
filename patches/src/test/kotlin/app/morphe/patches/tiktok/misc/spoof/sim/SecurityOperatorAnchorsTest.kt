package app.morphe.patches.tiktok.misc.spoof.sim

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * #612: with SIM spoof on, a puzzle came back every time it was solved, until Hushfeed was paused.
 * The puzzle request goes out with the phone's own SIM, but TikTok's security SDK reads the network
 * code for the device report it signs requests with through TikTok's telephony wrapper, which SIM
 * spoof answers with the preset, so the two named different networks. On every declared build the
 * SDK's one collector is found by its shape, and the code it read goes through the extension right
 * after it's read, with nothing else moved. TikTok Lite has no such collector.
 */
class SecurityOperatorAnchorsTest {
    private fun classes(apk: java.io.File): Map<String, ClassDef> {
        val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
        return container.dexEntryNames.asSequence()
            .flatMap { container.getEntry(it)!!.dexFile.classes.asSequence() }
            .associateBy { it.type }
    }

    @Test
    fun `each declared build hands the security SDK's network code to the extension`() {
        Fixtures.forEachDeclared { apk ->
            val classes = classes(apk)
            val collector = planSecurityOperatorHook(classes.values.asSequence()) { classes[it] }
            assertNotNull("${apk.name}: the security SDK's network code collector", collector)
            collector!!
            assertTrue("${apk.name}: in the security SDK", collector.definingClass.startsWith(SECURITY_SDK_PACKAGE))
            val label = "${apk.name}: ${collector.definingClass}->${collector.name}"

            val method = MutableClass(classes.getValue(collector.definingClass)).methods.single {
                it.name == collector.name && it.returnType == collector.returnType &&
                    it.parameterTypes.map { type -> type.toString() } == collector.parameterTypes.map { type -> type.toString() }
            }
            val original = method.implementation!!.instructions.filter { it.opcode != Opcode.NOP }
            method.writeSecurityOperatorHook { classes[it] }

            val code = method.implementation!!.instructions.filter { it.opcode != Opcode.NOP }
            val calls = code.indices.filter {
                ((code[it] as? ReferenceInstruction)?.reference as? MethodReference)?.definingClass == SIM_SPOOF_DESCRIPTOR
            }
            assertEquals("$label: one call", 1, calls.size)
            val call = calls.single()
            val reference = (code[call] as ReferenceInstruction).reference as MethodReference
            assertEquals(label, "securityCheckOperator", reference.name)
            val register = (code[call] as RegisterRangeInstruction).startRegister

            val read = (code[call - 2] as ReferenceInstruction).reference as MethodReference
            assertEquals("$label: right after the network code is read", "Ljava/lang/String;", read.returnType)
            assertEquals("$label: from the phone service", "Landroid/telephony/TelephonyManager;",
                read.parameterTypes.firstOrNull()?.toString() ?: read.definingClass)
            val wrapper = classes[read.definingClass]?.methods?.single {
                it.name == read.name && it.parameterTypes.map { type -> type.toString() } == read.parameterTypes.map { type -> type.toString() }
            }
            assertTrue("$label: the wrapper reads the network code",
                read.name == "getNetworkOperator" || wrapper?.implementation?.instructions?.any {
                    ((it as? ReferenceInstruction)?.reference as? MethodReference)?.name == "getNetworkOperator"
                } == true)
            assertEquals("$label: takes what was read", Opcode.MOVE_RESULT_OBJECT, code[call - 1].opcode)
            assertEquals("$label: from that register", register, (code[call - 1] as OneRegisterInstruction).registerA)
            assertEquals("$label: and puts its answer back", Opcode.MOVE_RESULT_OBJECT, code[call + 1].opcode)
            assertEquals("$label: into the same register", register, (code[call + 1] as OneRegisterInstruction).registerA)

            val added = setOf(call, call + 1)
            assertEquals("$label: nothing else moves",
                original.map { it.opcode }, code.filterIndexed { index, _ -> index !in added }.map { it.opcode })
            assertEquals(label, emptyList<BridgeTypeFlow.Problem>(), BridgeTypeFlow.check(method))
        }
    }

    @Test
    fun `TikTok Lite has no security SDK collector, so SIM spoof leaves that out there`() {
        val classes = classes(Fixtures.liteApk())
        assertNull(planSecurityOperatorHook(classes.values.asSequence()) { classes[it] })
    }
}
