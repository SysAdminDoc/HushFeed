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
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Visit profile in the menu a held story ring opens (#866), held to each declared build. */
class StoryRingMenuTest {
    @Test
    fun `the row goes in ahead of the mutes the way TikTok adds one`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val found = classesOf(apk).flatMap { owner ->
                owner.methods.filter { StoryRingMenuFingerprint.takes(it, owner) }.map { owner to it }
            }
            assertEquals("$version: menus of a held story ring", 1, found.size)
            val (owner, stock) = found.single()
            // TikTok's plain rows are style 2, the one the new row is given.
            assertTrue("$version: a plain row's style", stock.implementation!!.instructions.take(4).any {
                it.opcode == Opcode.CONST_4 && (it as NarrowLiteralInstruction).narrowLiteral == 2
            })
            val patched = MutableMethod(stock)
            patched.addVisitProfileRow(owner)
            assertEquals(version, BridgeTypeFlow.check(stock), BridgeTypeFlow.check(patched))
            val before = stock.implementation!!.instructions.toList()
            val after = patched.implementation!!.instructions.toList()
            assertEquals(version, before.map { it.opcode }, after.take(1).map { it.opcode } + after.drop(11).map { it.opcode })
            val calls = after.subList(1, 11).mapNotNull { it.getReference<MethodReference>()?.name }
            assertEquals(version, "profileRow", calls[0])
            assertEquals(version, "profileAction", calls[1])
            assertEquals("$version: TikTok's own call", storyRingRows(stock, owner)!!.add.name, calls[2])
        }
    }
}
