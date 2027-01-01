/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.classesOf
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.shared.LazyAbGateSearch
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.util.MethodUtil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Glass behind a chat's title bar and message box (#866), held to each declared build. */
class ChatGlassBarsTest {
    private fun called(instruction: Instruction) = instruction.getReference<MethodReference>()

    private fun hooked(version: String, stock: Method, hook: MutableMethod.() -> Unit): List<Instruction> {
        val patched = MutableMethod(stock)
        patched.hook()
        assertEquals("$version: ${stock.definingClass}", BridgeTypeFlow.check(stock), BridgeTypeFlow.check(patched))
        return patched.implementation!!.instructions.toList()
    }

    /** The test's own answer goes through the switch, and TikTok's code reads the answer it got back. */
    private fun assertFloats(version: String, stock: Method) {
        val at = stock.ownAnswer()
        val code = hooked(version, stock) { floatChatBar() }
        assertEquals(version, stock.implementation!!.instructions.count() + 2, code.size)
        assertEquals(version, "$CHAT_GLASS_EXTENSION->floats(Z)Z", called(code[at + 1]).toString())
        val answer = (code[at] as OneRegisterInstruction).registerA
        assertEquals(version, answer, (code[at + 1] as RegisterRangeInstruction).startRegister)
        assertEquals(version, answer, (code[at + 2] as OneRegisterInstruction).registerA)
        assertEquals("$version: read next", answer, (code[at + 3] as OneRegisterInstruction).registerA)
    }

    private fun find(classes: Map<String, ClassDef>, call: MethodReference) =
        classes.getValue(call.definingClass).methods.single { MethodUtil.methodSignaturesMatch(it, call) }

    @Test
    fun `the title bar asks the switch and hands over the view under it once it has one`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classes = classesOf(apk).associateBy { it.type }
            val (_, gate) = LazyAbGateSearch(classes::get).find("the title bar", CHAT_TITLE_FLOATS_KEY, { method, _ -> isChatTitleGate(method) }) { take ->
                classes.values.forEach(take)
            }
            assertFloats(version, gate)

            val layouts = classes.values.flatMap { owner ->
                owner.methods.filter { ChatTitleLayoutFingerprint(gate).takes(it, owner) }
            }
            assertEquals("$version: layouts of the title bar", 1, layouts.size)
            val stock = layouts.single()
            val (read, answer) = stock.titleWallpaperSite()!!
            val code = hooked(version, stock) { followTitleScrim() }
            // A chat without a wallpaper floats its title bar too with the switch on.
            assertEquals(version, "$CHAT_GLASS_EXTENSION->floats(Z)Z", called(code[read + 1]).toString())
            assertEquals(version, answer, (code[read + 1] as RegisterRangeInstruction).startRegister)
            assertEquals(version, answer, (code[read + 2] as OneRegisterInstruction).registerA)
            assertEquals(version, Opcode.IF_EQZ, code[read + 3].opcode)
            val (stockAt, view) = stock.titleScrimSite()!!
            val at = stockAt + 2
            assertEquals(version, Opcode.IF_EQZ, code[at - 1].opcode)
            assertEquals(version, "$CHAT_GLASS_EXTENSION->titleScrim(Landroid/view/View;)V", called(code[at]).toString())
            assertEquals(version, view, (code[at] as RegisterRangeInstruction).startRegister)
            assertEquals("$version: TikTok sizes it next", "getLayoutParams", called(code[at + 1])?.name)
        }
    }

    @Test
    fun `the message box asks the switch and hands over the view TikTok just filled`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classes = classesOf(apk).associateBy { it.type }
            val opened = classes.getValue(CHAT_ROOT_FRAGMENT).methods.single { it.name == "onViewCreated" }
            val call = opened.chatBoxLayout()
            assertNotNull("$version: the layout a chat opens with", call)
            val layout = find(classes, call!!)
            val gateCall = layout.chatBoxGate()
            assertNotNull("$version: its test", gateCall)
            val gate = find(classes, gateCall!!)
            assertTrue("$version: the test reads $CHAT_BOX_FLOATS_KEY", readsChatBoxKey(gate, classes::get))
            assertFloats(version, gate)

            val (at, view) = layout.boxScrimSite()!!
            val code = hooked(version, layout) { followBoxScrim() }
            assertEquals(version, "$CHAT_GLASS_EXTENSION->boxScrim(Landroid/view/View;)V", called(code[at + 1]).toString())
            assertEquals(version, view, (code[at + 1] as RegisterRangeInstruction).startRegister)
        }
    }
}
