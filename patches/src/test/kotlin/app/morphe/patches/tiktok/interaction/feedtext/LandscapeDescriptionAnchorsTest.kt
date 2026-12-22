/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.feedtext

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The full screen player writes its description and its creator's name through calls of its own (#732). */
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

    /** Its view is the part's only text view, and the words are what TikTok makes of a video's creator. */
    @Test
    fun `the name handed over is the creator's in the avatar pill`() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk)
            val classes = container.dexEntryNames.flatMap { container.getEntry(it)!!.dexFile.classes }.associateBy { it.type }
            val name = resolveLandscapeName { classes[it] }
            val words = name.method.implementation!!.instructions.take(name.index)
                .mapNotNull { it.getReference<MethodReference>() }.last()
            assertEquals("Ljava/lang/String;", words.returnType)
            assertTrue("$words names a video's creator", words.parameterTypes.map(CharSequence::toString).containsAll(
                listOf("Lcom/ss/android/ugc/aweme/profile/model/User;", "Lcom/ss/android/ugc/aweme/feed/model/Aweme;")))

            val patched = MutableMethod(name.method)
            patched.styleLandscapeName(name)
            assertEquals(emptyList<BridgeTypeFlow.Problem>(), BridgeTypeFlow.check(patched))
            val code = patched.implementation!!.instructions.toList()
            val at = code.indices.single { code[it].getReference<MethodReference>()?.definingClass == LANDSCAPE_DESCRIPTION }
            val write = code[at + 1] as FiveRegisterInstruction
            assertEquals("setText", write.getReference<MethodReference>()!!.name)
            assertEquals(write.registerC, (code[at] as FiveRegisterInstruction).registerC)
            val skips = code.filterIsInstance<BuilderOffsetInstruction>().map { it.target.location.index }
            assertTrue("a missing view still skips both", skips.isNotEmpty() && skips.all { it > at + 1 })
            assertEquals(name.method.implementation!!.instructions.count() + 1, code.size)
        }
    }
}
