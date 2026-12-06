/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.cleardisplay

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * #630: TikTok Lite 47.8.2's home feed ends clear mode with "switch_video" as it moves to a new
 * video. The hook sits right before the feed reads clear mode's state, keeps the state open with
 * the switch on, and hands the new video Lite's own "clear_mode" event, with nothing else moved.
 */
class LiteClearDisplayTest {
    private val classes: Map<String, ClassDef> by lazy {
        val container = Fixtures.dexContainer(Fixtures.liteApk())
        container.dexEntryNames.flatMap { name -> checkNotNull(container.getEntry(name)).dexFile.classes }
            .associateBy { it.type }
    }

    private fun code(method: Method) = method.implementation!!.instructions.toList()

    private fun withoutNops(opcodes: List<Opcode>) = opcodes.filter { it != Opcode.NOP }

    private fun called(instruction: Instruction) = (instruction as? ReferenceInstruction)?.reference as? MethodReference

    private fun field(instruction: Instruction) = (instruction as? ReferenceInstruction)?.reference as? FieldReference

    private fun string(instruction: Instruction) = ((instruction as? ReferenceInstruction)?.reference as? StringReference)?.string

    private fun switchVideo(site: LiteClearSwitchSite): MutableMethod = MutableClass(classes.getValue(LITE_HOME_FEED)).methods.single {
        it.name == site.switchVideo.name &&
            it.parameterTypes.map(CharSequence::toString) == site.switchVideo.parameterTypes.map(CharSequence::toString)
    }

    @Test
    fun `Lite's home feed ends clear mode for a new video through the pieces the hook reuses`() {
        val site = planLiteClearSwitch { classes[it] }
        assertEquals(LITE_HOME_FEED, site.switchVideo.definingClass)
        assertEquals(listOf("Z"), site.switchVideo.parameterTypes.map(CharSequence::toString))
        val stock = code(site.switchVideo)
        val read = field(stock[site.checkAt])!!
        assertEquals(Opcode.SGET_OBJECT, stock[site.checkAt].opcode)
        assertEquals(site.state.definingClass, read.definingClass)
        assertEquals(site.stateType, read.type)
        val named = stock.indexOfFirst { string(it) == "switch_video" }
        assertTrue("the state is read before the feed names the switch", site.checkAt < named)
        val close = called(stock.drop(named).first { it.opcode == Opcode.INVOKE_STATIC })!!
        assertEquals("the setter the feed ends clear mode with is the one that posts the event", site.state.definingClass, close.definingClass)
        assertEquals(listOf("Landroid/content/Context;", "Lcom/ss/android/ugc/aweme/feed/model/Aweme;"),
            site.setOwner.parameterTypes.map(CharSequence::toString))
        assertEquals(site.state.definingClass, site.setOwner.definingClass)
        assertEquals(site.eventType, site.eventInit.definingClass)
        assertEquals(site.bus.returnType, site.post.definingClass)
        assertTrue("OPEN is one of the states", classes.getValue(site.stateType).fields.any { it.name == "OPEN" })
    }

    @Test
    fun `the hook keeps clear mode for the new video and otherwise lets the feed end it`() {
        val site = planLiteClearSwitch { classes[it] }
        val method = switchVideo(site)
        val stock = code(method)
        val before = BridgeTypeFlow.check(method).map { it.message }
        method.hookLiteClearSwitch(site)
        val code = code(method)
        val added = code.size - stock.size
        val original = site.checkAt + added

        assertEquals("the feed's own read of the state follows the hook", site.state, field(code[original]))
        val hook = code.subList(site.checkAt, original)
        val ask = called(hook.first())!!
        assertEquals("Lapp/morphe/extension/tiktok/cleardisplay/LiteClearDisplay;", ask.definingClass)
        assertEquals("keepAcrossVideos", ask.name)
        assertEquals("isResumed", hook.mapNotNull(::called).map { it.name }.single { it == "isResumed" })
        val branches = hook.indices.filter { hook[it] is BuilderOffsetInstruction }
        assertEquals("the switch, the feed showing and the state open each decide", 3, branches.size)
        branches.forEach { at ->
            assertEquals("a no goes on to the feed's own code", original, (hook[at] as BuilderOffsetInstruction).target.location.index)
        }
        val calls = hook.mapNotNull(::called)
        assertTrue("the new video becomes clear mode's video", calls.any { it.definingClass == site.setOwner.definingClass && it.name == site.setOwner.name })
        assertTrue("from the feed's own video getter", calls.any { it.name == site.onScreen.name && it.definingClass == LITE_HOME_FEED })
        assertEquals("one clear_mode event", listOf("clear_mode"), hook.mapNotNull(::string))
        assertEquals("with the state open", 2, hook.count { field(it)?.let { f -> f.name == "OPEN" && f.type == site.stateType } == true })
        assertTrue("built and posted", calls.any { it == site.eventInit } && calls.any { it.name == site.post.name && it.definingClass == site.post.definingClass })
        assertEquals("a kept clear mode doesn't reach the feed's own end of it", Opcode.RETURN_VOID, hook.last().opcode)
        assertEquals("nothing else moves", withoutNops(stock.map { it.opcode }),
            withoutNops(code.take(site.checkAt).map { it.opcode } + code.drop(original).map { it.opcode }))
        assertEquals("the hook adds no type problem", before, BridgeTypeFlow.check(method).map { it.message })
    }

    @Test
    fun `a Lite without the home feed's switch fails the patch by name`() {
        val noFeed = assertThrows(PatchException::class.java) { planLiteClearSwitch { if (it == LITE_HOME_FEED) null else classes[it] } }
        assertTrue(noFeed.message, noFeed.message!!.startsWith("Keep Clear display across videos on TikTok Lite: "))
        val site = planLiteClearSwitch { classes[it] }
        val noState = assertThrows(PatchException::class.java) { planLiteClearSwitch { if (it == site.stateType) null else classes[it] } }
        assertTrue(noState.message, noState.message!!.startsWith("Keep Clear display across videos on TikTok Lite: "))
    }
}
