/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.videooverlays

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Each step of the comments reaches the extension right after TikTok puts the video there (#777). */
class CommentsSlideAnchorsTest {
    @Test
    fun `the step is told with the sheet's two heights`() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk)
            val classes = container.dexEntryNames.flatMap { container.getEntry(it)!!.dexFile.classes }
            val taken = classes.flatMap { owner -> owner.methods.filter { CommentsSlideFingerprint.takes(it, owner) } }
            assertEquals("${apk.name}: $taken", 1, taken.size)

            val patched = MutableMethod(taken.single()).apply { tellCommentsMoved() }
            assertEquals(emptyList<BridgeTypeFlow.Problem>(), BridgeTypeFlow.check(patched))
            val code = patched.implementation!!.instructions.toList()
            val placed = picturePlacedAt(patched)
            val told = code[placed + 1]
            assertEquals("commentsMoved", told.getReference<MethodReference>()!!.name)
            // The sheet's heights come in as the first two parameters, and they're what is told.
            val first = patched.implementation!!.registerCount - 3
            told as FiveRegisterInstruction
            assertEquals(listOf(first, first + 1), listOf(told.registerC, told.registerD))
            val call = code[placed] as FiveRegisterInstruction
            assertEquals(listOf(first, first + 1), listOf(call.registerD, call.registerE))
            assertTrue(code.count { it.getReference<MethodReference>()?.name == "commentsMoved" } == 1)
        }
    }
}
