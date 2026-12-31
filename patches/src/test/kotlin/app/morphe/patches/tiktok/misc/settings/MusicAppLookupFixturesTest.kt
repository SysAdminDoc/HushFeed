/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.settings

import app.morphe.Fixtures
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.privacy.SelfPackageInfoCacheFingerprint
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import java.io.File
import java.util.zip.ZipFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** #865: TikTok's "Add to music app" asks for Google's YouTube Music by name, in both apps. */
class MusicAppLookupFixturesTest {
    private fun taken(apk: File, fingerprint: Fingerprint): Method {
        val container = Fixtures.dexContainer(apk)
        return container.dexEntryNames.flatMap { container.getEntry(it)!!.dexFile.classes }
            .distinctBy { it.type }
            .flatMap { type -> type.methods.filter { fingerprint.takes(it, type) } }
            .single()
    }

    @Test
    fun `TikTok's own package lookup asks for the YouTube Music that is there`() {
        Fixtures.forEachDeclared { apk ->
            val lookup = MutableMethod(taken(apk, SelfPackageInfoCacheFingerprint))
            val own = lookup.implementation!!.instructions.size
            lookup.askForInstalledYouTubeMusic()
            val body = lookup.implementation!!.instructions
            assertEquals(own + 2, body.size)
            assertEquals("installedName", body[0].getReference<MethodReference>()!!.name)
            // The package name is the second parameter, and the lookup has two after its locals start.
            val name = lookup.implementation!!.registerCount - 2
            assertEquals(name, (body[1] as OneRegisterInstruction).registerA)
        }
    }

    /** The check itself sits in the music module, so the base lookup is the one place to answer it. */
    @Test
    fun `the music module still asks for Google's package`() {
        Fixtures.forEachDeclared { apk ->
            ZipFile(apk).use { zip ->
                val module = zip.entries().asSequence().single { it.name == "lib/arm64-v8a/libdex_df_music_dsp.so" }
                val bytes = zip.getInputStream(module).use { it.readBytes() }
                val dex = java.util.zip.ZipInputStream(bytes.inputStream()).use { inner ->
                    generateSequence { inner.nextEntry }.first { it.name == "classes.dex" }
                    inner.readBytes()
                }
                assertTrue(YOUTUBE_MUSIC_PACKAGES.first() in String(dex, Charsets.ISO_8859_1))
            }
        }
    }

    @Test
    fun `Lite's music app check hands the YouTube Music that is there to its lookup`() {
        val check = MutableMethod(taken(Fixtures.liteApk(), LiteMusicAppInstalledFingerprint))
        check.askForInstalledYouTubeMusicInLite()
        val body = check.implementation!!.instructions
        val name = body.indexOfFirst { it.getReference<StringReference>()?.string == YOUTUBE_MUSIC_PACKAGES.first() }
        val swap = body[name + 1] as Instruction35c
        assertEquals("installedName", swap.getReference<MethodReference>()!!.name)
        val answer = body[name + 2] as OneRegisterInstruction
        assertEquals(Opcode.MOVE_RESULT_OBJECT, answer.opcode)
        val lookup = body[name + 3] as Instruction35c
        assertEquals(Opcode.INVOKE_STATIC, lookup.opcode)
        assertEquals(listOf(lookup.registerC, lookup.registerD), listOf(swap.registerC, swap.registerD))
        assertEquals(answer.registerA, lookup.registerD)
    }
}
