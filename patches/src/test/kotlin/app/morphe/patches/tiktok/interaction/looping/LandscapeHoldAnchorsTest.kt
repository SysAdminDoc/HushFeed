/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.looping

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.interaction.gesture.LANDSCAPE_CELL
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hold for the menu in landscape (#732) asks first in the landscape cell's long press, and its
 * release skips the speed restore once for a press the menu took, on each declared build.
 */
class LandscapeHoldAnchorsTest {
    @Test
    fun `the landscape listener's press and its speed release ask the hold menu first`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val container = Fixtures.dexContainer(apk)
            val seen = HashSet<String>()
            val taken = mutableListOf<Pair<ClassDef, Method>>()
            for (entry in container.dexEntryNames) {
                for (classDef in container.getEntry(entry)!!.dexFile.classes) {
                    if (!seen.add(classDef.type)) continue
                    classDef.methods.filter { LandscapeLongPressFingerprint.takes(it, classDef) }
                        .forEach { taken += classDef to it }
                }
            }
            assertEquals("$version listeners taken: ${taken.map { it.first.type }}", 1, taken.size)
            val (listener, press) = taken.single()
            assertTrue(version, listener.fields.any { it.type == LANDSCAPE_CELL })

            val hooks = landscapeHoldHooks(listener, press)
            assertEquals(version, listOf(press, hooks[1].method), hooks.map { it.method })
            assertTrue("$version release ${hooks[1].method.name}", hooks[1].method.parameterTypes.isEmpty())
            for ((hook, call) in hooks.zip(listOf("press", "release"))) {
                val patched = MutableMethod(hook.method)
                hook.install(patched)
                assertEquals(hook.method.implementation!!.registerCount, patched.implementation!!.registerCount)
                val code = patched.implementation!!.instructions.toList()
                assertEquals(LANDSCAPE_CELL, code[0].getReference<FieldReference>()!!.type)
                val asked = code[1].getReference<MethodReference>()!!
                assertEquals(version, LANDSCAPE_HOLD to call, asked.definingClass to asked.name)
                assertEquals(Opcode.IF_EQZ, code[3].opcode)
                assertEquals(Opcode.RETURN_VOID, code[4].opcode)
                assertEquals("$version $call falls through to TikTok's own code", 5,
                    (code[3] as BuilderOffsetInstruction).target.location.index)
                assertEquals(hook.method.implementation!!.instructions.first().opcode, code[5].opcode)
            }
        }
    }
}
