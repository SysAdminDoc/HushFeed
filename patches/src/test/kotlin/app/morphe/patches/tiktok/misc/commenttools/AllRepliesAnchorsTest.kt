/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.commenttools

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableClassDef
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

private const val MODEL = "Lcom/ss/android/ugc/aweme/commentv2/commentlist/viewmodel/CommentListAssemVM;"
private const val CELL = "Lcom/ss/android/ugc/aweme/commentv2/commentlist/powercell/CommentMoreItemCell;"
private const val OBJECT = "Ljava/lang/Object;"

/**
 * Open every reply at once, held to each declared build: the tap on View replies still names the
 * list it works on, the extension may call everything it goes through, and the count it reads is
 * the one TikTok raises when more replies open.
 */
class AllRepliesAnchorsTest {
    private class Found(val version: String, val tap: Method, val row: ReplyModel, val members: ReplyTapMembers,
        val classOf: (String) -> ClassDef?)

    private fun find(apk: File): Found {
        val container = Fixtures.dexContainer(apk)
        val all = HashMap<String, ClassDef>()
        for (entry in container.dexEntryNames) for (found in container.getEntry(entry)!!.dexFile.classes) all.putIfAbsent(found.type, found)
        val model = all.getValue(MODEL)
        val cell = all.getValue(CELL)
        val tap = model.methods.single { GuestReplyTapFingerprint.takes(it, model) }
        val row = cell.methods.single { it.name == "onBindItemView" }.replyModel(all::get)
        return Found(Fixtures.versionOf(apk), tap, row, replyTapMembers(tap, row, COMMENT_LIST_SCREEN, all::get), all::get)
    }

    /** The extension's stubs, as AllReplies declares them. */
    private fun extension() = MutableClass(
        ImmutableClassDef(
            ALL_REPLIES_EXTENSION, AccessFlags.PUBLIC.value or AccessFlags.FINAL.value, OBJECT, null, null, null, null,
            listOf(
                Triple("rowsOf", listOf(OBJECT), "Ljava/util/List;"),
                Triple("parentOf", listOf(OBJECT), OBJECT),
                Triple("stateOf", listOf(OBJECT), "I"),
                Triple("shownOf", listOf(OBJECT), "I"),
                Triple("openMoreOf", listOf(OBJECT, OBJECT), "V"),
            ).map { (name, takes, answer) ->
                ImmutableMethod(
                    ALL_REPLIES_EXTENSION, name, takes.map { ImmutableMethodParameter(it, null, null) }, answer,
                    AccessFlags.PRIVATE.value or AccessFlags.STATIC.value, null, null,
                    ImmutableMethodImplementation(takes.size + 1, emptyList(), null, null),
                )
            },
        ),
    )

    @Test
    fun `the tap names the way to the list and the extension may take it`() {
        Fixtures.forEachDeclared { apk ->
            val found = find(apk)
            val version = found.version
            val on = found.members
            fun open(flags: Int) = AccessFlags.PUBLIC.isSet(flags)
            listOf(on.model, on.tap, on.store, on.holder, on.rows, on.state).forEach { call ->
                // A list class can take a method from the class it extends, and is called by its own name.
                var owner = found.classOf(call.substringBefore("->"))
                assertTrue("$version: ${owner?.type} is public", open(owner!!.accessFlags))
                var method: Method? = null
                while (owner != null && method == null) {
                    method = owner.methods.singleOrNull { "$it".substringAfter("->") == call.substringAfter("->") }
                    owner = owner.superclass?.let(found.classOf)
                }
                assertNotNull("$version: $call", method)
                assertTrue("$version: $call is public", open(method!!.accessFlags))
                assertTrue("$version: $call has a this", !AccessFlags.STATIC.isSet(method.accessFlags))
            }
            listOf(on.shown, on.data, on.parent).forEach { name ->
                val field = found.classOf(name.substringBefore("->"))!!.fields.singleOrNull { "$it" == name }
                assertNotNull("$version: $name", field)
                assertTrue("$version: $name is public", open(field!!.accessFlags))
            }

            // The tap starts from the count to know which loaded replies to open next, and the
            // cell's state weighs the same count against the total.
            fun Method.reads(name: String) = implementation!!.instructions.any {
                it.opcode == Opcode.IGET && it.getReference<FieldReference>().toString() == name
            }
            assertTrue("$version: the tap opens replies from the count on", found.tap.reads(on.shown))
            val state = found.classOf(on.row)!!.methods.single { "$it" == on.state }
            assertTrue("$version: the state goes by the count", state.reads(on.shown))
        }
    }

    @Test
    fun `the extension's questions go through TikTok's own members and verify`() {
        Fixtures.forEachDeclared { apk ->
            val found = find(apk)
            val on = found.members
            val extension = extension()
            resolveAllReplies(on, extension).invoke()
            assertEquals(5, extension.methods.size)
            extension.methods.forEach { bridge ->
                assertEquals("${found.version}: ${bridge.name}", emptyList<Any>(), BridgeTypeFlow.check(bridge))
            }
            fun references(name: String) = extension.methods.single { it.name == name }.implementation!!.instructions
                .mapNotNull { (it as? ReferenceInstruction)?.reference?.toString() }
            assertEquals(listOf(COMMENT_LIST_SCREEN, on.model, on.store, on.holder, on.rows), references("rowsOf"))
            assertEquals(listOf(on.row, on.row, on.data, on.parent), references("parentOf"))
            assertEquals(listOf(on.row, on.state), references("stateOf"))
            assertEquals(listOf(on.row, on.shown), references("shownOf"))
            assertEquals(listOf(COMMENT_LIST_SCREEN, on.model, on.row, on.tap), references("openMoreOf"))
        }
    }

    @Test
    fun `the tap's answers reach the loop with the row that was tapped`() {
        Fixtures.forEachDeclared { apk ->
            val found = find(apk)
            // onTap and onResult are handed the tap's own row (GuestReplyAnchorsTest), which is
            // the type parentOf answers for, so a failed page is matched to its thread.
            assertEquals(found.tap.parameterTypes.single().toString(), found.row.type)
            assertTrue("${found.version}: the tap returns nothing", found.tap.returnType == "V")
            assertTrue(found.tap.implementation!!.instructions.none {
                it.getReference<MethodReference>()?.definingClass == ALL_REPLIES_EXTENSION
            })
        }
    }

    @Test
    fun `a tap that takes something else is refused`() {
        Fixtures.forEachDeclared { apk ->
            val found = find(apk)
            val other = found.classOf(MODEL)!!.methods.first {
                it.parameterTypes.size == 1 && it.parameterTypes.single().toString() != found.row.type
            }
            assertThrows(PatchException::class.java) {
                replyTapMembers(other, found.row, COMMENT_LIST_SCREEN, found.classOf)
            }
        }
    }
}
