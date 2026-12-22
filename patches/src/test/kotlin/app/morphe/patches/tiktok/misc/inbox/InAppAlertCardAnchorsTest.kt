/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.Fixtures
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The in-app alert's card (#758), held to each declared build: one background class that logs its
 * radius updates, built for the card's ViewGroup, reading one theme color off the top page.
 */
class InAppAlertCardAnchorsTest {
    private data class Card(val constructor: Method, val radius: Method)

    private fun card(apk: java.io.File): Card {
        val constructors = ArrayList<Method>()
        val radii = ArrayList<Method>()
        val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
        for (entry in container.dexEntryNames) {
            for (classDef in container.getEntry(entry)!!.dexFile.classes) {
                if (classDef.superclass != "Landroid/graphics/drawable/LayerDrawable;") continue
                for (method in classDef.methods) {
                    if (InAppAlertRadiusFingerprint.takes(method, classDef)) radii += method
                    if (InAppAlertBackgroundFingerprint.takes(method, classDef)) constructors += method
                }
            }
        }
        val version = Fixtures.versionOf(apk)
        assertEquals("$version: radius updates $radii", 1, radii.size)
        assertEquals("$version: constructors $constructors", 1, constructors.size)
        return Card(constructors.single(), radii.single())
    }

    private fun Instruction.target() = getReference<MethodReference>()?.let { "${it.definingClass}->${it.name}" }

    @Test
    fun `the card repaints itself last and both radius paths go through the extension`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val stock = card(apk)
            val background = alertBackgroundOf(stock.constructor)
            assertNotNull("$version: the background's color and shape", background)
            assertEquals("$version: a theme attribute", 0x7f, background!!.colorAttribute ushr 24)

            val constructor = MutableMethod(stock.constructor)
            val radius = MutableMethod(stock.radius)
            themeAlertCard("Notification controls", constructor, radius)

            val code = constructor.implementation!!.instructions.toList()
            val end = code.indexOfFirst { it.opcode == Opcode.RETURN_VOID }
            assertEquals("$version: one way out", 1, code.count { it.opcode == Opcode.RETURN_VOID })
            assertEquals("$IN_APP_ALERT_CARD->paint", code[end - 1].target())
            val paint = code[end - 1] as FiveRegisterInstruction
            val self = constructor.implementation!!.registerCount - 2
            assertEquals("$version: itself and its card", listOf(self, self + 1), listOf(paint.registerC, paint.registerD))
            assertEquals(background.colorAttribute, (code[end - 2] as NarrowLiteralInstruction).narrowLiteral)
            assertEquals(paint.registerE, (code[end - 2] as OneRegisterInstruction).registerA)
            assertTrue("$version: after TikTok's own color", code.indexOfLast { it.target() == "Landroid/graphics/Paint;->setColor" } < end - 1)

            // The raised radius shapes the card, and is the one TikTok remembers and compares later ones with.
            val asked = code.indexOfFirst { it.target() == "$IN_APP_ALERT_CARD->radius" }
            val held = (code[asked + 1] as OneRegisterInstruction).registerA
            assertEquals(held, (code[asked] as FiveRegisterInstruction).registerC)
            assertEquals(held, (code[asked + 2] as FiveRegisterInstruction).registerC)
            assertEquals("Landroid/graphics/drawable/shapes/RoundRectShape;", code[asked + 2].getReference<MethodReference>()!!.returnType)
            val kept = code.last { it.opcode == Opcode.IPUT && it.getReference<FieldReference>()?.type == "F" } as TwoRegisterInstruction
            assertEquals("$version: the radius TikTok keeps", held, kept.registerA)

            val update = radius.implementation!!.instructions.toList()
            assertEquals("$IN_APP_ALERT_CARD->radius", update[0].target())
            val asks = radius.implementation!!.registerCount - 1
            assertEquals(asks, (update[0] as FiveRegisterInstruction).registerC)
            assertEquals(Opcode.MOVE_RESULT, update[1].opcode)
            assertEquals(asks, (update[1] as OneRegisterInstruction).registerA)
            assertEquals(stock.radius.implementation!!.instructions.map { it.opcode }, update.drop(2).map { it.opcode })
        }
    }

    @Test
    fun `a background that reads no color is refused before either method changes`() {
        val stock = card(Fixtures.declared().last())
        val constructor = MutableMethod(stock.radius)
        val radius = MutableMethod(stock.radius)
        val before = stock.radius.implementation!!.instructions.count()
        assertThrows(PatchException::class.java) { themeAlertCard("Notification controls", constructor, radius) }
        assertEquals(before, constructor.implementation!!.instructions.count())
        assertEquals(before, radius.implementation!!.instructions.count())
    }
}
