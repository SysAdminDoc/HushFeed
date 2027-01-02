/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.quality

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** TikTok Lite 47.8.2 readies its comment page at the first video of any feed (#860). */
class LiteCommentWarmUpTest {
    private val classes: List<ClassDef> by lazy {
        val container = Fixtures.dexContainer(Fixtures.liteApk())
        container.dexEntryNames.flatMap { name -> checkNotNull(container.getEntry(name)).dexFile.classes }
    }

    @Test
    fun `a video's first frame readies the comments before anything else`() {
        val warmUp = liteCommentWarmUp(classes.single { it.type == LITE_FEED_PAGE })
        assertTrue("the first frame can't reach ${warmUp.name}", AccessFlags.PUBLIC.isSet(warmUp.accessFlags))

        val fingerprint = liteFirstFrame(warmUp)
        val frames = classes.flatMap { owner -> owner.methods.filter { fingerprint.takes(it, owner) }.map { owner to it } }
        assertEquals("first frames: ${frames.map { it.second }}", 1, frames.size)
        val (owner, frame) = frames.single()

        val method = MutableClass(owner).methods.single {
            it.name == frame.name &&
                it.parameterTypes.map(CharSequence::toString) == frame.parameterTypes.map(CharSequence::toString)
        }
        val before = method.implementation!!.instructions.count()
        method.warmUpLiteComments(warmUp)
        val code = method.implementation!!.instructions.toList()
        assertEquals(before + 1, code.size)
        assertEquals(Opcode.INVOKE_STATIC, code.first().opcode)
        assertEquals(warmUp.toString(), code.first().getReference<MethodReference>().toString())
    }
}
