/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.quality

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Playback quality on TikTok Lite 47.8.2 (#860). Lite keeps the feed model's getters by name
 * but R8 renamed the player kit's, and its SimVideo has no gear setter at all, so the Lite branch
 * finds the url model's setter by what it stores and SimVideo's list by the getter the player's
 * prepare reads. Each hook has to land on exactly one method, or the quality picked would reach
 * one list and not the other (#3's "picked but never played").
 */
class LitePlaybackQualityTest {
    private val extension = "Lapp/morphe/extension/tiktok/playback/PlaybackQuality;"

    private val classes: List<ClassDef> by lazy {
        val container = Fixtures.dexContainer(Fixtures.liteApk())
        container.dexEntryNames.flatMap { name -> checkNotNull(container.getEntry(name)).dexFile.classes }
    }

    private fun matches(fingerprint: Fingerprint, owner: String? = null): List<Pair<ClassDef, Method>> =
        classes.filter { owner == null || it.type == owner }
            .flatMap { classDef -> classDef.methods.filter { fingerprint.takes(it, classDef) }.map { classDef to it } }

    private fun mutable(match: Pair<ClassDef, Method>): MutableMethod = MutableClass(match.first).methods.single {
        it.name == match.second.name &&
            it.parameterTypes.map(CharSequence::toString) == match.second.parameterTypes.map(CharSequence::toString)
    }

    private fun code(method: Method): List<Instruction> = method.implementation!!.instructions.toList()

    private fun Instruction.callsExtension(name: String): Boolean =
        opcode == Opcode.INVOKE_STATIC_RANGE &&
            ((this as ReferenceInstruction).reference as MethodReference).let {
                it.definingClass == extension && it.name == name
            }

    /** Every return-object of [method] now hands back what [callback] gave for the same register. */
    private fun assertEveryReturnFiltered(method: Method, callback: String) {
        val code = code(method)
        val returns = code.indices.filter { code[it].opcode == Opcode.RETURN_OBJECT }
        assertTrue("$method returns nothing", returns.isNotEmpty())
        for (index in returns) {
            val register = (code[index] as OneRegisterInstruction).registerA
            val call = code[index - 2]
            assertTrue("$method's return at $index skips $callback", call.callsExtension(callback))
            assertEquals(register, (call as RegisterRangeInstruction).startRegister)
            assertEquals(Opcode.MOVE_RESULT_OBJECT, code[index - 1].opcode)
            assertEquals(register, (code[index - 1] as OneRegisterInstruction).registerA)
        }
    }

    @Test
    fun `Lite has each feed model getter the Lite branch filters, once and by name`() {
        for (getter in LITE_GEAR_GETTERS) {
            val found = matches(getter.fingerprint, "Lcom/ss/android/ugc/aweme/feed/model/${getter.owner};")
            assertEquals("${getter.owner}.${getter.getter} in Lite", 1, found.size)
            val method = mutable(found.single())
            val before = BridgeTypeFlow.check(method).map { it.message }
            method.filterEachReturn(getter.type, getter.callback)
            assertEveryReturnFiltered(method, getter.callback)
            assertEquals(before, BridgeTypeFlow.check(method).map { it.message })
        }
    }

    @Test
    fun `Lite's url model gear setter is the one method storing bitRate, and it stores the filtered list`() {
        val found = matches(LiteUrlModelGearSetterFingerprint)
        assertEquals("${found.map { "${it.first.type}->${it.second.name}" }}", 1, found.size)
        assertEquals(LITE_SIM_VIDEO_URL_MODEL, found.single().first.type)
        // The converters, SimVideo's own copy into its url models among them, all go through it.
        val setter = found.single().second
        val callers = classes.flatMap { classDef ->
            classDef.methods.filter { method ->
                method.implementation?.instructions?.any {
                    ((it as? ReferenceInstruction)?.reference as? MethodReference)?.let { ref ->
                        ref.definingClass == LITE_SIM_VIDEO_URL_MODEL && ref.name == setter.name &&
                            ref.parameterTypes.map(CharSequence::toString) == listOf("Ljava/util/List;")
                    } == true
                } == true
            }.map { classDef.type }
        }.toSet()
        assertTrue("$callers", LITE_SIM_VIDEO in callers && callers.size >= 3)

        val method = mutable(found.single())
        val before = BridgeTypeFlow.check(method).map { it.message }
        val stock = code(method).map { it.opcode }
        method.filterSetterList("filterPlayerUrlModelGears")
        val code = code(method)
        val parameter = method.implementation!!.registerCount - 1
        assertTrue(code[0].callsExtension("filterPlayerUrlModelGears"))
        assertEquals(parameter, (code[0] as RegisterRangeInstruction).startRegister)
        assertEquals(Opcode.MOVE_RESULT_OBJECT, code[1].opcode)
        assertEquals(parameter, (code[1] as OneRegisterInstruction).registerA)
        // TikTok Lite's own first instruction, the store, now stores the filtered list.
        val store = code[2]
        assertEquals(Opcode.IPUT_OBJECT, store.opcode)
        assertEquals(parameter, (store as TwoRegisterInstruction).registerA)
        assertEquals("bitRate", ((store as ReferenceInstruction).reference as FieldReference).name)
        assertEquals(stock, code.drop(2).map { it.opcode })
        assertEquals(before, BridgeTypeFlow.check(method).map { it.message })
    }

    @Test
    fun `Lite's SimVideo gear getter is the one the player's prepare reads, and it answers filtered`() {
        val found = matches(LiteSimVideoGearGetterFingerprint, LITE_SIM_VIDEO)
        assertEquals("${found.map { it.second.name }}", 1, found.size)
        val getter = found.single().second
        val readers = classes.flatMap { classDef ->
            classDef.methods.filter { method ->
                method.implementation?.instructions?.any {
                    ((it as? ReferenceInstruction)?.reference as? MethodReference)?.let { ref ->
                        ref.definingClass == LITE_SIM_VIDEO && ref.name == getter.name && ref.parameterTypes.isEmpty()
                    } == true
                } == true
            }
        }
        assertTrue("no reader of SimVideo.${getter.name} prepares a player with a Surface",
            readers.any { reader -> reader.parameterTypes.any { it.toString() == "Landroid/view/Surface;" } })

        val method = mutable(found.single())
        val before = BridgeTypeFlow.check(method).map { it.message }
        method.filterEachReturn("Ljava/util/List;", "filterPlayerVideoGears")
        assertEveryReturnFiltered(method, "filterPlayerVideoGears")
        assertEquals(before, BridgeTypeFlow.check(method).map { it.message })
    }

    @Test
    fun `Lite's startup decode check compares the play index with the filtered cold start limit`() {
        val found = matches(LiteColdStartDecodeFingerprint)
        assertEquals("${found.map { "${it.first.type}->${it.second.name}" }}", 1, found.size)
        val method = mutable(found.single())
        val original = code(method)
        val branch = original.single { it.opcode == Opcode.IF_GE } as TwoRegisterInstruction
        // The limit is Lite's cold start count: the config read just before the comparison.
        val read = original.subList(0, original.indexOf(branch as Instruction))
            .last { it.opcode == Opcode.SGET_OBJECT }
        val field = (read as ReferenceInstruction).reference as FieldReference
        val owner = classes.single { it.type == field.definingClass }
        val init = code(owner.methods.single { it.name == "<clinit>" })
        val key = init.indexOfFirst {
            ((it as? ReferenceInstruction)?.reference as? StringReference)?.string == "cold_start_force_soft_decode_num"
        }
        assertTrue("Lite's config has no cold start count", key >= 0)
        assertEquals(Opcode.SPUT_OBJECT, init[key + 3].opcode)
        assertEquals(field, (init[key + 3] as ReferenceInstruction).reference)

        // TikTok's shape check refuses Lite's const/16 filler, so the Lite fillers are what let it in.
        assertThrows(PatchException::class.java) { mutable(found.single()).hookStartupDecode() }

        val before = BridgeTypeFlow.check(method).map { it.message }
        method.hookStartupDecode(LITE_STARTUP_DECODE_FILLERS)
        val code = code(method)
        val index = code.indexOfFirst { it.opcode == Opcode.IF_GE }
        val call = code[index - 2]
        assertEquals(Opcode.INVOKE_STATIC, call.opcode)
        val target = (call as ReferenceInstruction).reference as MethodReference
        assertEquals(extension, target.definingClass)
        assertEquals("startupSoftwareLimit", target.name)
        assertEquals(branch.registerA, (call as FiveRegisterInstruction).registerC)
        assertEquals(branch.registerB, call.registerD)
        assertEquals(Opcode.MOVE_RESULT, code[index - 1].opcode)
        assertEquals(branch.registerB, (code[index - 1] as OneRegisterInstruction).registerA)
        assertEquals(original.map { it.opcode }, code.map { it.opcode }.toMutableList().apply {
            subList(index - 2, index).clear()
        })
        assertEquals(before, BridgeTypeFlow.check(method).map { it.message })
    }
}
