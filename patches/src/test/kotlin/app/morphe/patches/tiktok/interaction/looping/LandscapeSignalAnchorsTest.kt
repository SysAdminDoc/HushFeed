/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.looping

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.misc.theme.FixtureResourceTable
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Test

/** The full screen player's signal icon is the one TikTok gives a fixed picture (#732). */
class LandscapeSignalAnchorsTest {
    @Test
    fun `the icon handed over is the one that gets the Wi-Fi and mobile pictures`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val container = Fixtures.dexContainer(apk)
            val classes = container.dexEntryNames.flatMap { container.getEntry(it)!!.dexFile.classes }
            val hook = landscapeSignalHook { name -> classes.single { it.type == name } }
            val patched = MutableMethod(hook.method)
            hook.install(patched)
            assertEquals(hook.method.implementation!!.registerCount, patched.implementation!!.registerCount)
            val code = patched.implementation!!.instructions.toList()
            val at = code.indices.single {
                code[it].getReference<MethodReference>()?.definingClass == LANDSCAPE_SIGNAL
            }
            assertEquals(Opcode.IPUT_OBJECT, code[at - 1].opcode)
            assertEquals((code[at - 1] as TwoRegisterInstruction).registerA,
                (code[at] as FiveRegisterInstruction).registerC)

            val field = code[at - 1].getReference<FieldReference>()!!
            val pictures = classes.flatMap { it.methods }.flatMap { method ->
                val body = method.implementation?.instructions?.toList() ?: return@flatMap emptyList()
                if (body.none { it.getReference<FieldReference>() == field }) return@flatMap emptyList()
                body.indices.filter { body[it].getReference<MethodReference>()?.name == "setIconRes" }
                    .map { (body[it - 1] as NarrowLiteralInstruction).narrowLiteral }
            }
            val raw = FixtureResourceTable(apk).rawIds
            assertEquals(version, setOf(raw.getValue("icon_wifi"), raw.getValue("icon_network")), pictures.toSet())
        }
    }
}
