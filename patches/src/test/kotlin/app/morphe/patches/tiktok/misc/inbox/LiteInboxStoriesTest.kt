/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hide stories tray on TikTok Lite 47.8.2 (#860). Lite's Inbox draws its stories row with a Lynx
 * element that folds itself away on its own hidden flag. The patch runs that flag through the
 * switch where the prop setter stores it and again before each props batch applies it.
 */
class LiteInboxStoriesTest {
    private val extension = "Lapp/morphe/extension/tiktok/inbox/LiteInboxStories;"

    private val classes: Map<String, ClassDef> by lazy {
        val container = Fixtures.dexContainer(Fixtures.liteApk())
        container.dexEntryNames.flatMap { name -> checkNotNull(container.getEntry(name)).dexFile.classes }
            .associateBy { it.type }
    }

    private val row: ClassDef get() = checkNotNull(classes[LITE_INBOX_SKYLIGHT]) { "$LITE_INBOX_SKYLIGHT is not in Lite" }

    private fun only(fingerprint: Fingerprint): Method {
        val found = row.methods.filter { fingerprint.takes(it, row) }
        assertEquals("${found.map { it.name }}", 1, found.size)
        return found.single()
    }

    private fun mutable(method: Method): MutableMethod = MutableClass(row).methods.single {
        it.name == method.name &&
            it.parameterTypes.map(CharSequence::toString) == method.parameterTypes.map(CharSequence::toString)
    }

    private fun code(method: Method): List<Instruction> = method.implementation!!.instructions.toList()

    private fun Instruction.call(): MethodReference? = (this as? ReferenceInstruction)?.reference as? MethodReference

    private fun Instruction.field(): FieldReference? = (this as? ReferenceInstruction)?.reference as? FieldReference

    private fun Instruction.callsHidden() = call()?.let {
        it.definingClass == extension && it.name == "hidden" &&
            it.parameterTypes.map(CharSequence::toString) == listOf("Z") && it.returnType == "Z"
    } == true

    @Test
    fun `the row is the Inbox's own Lynx element, registered by Lite's Inbox`() {
        val register = classes["Lcom/ss/android/ugc/skylight/inbox/lynx/InboxSkylightXElementRegisterService;"]
        assertNotNull("Lite has no Inbox stories element service", register)
        // The service hands Lynx one behavior, and that behavior's createUI builds the row.
        val behaviors = register!!.methods.flatMap { code(it) }
            .filter { it.opcode == Opcode.NEW_INSTANCE }
            .mapNotNull { ((it as ReferenceInstruction).reference as TypeReference).type.let(classes::get) }
        assertTrue("the Inbox element service registers nothing", behaviors.isNotEmpty())
        val built = behaviors.flatMap { it.methods }.filter { it.name == "createUI" }.flatMap { code(it) }.any {
            it.opcode == Opcode.NEW_INSTANCE &&
                ((it as ReferenceInstruction).reference as TypeReference).type == LITE_INBOX_SKYLIGHT
        }
        assertTrue("the Inbox element's createUI never builds $LITE_INBOX_SKYLIGHT", built)
    }

    @Test
    fun `the setter stores the flag and the props hook applies the same flag`() {
        val setter = only(LiteInboxSkylightHiddenFingerprint)
        val props = only(LiteInboxSkylightPropsFingerprint)
        val field = liteSkylightHiddenField(setter)
        // The setter's next call is the row's hide, which reads that flag; the props hook runs it too.
        val apply = code(setter)[1].call()
        assertNotNull(apply)
        assertEquals(LITE_INBOX_SKYLIGHT, apply!!.definingClass)
        val applier = row.methods.single { it.name == apply.name && it.parameterTypes.isEmpty() }
        assertTrue("the hide doesn't read the flag", code(applier).any { it.opcode == Opcode.IGET_BOOLEAN && it.field() == field })
        assertTrue("props never apply the flag", code(props).any { it.call()?.name == apply.name })
    }

    @Test
    fun `the setter stores the flag after the switch has had its say`() {
        val method = mutable(only(LiteInboxSkylightHiddenFingerprint))
        val field = liteSkylightHiddenField(method)
        val before = BridgeTypeFlow.check(method).map { it.message }
        val stock = code(method).map { it.opcode }
        method.answerLiteSkylightHidden()
        val code = code(method)
        val parameter = method.implementation!!.registerCount - 1
        assertTrue(code[0].callsHidden())
        assertEquals(parameter, (code[0] as RegisterRangeInstruction).startRegister)
        assertEquals(Opcode.MOVE_RESULT, code[1].opcode)
        assertEquals(parameter, (code[1] as OneRegisterInstruction).registerA)
        assertEquals(Opcode.IPUT_BOOLEAN, code[2].opcode)
        assertEquals(parameter, (code[2] as TwoRegisterInstruction).registerA)
        assertEquals(field, code[2].field())
        assertEquals(stock, code.drop(2).map { it.opcode })
        assertEquals(before, BridgeTypeFlow.check(method).map { it.message })
    }

    @Test
    fun `each props batch runs the stored flag through the switch before Lite applies it`() {
        val setter = only(LiteInboxSkylightHiddenFingerprint)
        val field = liteSkylightHiddenField(setter)
        val method = mutable(only(LiteInboxSkylightPropsFingerprint))
        val original = code(method)
        // v0 is free at the top: the first thing Lite's own code does with it is write it.
        val firstUse = original.first { instruction ->
            when (instruction) {
                is FiveRegisterInstruction -> listOf(instruction.registerC, instruction.registerD, instruction.registerE,
                    instruction.registerF, instruction.registerG).take(instruction.registerCount).contains(0)
                is TwoRegisterInstruction -> instruction.registerA == 0 || instruction.registerB == 0
                is OneRegisterInstruction -> instruction.registerA == 0
                else -> false
            }
        }
        assertTrue("Lite reads v0 before writing it: $firstUse", firstUse.opcode.setsRegister() &&
            (firstUse as OneRegisterInstruction).registerA == 0 &&
            (firstUse !is TwoRegisterInstruction || firstUse.registerB != 0))
        val before = BridgeTypeFlow.check(method).map { it.message }
        method.hideLiteSkylightOnProps(field)
        val code = code(method)
        assertEquals(Opcode.IGET_BOOLEAN, code[0].opcode)
        assertEquals(field, code[0].field())
        assertTrue(code[1].callsHidden())
        assertEquals(Opcode.MOVE_RESULT, code[2].opcode)
        assertEquals(Opcode.IPUT_BOOLEAN, code[3].opcode)
        assertEquals(field, code[3].field())
        assertEquals(0, (code[3] as TwoRegisterInstruction).registerA)
        assertEquals(original.map { it.opcode }, code.drop(4).map { it.opcode })
        assertEquals(before, BridgeTypeFlow.check(method).map { it.message })
    }
}
