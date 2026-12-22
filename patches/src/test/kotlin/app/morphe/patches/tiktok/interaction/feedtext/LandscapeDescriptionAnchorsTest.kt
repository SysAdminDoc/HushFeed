/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.feedtext

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The full screen player writes its description through one call of its own (#732). */
class LandscapeDescriptionAnchorsTest {
    @Test
    fun `the view and the lines handed over are the description's`() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk)
            val classes = container.dexEntryNames.flatMap { container.getEntry(it)!!.dexFile.classes }.associateBy { it.type }
            val lines = resolveLandscapeLines { classes[it] }
            val patched = MutableMethod(lines.method)
            patched.styleLandscapeLines(lines)
            val code = patched.implementation!!.instructions.toList()
            val at = code.indices.single {
                code[it].getReference<MethodReference>()?.definingClass == LANDSCAPE_DESCRIPTION
            }
            val native = code[at - 1] as FiveRegisterInstruction
            val ours = code[at] as FiveRegisterInstruction
            val view = native.getReference<MethodReference>()!!.definingClass
            assertTrue("$view draws a layout itself", classes.getValue(view).methods.single { it.name == "onDraw" }
                .implementation!!.instructions.any {
                    val call = it.getReference<MethodReference>()
                    call?.definingClass == LAYOUT && call.name == "draw"
                })
            assertEquals(native.registerC to native.registerD, ours.registerC to ours.registerD)
            assertEquals(lines.method.implementation!!.instructions.count() + 1, code.size)
        }
    }
}
