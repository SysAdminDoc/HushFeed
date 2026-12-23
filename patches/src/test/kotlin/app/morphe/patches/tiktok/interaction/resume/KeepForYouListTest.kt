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
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import org.junit.Assert.assertEquals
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
            val stockRequest = classes.the(FeedCacheRequestFingerprint, version)
            val request = MutableMethod(stockRequest)
            val stockStash = classes.the(UnwatchedFeedStashFingerprint, version)
            val stash = MutableMethod(stockStash)
            val stockPager = classes.the(FeedPagerPageSelectedFingerprint, version)
            val pager = MutableMethod(stockPager)
            val stockFetch = classes.the(MainFeedResponseFingerprint, version)
            val fetch = MutableMethod(stockFetch)
            prepareKeepForYouList(load, take, delivery, move, request, stash, pager, fetch)()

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
            assertEquals(move.name, deliveryCode[handoff + 1].getReference<StringReference>()?.string)
            assertEquals("$extension->arrived(Ljava/lang/Object;Ljava/util/List;Ljava/lang/String;)V",
                deliveryCode[handoff + 2].getReference<MethodReference>()?.smali())

            // TikTok asks for the cached list again after it was closed, for the plain first
            // request only: past its tests for a page, a pull, a linked video and a web address.
            val stockRequestCode = stockRequest.code()
            val requestCode = request.code()
            val again = requestCode.indexOfFirst { it.getReference<MethodReference>()?.definingClass == extension }
            assertEquals("$extension->opensAgain()Z", requestCode[again].getReference<MethodReference>()?.smali())
            assertEquals(listOf(Opcode.MOVE_RESULT, Opcode.IF_EQZ, Opcode.CONST_4, Opcode.SPUT_BOOLEAN, Opcode.SPUT_BOOLEAN),
                requestCode.subList(again + 1, again + 6).map { it.opcode })
            assertEquals("no: TikTok's own instruction", again + 6,
                (requestCode[again + 2] as BuilderOffsetInstruction).target.location.index)
            assertEquals(stockRequestCode.map { it.opcode.kind() },
                (requestCode.take(again) + requestCode.drop(again + 6)).map { it.opcode.kind() })
            val tests = stockRequestCode.subList(0, again).filter { it.opcode == Opcode.IF_EQZ || it.opcode == Opcode.IF_NEZ }
            assertEquals("$version: what comes right before it",
                listOf(Opcode.IF_NEZ, Opcode.IF_NEZ, Opcode.IF_EQZ, Opcode.IF_EQZ), tests.takeLast(4).map { it.opcode })
            // Both flags are the ones TikTok sets as it makes the task that takes the list.
            val task = stockRequestCode.withIndex().first { (i, it) ->
                i >= again && it.opcode == Opcode.NEW_INSTANCE &&
                    byType[it.getReference<TypeReference>()?.type]?.methods?.any { method ->
                        method.implementation?.instructions?.any { call ->
                            call.getReference<MethodReference>()?.smali() == "${stockTake.definingClass}->${stockTake.name}()${stockTake.returnType}"
                        } == true
                    } == true
            }.index
            val set = stockRequestCode.subList(again, task).filter { it.opcode == Opcode.SPUT_BOOLEAN }
                .map { it.getReference<FieldReference>()!!.name }.toSet()
            assertEquals("$version: the flags TikTok sets", set,
                requestCode.subList(again + 4, again + 6).map { it.getReference<FieldReference>()!!.name }.toSet())
            assertEquals(2, set.size)

            // The videos nobody saw stay out of TikTok's stash, before the method keeps any of them.
            val stashCode = stash.code()
            assertEquals("$extension->keepsItsOwn(Ljava/lang/Object;)Z", stashCode[0].getReference<MethodReference>()?.smali())
            assertEquals("$version: the list it was handed", stockStash.implementation!!.registerCount - 1,
                (stashCode[0] as FiveRegisterInstruction).registerC)
            assertEquals(listOf(Opcode.MOVE_RESULT, Opcode.IF_EQZ, Opcode.RETURN_VOID), stashCode.subList(1, 4).map { it.opcode })
            assertEquals("no: TikTok's own first instruction", 4,
                (stashCode[2] as BuilderOffsetInstruction).target.location.index)
            assertEquals(stockStash.code().map { it.opcode }, stashCode.drop(4).map { it.opcode })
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
                stockRequest to request, stockStash to stash)) {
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
                        classes.the(FeedPanelMoveFingerprint, version),
                        MutableMethod(classes.the(FeedCacheRequestFingerprint, version)),
                        MutableMethod(classes.the(UnwatchedFeedStashFingerprint, version)),
                        MutableMethod(classes.the(FeedPagerPageSelectedFingerprint, version)),
                        MutableMethod(classes.the(MainFeedResponseFingerprint, version)),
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
                assertEquals("$version, $first first", setOf("arrived", "refreshed"), calls.toSet())
                assertEquals(2, calls.size)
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
                    owner.methods.any { it.name == name && it.parameterTypes.isEmpty() && it.returnType == type }
                })
            }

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
