/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.Fixtures
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

private const val TUX_ICON = "Lcom/bytedance/tux/icon/TuxIconView;"

/**
 * The Inbox header's icons and its back arrow (#758), held to each declared build: one pass places
 * the icons, it looks up the arrow and then the end icons, and every way out of it asks the extension.
 */
class InboxHeaderArrowAnchorsTest {
    private fun pass(apk: java.io.File): Method {
        val found = ArrayList<Method>()
        val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
        for (entry in container.dexEntryNames) {
            for (classDef in container.getEntry(entry)!!.dexFile.classes) {
                for (method in classDef.methods) {
                    if (method.parameterTypes.size == 5 && method.parameterTypes.first().toString() == TUX_ICON &&
                        InboxHeaderIconsFingerprint.takes(method, classDef)
                    ) {
                        found += method
                    }
                }
            }
        }
        assertEquals("${Fixtures.versionOf(apk)}: header passes $found", 1, found.size)
        return found.single()
    }

    @Test
    fun `every way out of the header pass asks the extension with the add icon, the arrow and the end icons`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val stock = pass(apk)
            val ids = inboxHeaderIds(stock)
            assertNotNull("$version: the arrow and end icons lookups", ids)
            // TikTok's own app resources, not a stray constant.
            assertEquals("$version: arrow", 0x7f, ids!!.arrow ushr 24)
            assertEquals("$version: end icons", 0x7f, ids.endIcons ushr 24)
            val stockReturns = stock.implementation!!.instructions.count { it.opcode == Opcode.RETURN_VOID }
            assertTrue("$version: $stockReturns ways out", stockReturns >= 2)

            val patched = MutableMethod(stock)
            patched.clearInboxHeaderArrow("Hide inbox items")
            val code = patched.implementation!!.instructions.toList()
            val add = patched.implementation!!.registerCount - 5
            val returns = code.withIndex().filter { it.value.opcode == Opcode.RETURN_VOID }.map { it.index }
            assertEquals(version, stockReturns, returns.size)
            for (at in returns) {
                val call = code[at - 1] as FiveRegisterInstruction
                val reference = code[at - 1].getReference<MethodReference>()!!
                assertEquals("$version @$at", INBOX_HEADER_ARROW, reference.definingClass)
                assertEquals(listOf("Landroid/view/View;", "I", "I"), reference.parameterTypes.map(CharSequence::toString))
                assertEquals("$version: the add icon", add, call.registerC)
                assertEquals(listOf(ids.arrow, ids.endIcons), code.subList(at - 3, at - 1).map { (it as NarrowLiteralInstruction).narrowLiteral })
                assertEquals(listOf(call.registerD, call.registerE), code.subList(at - 3, at - 1).map { (it as OneRegisterInstruction).registerA })
            }
            // No jump goes straight to a return past the call.
            val skipped = code.mapNotNull { (it as? BuilderOffsetInstruction)?.target?.location?.index }.filter { it in returns }
            assertEquals("$version: jumps past the call", emptyList<Int>(), skipped)
        }
    }

    @Test
    fun `a pass that looks up something else is refused before it is written to`() {
        val apk = Fixtures.declared().last()
        val stock = pass(apk)
        val code = stock.implementation!!.instructions.toList()
        val firstLookup = code.indexOfFirst { it.getReference<MethodReference>()?.name == "findViewById" }
        val short = ImmutableMethod(
            stock.definingClass, stock.name, stock.parameters, stock.returnType, stock.accessFlags, null, null,
            ImmutableMethodImplementation(
                stock.implementation!!.registerCount,
                listOf(code[firstLookup - 1], code[firstLookup], code.first { it.opcode == Opcode.RETURN_VOID }),
                null, null,
            ),
        )
        assertNull(inboxHeaderIds(short))
        val mutable = MutableMethod(short)
        assertThrows(PatchException::class.java) { mutable.clearInboxHeaderArrow("Hide inbox items") }
        assertEquals(3, mutable.implementation!!.instructions.toList().size)
    }
}
