/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.offlinevideos

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.feedfilter.FeedCheckLoadMoreFingerprint
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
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
            val checks = mutableListOf<Method>()
            val refreshes = mutableListOf<Method>()
            val appends = mutableListOf<Method>()
            val segments = mutableListOf<Method>()
            val savers = mutableListOf<Method>()
            val container = Fixtures.dexContainer(apk)
            for (entry in container.dexEntryNames) {
                val dex = container.getEntry(entry)!!.dexFile
                if (dex.stringReferences.none {
                        it.string == "setAlgorithmJson" || it.string == "player_preload_subtitles_delay" ||
                            it.string == "player_preload_subtitles_limit" || it.string == "data_saver_mode" ||
                            it.string == "client_cache_request_count" || it.string == "default_prefetch"
                    }) continue
                for (owner in dex.classes) {
                    for (method in owner.methods) {
                        if (FeedRequestFingerprint.takes(method, owner)) requests += method
                        if (FeedStrategyFingerprint.takes(method, owner)) strategies += method
                        if (FeedPlayerTasksFingerprint.takes(method, owner)) players += method
                        if (FeedSegmentFingerprint.takes(method, owner)) segments += method
                        if (FeedSaverFingerprint.takes(method, owner)) savers += method
                        if (FeedCheckLoadMoreFingerprint.takes(method, owner)) checks += method
                        if (ForYouRefreshFingerprint.takes(method, owner)) refreshes += method
                        if (ForYouAppendFingerprint.takes(method, owner)) appends += method
                    }
                }
            }
            val strategy = MutableMethod(strategies.single())
            val player = MutableMethod(players.single())
            val request = MutableMethod(requests.single())
            val check = MutableMethod(checks.single())
            val refresh = MutableMethod(refreshes.single())
            val append = MutableMethod(appends.single())
            val loadBridge = MutableMethod(segments.single())
            val saverBridge = MutableMethod(savers.single())
            prepareFeedBuffer(player, MutableMethod(segments.single()), MutableMethod(savers.single()), loadBridge, saverBridge)()
            val loadCode = loadBridge.implementation!!.instructions.toList()
            assertEquals(Opcode.CHECK_CAST, loadCode[0].opcode)
            assertEquals(Opcode.INVOKE_STATIC, loadCode[1].opcode)
            assertEquals(segments.single(), loadCode[1].getReference<MethodReference>())
            val loadArgs = loadCode[1] as FiveRegisterInstruction
            val countReg = loadBridge.implementation!!.registerCount - 3
            assertEquals(listOf(countReg, countReg + 1, countReg + 2), listOf(loadArgs.registerC, loadArgs.registerD, loadArgs.registerE))
            assertEquals(Opcode.MOVE_RESULT, loadCode[2].opcode)
            assertEquals(Opcode.RETURN, loadCode[3].opcode)
            val saverCode = saverBridge.implementation!!.instructions.toList()
            assertEquals(savers.single(), saverCode[0].getReference<MethodReference>())
            assertEquals(Opcode.MOVE_RESULT, saverCode[1].opcode)
            assertEquals(Opcode.RETURN, saverCode[2].opcode)
            prepareFeedPrefetch(strategy, player, request, check, refresh, append)()

            val pager = check.implementation!!.instructions.toList()
            val marker = pager.indexOfFirst { it.getReference<StringReference>()?.string == "default_prefetch" }
            assertTrue(marker > 0)
            val loader = pager[marker + 1].getReference<MethodReference>()!!
            for (delivery in listOf(refresh, append)) {
                val code = delivery.implementation!!.instructions.toList()
                val handoff = code.indexOfFirst { it.opcode == Opcode.INVOKE_SUPER }
                assertTrue(handoff > 0)
                assertEquals(loader.name, code[handoff + 1].getReference<StringReference>()?.string)
                val call = code[handoff + 2]
                assertEquals(if (delivery === refresh) "refreshed" else "delivered",
                    call.getReference<MethodReference>()?.name)
                val args = call as FiveRegisterInstruction
                val panel = delivery.implementation!!.registerCount - 3
                val original = code[handoff] as FiveRegisterInstruction
                assertEquals(listOf(panel, panel + 1, panel + 2),
                    listOf(original.registerC, original.registerD, original.registerE))
                if (code[handoff + 3].opcode != Opcode.RETURN_VOID) {
                    assertEquals(panel, (code[handoff + 3] as FiveRegisterInstruction).registerC)
                    assertEquals(0, (code[handoff + 4] as OneRegisterInstruction).registerA)
                }
                assertEquals(listOf(panel, panel + 1, panel + 2, 0),
                    listOf(args.registerC, args.registerD, args.registerE, args.registerF))
            }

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
