/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.immutable.ImmutableClassDef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Say when someone blocks you (#550), held to each declared build: one method writes a contact into
 * TikTok's contacts file, one takes in a profile's answer, and what the extension reads by name is
 * still there.
 */
class BlockNoticesAnchorsTest {
    private class Found(val writer: Method, val writerClass: ClassDef, val classes: Map<String, ClassDef>, val table: String)

    private fun find(apk: java.io.File): Found {
        val version = Fixtures.versionOf(apk)
        val owners = ArrayList<Pair<ClassDef, Method>>()
        val classes = HashMap<String, ClassDef>()
        val tables = LinkedHashSet<String>()
        val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
        for (entry in container.dexEntryNames) {
            for (classDef in container.getEntry(entry)!!.dexFile.classes) {
                if (classDef.type in NAMED) classes[classDef.type] = classDef
                for (method in classDef.methods) {
                    if (ContactWriterFingerprint.takes(method, classDef)) owners += classDef to method
                    if (method.name != "createAllTables") continue
                    method.implementation?.instructions?.toList().orEmpty()
                        .mapNotNull { it.getReference<StringReference>()?.string }
                        .filterTo(tables) { it.startsWith("CREATE TABLE") && "`IM_USER_BASE_INFO`" in it }
                }
            }
        }
        assertEquals("$version: writers of a contact", 1, owners.size)
        assertEquals("$version: contact tables", 1, tables.size)
        return Found(owners.single().second, owners.single().first, classes, tables.single())
    }

    @Test
    fun `a contact and a profile's answer are handed over before TikTok uses them`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val found = find(apk)
            val writer = MutableMethod(found.writer)
            writer.noteContactAnswer()
            val contact = writer.implementation!!.instructions.first()
            assertEquals("$BLOCK_NOTICES->contactAnswered(Ljava/lang/Object;)V", contact.getReference<MethodReference>().toString())
            // `this`, the contact, the continuation.
            assertEquals("$version: the contact", writer.implementation!!.registerCount - 2, (contact as RegisterRangeInstruction).startRegister)
            assertEquals(1, contact.registerCount)

            val stock = profileAnswerIn(found.classes.getValue(PROFILE_VIEW_MODEL))
            assertNotNull("$version: the profile page's answer", stock)
            val profile = MutableMethod(stock!!)
            profile.noteProfileAnswer()
            val answer = profile.implementation!!.instructions.first()
            assertEquals("$BLOCK_NOTICES->profileAnswered(Ljava/lang/Object;)V", answer.getReference<MethodReference>().toString())
            // `this`, why, the answer, how, the account, where from.
            assertEquals("$version: the answer", profile.implementation!!.registerCount - 4, (answer as RegisterRangeInstruction).startRegister)
            assertEquals(1, answer.registerCount)

            for ((before, after) in listOf(found.writer to writer, stock to profile)) {
                assertEquals("$version: ${before.name}", before.implementation!!.instructions.map { it.opcode }.filter { it != Opcode.NOP },
                    after.implementation!!.instructions.drop(1).map { it.opcode }.filter { it != Opcode.NOP })
                assertEquals(BridgeTypeFlow.check(MutableMethod(before)).size, BridgeTypeFlow.check(after).size)
            }
        }
    }

    @Test
    fun `the writer is the one that fills the contacts table`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val found = find(apk)
            // What the extension asks the file for.
            for (column in listOf("UID", "UNIQUE_ID", "FOLLOW_STATUS", "MAF_STATUS", "BLOCKED_BY", "DELETED")) {
                assertTrue("$version: $column in ${found.table}", "`$column` " in found.table)
            }
            assertTrue("$version: ${found.writerClass.type} reads the table", found.writerClass.methods.any { method ->
                method.implementation?.instructions?.toList().orEmpty().any {
                    "IM_USER_BASE_INFO" in (it.getReference<StringReference>()?.string ?: "")
                }
            })
        }
    }

    @Test
    fun `what the extension reads by name is there`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classes = find(apk).classes
            fun returns(type: String, name: String) =
                classes[type]?.methods?.singleOrNull { it.name == name && it.parameterTypes.isEmpty() && AccessFlags.PUBLIC.isSet(it.accessFlags) }?.returnType
            assertEquals(version, "J", returns(CONTACT_INFO, "getUserId"))
            assertEquals(version, "Ljava/lang/String;", returns(CONTACT_INFO, "getUniqueId"))
            assertEquals(version, "I", returns(CONTACT_INFO, "getDeleted"))
            assertEquals(version, "Ljava/lang/Integer;", returns(CONTACT_INFO, "getFollowStatus"))
            assertEquals(version, CONTACT_BLOCKS, returns(CONTACT_INFO, "getBlockInfo"))
            assertEquals(version, "Z", classes.getValue(CONTACT_BLOCKS).fields.single { it.name == "blockedBy" }.type)

            val common = classes.getValue(PROFILE_ANSWER).fields.single { it.name == "common" }.type
            assertEquals(version, COMMON, common)
            assertEquals(version, PROFILE, returns(COMMON, "getUserProfileInfo"))
            assertEquals(version, RELATION, returns(COMMON, "getUserRelationInfo"))
            assertEquals(version, "Ljava/lang/String;", returns(PROFILE, "getUid"))
            assertEquals(version, "Ljava/lang/String;", returns(PROFILE, "getUsername"))
            assertEquals(version, "Ljava/lang/Boolean;", returns(RELATION, "isBlocked"))
            assertEquals(version, "Ljava/lang/Integer;", returns(RELATION, "getFollowStatus"))
        }
    }

    @Test
    fun `two ways in for a profile's answer are refused`() {
        val viewModel = find(Fixtures.declared().last()).classes.getValue(PROFILE_VIEW_MODEL)
        val answer = profileAnswerIn(viewModel)!!
        fun with(methods: List<Method>) = ImmutableClassDef(viewModel.type, viewModel.accessFlags, viewModel.superclass, null, null, null, null, methods)
        assertNotNull(profileAnswerIn(with(listOf(answer))))
        assertNull(profileAnswerIn(with(emptyList())))
        assertNull(profileAnswerIn(with(listOf(answer, com.android.tools.smali.dexlib2.immutable.ImmutableMethod(
            answer.definingClass, answer.name + "2", answer.parameters, answer.returnType, answer.accessFlags, null, null, answer.implementation,
        )))))
    }

    private companion object {
        const val COMMON = "Lcom/ss/android/ugc/profile/platform/base/data/ProfileCommonInfo;"
        const val PROFILE = "Lcom/ss/android/ugc/profile/platform/base/data/UserProfileInfo;"
        const val RELATION = "Lcom/ss/android/ugc/profile/platform/base/data/UserRelationInfo;"
        val NAMED = setOf(CONTACT_INFO, CONTACT_BLOCKS, PROFILE_VIEW_MODEL, PROFILE_ANSWER, COMMON, PROFILE, RELATION)
    }
}
