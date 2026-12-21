package app.morphe.patches.tiktok.interaction.duetstitch

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
    fun `native duet and stitch distinguish open posts and creator restrictions from commercial refusals`() {
        Fixtures.forEachDeclared { apk ->
            val dex = Fixtures.dexContainer(apk)
            val getters = mutableListOf<String>()
            val ownerChecks = mutableSetOf<MethodReference>()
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
                        fun jumpsTo(from: Int, target: Int) {
                            assertEquals(code.subList(from, target).sumOf { it.codeUnits },
                                (code[from] as OffsetInstruction).codeOffset)
                        }
                        fun unlessSetting(at: Int, value: Int, target: Int) {
                            assertEquals(getter, code[at].getReference<MethodReference>())
                            assertEquals(Opcode.MOVE_RESULT, code[at + 1].opcode)
                            val literal = code[at + 2] as NarrowLiteralInstruction
                            assertEquals(value, literal.narrowLiteral)
                            val branch = code[at + 3] as TwoRegisterInstruction
                            assertEquals(Opcode.IF_NE, branch.opcode)
                            assertEquals((code[at + 1] as OneRegisterInstruction).registerA, branch.registerA)
                            assertEquals((literal as OneRegisterInstruction).registerA, branch.registerB)
                            jumpsTo(at + 3, target)
                        }
                        fun refusal(at: Int, reason: String) {
                            assertEquals(Opcode.SGET_OBJECT, code[at].opcode)
                            assertEquals(reason, code[at].getReference<FieldReference>()?.name)
                            assertEquals(Opcode.RETURN_OBJECT, code[at + 1].opcode)
                            assertEquals((code[at] as OneRegisterInstruction).registerA,
                                (code[at + 1] as OneRegisterInstruction).registerA)
                        }

                        // Value 2 returns before the ownership check. With 0 both refusals are skipped.
                        val creator = index + 2
                        val nextCheck = creator + 9
                        unlessSetting(index - 4, 2, creator)
                        refusal(index, "COMMERCE_CLOSE_DUET_OR_STITCH")
                        unlessSetting(creator, 1, nextCheck)
                        val call = code[creator + 4] as FiveRegisterInstruction
                        assertEquals(Opcode.INVOKE_STATIC, call.opcode)
                        assertEquals((code[index - 4] as FiveRegisterInstruction).registerC, call.registerC)
                        assertEquals((code[creator] as FiveRegisterInstruction).registerC, call.registerC)
                        val self = call.getReference<MethodReference>()!!
                        assertEquals(listOf(POST), self.parameterTypes.map { it.toString() })
                        assertEquals("Z", self.returnType)
                        ownerChecks += self
                        assertEquals(Opcode.MOVE_RESULT, code[creator + 5].opcode)
                        assertEquals(Opcode.IF_NEZ, code[creator + 6].opcode)
                        assertEquals((code[creator + 5] as OneRegisterInstruction).registerA,
                            (code[creator + 6] as OneRegisterInstruction).registerA)
                        jumpsTo(creator + 6, nextCheck)
                        refusal(creator + 7, "USER_CLOSE_DUET_OR_STITCH_AND_NOT_SELF")
                    }
                }
            }
            assertEquals(listOf("getDuetSetting", "getStitchSetting"), getters.sorted())
            for (check in ownerChecks) {
                val owner = dex.dexEntryNames.asSequence().flatMap { dex.getEntry(it)!!.dexFile.classes.asSequence() }
                    .first { it.type == check.definingClass }
                assertOwnerCheck(owner.methods.single { it == check })
            }
        }
    }

    // Follow the method each refusal calls. Both it and the account service factory have obfuscated names.
    private fun assertOwnerCheck(method: Method) {
        val body = method.implementation!!
        val code = body.instructions.toList()
        val calls = code.indices.filter { code[it].getReference<MethodReference>() != null }
        fun read(at: Int, owner: String, name: String, receiver: Int): Int {
            val call = code[at] as FiveRegisterInstruction
            val ref = call.getReference<MethodReference>()!!
            assertEquals(owner, ref.definingClass)
            assertEquals(name, ref.name)
            assertEquals(receiver, call.registerC)
            assertEquals(Opcode.MOVE_RESULT_OBJECT, code[at + 1].opcode)
            return (code[at + 1] as OneRegisterInstruction).registerA
        }

        val author = read(calls[0], POST, "getAuthor", body.registerCount - 1)
        val authorId = read(calls[1], USER, "getUid", author)
        val service = "Lcom/ss/android/ugc/aweme/IAccountUserService;"
        assertEquals(service, code[calls[2]].getReference<MethodReference>()!!.returnType)
        assertEquals(Opcode.MOVE_RESULT_OBJECT, code[calls[2] + 1].opcode)
        val account = (code[calls[2] + 1] as OneRegisterInstruction).registerA
        val current = read(calls[3], service, "getCurUser", account)
        val currentId = read(calls[4], USER, "getUid", current)
        assertNotEquals(authorId, currentId)

        val at = calls[5]
        val compare = code[at] as FiveRegisterInstruction
        val ref = compare.getReference<MethodReference>()!!
        assertEquals("Landroid/text/TextUtils;", ref.definingClass)
        assertEquals("equals", ref.name)
        assertEquals(setOf(authorId, currentId), setOf(compare.registerC, compare.registerD))
        assertEquals(Opcode.MOVE_RESULT, code[at + 1].opcode)
        assertEquals(Opcode.RETURN, code[at + 2].opcode)
        assertEquals((code[at + 1] as OneRegisterInstruction).registerA,
            (code[at + 2] as OneRegisterInstruction).registerA)
    }
}
