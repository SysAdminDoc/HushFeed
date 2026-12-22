/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.commenttools

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

private const val COMMENT_LIST_MODEL =
    "Lcom/ss/android/ugc/aweme/commentv2/commentlist/viewmodel/CommentListAssemVM;"
private const val LIST_VIEW = "Landroidx/recyclerview/widget/RecyclerView;"
private const val COMMENT = "Lcom/ss/android/ugc/aweme/comment/model/Comment;"

/**
 * Only comments by @name (#763), held to each declared build: a row near the end of a list loads the
 * next page by itself, the comment list is one of the lists that do, and the names the extension
 * reads are still there.
 */
class CommentPagesAnchorsTest {
    private fun classes(apk: java.io.File, vararg types: String): Map<String, ClassDef> {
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

    @Test
    fun `a row near the end asks before it loads the next page`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val lists = classes(apk, LIST_ADAPTER, LIST_PAGE_LOADER)
            val load = lists.getValue(LIST_ADAPTER).pageLoadType()
            assertNotNull("$version: what a bound row posts", load)
            val next = lists.getValue(LIST_PAGE_LOADER).nextPageName()
            assertNotNull("$version: the next page", next)
            val runnable = classes(apk, load!!).getValue(load)
            assertTrue("$version: Load more runs it again", "Ljava/lang/Runnable;" in runnable.interfaces)
            // The extension tells whose load it is by the one page loader it holds.
            assertEquals(1, runnable.fields.count { it.type == LIST_PAGE_LOADER })
            assertEquals(1, lists.getValue(LIST_ADAPTER).fields.count { it.type == LIST_PAGE_LOADER })

            val stock = runnable.methods.single { it.nextPageCall(next!!) != null }
            val call = stock.nextPageCall(next!!)!!
            val before = stock.implementation!!.instructions.toList()
            // Only once TikTok has found the last page loaded and a next one to ask for.
            assertTrue("$version: the page before it is in", before.take(call.index).any {
                it.opcode == Opcode.SGET_OBJECT && it.getReference<FieldReference>()?.name == "Loaded"
            })

            val patched = MutableMethod(stock)
            resolveNextPageHold(lists.getValue(LIST_ADAPTER), lists.getValue(LIST_PAGE_LOADER)) { listOf(patched) }.invoke()
            val code = patched.implementation!!.instructions.toList()
            assertEquals(before.size + 3, code.size)
            val hook = code.subList(call.index, call.index + 3)
            assertEquals(listOf(Opcode.INVOKE_STATIC_RANGE, Opcode.MOVE_RESULT, Opcode.IF_NEZ), hook.map { it.opcode })
            assertEquals("$ONE_COMMENTER_DESCRIPTOR->holdsNextPage(Ljava/lang/Object;)Z",
                hook[0].getReference<MethodReference>().toString())
            assertEquals("$version: this", patched.implementation!!.registerCount - 1,
                (hook[0] as RegisterRangeInstruction).startRegister)
            assertEquals(call.register, (hook[1] as OneRegisterInstruction).registerA)
            assertEquals("$version: held means no load", Opcode.RETURN_VOID,
                code[(hook[2] as BuilderOffsetInstruction).target.location.index].opcode)
            assertEquals("$version: and let through means TikTok's own", next,
                code[call.index + 3].getReference<MethodReference>()?.name)
            // Every other way out of TikTok's checks still goes past the hook.
            assertTrue(code.withIndex().none { (at, instruction) ->
                at !in call.index until call.index + 3 &&
                    (instruction as? BuilderOffsetInstruction)?.target?.location?.index in call.index..call.index + 3
            })
            assertEquals(BridgeTypeFlow.check(MutableMethod(stock)).size, BridgeTypeFlow.check(patched).size)
        }
    }

    @Test
    fun `the comment list pages through that loader and keeps the names the bar reads`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val found = classes(apk, COMMENT_LIST_MODEL, LIST_VIEW, COMMENT)
            assertTrue("$version: the comment list's pages", found.getValue(COMMENT_LIST_MODEL).methods.any { method ->
                method.implementation?.instructions?.any {
                    it.opcode == Opcode.CHECK_CAST && it.getReference<com.android.tools.smali.dexlib2.iface.reference.TypeReference>()?.type == LIST_PAGE_LOADER
                } == true
            })
            val list = found.getValue(LIST_VIEW).methods.filter { it.parameterTypes.isEmpty() }.associate { it.name to it.returnType }
            assertEquals("$version: whether the list is moving", "I", list["getScrollState"])
            assertNotNull("$version: the list's adapter", list["getAdapter"])
            assertEquals("$version: which video a comment is on", "Ljava/lang/String;",
                found.getValue(COMMENT).methods.single { it.name == "getAwemeId" }.returnType)
        }
    }

    @Test
    fun `a build that pages some other way is refused before anything is written`() {
        assertThrows(PatchException::class.java) { resolveNextPageHold(null, null) { emptyList() } }
        Fixtures.forEachDeclared { apk ->
            val lists = classes(apk, LIST_ADAPTER, LIST_PAGE_LOADER)
            assertThrows(PatchException::class.java) {
                resolveNextPageHold(lists.getValue(LIST_ADAPTER), null) { emptyList() }
            }
            assertThrows(PatchException::class.java) {
                resolveNextPageHold(lists.getValue(LIST_ADAPTER), lists.getValue(LIST_PAGE_LOADER)) { emptyList() }
            }
        }
    }
}
