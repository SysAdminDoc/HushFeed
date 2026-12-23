/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.live

import app.morphe.Fixtures
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import com.android.tools.smali.dexlib2.iface.value.StringEncodedValue
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Keep your LIVE's quality up's anchors on each declared build (issue #778): the one place a
 * LIVE's start settings are read, the one place the rule engine's commands run, and the one place
 * the bitrate range for a running LIVE is picked, each with the hook where it has to be.
 */
class BroadcastQualityAnchorsTest {
    @Test
    fun `the start settings go through the extension before the builder reads them`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val method = single(apk, version, BroadcastSettingsFingerprint)
            val text = method.implementation!!.registerCount - 1
            val stock = method.implementation!!.instructions.first()
            assertEquals("$version: the builder no longer starts with its parent's read", Opcode.INVOKE_SUPER, stock.opcode)
            assertEquals("$version: the text isn't what the parent reads", text, (stock as FiveRegisterInstruction).registerD)
            method.holdStartSettings()
            val code = method.implementation!!.instructions.toList()
            assertEquals("$BROADCAST_QUALITY->settings(Ljava/lang/String;)Ljava/lang/String;", code[0].called())
            assertEquals(version, text, (code[0] as RegisterRangeInstruction).startRegister)
            assertEquals(Opcode.MOVE_RESULT_OBJECT, code[1].opcode)
            assertEquals("$version: the answer goes back into the text", text, (code[1] as OneRegisterInstruction).registerA)
            assertEquals(Opcode.INVOKE_SUPER, code[2].opcode)
        }
    }

    @Test
    fun `a command that lowers the picture is left before any of it runs`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val method = single(apk, version, BroadcastCommandFingerprint)
            val first = method.implementation!!.instructions.first().called()
            val self = method.implementation!!.registerCount - 5
            method.turnDownLowerPicture()
            val code = method.implementation!!.instructions.toList()
            assertEquals("$version: the name is the command's own", first, code[0].called())
            assertEquals(self + 1, (code[0] as RegisterRangeInstruction).startRegister)
            assertEquals("$BROADCAST_QUALITY->lowers(Ljava/lang/String;Ljava/util/Map;)Z", code[2].called())
            assertEquals("$version: the values map", self + 2, (code[2] as FiveRegisterInstruction).registerD)
            assertEquals(Opcode.IF_EQZ, code[4].opcode)
            assertEquals(Opcode.RETURN_VOID, code[5].opcode)
            assertEquals("$version: a no goes on to TikTok's own code", 6,
                (code[4] as BuilderOffsetInstruction).target.location.index)
            assertEquals(first, code[6].called())
        }
    }

    /** The servers pick between two engines, and the newer one's commands go nowhere near the other's (#778). */
    @Test
    fun `the newer engine's picture commands are asked about before any of them runs`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            for ((fingerprint, type) in listOf(
                AugurPictureFingerprint to AUGUR_PICTURE_COMMAND,
                AugurGamePictureFingerprint to AUGUR_PICTURE_COMMAND,
                AugurSimulcastFingerprint to AUGUR_SIMULCAST_COMMAND,
                AugurGuestPictureFingerprint to AUGUR_GUEST_COMMAND,
            )) {
                val method = single(apk, version, fingerprint)
                val stock = method.implementation!!.instructions.toList()
                val command = method.implementation!!.registerCount - 1
                method.turnDownAugurPicture()
                val code = method.implementation!!.instructions.toList()
                assertEquals(command, (code[0] as TwoRegisterInstruction).registerB)
                val read = code.subList(1, 6).associate {
                    (it as TwoRegisterInstruction).registerA to it.getReference<FieldReference>()!!
                }
                assertTrue(version, read.values.all { it.definingClass == type && it.type == "I" })
                assertEquals("$BROADCAST_QUALITY->lowers(IIIII)Z", code[6].called())
                val ask = code[6] as FiveRegisterInstruction
                assertEquals("$version: ${method.name}", AUGUR_FIELDS.getValue(type),
                    listOf(ask.registerC, ask.registerD, ask.registerE, ask.registerF, ask.registerG).map { read[it]!!.name })
                assertEquals(Opcode.IF_EQZ, code[8].opcode)
                assertEquals("$version: a no goes on to TikTok's own code", 12,
                    (code[8] as BuilderOffsetInstruction).target.location.index)
                assertEquals(AUGUR_RESPONSE, code[9].getReference<TypeReference>()!!.type)
                assertEquals(Opcode.RETURN_OBJECT, code[11].opcode)
                assertEquals(stock, code.drop(12))
            }
            for ((type, fields) in AUGUR_FIELDS) {
                val named = classOf(apk, type)!!.fields.filter { it.type == "I" }.map { it.name }
                assertTrue("$version: $type has $named", named.containsAll(fields))
            }
        }
    }

    @Test
    fun `a size command still names its picture the way the extension reads it`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val command = classOf(apk, SIZE_COMMAND) ?: error("$version: no $SIZE_COMMAND")
            val keys = command.methods.single { it.name == "fromHaspMap" }.strings()
            assertTrue("$version: a size command reads $keys", keys.containsAll(listOf("width", "height", "fps")))
        }
    }

    /** The guests' commands write the same names into the older engine's map as into the newer one's fields. */
    @Test
    fun `the guests' commands still name their picture the way the extension reads it`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            for ((type, keys) in GUEST_KEYS) {
                val named = classOf(apk, type)!!.fields.associate { field ->
                    field.name to field.annotations.flatMap { it.elements }.map { it.value }
                        .filterIsInstance<StringEncodedValue>().map { it.value }
                }
                assertEquals("$version: $type", keys.map { listOf(it) }, AUGUR_FIELDS.getValue(type).map { named[it] })
            }
        }
    }

    @Test
    fun `the bitrate range is start, lowest, highest, and is held right before it goes back`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val method = single(apk, version, BroadcastBitrateFingerprint)
            val keys = method.strings()
            assertTrue("$version: the range reads $keys", keys.containsAll(START_KEYS))
            val stock = method.implementation!!.instructions.toList()
            // start = min(max(start, lowest), highest), which names the three values' registers.
            val floor = stock.single { it.called() == "Ljava/lang/Math;->max(II)I" } as FiveRegisterInstruction
            val cap = stock.single { it.called() == "Ljava/lang/Math;->min(II)I" }
            val start = (stock[stock.indexOf(cap) + 1] as OneRegisterInstruction).registerA
            val made = stock.indexOfFirst { it.opcode == Opcode.NEW_ARRAY }
            val puts = stock.drop(made).filter { it.opcode == Opcode.APUT }.map { (it as OneRegisterInstruction).registerA }
            assertEquals("$version: start, lowest, highest",
                listOf(start, floor.registerD, (cap as FiveRegisterInstruction).registerD), puts)

            val range = (stock[made] as OneRegisterInstruction).registerA
            method.holdBitrateRange()
            val code = method.implementation!!.instructions.toList()
            val held = code.indexOfFirst { it.called() == "$BROADCAST_QUALITY->hold([I)V" }
            assertTrue("$version: no hold", held > made)
            assertEquals(range, (code[held] as RegisterRangeInstruction).startRegister)
            assertEquals("$version: the range is let go of before it's held", Opcode.MONITOR_EXIT, code[held - 1].opcode)
            assertEquals(Opcode.RETURN_OBJECT, code[held + 1].opcode)
            assertEquals(range, (code[held + 1] as OneRegisterInstruction).registerA)
            assertEquals("$version: one hold and nothing else", stock.size + 1, code.size)
        }
    }

    private fun com.android.tools.smali.dexlib2.iface.instruction.Instruction.called(): String? =
        getReference<MethodReference>()?.toString()

    private fun Method.strings(): List<String> =
        implementation!!.instructions.mapNotNull { it.getReference<StringReference>()?.string }

    private fun single(apk: File, version: String, fingerprint: Fingerprint): MutableMethod {
        val taken = ArrayList<Method>()
        forEachClass(apk) { classDef ->
            classDef.methods.filterTo(taken) { fingerprint.takes(it, classDef) }
        }
        assertEquals("$version: ${fingerprint::class.simpleName} matched ${taken.map { "${it.definingClass}->${it.name}" }}",
            1, taken.size)
        return MutableMethod(taken.single())
    }

    private fun classOf(apk: File, type: String): ClassDef? {
        var found: ClassDef? = null
        forEachClass(apk) { if (it.type == type) found = it }
        return found
    }

    private fun forEachClass(apk: File, visit: (ClassDef) -> Unit) {
        val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
        container.dexEntryNames.forEach { entry -> container.getEntry(entry)!!.dexFile.classes.forEach(visit) }
    }

    private companion object {
        const val SIZE_COMMAND = "Lcom/ss/lyrax/adaptive/strategy_center/command/bean/TTLHUpdateFpsResolutionCommand;"
        val START_KEYS = listOf("PushBase", "defaultBitrate", "minBitrate", "maxBitrate")
        val AUGUR_FIELDS = mapOf(
            AUGUR_PICTURE_COMMAND to listOf("width", "height", "fps", "capWidth", "capHeight"),
            AUGUR_SIMULCAST_COMMAND to listOf("effectWidth", "effectHeight", "effectFps", "cameraWidth", "cameraHeight"),
            AUGUR_GUEST_COMMAND to listOf("effectWidth", "effectHeight", "fps", "encodeWidth", "encodeHeight"),
        )
        val GUEST_KEYS = mapOf(
            AUGUR_SIMULCAST_COMMAND to
                listOf("res_effect_width", "res_effect_height", "effect_fps", "res_cap_width", "res_cap_height"),
            AUGUR_GUEST_COMMAND to listOf("effect_width", "effect_height", "fps", "encode_width", "encode_height"),
        )
    }
}
