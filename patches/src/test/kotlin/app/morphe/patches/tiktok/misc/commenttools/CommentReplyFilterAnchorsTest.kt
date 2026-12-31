/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.commenttools

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CommentReplyFilterAnchorsTest {
    @Test
    fun `the reply page is filtered before TikTok reads or merges its replies`() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk)
            val classes = container.dexEntryNames.asSequence().flatMap {
                container.getEntry(it)!!.dexFile.classes.asSequence()
            }
            val step = classes.flatMap { owner ->
                owner.methods.asSequence().filter { CommentReplyPageLoadedFingerprint.takes(it, owner) }
            }.single()
            val method = MutableMethod(step)
            val before = method.implementation!!.instructions.toList()
            val write = method.resolveReplyPageFilter()
            assertEquals("preflight wrote to the method", before, method.implementation!!.instructions.toList())
            write()
            val after = method.implementation!!.instructions.toList()

            val hook = after.indices.single {
                after[it].getReference<MethodReference>()?.toString() ==
                    "Lapp/morphe/extension/tiktok/comment/CommentTools;->onCommentListLoaded(Ljava/lang/Object;)V"
            }
            val read = after[hook - 1]
            assertEquals(Opcode.IGET_OBJECT, read.opcode)
            assertEquals(step.definingClass, read.getReference<FieldReference>()!!.definingClass)
            assertEquals((read as TwoRegisterInstruction).registerA, (after[hook] as FiveRegisterInstruction).registerC)

            // Every read of the page's replies and every merge of them comes after the filter.
            val itemReads = after.indices.filter {
                after[it].getReference<FieldReference>()?.let { field ->
                    field.definingClass == "Lcom/ss/android/ugc/aweme/comment/model/CommentItemList;" && field.name == "items"
                } == true
            }
            val merges = after.indices.filter { after[it].getReference<MethodReference>()?.name == "addAll" }
            assertTrue("no reads of the replies", itemReads.isNotEmpty())
            assertTrue("no merge of the replies", merges.isNotEmpty())
            assertTrue((itemReads + merges).all { it > hook })
            assertEquals(before, after.take(hook) + after.drop(hook + 1))
        }
    }
}
