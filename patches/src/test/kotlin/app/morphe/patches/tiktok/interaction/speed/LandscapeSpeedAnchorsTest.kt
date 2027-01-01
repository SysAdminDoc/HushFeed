/*
 * Copyright 2027 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.speed

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The landscape player's speed menu (#732) on each declared build: a pick passes through the one
 * report the patch hooks, carrying the source the extension takes, and the menu opens on the
 * player's own speed.
 */
class LandscapeSpeedAnchorsTest {
    @Test
    fun `a landscape pick is reported with its video and the menu marks the playing speed`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val container = Fixtures.dexContainer(apk)
            val seen = HashSet<String>()
            val reports = mutableListOf<Method>()
            val menus = mutableListOf<Pair<ClassDef, Method>>()
            var player: ClassDef? = null
            val setters = mutableListOf<Method>()
            for (entry in container.dexEntryNames) {
                for (classDef in container.getEntry(entry)!!.dexFile.classes) {
                    if (!seen.add(classDef.type)) continue
                    if (classDef.type == LANDSCAPE_PLAYER) player = classDef
                    for (method in classDef.methods) {
                        if (LandscapeSpeedReportFingerprint.takes(method, classDef)) reports += method
                        if (LandscapeSpeedMenuFingerprint.takes(method, classDef)) menus += classDef to method
                        val code = method.implementation?.instructions ?: continue
                        if (code.any { it.getReference<StringReference>()?.string == "click_landscape_screen_button" }) {
                            setters += method
                        }
                    }
                }
            }
            assertEquals("$version reports", 1, reports.size)
            assertEquals("$version menus", 1, menus.size)
            val report = reports.single()
            val (owner, menu) = menus.single()

            // The tap names the source and hands the report the video and the speed.
            val taps = setters.filter { it != menu }
            assertEquals("$version taps: ${taps.map { "${it.definingClass}->${it.name}" }}", 1, taps.size)
            assertTrue(version, taps.single().implementation!!.instructions.any {
                val call = it.getReference<MethodReference>()
                call?.definingClass == report.definingClass && call.name == report.name
            })
            val patchedReport = MutableMethod(report).apply { reportLandscapePicks() }
            assertEquals(version, "onLandscapeReport",
                patchedReport.implementation!!.instructions.first().getReference<MethodReference>()!!.name)

            val patched = MutableMethod(menu)
            landscapeSpeedMark(owner, menu, player!!).install(patched)
            val code = patched.implementation!!.instructions.toList()
            assertEquals(version, "getSpeed", code[2].getReference<MethodReference>()!!.name)
            assertEquals(version, "landscapeMenuRow", code[5].getReference<MethodReference>()!!.name)
            assertEquals(Opcode.IF_LTZ, code[7].opcode)
            assertEquals(owner.type, code[8].getReference<MethodReference>()!!.definingClass)
            assertEquals("$version opens on TikTok's own code", 9,
                (code[7] as BuilderOffsetInstruction).target.location.index)
            assertEquals(menu.implementation!!.instructions.first().opcode, code[9].opcode)
        }
    }
}
