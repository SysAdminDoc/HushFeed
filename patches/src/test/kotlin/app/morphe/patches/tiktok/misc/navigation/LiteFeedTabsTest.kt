/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.navigation

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * #629: TikTok Lite 47.8.2's top and bottom tab lists. The getter Lite builds its top tabs from
 * and the home page's walk over its bottom tabs are each found once, and both lists go through
 * the tab filter with the name of the field Lite keeps a tab's tag in.
 */
class LiteFeedTabsTest {
    private val classes: Map<String, ClassDef> by lazy {
        val container = Fixtures.dexContainer(Fixtures.liteApk())
        container.dexEntryNames.flatMap { name -> checkNotNull(container.getEntry(name)).dexFile.classes }
            .associateBy { it.type }
    }

    private fun found(fingerprint: app.morphe.patcher.Fingerprint): Pair<ClassDef, Method> {
        val all = classes.values.flatMap { owner ->
            owner.methods.filter { fingerprint.takes(it, owner) }.map { owner to it }
        }
        assertEquals("matches: ${all.map { "${it.first.type}->${it.second.name}" }}", 1, all.size)
        return all.single()
    }

    private fun mutable(owner: ClassDef, method: Method): MutableMethod = MutableClass(owner).methods.single {
        it.name == method.name && it.parameterTypes.map(CharSequence::toString) == method.parameterTypes.map(CharSequence::toString)
    }

    private fun code(method: Method) = method.implementation!!.instructions.toList()

    private fun calls(method: Method, name: String) = code(method).withIndex().filter {
        (it.value as? ReferenceInstruction)?.reference.let { ref -> ref is MethodReference && ref.name == name }
    }

    @Test
    fun `the top tab getter is Lite's one list of top tabs, read by a String tag`() {
        val (_, method) = found(LiteTopTabsFingerprint)
        assertEquals("L", liteTopTabTagField(method))
        val tagReads = code(method).mapNotNull { (it as? ReferenceInstruction)?.reference as? FieldReference }
            .filter { it.type == "Ljava/lang/String;" }
        assertTrue("the tag is read off the tab items", tagReads.all { it.definingClass.startsWith("LX/") })
    }

    @Test
    fun `every list the top tab getter answers goes through the filter`() {
        val (owner, stock) = found(LiteTopTabsFingerprint)
        val method = mutable(owner, stock)
        val returns = code(method).count { it.opcode == Opcode.RETURN_OBJECT }
        val before = BridgeTypeFlow.check(method).map { it.message }
        method.filterLiteTopTabs()
        val code = code(method)

        val filters = calls(method, "filterLiteTopTabs")
        assertEquals("one filter per return", returns, filters.size)
        filters.forEach { (index, call) ->
            val ref = (call as ReferenceInstruction).reference as MethodReference
            assertEquals("Lapp/morphe/extension/tiktok/navigation/NavigationTabsFilter;", ref.definingClass)
            val list = (call as FiveRegisterInstruction).registerC
            val field = call.registerD
            val name = code[index - 1]
            assertEquals(Opcode.CONST_STRING, name.opcode)
            assertEquals(field, (name as OneRegisterInstruction).registerA)
            assertEquals("the tag field's name", "L", ((name as ReferenceInstruction).reference as StringReference).string)
            assertEquals(Opcode.MOVE_RESULT_OBJECT, code[index + 1].opcode)
            assertEquals(list, (code[index + 1] as OneRegisterInstruction).registerA)
            assertEquals("the filtered list is what's returned", Opcode.RETURN_OBJECT, code[index + 2].opcode)
            assertEquals(list, (code[index + 2] as OneRegisterInstruction).registerA)
        }
        assertEquals("the hook adds no type problem", before, BridgeTypeFlow.check(method).map { it.message })
    }

    @Test
    fun `the home page walks its final bottom tab list right where the filter goes`() {
        val (_, method) = found(LiteBottomTabsFingerprint)
        val located = liteBottomTabsSite(method)
        assertNotNull("the walk over the bottom tabs moved", located)
        val site = located!!
        assertEquals("L", site.field)
        val code = code(method)
        val walk = code[site.index]
        assertEquals(Opcode.INVOKE_INTERFACE, walk.opcode)
        assertEquals("iterator", ((walk as ReferenceInstruction).reference as MethodReference).name)
        assertEquals(site.spare, (code[site.index + 1] as OneRegisterInstruction).registerA)
        // The same list is what the home page lays its tabs out from later on, and nothing
        // writes over it between the walk and those calls.
        val later = code.drop(site.index + 2).count { instruction ->
            instruction is FiveRegisterInstruction && (instruction as ReferenceInstruction).reference is MethodReference &&
                site.list in registers(instruction)
        }
        assertTrue("the list is passed on after the walk", later >= 2)
    }

    private fun registers(call: FiveRegisterInstruction) =
        listOf(call.registerC, call.registerD, call.registerE, call.registerF, call.registerG).take(call.registerCount)

    @Test
    fun `the bottom tab list goes through the filter before the walk`() {
        val (owner, stock) = found(LiteBottomTabsFingerprint)
        val method = mutable(owner, stock)
        val site = liteBottomTabsSite(method)!!
        val stockOpcodes = code(method).map { it.opcode }.filter { it != Opcode.NOP }
        val before = BridgeTypeFlow.check(method).map { it.message }
        method.filterLiteBottomTabs()
        val code = code(method)

        val filter = calls(method, "filterLiteBottomTabs").single()
        val call = filter.value as FiveRegisterInstruction
        assertEquals(site.list, call.registerC)
        assertEquals(site.spare, call.registerD)
        val name = code[filter.index - 1]
        assertEquals(Opcode.CONST_STRING, name.opcode)
        assertEquals("L", ((name as ReferenceInstruction).reference as StringReference).string)
        assertEquals(site.list, (code[filter.index + 1] as OneRegisterInstruction).registerA)
        val walk = code[filter.index + 2]
        assertEquals("iterator", ((walk as ReferenceInstruction).reference as MethodReference).name)
        assertEquals(site.list, (walk as FiveRegisterInstruction).registerC)
        val hooked = code.map { it.opcode }.toMutableList().apply { repeat(3) { removeAt(filter.index - 1) } }
        assertEquals("nothing else moves", stockOpcodes, hooked.filter { it != Opcode.NOP })
        assertEquals("the hook adds no type problem", before, BridgeTypeFlow.check(method).map { it.message })
    }
}
