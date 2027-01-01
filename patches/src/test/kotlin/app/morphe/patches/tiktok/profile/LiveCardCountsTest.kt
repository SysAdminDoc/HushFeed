/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.profile

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patches.tiktok.interaction.live.LIVE_USER
import app.morphe.patches.tiktok.profile.ProfileFixtures.classes
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Yellow counts for private lists on the card a name opens in LIVE (#549), held to each declared build. */
class LiveCardCountsTest {
    @Test fun `the card's header hands its counts line and account on once the line is written`() {
        Fixtures.forEachDeclared { apk ->
            val classes = classes(apk)
            val version = Fixtures.versionOf(apk)
            val header = classes[LIVE_CARD_HEADER]
            assertNotNull("$version: no LIVE card header", header)
            val binds = header!!.methods.filter { LiveCardHeaderBindFingerprint.takes(it, header) }
            assertEquals("$version: header binds", 1, binds.size)
            val method = MutableClass(header).methods.single { it.name == binds.single().name &&
                it.parameterTypes.map(CharSequence::toString) == listOf(LIVE_USER, "Ljava/lang/Object;") }
            // A long method: the two lines added can widen a goto or move a switch's padding.
            val layout = setOf(Opcode.GOTO, Opcode.GOTO_16, Opcode.GOTO_32, Opcode.NOP)
            val stock = method.implementation!!.instructions.map { it.opcode }.filter { it !in layout }
            val line = method.liveCountsLine()!!
            val before = BridgeTypeFlow.check(method).map { it.message }
            method.hookLiveCardCounts()

            val code = method.implementation!!.instructions.toList()
            val read = code[line.setText + 1]
            val call = code[line.setText + 2]
            assertEquals(Opcode.IGET_OBJECT, read.opcode)
            assertEquals(LIVE_USER, read.getReference<FieldReference>()!!.type)
            assertEquals(line.header, (read as TwoRegisterInstruction).registerB)
            assertEquals("$PRIVATE_LISTS->onLiveCounts(Landroid/widget/TextView;Ljava/lang/Object;)V",
                call.getReference<MethodReference>().toString())
            assertEquals(listOf(line.view, line.text),
                listOf((call as FiveRegisterInstruction).registerC, call.registerD))
            // The line holds the followers count too: both are read before the one setText.
            assertTrue("$version: the line has no followers count", code.any {
                it.getReference<MethodReference>()?.name == "getFollowerCount" })
            assertEquals(stock, code.filterIndexed { i, _ -> i != line.setText + 1 && i != line.setText + 2 }
                .map { it.opcode }.filter { it !in layout })
            assertEquals(before, BridgeTypeFlow.check(method).map { it.message })
            // The names the extension reads the account by.
            val user = classes[LIVE_USER]!!
            for (getter in listOf("getId", "getSecUid")) {
                assertTrue("$version: LIVE's account has no $getter", user.methods.any { it.name == getter && it.parameterTypes.isEmpty() })
            }
            // The profile reply's list value is the one TikTok's own profile header reads.
            val relation = classes["Lcom/ss/android/ugc/profile/platform/business/header/business/info/business/relationinfo/data/RelationData;"]!!
            val value = relation.fields.single { it.name == "followingVisibility" }.annotations
                .flatMap { it.elements }.map { it.value.toString() }
            assertTrue("$version: followingVisibility is $value", value.any { "following_visibility" in it })
        }
    }
}
