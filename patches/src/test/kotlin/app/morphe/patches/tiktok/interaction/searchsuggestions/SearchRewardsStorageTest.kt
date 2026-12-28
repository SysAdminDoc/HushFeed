/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.searchsuggestions

import app.morphe.Fixtures
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

private const val SEARCH_SUGGESTIONS = "Lapp/morphe/extension/tiktok/search/SearchSuggestions;"

/**
 * Issue #522: the points card under the search box can come from the search page's template,
 * which reads the coin's state from TikTok's hybrid pages' storage instead of asking a service.
 * Held to each declared build: every copy of that storage's reader, and the startup task that
 * stores whether the coin's module is downloaded.
 */
class SearchRewardsStorageTest {
    @Test
    fun `every copy of the hybrid pages' storage has one reader and each is answered first`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val storages = classes(apk).filter(::isXBridgeStorage)
            assertTrue("$version: no copy of the hybrid pages' storage", storages.isNotEmpty())
            for (storage in storages) {
                val readers = storage.methods.filter(::isXBridgeStorageReader)
                assertEquals("$version ${storage.type}: readers ${readers.map { it.name }}", 1, readers.size)
                assertHookedReader("$version ${storage.type}", readers.single())
            }
        }
    }

    @Test
    fun `one startup task stores the coin's module state, and empties exactly the touch points the extension answers`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val found = classes(apk).flatMap { it.methods }.mapNotNull { method ->
                coinPluginInstalledStore(method)?.let { method to it }
            }
            assertEquals("$version: tasks ${found.map { it.first.definingClass }}", 1, found.size)
            val (task, box) = found.single()
            val code = task.implementation!!.instructions.toList()
            val loaded = (code[box] as FiveRegisterInstruction).registerC
            // TikTok branches on the same answer, and its not-downloaded side stores "" under each touch point.
            val branchAfter = code.drop(box + 1).indexOfFirst { it.opcode == Opcode.IF_NEZ }
            assertTrue("$version: nothing branches on the stored answer", branchAfter >= 0)
            val branch = branchAfter + box + 1
            assertEquals("$version: the branch reads the answer", loaded, (code[branch] as OneRegisterInstruction).registerA)
            val emptied = code.subList(branch + 1, code.size).mapNotNull { it.getReference<StringReference>()?.string }
            assertEquals("$version: what the not-downloaded side stores", listOf("") + COIN_TOUCH_POINT_KEYS, emptied)
            assertFalse("$version: something branches onto the boxing", branchTargets(code).contains(box))
            assertHookedStore("$version", task, box)
        }
    }

    @Test
    fun `a reader is a one-key instance method that asks the file for the key`() {
        assertTrue(isXBridgeStorageReader(reader()))
        assertFalse("static", isXBridgeStorageReader(reader(static = true)))
        assertFalse("two keys", isXBridgeStorageReader(reader(parameters = listOf("Ljava/lang/String;", "Ljava/lang/String;"))))
        assertFalse("never asks the file", isXBridgeStorageReader(reader(asksTheFile = false)))
    }

    @Test
    fun `a stored answer that is not the coin feature check's is left alone`() {
        assertNotNull(coinPluginInstalledStore(task()))
        assertNull("another feature", coinPluginInstalledStore(task(feature = "incentive")))
        assertNull("another register", coinPluginInstalledStore(task(boxed = 4)))
        assertNull("another key", coinPluginInstalledStore(task(key = "search_coin_plugin_ready")))
    }

    @Test
    fun `a reader with no local register for the answer stops the patch unchanged`() {
        val tight = MutableMethod(reader(registers = 2))
        val before = tight.implementation!!.instructions.toList()
        assertThrows(PatchException::class.java) { tight.answerRewardsStorageOff() }
        assertEquals(before, tight.implementation!!.instructions.toList())
    }

    /** The extension's answer comes first, and a null answer falls onto TikTok's first instruction. */
    private fun assertHookedReader(where: String, native: Method) {
        val mutable = MutableMethod(native)
        val before = mutable.implementation!!.instructions.toList()
        mutable.answerRewardsStorageOff()
        val after = mutable.implementation!!.instructions.toList()
        assertEquals(where, listOf(Opcode.INVOKE_STATIC_RANGE, Opcode.MOVE_RESULT_OBJECT, Opcode.IF_EQZ, Opcode.RETURN_OBJECT),
            after.take(4).map { it.opcode })
        val call = after[0]
        val reference = call.getReference<MethodReference>()!!
        assertEquals(where, "$SEARCH_SUGGESTIONS->rewardsStorageAnswer(Ljava/lang/String;)Ljava/lang/Object;",
            "${reference.definingClass}->${reference.name}(${reference.parameterTypes.joinToString("")})${reference.returnType}")
        // The key is the method's one parameter, the frame's last register.
        val key = native.implementation!!.registerCount - 1
        assertEquals(where, key, (call as RegisterRangeInstruction).startRegister)
        assertEquals(where, 1, call.registerCount)
        for (index in 1..3) assertEquals(where, 0, (after[index] as OneRegisterInstruction).registerA)
        assertEquals(where, 4, (after[2] as BuilderOffsetInstruction).target.location.index)
        assertEquals(where, stockKinds(before), stockKinds(after.drop(4)))
    }

    /** The boxed answer goes through the switch first; the feature check and everything else stay TikTok's. */
    private fun assertHookedStore(where: String, native: Method, box: Int) {
        val mutable = MutableMethod(native)
        val before = mutable.implementation!!.instructions.toList()
        val loaded = (before[box] as FiveRegisterInstruction).registerC
        mutable.askBeforeStoringCoinPluginInstalled(box)
        val after = mutable.implementation!!.instructions.toList()
        val ask = after[box]
        assertEquals(where, Opcode.INVOKE_STATIC_RANGE, ask.opcode)
        assertEquals(where, loaded, (ask as RegisterRangeInstruction).startRegister)
        assertEquals(where, 1, ask.registerCount)
        val reference = ask.getReference<MethodReference>()!!
        assertEquals(where, "$SEARCH_SUGGESTIONS->filterRewardsLoaded(Z)Z",
            "${reference.definingClass}->${reference.name}(${reference.parameterTypes.joinToString("")})${reference.returnType}")
        assertEquals(where, Opcode.MOVE_RESULT, after[box + 1].opcode)
        assertEquals(where, loaded, (after[box + 1] as OneRegisterInstruction).registerA)
        assertEquals(where, COIN_PLUGIN_INSTALLED_KEY, after[box - 1].getReference<StringReference>()?.string)
        before.take(box).forEachIndexed { index, instruction -> assertSame(where, instruction, after[index]) }
        assertEquals(where, stockKinds(before), stockKinds(after.take(box) + after.drop(box + 2)))
    }

    /**
     * A body's opcodes for comparing stock code before and after an insert: the insert can move a
     * payload's alignment nop (48.3.3's reader gains one) and widen a goto past its reach.
     */
    private fun stockKinds(code: List<Instruction>): List<Opcode> = code.filter { it.opcode != Opcode.NOP }.map {
        if (it.opcode == Opcode.GOTO_16 || it.opcode == Opcode.GOTO_32) Opcode.GOTO else it.opcode
    }

    /** The instruction indices a stock body's branches land on. */
    private fun branchTargets(code: List<Instruction>): Set<Int> {
        val addresses = code.runningFold(0) { at, instruction -> at + instruction.codeUnits }
        return code.indices.filter { code[it] is OffsetInstruction && code[it].opcode != Opcode.FILL_ARRAY_DATA &&
            code[it].opcode != Opcode.PACKED_SWITCH && code[it].opcode != Opcode.SPARSE_SWITCH
        }.map { addresses.indexOf(addresses[it] + (code[it] as OffsetInstruction).codeOffset) }.toSet()
    }

    private fun reader(
        static: Boolean = false,
        parameters: List<String> = listOf("Ljava/lang/String;"),
        asksTheFile: Boolean = true,
        registers: Int = 5,
    ): Method {
        val flags = AccessFlags.PUBLIC.value or AccessFlags.FINAL.value or (if (static) AccessFlags.STATIC.value else 0)
        val method = MutableMethod(ImmutableMethod(
            "LX/0LiR;", "LIZLLL", parameters.map { ImmutableMethodParameter(it, null, null) },
            "Ljava/lang/Object;", flags, null, null, ImmutableMethodImplementation(registers, emptyList(), null, null),
        ))
        val ask = if (asksTheFile) {
            "invoke-interface {v1, v0}, Landroid/content/SharedPreferences;->contains(Ljava/lang/String;)Z"
        } else {
            "invoke-interface {v1}, Landroid/content/SharedPreferences;->getAll()Ljava/util/Map;"
        }
        method.addInstructionsWithLabels(
            0,
            """
                const/4 v1, 0x0
                $ask
                const/4 v0, 0x0
                return-object v0
            """,
        )
        return method
    }

    private fun task(feature: String = "coin", boxed: Int = 3, key: String = COIN_PLUGIN_INSTALLED_KEY): Method {
        val method = MutableMethod(ImmutableMethod(
            "LX/06tZ;", "invoke", emptyList(), "Ljava/lang/Object;", AccessFlags.PUBLIC.value or AccessFlags.FINAL.value,
            null, null, ImmutableMethodImplementation(6, emptyList(), null, null),
        ))
        method.addInstructionsWithLabels(
            0,
            """
                sget-object v4, LX/0AdD;->LIZIZ:LX/0AdD;
                const/4 v2, 0x0
                const-string v1, "$feature"
                const/4 v0, 0x0
                invoke-virtual {v4, v2, v1, v0}, LX/0AdD;->LJIIJ(Landroidx/fragment/app/Fragment;Ljava/lang/String;Z)Z
                move-result v3
                const/4 v2, 0x0
                const-string v1, "$key"
                invoke-static {v$boxed}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;
                move-result-object v0
                invoke-interface {v2, v0, v1}, LX/0E4H;->LIZJ(Ljava/lang/Object;Ljava/lang/String;)Z
                sget-object v0, Lkotlin/Unit;->LIZ:Lkotlin/Unit;
                return-object v0
            """,
        )
        return method
    }

    /** Every class of one build, read off the dex once. */
    private fun classes(apk: File): List<ClassDef> {
        val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
        return container.dexEntryNames.flatMap { container.getEntry(it)!!.dexFile.classes }
    }
}
