/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.resume

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.classesOf
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.feedfilter.FeedCheckLoadMoreFingerprint
import app.morphe.patches.tiktok.feedfilter.MainFeedResponseFingerprint
import app.morphe.patches.tiktok.interaction.cleardisplay.FeedPagerPageSelectedFingerprint
import app.morphe.patches.tiktok.interaction.offlinevideos.FeedPlayerTasksFingerprint
import app.morphe.patches.tiktok.interaction.offlinevideos.FeedRequestFingerprint
import app.morphe.patches.tiktok.interaction.offlinevideos.FeedStrategyFingerprint
import app.morphe.patches.tiktok.interaction.offlinevideos.ForYouAppendFingerprint
import app.morphe.patches.tiktok.interaction.offlinevideos.ForYouRefreshFingerprint
import app.morphe.patches.tiktok.interaction.offlinevideos.prepareFeedPrefetch
import app.morphe.patches.tiktok.misc.optimizer.isBranchTarget
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * TikTok's cold start list on each declared build: read early on a worker thread, handed to For
 * You's first refresh once, and shown by the For You panel (#761).
 */
class KeepForYouListTest {
    private val extension = "Lapp/morphe/extension/tiktok/interaction/KeptFeed;"
    private val aweme = "Lcom/ss/android/ugc/aweme/feed/model/Aweme;"

    private fun List<ClassDef>.the(fingerprint: Fingerprint, version: String): Method {
        val found = flatMap { classDef -> classDef.methods.filter { fingerprint.takes(it, classDef) } }
        assertEquals("$version: ${fingerprint::class.simpleName} takes ${found.map { it.definingClass + "->" + it.name }}", 1, found.size)
        return found.single()
    }

    private fun Method.code() = implementation!!.instructions.toList()

    /** An insert can push a branch past a plain goto's reach, and dexlib2 widens it. */
    private fun Opcode.kind() = if (this == Opcode.GOTO_16 || this == Opcode.GOTO_32) Opcode.GOTO else this

    private fun MethodReference.smali() =
        "$definingClass->$name(${parameterTypes.joinToString("")})$returnType"

    @Test
    fun `the kept list takes the place of the cached one and the pager goes to its video`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classes = classesOf(apk)
            val stockLoad = classes.the(ColdStartListLoadFingerprint, version)
            val stockTake = classes.the(ColdStartListTakeFingerprint, version)
            val stockDelivery = classes.the(ForYouRefreshFingerprint, version)
            val move = classes.the(FeedPanelMoveFingerprint, version)

            val load = MutableMethod(stockLoad)
            val take = MutableMethod(stockTake)
            val delivery = MutableMethod(stockDelivery)
            val byType = classes.associateBy { it.type }
            val stockStash = classes.the(UnwatchedFeedStashFingerprint, version)
            val stash = MutableMethod(stockStash)
            val stockPager = classes.the(FeedPagerPageSelectedFingerprint, version)
            val pager = MutableMethod(stockPager)
            val stockFetch = classes.the(MainFeedResponseFingerprint, version)
            val fetch = MutableMethod(stockFetch)
            val stockGate = classes.the(ForYouMayLoadMoreFingerprint, version)
            val gate = MutableMethod(stockGate)
            val checkMore = classes.the(FeedCheckLoadMoreFingerprint, version)
            val latest = MutableMethod(classes.the(FeedLatestPageFingerprint, version))
            val forYou = byType.getValue(stockDelivery.definingClass)
            assertEquals("$version: For You inherits the page a Home tap brings", latest.definingClass, forYou.superclass)
            assertTrue("$version: and doesn't replace it", forYou.methods.none {
                it.name == latest.name && it.parameterTypes.map(CharSequence::toString) == latest.parameterTypes.map(CharSequence::toString)
            })
            prepareKeepForYouList(load, take, delivery, latest, move, stash, pager, fetch, gate, checkMore)()

            // #761: the panel and the whole list go to the extension before TikTok takes them.
            val latestCall = latest.code().first()
            assertEquals("$extension->latestArrives(Ljava/lang/Object;Ljava/util/List;)V",
                latestCall.getReference<MethodReference>()?.smali())
            assertEquals(latest.implementation!!.registerCount - 3, (latestCall as FiveRegisterInstruction).registerC)
            assertEquals(latest.implementation!!.registerCount - 2, latestCall.registerD)

            // #761: For You asks the server for more only while its feed model marks a page from the
            // server, and the mark goes through the extension right where it's read and tested.
            val stockGateCode = stockGate.code()
            val gateCode = gate.code()
            val mark = stockGateCode.indexOfFirst { it.opcode == Opcode.IGET_BOOLEAN }
            val armed = (stockGateCode[mark] as TwoRegisterInstruction).registerA
            assertTrue("$version: TikTok's own loading check comes first", stockGateCode.take(mark).any {
                it.getReference<MethodReference>()?.name == "isLoading"
            })
            assertEquals("$extension->armed(I)I", gateCode[mark + 1].getReference<MethodReference>()?.smali())
            assertEquals(armed, (gateCode[mark + 1] as FiveRegisterInstruction).registerC)
            assertEquals(Opcode.MOVE_RESULT, gateCode[mark + 2].opcode)
            assertEquals(armed, (gateCode[mark + 2] as OneRegisterInstruction).registerA)
            assertEquals(armed, (gateCode[mark + 3] as OneRegisterInstruction).registerA)
            assertEquals(stockGateCode.map { it.opcode }, (gateCode.take(mark + 1) + gateCode.drop(mark + 3)).map { it.opcode })
            assertTrue("$version: something jumps past the extension onto the test", !stockGate.isBranchTarget(mark + 1))
            // The mark is the one the feed model sets from a page in handleMsg, unless the page was
            // read from its feed cache, which is how the cold start list comes in.
            val field = stockGateCode[mark].getReference<FieldReference>()!!
            val model = byType.getValue(field.definingClass)
            val fromCache = model.methods.single { method ->
                method.returnType == "Z" && method.parameterTypes.map(CharSequence::toString) == listOf("Landroid/os/Message;") &&
                    method.implementation?.instructions?.any {
                        it.getReference<StringReference>()?.string == "is_from_feed_cache"
                    } == true
            }
            val handle = model.methods.single { it.name == "handleMsg" }.code()
            val write = handle.indexOfFirst {
                it.opcode == Opcode.IPUT_BOOLEAN && it.getReference<FieldReference>()?.name == field.name
            }
            assertEquals("$version: only a page that isn't from the cache sets the mark",
                listOf(fromCache.name, null, null),
                handle.subList(write - 3, write).map { it.getReference<MethodReference>()?.name })
            assertEquals(Opcode.IF_NEZ, handle[write - 1].opcode)

            // The pull type is the request's second number, as TikTok's own constructor takes them,
            // and it's read before anything else runs.
            val asking = stockFetch.parameterTypes.single().toString()
            val fetchCode = fetch.code()
            val pull = fetchCode[0].getReference<FieldReference>()!!
            assertEquals(Opcode.IGET, fetchCode[0].opcode)
            assertEquals(asking, pull.definingClass)
            assertEquals("$extension->asks(I)V", fetchCode[1].getReference<MethodReference>()?.smali())
            assertEquals(stockFetch.code().map { it.opcode.kind() }, fetchCode.drop(2).map { it.opcode.kind() })
            val constructor = byType.getValue(asking).methods.single {
                it.name == "<init>" && it.parameterTypes.take(2).map(CharSequence::toString) == listOf("I", "I")
            }
            val second = constructor.implementation!!.registerCount -
                constructor.parameterTypes.sumOf { if (it.toString() in listOf("J", "D")) 2 as Int else 1 } + 1
            val stores = constructor.code().first {
                it.opcode == Opcode.IPUT && it.getReference<FieldReference>()?.name == pull.name
            }
            assertEquals("$version: not the second number", second, (stores as TwoRegisterInstruction).registerA)

            // Every feed's pager, before TikTok decides whether to tell its listeners.
            val pagerCode = pager.code()
            assertEquals("$extension->pageSelected()V", pagerCode[0].getReference<MethodReference>()?.smali())
            assertEquals(stockPager.code().map { it.opcode.kind() }, pagerCode.drop(1).map { it.opcode.kind() })

            val loadCode = load.code()
            assertEquals("$extension->replacesColdStart()Z", loadCode[0].getReference<MethodReference>()?.smali())
            assertEquals(listOf(Opcode.MOVE_RESULT, Opcode.IF_EQZ, Opcode.RETURN_VOID), loadCode.subList(1, 4).map { it.opcode })
            assertEquals(stockLoad.code().map { it.opcode }, loadCode.drop(4).map { it.opcode })

            // The list is swapped after TikTok's lock lets go of it and before anything looks at it.
            val takeCode = take.code()
            val call = takeCode.indexOfFirst { it.getReference<MethodReference>()?.definingClass == extension }
            assertEquals("$extension->coldStart(Ljava/lang/Object;)Ljava/lang/Object;",
                takeCode[call].getReference<MethodReference>()?.smali())
            assertEquals(Opcode.MONITOR_EXIT, takeCode[call - 1].opcode)
            val read = takeCode[call - 2]
            assertEquals("Lcom/ss/android/ugc/aweme/feed/model/FeedItemList;", read.getReference<FieldReference>()?.type)
            val list = (read as OneRegisterInstruction).registerA
            assertEquals(listOf(list, list, list), listOf(
                (takeCode[call] as FiveRegisterInstruction).registerC,
                (takeCode[call + 1] as OneRegisterInstruction).registerA,
                (takeCode[call + 2] as OneRegisterInstruction).registerA,
            ))
            // Taking a list is what makes TikTok add the server's first page below it.
            val stockTakeCode = stockTake.code()
            val after = stockTakeCode.drop(call)
            val test = after.indexOfFirst { it.opcode == Opcode.IF_EQZ && (it as OneRegisterInstruction).registerA == list }
            val flag = after.indexOfFirst { it.opcode == Opcode.SPUT_BOOLEAN }
            assertTrue("$version: a taken list no longer sets the append flag", test in 0 until flag)
            assertEquals(stockTakeCode.map { it.opcode }, (takeCode.take(call) + takeCode.drop(call + 3)).map { it.opcode })

            val deliveryCode = delivery.code()
            val handoff = deliveryCode.indexOfFirst { it.opcode == Opcode.INVOKE_SUPER }
            // #761: the request the panel's check for more ends in when it finds the list near its
            // end, so a list put back can have it run where TikTok's own place hasn't moved.
            val checks = checkMore.code()
            val reason = checks.indexOfFirst { it.getReference<StringReference>()?.string == "default_prefetch" }
            val request = checks[reason + 1].getReference<MethodReference>()!!
            assertEquals("$version: the panel's own request", checkMore.definingClass, request.definingClass)
            assertEquals(Opcode.INVOKE_VIRTUAL, checks[reason + 1].opcode)
            assertEquals((checks[reason] as OneRegisterInstruction).registerA, (checks[reason + 1] as FiveRegisterInstruction).registerD)
            assertEquals(request.name, deliveryCode[handoff + 1].getReference<StringReference>()?.string)
            assertEquals("$extension->loadsMoreWith(Ljava/lang/String;)V",
                deliveryCode[handoff + 2].getReference<MethodReference>()?.smali())
            assertEquals(move.name, deliveryCode[handoff + 3].getReference<StringReference>()?.string)
            assertEquals("$extension->arrived(Ljava/lang/Object;Ljava/util/List;Ljava/lang/String;)V",
                deliveryCode[handoff + 4].getReference<MethodReference>()?.smali())
            // #761, S22 pass af: right before the panel has a refreshed list, the extension gets
            // that same list, in the register the handoff passes it in.
            val beforeHandoff = deliveryCode[handoff - 1]
            assertEquals("$extension->refreshArrives(Ljava/util/List;)V",
                beforeHandoff.getReference<MethodReference>()?.smali())
            assertEquals((deliveryCode[handoff] as FiveRegisterInstruction).registerD,
                (beforeHandoff as FiveRegisterInstruction).registerC)
            val stockCode = stockDelivery.code()
            val stockHandoff = stockCode.indexOfFirst { it.opcode == Opcode.INVOKE_SUPER }
            // Every branch that ended on the handoff ends on the call now, so none of them skips it.
            assertEquals(stockCode.filterIsInstance<OffsetInstruction>().size,
                deliveryCode.filterIsInstance<OffsetInstruction>().size)
            assertTrue("$version: the handoff is a jump target in stock",
                stockDelivery.isBranchTarget(stockHandoff))
            assertTrue("$version: the call took the handoff's label", delivery.isBranchTarget(handoff - 1))
            assertFalse("$version: the handoff kept a label of its own", delivery.isBranchTarget(handoff))
            assertEquals(stockCode.map { it.opcode.kind() },
                (deliveryCode.take(handoff - 1) + deliveryCode.subList(handoff, handoff + 1) + deliveryCode.drop(handoff + 5))
                    .map { it.opcode.kind() })

            // The extension sees the stash before TikTok keeps it, and TikTok keeps it either way:
            // it's a copy of the feed's last page, so the next page comes from its cursor (#761).
            val stashCode = stash.code()
            assertEquals("$extension->stashes(Ljava/lang/Object;)V", stashCode[0].getReference<MethodReference>()?.smali())
            assertEquals("$version: the list it was handed", stockStash.implementation!!.registerCount - 1,
                (stashCode[0] as FiveRegisterInstruction).registerC)
            assertEquals(stockStash.code().map { it.opcode }, stashCode.drop(1).map { it.opcode })
            assertTrue("$version: nothing branches onto the stash's first instruction",
                stockStash.code().none { it is OffsetInstruction })
            // What the stash holds is what the next first request answers with.
            val preload = byType.getValue(stockStash.definingClass).methods.single { it.name == "getData" }
            assertTrue("$version: the stash is the preloaded page",
                preload.code().any { it.getReference<StringReference>()?.string == "feed_response_from_nuj_preload" })
            // For You's close is what fills it, and every other caller only empties it.
            val holder = byType.getValue(stockStash.definingClass)
            val writes = classes.flatMap { it.methods }.filter { method ->
                method.implementation?.instructions?.any { call ->
                    call.getReference<MethodReference>()?.let {
                        it.name == stockStash.name && it.definingClass in holder.interfaces &&
                            it.parameterTypes.map(CharSequence::toString) == stockStash.parameterTypes.map(CharSequence::toString)
                    } == true
                } == true
            }
            val closing = writes.filter { method ->
                method.code().any {
                    it.opcode == Opcode.IPUT_BOOLEAN && it.getReference<FieldReference>()?.name == "isFromUnusedFeed"
                }
            }
            assertEquals("$version: who fills the stash", listOf("Lcom/ss/android/ugc/aweme/feed/ui/FeedRecommendFragment;->onDestroyView"),
                closing.map { "${it.definingClass}->${it.name}" })

            for ((stock, patched) in listOf(stockLoad to load, stockTake to take, stockDelivery to delivery,
                stockStash to stash, stockGate to gate)) {
                assertEquals("$version: ${stock.name} takes what its registers hold",
                    BridgeTypeFlow.check(stock).map { it.message }, BridgeTypeFlow.check(patched).map { it.message })
            }
        }
    }

    @Test
    fun `the feed preload patch fits beside it in either order`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classes = classesOf(apk)
            for (first in listOf("list", "preload")) {
                val delivery = MutableMethod(classes.the(ForYouRefreshFingerprint, version))
                val keep = {
                    prepareKeepForYouList(
                        MutableMethod(classes.the(ColdStartListLoadFingerprint, version)),
                        MutableMethod(classes.the(ColdStartListTakeFingerprint, version)),
                        delivery,
                        MutableMethod(classes.the(FeedLatestPageFingerprint, version)),
                        classes.the(FeedPanelMoveFingerprint, version),
                        MutableMethod(classes.the(UnwatchedFeedStashFingerprint, version)),
                        MutableMethod(classes.the(FeedPagerPageSelectedFingerprint, version)),
                        MutableMethod(classes.the(MainFeedResponseFingerprint, version)),
                        MutableMethod(classes.the(ForYouMayLoadMoreFingerprint, version)),
                        classes.the(FeedCheckLoadMoreFingerprint, version),
                    )()
                }
                val preload = {
                    prepareFeedPrefetch(
                        MutableMethod(classes.the(FeedStrategyFingerprint, version)),
                        MutableMethod(classes.the(FeedPlayerTasksFingerprint, version)),
                        MutableMethod(classes.the(FeedRequestFingerprint, version)),
                        MutableMethod(classes.the(FeedCheckLoadMoreFingerprint, version)),
                        delivery,
                        MutableMethod(classes.the(ForYouAppendFingerprint, version)),
                    )()
                }
                if (first == "list") { keep(); preload() } else { preload(); keep() }
                val calls = delivery.code().mapNotNull { it.getReference<MethodReference>() }
                    .filter { it.definingClass.startsWith("Lapp/morphe/") }.map { it.name }
                assertEquals("$version, $first first", setOf("loadsMoreWith", "arrived", "refreshed", "refreshArrives"), calls.toSet())
                assertEquals(4, calls.size)
            }
        }
    }

    @Test
    fun `everything the extension asks TikTok for by name is there`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val byType = classesOf(apk).associateBy { it.type }
            val panel = generateSequence(byType["Lcom/ss/android/ugc/aweme/feed/panel/RecommendFeedFragmentPanel;"]) {
                it.superclass?.let(byType::get)
            }.toList()
            val move = classesOf(apk).the(FeedPanelMoveFingerprint, version)
            assertTrue("$version: the panel doesn't have the move", panel.any { it.type == move.definingClass })
            assertTrue(AccessFlags.PUBLIC.isSet(move.accessFlags))
            for ((name, type) in listOf("getAwemeList" to "Ljava/util/List;", "getCurrentAweme" to aweme)) {
                assertTrue("$version: $name", panel.any { owner ->
                    owner.methods.any {
                        it.name == name && it.parameterTypes.isEmpty() && it.returnType == type &&
                            AccessFlags.PUBLIC.isSet(it.accessFlags)
                    }
                })
            }
            // The request for more, which the extension looks up by its name on the For You panel.
            val checks = classesOf(apk).the(FeedCheckLoadMoreFingerprint, version).code()
            val request = checks[checks.indexOfFirst {
                it.getReference<StringReference>()?.string == "default_prefetch"
            } + 1].getReference<MethodReference>()!!
            assertTrue("$version: ${request.name}(String)", panel.any { owner ->
                owner.type == request.definingClass && owner.methods.any {
                    it.name == request.name && it.returnType == "V" && AccessFlags.PUBLIC.isSet(it.accessFlags) &&
                        !AccessFlags.STATIC.isSet(it.accessFlags) &&
                        it.parameterTypes.map(CharSequence::toString) == listOf("Ljava/lang/String;")
                }
            })

            val gson = byType.getValue("Lcom/google/gson/Gson;").methods
                .filter { AccessFlags.PUBLIC.isSet(it.accessFlags) }
            assertEquals("$version: toJson(Object)", 1, gson.count {
                it.returnType == "Ljava/lang/String;" && it.parameterTypes.map(CharSequence::toString) == listOf("Ljava/lang/Object;")
            })
            assertEquals("$version: fromJson(String, Class)", 1, gson.count {
                it.returnType == "Ljava/lang/Object;" &&
                    it.parameterTypes.map(CharSequence::toString) == listOf("Ljava/lang/String;", "Ljava/lang/Class;")
            })
            assertTrue("$version: the cache mark", byType.getValue("Lcom/ss/android/ugc/aweme/feed/model/AwemeBizOptExtKt;").methods.any {
                it.name == "setAwemeCacheType" && it.returnType == "V" &&
                    AccessFlags.PUBLIC.isSet(it.accessFlags) && AccessFlags.STATIC.isSet(it.accessFlags) &&
                    it.parameterTypes.map(CharSequence::toString) == listOf(aweme, "I")
            })
        }
    }
}
