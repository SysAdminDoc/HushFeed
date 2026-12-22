/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.commenttools

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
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

private const val COMMENT = "Lcom/ss/android/ugc/aweme/comment/model/Comment;"
private const val AWEME = "Lcom/ss/android/ugc/aweme/feed/model/Aweme;"
private const val LIST_VIEW = "Landroidx/recyclerview/widget/RecyclerView;"

/**
 * Load more on a narrowed comment list (#763), held to each declared build: TikTok's own page load
 * still names everything it needs, the extension may call it, and the three moments the screen
 * reports are hooked before anything else of theirs runs.
 */
class CommentPagesAnchorsTest {
    private fun classes(apk: File, types: Collection<String>): Map<String, ClassDef> {
        val found = HashMap<String, ClassDef>()
        val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
        for (entry in container.dexEntryNames) {
            for (classDef in container.getEntry(entry)!!.dexFile.classes) {
                if (classDef.type in types) found[classDef.type] = classDef
            }
        }
        types.forEach { assertNotNull("${Fixtures.versionOf(apk)}: $it", found[it]) }
        return found
    }

    /** The extension's stubs, as CommentListScreen declares them. */
    private fun extension() = MutableClass(
        ImmutableClassDef(
            COMMENT_LIST_EXTENSION, AccessFlags.PUBLIC.value or AccessFlags.FINAL.value, "Ljava/lang/Object;",
            null, null, null, null,
            listOf("listOf" to "Ljava/lang/Object;", "nextPageOf" to "I", "loadNextPageOf" to "V").map { (name, answer) ->
                ImmutableMethod(
                    COMMENT_LIST_EXTENSION, name, listOf(ImmutableMethodParameter("Ljava/lang/Object;", null, null)),
                    answer, AccessFlags.PRIVATE.value or AccessFlags.STATIC.value, null, null,
                    ImmutableMethodImplementation(2, emptyList(), null, null),
                )
            },
        ),
    )

    private fun MutableClass.resolve(reuse: ClassDef?, extension: MutableClass) =
        resolveCommentPages(this, reuse, extension, extension.methods.toList())

    private fun Method.code() = implementation?.instructions?.toList() ?: emptyList()

    /** A list's onScrolled, or the static body R8 moved one of several into, which takes the listener too. */
    private fun Method.takesScroll(owner: String): Boolean {
        val types = parameterTypes.map(CharSequence::toString)
        return LIST_VIEW in types && (types.first() == LIST_VIEW || types.first() == owner)
    }

    @Test
    fun `the next page is asked for the way TikTok's scroll listener does`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val screen = classes(apk, setOf(COMMENT_LIST_SCREEN)).getValue(COMMENT_LIST_SCREEN)
            val members = screen.commentPageMembers()
            assertNotNull("$version: the page load", members)
            members!!
            val calls = listOf(members.list, members.model, members.state, members.load)
            val fields = listOf(members.more, members.loading)
            val owners = classes(apk, (calls + fields).map { it.substringBefore("->") }.toSet())
            fun open(flags: Int) = AccessFlags.PUBLIC.isSet(flags)
            owners.values.forEach { assertTrue("$version: ${it.type} is public", open(it.accessFlags)) }
            calls.forEach { call ->
                val method = owners.getValue(call.substringBefore("->")).methods.singleOrNull { "$it" == call }
                assertNotNull("$version: $call is declared where it is called", method)
                assertTrue("$version: $call is public", open(method!!.accessFlags))
                assertTrue("$version: $call has a this", !AccessFlags.STATIC.isSet(method.accessFlags))
            }
            fields.forEach { name ->
                val field = owners.getValue(name.substringBefore("->")).fields.singleOrNull { "$it" == name }
                assertNotNull("$version: $name", field)
                assertTrue("$version: $name is public", open(field!!.accessFlags))
                assertTrue("$version: $name can be written", !AccessFlags.FINAL.isSet(field.accessFlags))
            }

            // The scroll listener, which is what loads a page on a list that is long enough,
            // reads the same two flags and makes the same call once it has set the second.
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val wanted = setOf(
                Opcode.IGET_BOOLEAN to members.more, Opcode.IGET_BOOLEAN to members.loading,
                Opcode.IPUT_BOOLEAN to members.loading, Opcode.INVOKE_VIRTUAL to members.load,
            )
            assertTrue("$version: a scroll loads through it", container.dexEntryNames.any { entry ->
                container.getEntry(entry)!!.dexFile.classes.any { classDef ->
                    classDef.type != COMMENT_LIST_SCREEN && classDef.methods.any { method ->
                        method.takesScroll(classDef.type) && method.code()
                            .mapNotNull { (it as? ReferenceInstruction)?.let { on -> it.opcode to "${on.reference}" } }
                            .containsAll(wanted)
                    }
                }
            })
        }
    }

    @Test
    fun `the screen reports in and the extension's questions get answers`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val found = classes(apk, setOf(COMMENT_LIST_SCREEN, COMMENT_PAGE_REUSE))
            val stock = found.getValue(COMMENT_LIST_SCREEN)
            val screen = MutableClass(stock)
            val extension = extension()
            assertTrue("$version: the screen is what an open panel is moved on through",
                COMMENT_PAGE_REUSE in stock.interfaces)
            screen.resolve(found.getValue(COMMENT_PAGE_REUSE), extension).invoke()

            val hooked = screen.methods.mapNotNull { method ->
                val first = method.implementation?.instructions?.firstOrNull() ?: return@mapNotNull null
                val call = first.getReference<MethodReference>()?.takeIf { it.definingClass == COMMENT_LIST_EXTENSION }
                call?.let { Triple(method, first, it) }
            }
            assertEquals(
                mapOf("onCreated" to listOf("Landroid/view/View;"), "onReused" to listOf(AWEME), "onDismissed" to emptyList()),
                hooked.associate { (method, _, call) -> call.name to method.parameterTypes.map(CharSequence::toString) },
            )
            hooked.forEach { (method, first, call) ->
                val at = "$version: ${method.name}"
                assertEquals(at, Opcode.INVOKE_STATIC_RANGE, first.opcode)
                val self = method.implementation!!.registerCount - method.parameterTypes.size - 1
                assertEquals("$at starts at this", self, (first as RegisterRangeInstruction).startRegister)
                assertEquals(at, call.parameterTypes.size, first.registerCount)
                val before = stock.methods.single { it.name == method.name && it.parameterTypes == method.parameterTypes }
                assertEquals("$at only gained the call", before.code().size + 1, method.code().size)
                assertTrue("$at: nothing jumps back over it", method.code().none {
                    (it as? BuilderOffsetInstruction)?.target?.location?.index == 0
                })
                assertEquals("$at still verifies",
                    BridgeTypeFlow.check(MutableMethod(before)).size, BridgeTypeFlow.check(method).size)
            }

            val members = stock.commentPageMembers()!!
            assertEquals(3, extension.methods.size)
            extension.methods.forEach { bridge ->
                assertEquals("$version: ${bridge.name}", emptyList<Any>(), BridgeTypeFlow.check(bridge))
            }
            fun references(name: String) = extension.methods.single { it.name == name }.code()
                .mapNotNull { (it as? ReferenceInstruction)?.reference?.toString() }
            assertEquals(listOf(COMMENT_LIST_SCREEN, members.list), references("listOf"))
            assertEquals(listOf(COMMENT_LIST_SCREEN, members.model, members.state, members.more, members.loading),
                references("nextPageOf"))
            assertEquals("$version: marked as loading before it is asked for",
                listOf(COMMENT_LIST_SCREEN, members.model, members.state, members.loading, members.load),
                references("loadNextPageOf"))
            // Another page is bit 1 and one on its way bit 2, the way CommentListScreen reads them.
            val answer = extension.methods.single { it.name == "nextPageOf" }.code()
            val shifted = answer.single { it.opcode == Opcode.SHL_INT_LIT8 } as OneRegisterInstruction
            val loading = answer.last { it.opcode == Opcode.IGET_BOOLEAN }
            assertEquals(members.loading, loading.getReference<FieldReference>().toString())
            assertEquals((loading as OneRegisterInstruction).registerA, shifted.registerA)
        }
    }

    @Test
    fun `the video a comment and a panel are on kept their names`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val found = classes(apk, setOf(COMMENT, AWEME))
            fun getter(owner: String, name: String) =
                found.getValue(owner).methods.singleOrNull { it.name == name && it.parameterTypes.isEmpty() }?.returnType
            assertEquals("$version: a comment's", "Ljava/lang/String;", getter(COMMENT, "getAwemeId"))
            assertEquals("$version: a panel's", "Ljava/lang/String;", getter(AWEME, "getAid"))
        }
    }

    @Test
    fun `a build that pages some other way is refused before anything is written`() {
        assertThrows(PatchException::class.java) { resolveCommentPages(null, null, extension(), emptyList()) }
        Fixtures.forEachDeclared { apk ->
            val found = classes(apk, setOf(COMMENT_LIST_SCREEN, COMMENT_PAGE_REUSE))
            val reuse = found.getValue(COMMENT_PAGE_REUSE)
            fun refused(reuse: ClassDef?, change: (MutableClass) -> Unit) {
                val screen = MutableClass(found.getValue(COMMENT_LIST_SCREEN))
                val extension = extension()
                change(screen)
                val before = (screen.methods + extension.methods).associate { "$it" to (it.implementation?.instructions?.count() ?: 0) }
                assertThrows(PatchException::class.java) { screen.resolve(reuse, extension) }
                assertEquals(before, (screen.methods + extension.methods).associate { "$it" to (it.implementation?.instructions?.count() ?: 0) })
            }
            refused(null) {}
            refused(reuse) { screen -> screen.methods.removeAll { it.name == "onDismiss" } }
            refused(reuse) { screen -> screen.methods.removeAll { it.name == "onViewCreated" } }
            refused(reuse) { screen -> screen.methods.removeAll { it.parameterTypes.map(CharSequence::toString) == listOf("I") } }
        }
    }
}
