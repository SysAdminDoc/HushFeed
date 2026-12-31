/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.classesOf
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The time lines and the forward button in a chat (#758), held to each declared build. */
class ChatRowDeclutterTest {
    private fun hooked(type: String, take: (Method) -> Boolean, hook: MutableMethod.() -> Unit, check: (String, Method, Method) -> Unit) {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val owner = classesOf(apk).firstOrNull { it.type == type }
            assertNotNull("$version: no $type", owner)
            val stock = owner!!.methods.filter(take)
            assertEquals("$version: binds of $type", 1, stock.size)
            val patched = MutableMethod(stock.single())
            patched.hook()
            assertEquals("$version: $type", BridgeTypeFlow.check(stock.single()), BridgeTypeFlow.check(patched))
            check(version, stock.single(), patched)
        }
    }

    @Test
    fun `a time line the switch hides takes TikTok's own way past an empty text`() {
        hooked(CHAT_TIME_LINE_CELL, { it.name == "onBindItemView" && it.timeLineSite() != null }, { hideChatTimeLines() }) { version, stock, patched ->
            val site = stock.timeLineSite()!!
            val code = patched.implementation!!.instructions.toList()
            assertEquals("$version: added", stock.implementation!!.instructions.count() + 3, code.size)
            assertEquals("showsTimeLine", code[site.branch].getReference<MethodReference>()?.name)
            // Hushfeed's no and TikTok's empty text land on the same instruction.
            val at = code.runningFold(0) { sum, instruction -> sum + instruction.codeUnits }
            val targets = listOf(site.branch + 2, site.branch + 3).map {
                assertEquals(Opcode.IF_EQZ, code[it].opcode)
                at.indexOf(at[it] + (code[it] as OffsetInstruction).codeOffset)
            }
            assertEquals("$version: folds in one place", 1, targets.distinct().size)
            assertEquals("$version: the fold TikTok had", site.folded + 3, targets.first())
            assertEquals(site.text, (code[site.branch + 3] as OneRegisterInstruction).registerA)
        }
    }

    @Test
    fun `a button beside a message asks the switch right after TikTok's own list`() {
        hooked(CHAT_SIDE_ACTION, { it.sideActionSite() != null }, { hideChatForwardButton() }) { version, stock, patched ->
            val site = stock.sideActionSite()!!
            val code = patched.implementation!!.instructions.toList()
            assertEquals("$version: added", stock.implementation!!.instructions.count() + 3, code.size)
            assertEquals(Opcode.MOVE_RESULT, code[site.answer].opcode)
            assertEquals("showsSideAction", code[site.answer + 2].getReference<MethodReference>()?.name)
            val branch = code[site.answer + 4]
            assertEquals(Opcode.IF_NEZ, branch.opcode)
            assertEquals("$version: TikTok branches on the answer", site.register, (branch as OneRegisterInstruction).registerA)
        }
    }

    @Test
    fun `the fingerprints take those binds and the forward button is still a kind of its own`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classes = classesOf(apk).associateBy { it.type }
            for ((type, fingerprint) in listOf(CHAT_TIME_LINE_CELL to ChatTimeLineBindFingerprint, CHAT_SIDE_ACTION to ChatSideActionBindFingerprint)) {
                val owner = classes.getValue(type)
                assertEquals("$version: $type", 1, owner.methods.count { fingerprint.takes(it, owner) })
            }
            // ChatRows knows the button by this class's name.
            val forward = classes["Lcom/ss/android/ugc/aweme/im/sdk/chat/data/model/ForwardItem;"]
            assertTrue("$version: ForwardItem", forward != null && CHAT_SIDE_ACTION_ITEM in forward.interfaces)
        }
    }
}
