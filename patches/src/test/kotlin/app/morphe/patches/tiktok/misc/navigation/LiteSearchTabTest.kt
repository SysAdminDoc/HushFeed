/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.navigation

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.interaction.feedtoolbar.LiteTopBarIconFingerprint
import app.morphe.takes
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Search in place of Explore on TikTok Lite 47.8.2 (#860): the bottom tab's name, icon and tap, the
 * magnifier it borrows, and the page and question behind the top bar's own magnifier.
 */
class LiteSearchTabTest {
    private companion object {
        const val SEARCH_PAGE = "Lcom/ss/android/ugc/aweme/main/homepage/FeedSearchActivity;"
    }

    private val classes: Map<String, ClassDef> by lazy {
        val container = Fixtures.dexContainer(Fixtures.liteApk())
        container.dexEntryNames.flatMap { name -> checkNotNull(container.getEntry(name)).dexFile.classes }
            .associateBy { it.type }
    }
    private val topBarItem by lazy {
        classes.values.single { owner -> owner.methods.any { LiteTopBarIconFingerprint.takes(it, owner) } }.type
    }
    private val view by lazy {
        classes.getValue(
            liteBottomTabView(classes.getValue("Lcom/ss/android/ugc/aweme/main/homepage/fragment/MainPageFragment;")),
        )
    }
    private val namer by lazy { view.methods.single { isLiteTabNamer(it) } }
    private val item by lazy { classes.getValue(namer.parameterTypes[0].toString()) }

    private fun code(method: Method) = method.implementation!!.instructions.toList()

    private fun call(instruction: Any) = (instruction as? ReferenceInstruction)?.reference as? MethodReference

    private fun mutable(owner: ClassDef, method: Method): MutableMethod = MutableClass(owner).methods.single {
        it.name == method.name && it.parameterTypes.map(CharSequence::toString) == method.parameterTypes.map(CharSequence::toString)
    }

    @Test
    fun `the top bar has one magnifier, and its icon is a resource`() {
        val found = classes.values.flatMap { owner -> owner.methods.filter { isLiteMagnifier(it, topBarItem) } }
        assertEquals("magnifiers: ${found.map { it.definingClass }}", 1, found.size)
        val icon = liteMagnifierIcon(found.single())
        assertTrue("0x${icon.toString(16)} is no resource", icon ushr 24 in listOf(0x79, 0x7f))
    }

    @Test
    fun `the magnifier asks whether search is off, then opens the page the tab opens`() {
        val taps = classes.values.flatMap { owner -> owner.methods.filter { LiteTopBarTapFingerprint.takes(it, owner) } }
        assertEquals("taps: ${taps.map { it.name }}", 1, taps.size)
        val (service, answer) = liteSearchOffCalls(taps.single())
        assertTrue(service, service.endsWith("()Lcom/ss/android/ugc/tiktok/pns/family/pairing/api/IFamilyPairingService;"))
        assertTrue(answer, answer.endsWith("()Z"))
        // One of its calls hands the page's details to the method that starts the page by class.
        val openers = code(taps.single()).mapNotNull(::call).mapNotNull { target ->
            classes[target.definingClass]?.methods?.singleOrNull {
                it.name == target.name && it.implementation != null &&
                    it.parameterTypes.map(CharSequence::toString) == target.parameterTypes.map(CharSequence::toString)
            }
        }.filter { method ->
            code(method).any { it.opcode == Opcode.CONST_CLASS && (it as ReferenceInstruction).reference.toString() == SEARCH_PAGE }
        }
        assertEquals("starts $SEARCH_PAGE: ${openers.map { it.definingClass }}", 1, openers.size)
        val extras = code(openers.single()).mapNotNull { ((it as? ReferenceInstruction)?.reference as? StringReference)?.string }
        for (extra in listOf("enter_from", "destination", "search_enter_way", "enter_type", "is_from_outside", "click_start_time")) {
            assertTrue("$extra isn't handed over any more", extra in extras)
        }
    }

    @Test
    fun `the Explore tab is one Lite makes for its bottom bar`() {
        val makers = classes.values.flatMap { owner ->
            owner.methods.filter { method ->
                method.name == "invoke" && method.implementation?.instructions?.toList()?.let { code ->
                    code.any { it.opcode == Opcode.NEW_INSTANCE && (it as ReferenceInstruction).reference.toString() == item.type } &&
                        code.any { ((it as? ReferenceInstruction)?.reference as? StringReference)?.string == "EXPLORE" }
                } == true
            }
        }
        assertEquals("makers: ${makers.map { it.definingClass }}", 1, makers.size)
    }

    @Test
    fun `a tab's name goes to the extension once both ways of writing it are done`() {
        val method = mutable(view, namer)
        val before = BridgeTypeFlow.check(method).map { it.message }
        val stock = code(method).map { it.opcode }.filter { it != Opcode.NOP }
        method.nameLiteSearchTab(liteTabTag(item))
        val code = code(method)
        val at = code.indexOfFirst { call(it)?.name == "name" }
        val hook = code[at] as FiveRegisterInstruction
        val written = code.first { call(it)?.name == "setText" } as FiveRegisterInstruction
        assertEquals("the hook gets the label", written.registerC, hook.registerC)
        assertEquals(Opcode.IGET_OBJECT, code[at - 1].opcode)
        assertEquals("the tag", hook.registerD, (code[at - 1] as TwoRegisterInstruction).registerA)
        assertEquals("setText", call(code[at - 2])?.name)
        assertEquals("nothing else moves", stock, code.map { it.opcode }.toMutableList().apply { repeat(2) { removeAt(at - 1) } }.filter { it != Opcode.NOP })
        assertEquals("the hook adds no type problem", before, BridgeTypeFlow.check(method).map { it.message })
    }

    @Test
    fun `a tab's icon goes through the extension right before it's drawn`() {
        val stock = view.methods.single { isLiteTabDrawer(it) && it.parameterTypes[1].toString() == item.type }
        val method = mutable(view, stock)
        val before = BridgeTypeFlow.check(method).map { it.message }
        method.drawLiteSearchTab(liteTabTag(item), 0x79060804)
        val code = code(method)
        val at = code.indexOfFirst { call(it)?.name == "icon" }
        val hook = code[at] as FiveRegisterInstruction
        assertEquals(Opcode.MOVE_RESULT, code[at + 1].opcode)
        val drawn = code[at + 2]
        assertEquals("setIconRes", call(drawn)?.name)
        assertEquals("Lite's icon goes in", (drawn as FiveRegisterInstruction).registerD, hook.registerC)
        assertEquals("and the answer comes out", drawn.registerD, (code[at + 1] as OneRegisterInstruction).registerA)
        assertEquals("the hook adds no type problem", before, BridgeTypeFlow.check(method).map { it.message })
    }

    @Test
    fun `one listener takes a bottom tab's taps, and asks the extension first`() {
        val owners = classes.values.filter { listensForLiteTab(it, view.type, item.type) }
        assertEquals("listeners: ${owners.map { it.type }}", 1, owners.size)
        val method = mutable(owners.single(), owners.single().methods.single { it.name == "onClick" })
        val before = BridgeTypeFlow.check(method).map { it.message }
        method.tapLiteSearchTab()
        val code = code(method)
        assertEquals("opens", call(code[0])?.name)
        assertEquals(listOf(Opcode.MOVE_RESULT, Opcode.IF_EQZ, Opcode.RETURN_VOID), code.subList(1, 4).map { it.opcode })
        assertEquals("the hook adds no type problem", before, BridgeTypeFlow.check(method).map { it.message })
    }
}
