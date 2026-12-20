/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.offlinevideos

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedPrefetchAnchorsTest {
    @Test
    fun `native and legacy players receive the configured forward window on every declared build`() {
        Fixtures.forEachDeclared { apk ->
            val requests = mutableListOf<Method>()
            val strategies = mutableListOf<Method>()
            val players = mutableListOf<Method>()
            val container = Fixtures.dexContainer(apk)
            for (entry in container.dexEntryNames) {
                val dex = container.getEntry(entry)!!.dexFile
                if (dex.stringReferences.none {
                        it.string == "setAlgorithmJson" || it.string == "player_preload_subtitles_delay" ||
                            it.string == "client_cache_request_count"
                    }) continue
                for (owner in dex.classes) {
                    for (method in owner.methods) {
                        if (FeedRequestFingerprint.takes(method, owner)) requests += method
                        if (FeedStrategyFingerprint.takes(method, owner)) strategies += method
                        if (FeedPlayerTasksFingerprint.takes(method, owner)) players += method
                    }
                }
            }
            val strategy = MutableMethod(strategies.single())
            val player = MutableMethod(players.single())
            val request = MutableMethod(requests.single())
            prepareFeedPrefetch(strategy, player, request)()

            val body = request.implementation!!.instructions.toList()
            val store = body.indexOfFirst { it.getReference<FieldReference>()?.name == "count" }
            assertEquals("request", body[store - 2].getReference<MethodReference>()?.name)
            assertEquals(Opcode.MOVE_RESULT_OBJECT, body[store - 1].opcode)
            assertEquals((body[store] as TwoRegisterInstruction).registerA, (body[store - 1] as OneRegisterInstruction).registerA)

            val config = strategy.implementation!!.instructions.toList()
            assertEquals("strategy", config.first().getReference<MethodReference>()?.name)
            assertEquals(Opcode.MOVE_RESULT_OBJECT, config[1].opcode)
            assertEquals(strategy.implementation!!.registerCount - 1, (config[1] as OneRegisterInstruction).registerA)
            assertTrue(config.any { it.getReference<MethodReference>()?.name == "_setAlgorithmJson" })

            val tasks = player.implementation!!.instructions.toList()
            val count = tasks.indexOfFirst { it.getReference<MethodReference>()?.name == "count" }
            val progress = tasks.indexOfFirst { it.getReference<MethodReference>()?.name == "progress" }
            assertTrue(progress > 0 && count > progress)
            for (hook in listOf(progress, count)) {
                assertEquals(Opcode.IF_EQZ, tasks[hook - 1].opcode)
                assertEquals(player.implementation!!.registerCount - 1, (tasks[hook - 1] as OneRegisterInstruction).registerA)
                assertEquals(Opcode.MOVE_RESULT, tasks[hook + 1].opcode)
            }
            assertEquals(Opcode.NEW_ARRAY, tasks[count + 2].opcode)
            assertEquals((tasks[count + 2] as TwoRegisterInstruction).registerB, (tasks[count + 1] as OneRegisterInstruction).registerA)
            assertEquals(Opcode.INT_TO_LONG, tasks[progress + 2].opcode)
            assertEquals((tasks[progress + 2] as TwoRegisterInstruction).registerB, (tasks[progress + 1] as OneRegisterInstruction).registerA)
        }
    }
}
