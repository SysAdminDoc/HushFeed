/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.videooverlays

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.shared.LazyAbGateSearch
import app.morphe.takes
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * #628: TikTok Lite 47.8.2's feed cells. The video cell and the photo cell are each found by
 * their constructor, which sets up a zoomable root, and each hands that root to the extension
 * right after, with the root still in its register.
 */
class LiteFeedOverlaysTest {
    private val classes: Map<String, ClassDef> by lazy {
        val container = Fixtures.dexContainer(Fixtures.liteApk())
        container.dexEntryNames.flatMap { name -> checkNotNull(container.getEntry(name)).dexFile.classes }
            .associateBy { it.type }
    }

    private fun cells(): List<Pair<ClassDef, Method>> = classes.values.flatMap { owner ->
        owner.methods.filter { LiteFeedCellFingerprint.takes(it, owner) }.map { owner to it }
    }.sortedBy { it.first.type }

    private fun mutable(owner: ClassDef, method: Method): MutableMethod = MutableClass(owner).methods.single {
        it.name == method.name && it.parameterTypes.map(CharSequence::toString) == method.parameterTypes.map(CharSequence::toString)
    }

    private fun code(method: Method) = method.implementation!!.instructions.toList()

    @Test
    fun `Lite has two feed cells, each finding its views and checking its root is the zoomable frame`() {
        val found = cells()
        assertEquals("cells: ${found.map { it.first.type }}", LITE_FEED_CELLS, found.size)
        found.forEach { (owner, method) ->
            val site = liteFeedCellSite(method)
            assertNotNull("${owner.type}: no single place it sets up its zoom", site)
            val code = code(method)
            assertTrue("${owner.type} finds its views by id",
                code.count { ((it as? ReferenceInstruction)?.reference as? MethodReference)?.name == "findViewById" } >= 10)
            // The register holds the root, cast to the frame just before.
            val cast = code.subList(0, site!!.index).last { it.opcode == Opcode.CHECK_CAST }
            assertEquals(LITE_ZOOM_LAYOUT, ((cast as ReferenceInstruction).reference as TypeReference).type)
            assertEquals(site.frame, (cast as OneRegisterInstruction).registerA)
            assertEquals(site.frame, (code[site.index] as TwoRegisterInstruction).registerB)
        }
    }

    @Test
    fun `each cell hands its root to the extension right after it sets up its zoom`() {
        cells().forEach { (owner, found) ->
            val method = mutable(owner, found)
            val site = liteFeedCellSite(method)!!
            val stock = code(method).map { it.opcode }
            val before = BridgeTypeFlow.check(method).map { it.message }
            method.hookLiteFeedCell()
            val code = code(method)

            val call = code[site.index + 1]
            assertEquals(Opcode.INVOKE_STATIC_RANGE, call.opcode)
            val ref = (call as ReferenceInstruction).reference as MethodReference
            assertEquals("Lapp/morphe/extension/tiktok/feed/LiteFeedOverlays;", ref.definingClass)
            assertEquals("install", ref.name)
            assertEquals(listOf("Landroid/view/View;"), ref.parameterTypes.map(CharSequence::toString))
            assertEquals(site.frame, (call as RegisterRangeInstruction).startRegister)
            assertEquals(1, call.registerCount)
            assertEquals("nothing else moves", stock, code.map { it.opcode }.toMutableList().apply { removeAt(site.index + 1) })
            assertEquals("the hook adds no type problem", before, BridgeTypeFlow.check(method).map { it.message })
        }
    }

    @Test
    fun `the comment bar is handed over as soon as it's made, on every page that has one`() {
        val found = classes.values.flatMap { owner ->
            owner.methods.filter { LiteCommentBarFingerprint.takes(it, owner) }.map { owner to it }
        }
        assertEquals("comment bars: ${found.map { it.first.type }}", 1, found.size)
        val (owner, constructor) = found.single()
        // The bar has this one constructor with a body, so no page can make one past the hook.
        assertEquals(1, owner.methods.count { it.name == "<init>" })
        val method = mutable(owner, constructor)
        val before = BridgeTypeFlow.check(method).map { it.message }
        val stock = code(method).map { it.opcode }
        val index = liteCommentBarBuilt(method)
        method.hookLiteCommentBar()
        val code = code(method)
        assertEquals("<init>", ((code[index - 1] as ReferenceInstruction).reference as MethodReference).name)
        val call = code[index]
        val ref = (call as ReferenceInstruction).reference as MethodReference
        assertEquals("Lapp/morphe/extension/tiktok/feed/LiteFeedOverlays;", ref.definingClass)
        assertEquals("commentBar", ref.name)
        assertEquals(method.implementation!!.registerCount - 3, (call as RegisterRangeInstruction).startRegister)
        assertEquals(stock, code.map { it.opcode }.toMutableList().apply { removeAt(index) })
        assertEquals(before, BridgeTypeFlow.check(method).map { it.message })
    }

    @Test
    fun `one number decides where Save and Favorites go, and it's asked for through the extension`() {
        val (owner, reader) = LazyAbGateSearch(classes::get).find("Save's place", LITE_SAVE_KEY, ::isLiteSaveMode) { visit ->
            classes.values.forEach(visit)
        }
        // Favorites shows on 1 and 3, and Save on 4: the numbers saveMode answers with.
        fun asks(vararg numbers: Int) = owner.methods.filter { method ->
            method.returnType == "Z" && method.implementation!!.instructions
                .filterIsInstance<NarrowLiteralInstruction>().map { it.narrowLiteral }.containsAll(numbers.toList()) &&
                method.implementation!!.instructions.any {
                    ((it as? ReferenceInstruction)?.reference as? MethodReference)?.name == reader.name
                }
        }
        assertTrue("nothing on ${owner.type} asks for 1 and 3", asks(1, 3).isNotEmpty())
        assertTrue("nothing on ${owner.type} asks for 2, 3 and 4", asks(2, 3, 4).isNotEmpty())

        val method = mutable(owner, reader)
        val before = BridgeTypeFlow.check(method).map { it.message }
        method.hookLiteSaveMode()
        val code = code(method)
        val result = code.last { it.opcode == Opcode.RETURN } as OneRegisterInstruction
        val at = code.indexOf(result)
        assertEquals(Opcode.MOVE_RESULT, code[at - 1].opcode)
        assertEquals(result.registerA, (code[at - 1] as OneRegisterInstruction).registerA)
        assertEquals("saveMode", ((code[at - 2] as ReferenceInstruction).reference as MethodReference).name)
        assertEquals(result.registerA, (code[at - 2] as RegisterRangeInstruction).startRegister)
        assertEquals(before, BridgeTypeFlow.check(method).map { it.message })
    }

    @Test
    fun `a count other than Lite's two cells fails the patch by name`() {
        val thrown = assertThrows(PatchException::class.java) { liteFeedCells(emptyList()) }
        assertTrue(thrown.message, thrown.message!!.startsWith("Hide video overlays on TikTok Lite: "))
        val one = cells().first().let { (owner, method) -> mutable(owner, method) }
        assertThrows(PatchException::class.java) { liteFeedCells(listOf(one)) }
    }
}
