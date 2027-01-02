/*
 * Copyright 2027 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.downloads

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** #463: the numbered squares of TikTok's own episode list reach the picker with their lock, episode and drama. */
class EpisodeSquareHookTest {
    @Test
    fun `each declared build hands a drawn square over with its lock and its episode`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val classes = container.dexEntryNames.asSequence()
                .flatMap { container.getEntry(it)!!.dexFile.classes.asSequence() }.associateBy { it.type }
            val binds = classes.values.flatMap { cls ->
                cls.methods.filter { EpisodeSquareBindFingerprint.takes(it, cls) }
            }
            assertEquals("$version: episode square binds", 1, binds.size)
            val bind = MutableMethod(binds.single())
            val parts = bind.episodeSquareParts { classes[it] }
            val size = bind.implementation!!.instructions.size
            bind.hookEpisodeSquare({ classes[it]?.superclass }) { classes[it] }

            val body = bind.implementation!!.instructions.toList()
            assertEquals("$version: added", size + 5, body.size)
            val added = body.subList(parts.end, parts.end + 5)
            assertEquals(
                listOf(Opcode.IGET_OBJECT, Opcode.IGET_OBJECT, Opcode.IGET_OBJECT, Opcode.CONST_STRING, Opcode.INVOKE_STATIC),
                added.map { it.opcode },
            )
            assertEquals("itemView", added[0].getReference<FieldReference>()?.name)
            assertEquals(parts.lock.name, added[1].getReference<FieldReference>()?.name)
            assertEquals(PAID_EPISODE, added[2].getReference<FieldReference>()?.type)
            assertEquals(parts.drama.name, added[3].getReference<StringReference>()?.string)
            assertEquals("bound", added[4].getReference<MethodReference>()?.name)
            assertEquals(Opcode.RETURN_VOID, body[parts.end + 5].opcode)

            // The extension reads the episode's video id, number and trailer mark by these names.
            val episode = classes.getValue(PAID_EPISODE)
            for (name in listOf("vid", "num", "isIntro")) {
                assertTrue("$version: $name", episode.instanceFields.any { it.name == name })
            }
        }
    }
}
