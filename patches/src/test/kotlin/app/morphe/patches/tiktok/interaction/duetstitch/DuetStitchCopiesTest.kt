package app.morphe.patches.tiktok.interaction.duetstitch

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Test

private const val POST = "Lcom/ss/android/ugc/aweme/feed/model/Aweme;"
private const val UPDATE = "Lcom/ss/android/ugc/aweme/feed/model/AwemeUpdateExtKt;"

class DuetStitchCopiesTest {
    @Test
    fun switchCannotChangeTheHashOrEqualityOfAnExistingUser() {
        Fixtures.forEachDeclared { apk ->
            val dex = Fixtures.dexContainer(apk)
            val user = dex.dexEntryNames.asSequence().flatMap { dex.getEntry(it)!!.dexFile.classes.asSequence() }
                .first { it.type == USER }
            val identity = user.methods.filter { it.name == "equals" || it.name == "hashCode" }
            assertEquals(2, identity.size)
            for (method in identity) {
                val original = method.implementation!!.instructions.toList()
                val getters = original.mapNotNull { it.getReference<MethodReference>() }
                    .filter { it.definingClass == USER && it.name in setOf("getDuetSetting", "getStitchSetting") }
                assertEquals(if (method.name == "equals") 4 else 1, getters.size)
                val patched = MutableMethod(method).apply { preserveDuetStitchCopy() }
                val code = patched.implementation!!.instructions.toList()
                assertEquals(0, code.mapNotNull { it.getReference<MethodReference>() }
                    .count { it in getters })
                val fields = code.mapNotNull { it.getReference<FieldReference>() }
                    .filter { it.definingClass == USER && it.name in setOf("duetSetting", "stitchSetting") }
                assertEquals(getters.map { it.name.removePrefix("get").replaceFirstChar(Char::lowercaseChar) },
                    fields.map { it.name })
            }
        }
    }

    @Test
    fun `clones and refreshes copy the original settings even when the switch is on`() {
        Fixtures.forEachDeclared { apk ->
            val dex = Fixtures.dexContainer(apk)
            val owners = dex.dexEntryNames.asSequence().flatMap { dex.getEntry(it)!!.dexFile.classes.asSequence() }
                .filter { it.type == POST || it.type == UPDATE }.associateBy { it.type }
            val clone = owners.getValue(POST).methods.single { it.name == "clone" && it.returnType == POST }
            val update = owners.getValue(UPDATE).methods.single {
                it.name == "update" && it.parameterTypes.map(CharSequence::toString) == listOf(POST, POST)
            }
            for (method in listOf(clone, update)) {
                val original = method.implementation!!.instructions.toList()
                val patched = MutableMethod(method).apply { preserveDuetStitchCopy() }
                val code = patched.implementation!!.instructions.toList()
                for (setting in listOf("DuetSetting", "StitchSetting")) {
                    val source = original.single {
                        it.getReference<MethodReference>()?.let { ref ->
                            ref.definingClass == POST && ref.name == "get$setting"
                        } == true
                    } as FiveRegisterInstruction
                    val write = code.indices.single { i ->
                        code[i].getReference<MethodReference>()?.let { ref ->
                            ref.definingClass == POST && ref.name == "set$setting"
                        } == true
                    }
                    val read = code[write - 1]
                    assertEquals("${method.name} stores the overridden $setting", Opcode.IGET, read.opcode)
                    val field = read.getReference<FieldReference>()!!
                    assertEquals(POST, field.definingClass)
                    assertEquals(setting.replaceFirstChar { it.lowercaseChar() }, field.name)
                    assertEquals("I", field.type)
                    assertEquals(source.registerC, (read as TwoRegisterInstruction).registerB)
                    assertEquals((code[write] as FiveRegisterInstruction).registerD, read.registerA)
                }
            }
        }
    }

    @Test
    fun `the native duet and stitch checks return the commercial refusal for post value two`() {
        Fixtures.forEachDeclared { apk ->
            val dex = Fixtures.dexContainer(apk)
            val getters = mutableListOf<String>()
            for (entry in dex.dexEntryNames) {
                for (owner in dex.getEntry(entry)!!.dexFile.classes) {
                    for (method in owner.methods) {
                        if (!method.returnType.startsWith("L") || method.parameterTypes.size != 1 ||
                            method.parameterTypes[0].toString() != POST) continue
                        val code = method.implementation?.instructions?.toList() ?: continue
                        val index = code.indexOfFirst {
                            it.getReference<FieldReference>()?.name == "COMMERCE_CLOSE_DUET_OR_STITCH"
                        }
                        if (index < 0) continue
                        val getter = code[index - 4].getReference<MethodReference>()!!
                        assertEquals(POST, getter.definingClass)
                        getters += getter.name
                        assertEquals(Opcode.MOVE_RESULT, code[index - 3].opcode)
                        val result = code[index - 3] as OneRegisterInstruction
                        val two = code[index - 2] as NarrowLiteralInstruction
                        assertEquals(2, two.narrowLiteral)
                        val branch = code[index - 1] as TwoRegisterInstruction
                        assertEquals(Opcode.IF_NE, branch.opcode)
                        assertEquals(result.registerA, branch.registerA)
                        assertEquals((two as OneRegisterInstruction).registerA, branch.registerB)
                        assertEquals(Opcode.SGET_OBJECT, code[index].opcode)
                        assertEquals(Opcode.RETURN_OBJECT, code[index + 1].opcode)
                        assertEquals((code[index] as OneRegisterInstruction).registerA,
                            (code[index + 1] as OneRegisterInstruction).registerA)
                    }
                }
            }
            assertEquals(listOf("getDuetSetting", "getStitchSetting"), getters.sorted())
        }
    }
}
