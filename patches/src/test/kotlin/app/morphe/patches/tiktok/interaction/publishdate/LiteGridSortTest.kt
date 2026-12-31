/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.publishdate

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * #860: Sort loaded videos on profile grids on TikTok Lite 47.8.2. Lite has none of TikTok's grid
 * adapter anchors, so its own profile grid adapter hands over its tab as it's built and the list
 * setter its base class shares with Lite's other lists puts each list through the extension. Each
 * anchor has to be exactly one Lite method, and the adapter has to extend the setter's class, or
 * the sort would reach another list or none.
 */
class LiteGridSortTest {
    private val gridSort = "Lapp/morphe/extension/tiktok/feed/GridSort;"

    private val classes: Map<String, ClassDef> by lazy {
        val container = Fixtures.dexContainer(Fixtures.liteApk())
        container.dexEntryNames.flatMap { name -> checkNotNull(container.getEntry(name)).dexFile.classes }
            .associateBy { it.type }
    }

    private fun only(fingerprint: Fingerprint): Pair<ClassDef, Method> {
        val found = classes.values.flatMap { owner ->
            owner.methods.filter { fingerprint.takes(it, owner) }.map { owner to it }
        }
        assertEquals("$fingerprint: ${found.map { "${it.first.type}->${it.second.name}" }}", 1, found.size)
        return found.single()
    }

    private fun mutable(match: Pair<ClassDef, Method>): MutableMethod = MutableClass(match.first).methods.single {
        it.name == match.second.name &&
            it.parameterTypes.map(CharSequence::toString) == match.second.parameterTypes.map(CharSequence::toString)
    }

    private fun code(method: Method): List<Instruction> = method.implementation!!.instructions.filter { it.opcode != Opcode.NOP }

    private fun Instruction.calls(name: String) = ((this as? ReferenceInstruction)?.reference as? MethodReference)?.let {
        it.definingClass == gridSort && it.name == name
    } == true

    @Test
    fun `Lite's profile grid hands over its tab and puts every list it shows through the extension`() {
        val listMatch = only(LiteGridListFingerprint)
        val initMatch = only(LiteGridAdapterInitFingerprint)
        val tabMatch = only(LiteProfileTabFingerprint)
        val list = mutable(listMatch)
        val init = mutable(initMatch)
        assertEquals("the adapter extends the setter's class", listMatch.first.type, initMatch.first.superclass)

        val listStock = code(list)
        val initStock = code(init)
        val listTypes = BridgeTypeFlow.check(list).map { it.message }
        val initTypes = BridgeTypeFlow.check(init).map { it.message }
        val site = planLiteGridSort(list, init, initMatch.first.superclass, tabMatch.second)
        assertEquals("the view model's own int field", tabMatch.first.type, site.tab.definingClass)
        assertEquals("I", site.tab.type)
        site.hook()

        // The setter: the list, p1, goes through the extension with the adapter first.
        val listCode = code(list)
        val p0 = list.implementation!!.registerCount - 6
        val call = listCode[0]
        assertTrue("the extension call leads the setter", call.calls("liteData"))
        assertEquals(Opcode.INVOKE_STATIC_RANGE, call.opcode)
        assertEquals("this and the list", p0, (call as RegisterRangeInstruction).startRegister)
        assertEquals(2, call.registerCount)
        assertEquals(Opcode.MOVE_RESULT_OBJECT, listCode[1].opcode)
        assertEquals("back into the list parameter", p0 + 1, (listCode[1] as OneRegisterInstruction).registerA)
        assertEquals("nothing else in the setter moves", listStock.map { it.opcode }, listCode.drop(2).map { it.opcode })

        // The constructor: before each return, the view model's tab is read and handed over with `this`.
        val initCode = code(init)
        val self = init.implementation!!.registerCount - 3
        val returns = initCode.indices.filter { initCode[it].opcode == Opcode.RETURN_VOID }
        assertTrue(returns.isNotEmpty())
        for (at in returns) {
            val read = initCode[at - 2]
            val hand = initCode[at - 1]
            assertEquals(Opcode.IGET, read.opcode)
            assertEquals(site.tab, (read as ReferenceInstruction).reference as FieldReference)
            assertEquals("from the view model, p1", self + 1, (read as TwoRegisterInstruction).registerB)
            assertTrue(hand.calls("tab"))
            hand as FiveRegisterInstruction
            assertEquals("this and the tab", listOf(self, read.registerA), listOf(hand.registerC, hand.registerD))
        }
        val added = returns.flatMap { listOf(it - 2, it - 1) }.toSet()
        assertEquals("nothing else in the constructor moves", initStock.map { it.opcode },
            initCode.filterIndexed { index, _ -> index !in added }.map { it.opcode })

        assertEquals("the setter hook adds no type problem", listTypes, BridgeTypeFlow.check(list).map { it.message })
        assertEquals("the constructor hook adds no type problem", initTypes, BridgeTypeFlow.check(init).map { it.message })
    }

    @Test
    fun `an adapter on another base class is refused by name`() {
        val list = mutable(only(LiteGridListFingerprint))
        val initMatch = only(LiteGridAdapterInitFingerprint)
        val thrown = assertThrows(PatchException::class.java) {
            planLiteGridSort(list, mutable(initMatch), "Ljava/lang/Object;", only(LiteProfileTabFingerprint).second)
        }
        assertTrue(thrown.message, thrown.message!!.startsWith("Always show publish date: TikTok Lite's profile grid adapter"))
    }
}
