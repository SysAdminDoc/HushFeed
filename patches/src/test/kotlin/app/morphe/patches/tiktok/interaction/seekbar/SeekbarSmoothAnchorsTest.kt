/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.seekbar

import app.morphe.Fixtures
import app.morphe.patches.tiktok.misc.absettings.APP_AB_FLOAT
import app.morphe.patches.tiktok.misc.absettings.APP_AB_FLOAT_KEY_REGISTER
import app.morphe.patches.tiktok.misc.absettings.appAbRole
import app.morphe.patches.tiktok.misc.absettings.shape
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The smooth progress bar (#777) answers TikTok's App AB float `opt_progress_animation` at the
 * float getter's returns, with the key still in the getter's own parameter register there.
 */
class SeekbarSmoothAnchorsTest {
    @Test
    fun `every typed float getter keeps its key register and returns a plain float`() = Fixtures.forEachDeclared { apk ->
        val version = Fixtures.versionOf(apk)
        val getters = classesOf(apk).filter { appAbRole(it) != null }.map { holder ->
            holder.methods.single { it.shape() == APP_AB_FLOAT }
        }
        assertTrue("$version has no typed float getter", getters.isNotEmpty())
        for (getter in getters) {
            val body = getter.implementation!!
            val key = body.registerCount - getter.parameters.size - 1 + APP_AB_FLOAT_KEY_REGISTER.drop(1).toInt()
            val code = body.instructions.toList()
            val written = code.filter {
                it is OneRegisterInstruction && it.opcode.setsRegister() &&
                    (it.registerA == key || (it.opcode.setsWideRegister() && it.registerA == key - 1))
            }
            assertEquals("$version ${getter.definingClass}->${getter.name} writes its key register", emptyList<Any>(), written)
            assertTrue(code.any { it.opcode == Opcode.RETURN })
        }
    }

    @Test
    fun `the feed reads opt_progress_animation through the float getter with a default at or under 0`() = Fixtures.forEachDeclared { apk ->
        val version = Fixtures.versionOf(apk)
        val defaults = classesOf(apk).flatMap { it.methods }.flatMap { method ->
            val code = method.implementation?.instructions?.toList().orEmpty()
            code.indices.filter { code[it].getReference<StringReference>()?.string == "opt_progress_animation" }.mapNotNull { load ->
                val callIndex = (load + 1 until minOf(code.size, load + 8)).firstOrNull {
                    val call = code[it].getReference<MethodReference>()
                    call != null && call.returnType == APP_AB_FLOAT.returnType &&
                        call.parameterTypes.map { type -> type.toString() } == APP_AB_FLOAT.parameters
                } ?: return@mapNotNull null
                val call = code[callIndex] as FiveRegisterInstruction
                val valueRegister = call.registerG
                val literal = code.subList(load, callIndex).lastOrNull {
                    it is NarrowLiteralInstruction && (it as OneRegisterInstruction).registerA == valueRegister
                } as NarrowLiteralInstruction
                Float.fromBits(literal.narrowLiteral)
            }
        }
        assertTrue("$version reads opt_progress_animation through no float getter", defaults.isNotEmpty())
        defaults.forEach { assertTrue("$version default $it would already glide", it <= 0f) }
    }

    private fun classesOf(apk: File): List<ClassDef> {
        val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
        return container.dexEntryNames.flatMap { container.getEntry(it)!!.dexFile.classes }
    }
}
